package com.preludealarm.android.delivery

import com.preludealarm.android.log.LogEntry
import com.preludealarm.android.log.Outcome
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.mqtt.Announcement
import com.preludealarm.android.mqtt.FakeBroker
import com.preludealarm.android.schedule.Planner
import com.preludealarm.android.settings.Settings
import com.preludealarm.android.store.JsonFileStore
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset

class CueDeliveryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val planner = Planner(ZoneOffset.UTC)
    private val evening = LocalDateTime.of(2026, 12, 20, 22, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val seven = evening + 9 * 60 * MINUTE
    private var now = seven

    private val broker = FakeBroker()
    private var settings = Settings(host = broker.address.host, port = broker.address.port, device = "phone")
    private var names = setOf("heating", "lights")
    private val dropped = mutableListOf<CueJob>()

    private val queue by lazy { Queue() }

    private inner class Queue : CueQueue {
        // Rings at 7:30, with two cues due at 7:00.
        val alarm = Alarm(1, 7, 30, cues = listOf(Cue(1, "heating", Anchor.ALARM_TIME, -30), Cue(2, "lights", Anchor.ALARM_TIME, -30)))
        val store = store("queue", SchedulerState.serializer(), planner.save(SchedulerState(), alarm, evening))

        override suspend fun claimDue() = store.updateAndGet { planner.claimDue(it, now) }
        override suspend fun reportDelivery(claimed: List<CueJob>, delivered: Set<String>, failure: SendFailure?) =
            store.updateAndGet { planner.reportDelivery(it, claimed, delivered, failure, now) }
    }
    private val log by lazy { store("log", ListSerializer(LogEntry.serializer()), emptyList()) }
    private val delivery by lazy {
        val announced = store("announced", Announcement.serializer().nullable, null)
        CueDelivery(queue, { settings }, { names }, { false }, log, announced, onDropped = { dropped += it }, clock = { now })
    }

    private fun <T> store(name: String, serializer: KSerializer<T>, value: T) =
        JsonFileStore(File(folder.root, name), serializer, onUnsaved = {}) { value }

    private val waiting get() = queue.store.state.value.jobs.map { it.cueName }
    private val logged get() = log.state.value.map { Triple(it.topic, it.outcome, it.failure) }
    private val cuesSent get() = broker.published.filter { it.topic.startsWith("prelude/") }.map { it.topic }
    private val announcements get() = broker.published.count { it.topic.startsWith("homeassistant/") }

    @After
    fun tearDown() = broker.close()

    @Test
    fun `due cues are published once, logged, then announced`() = runBlocking {
        delivery.deliverDue()
        delivery.deliverDue()
        assertEquals(listOf("prelude/phone/heating", "prelude/phone/lights"), cuesSent)
        assertTrue(waiting.isEmpty())
        assertEquals(setOf("prelude/phone/heating", "prelude/phone/lights"), logged.map { it.first }.toSet())
        assertTrue(log.state.value.all { it.outcome == Outcome.PUBLISHED && it.at == now })
        assertEquals(1, announcements)
    }

    @Test
    fun `deliveries asked for at the same time publish each cue once`() = runBlocking {
        val deliveries = List(5) { launch { delivery.deliverDue() } }
        deliveries.forEach { it.join() }
        assertEquals(2, cuesSent.size)
        assertEquals(1, announcements)
    }

    @Test
    fun `cues are kept for later while the broker refuses them`() = runBlocking {
        broker.connectCode = 4
        delivery.deliverDue()
        assertEquals(listOf("heating", "lights"), waiting)
        assertTrue(logged.isEmpty())
        assertEquals(0, announcements)

        broker.connectCode = 0
        delivery.deliverDue()
        assertTrue(cuesSent.isEmpty())
        now += 15_000
        delivery.deliverDue()
        assertEquals(2, cuesSent.size)
        assertTrue("Marked as duplicates", broker.published.filter { it.topic.startsWith("prelude/") }.all { it.flags and 0x08 != 0 })
        assertTrue(dropped.isEmpty())
        assertEquals(1, announcements)
    }

    @Test
    fun `only the cues the broker did not acknowledge are sent again`() = runBlocking {
        broker.ackCount = 1
        delivery.deliverDue()
        assertEquals(listOf("lights"), waiting)
        assertEquals(listOf(Triple("prelude/phone/heating", Outcome.PUBLISHED, null)), logged)

        broker.ackCount = Int.MAX_VALUE
        now += 15_000
        delivery.deliverDue()
        assertEquals(listOf("prelude/phone/heating", "prelude/phone/lights", "prelude/phone/lights"), cuesSent)
        assertTrue(waiting.isEmpty())
    }

    @Test
    fun `cues are dropped at the end of their retry window, with the reason of the last failure`() = runBlocking {
        broker.connectCode = 5
        delivery.deliverDue()
        now = seven + 16 * MINUTE
        delivery.deliverDue()
        assertTrue(waiting.isEmpty())
        assertEquals(listOf("heating", "lights"), dropped.map { it.cueName })
        assertEquals(setOf(Outcome.DROPPED to SendFailure.NOT_AUTHORIZED), logged.map { it.second to it.third }.toSet())
    }

    @Test
    fun `cues fail without a broker in the settings`() = runBlocking {
        settings = settings.copy(host = "")
        now = seven + 15 * MINUTE
        delivery.deliverDue()
        assertEquals(listOf(SendFailure.NOT_CONFIGURED, SendFailure.NOT_CONFIGURED), dropped.map { it.failure })
        assertEquals(SendFailure.NOT_CONFIGURED, delivery.sendTest("Work", "heating"))
        assertEquals(SendFailure.NOT_CONFIGURED, delivery.testConnection(settings))
    }

    @Test
    fun `cues are announced when they change, or again when asked`() = runBlocking {
        delivery.announce()
        delivery.announce()
        assertEquals(1, announcements)
        delivery.announce(again = true)
        assertEquals(2, announcements)

        broker.connectCode = 3
        names = names + "coffee"
        delivery.announce()
        broker.connectCode = 0
        delivery.announce()
        assertEquals(3, announcements)
        assertTrue(broker.published.last().payload.contains("coffee"))
    }

    @Test
    fun `a test is logged only once sent, and leaves the due cues alone`() = runBlocking {
        broker.connectCode = 4
        assertEquals(SendFailure.CREDENTIALS, delivery.sendTest("Work", "heating"))
        assertTrue(logged.isEmpty())

        broker.connectCode = 0
        assertNull(delivery.sendTest("Work", "heating"))
        assertEquals(listOf(Triple("prelude/phone/heating", Outcome.TEST, null)), logged)
        assertTrue(broker.published.single().payload.contains("\"test\":true"))
        assertEquals(listOf("heating", "lights"), waiting)
    }

    private companion object {
        const val MINUTE = 60_000L
    }
}
