package com.preludealarm.android.delivery

import com.preludealarm.android.mqtt.FakeBroker
import com.preludealarm.android.mqtt.MqttClient
import com.preludealarm.android.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

class WakeUpConfirmationsTest {
    private val broker = FakeBroker()
    private val settings = Settings(host = broker.address.host, port = broker.address.port, device = "phone")
    private val confirmed = Channel<Long>(Channel.UNLIMITED)
    private val failures = Channel<SendFailure?>(Channel.UNLIMITED)

    private val topic = "prelude/phone/wake-up-check/confirmation"
    private val seven = "2026-12-21T07:00:00.123456+01:00"
    private val later = "2026-12-21T07:05:00+01:00"
    private fun millis(time: String) = OffsetDateTime.parse(time).toInstant().toEpochMilli()

    private fun listening(client: MqttClient = MqttClient(), test: suspend CoroutineScope.(Job) -> Unit) = runBlocking {
        val confirmations = WakeUpConfirmations({ settings }, confirmed::send, failures::send, retryDelay = 10, client)
        val job = launch { confirmations.listen() }
        withTimeout(10_000) { test(job) }
        job.cancelAndJoin()
    }

    @After
    fun tearDown() = broker.close()

    @Test
    fun `hears the confirmation the broker kept, then the new ones`() {
        broker.send(topic, seven)
        listening {
            assertNull(failures.receive())
            assertEquals(millis(seven), confirmed.receive())
            broker.send(topic, "PRESS")
            broker.send(topic, later)
            assertEquals(millis(later), confirmed.receive())
        }
    }

    @Test
    fun `tells why it does not hear, and listens again as soon as it can`() {
        broker.connectCode = 4
        listening {
            assertEquals(SendFailure.CREDENTIALS, failures.receive())
            broker.connectCode = 0
            do { val failure = failures.receive() } while (failure != null)
            broker.dropSubscriber()
            broker.send(topic, seven)
            assertEquals(SendFailure.UNREACHABLE, failures.receive())
            assertEquals(millis(seven), confirmed.receive())
        }
    }

    @Test
    fun `keeps a quiet connection alive`() = listening(MqttClient(keepAliveSeconds = 1)) {
        assertNull(failures.receive())
        while (broker.received.count { it.type == 0xC0 } < 3) delay(50)
        assertEquals(1, broker.received.count { it.type == 0x10 })
    }

    @Test
    fun `stops at once, which is not a failure`() = listening { job ->
        assertNull(failures.receive())
        val start = System.nanoTime()
        job.cancelAndJoin()
        assertTrue((System.nanoTime() - start) / 1_000_000 < 2_000)
        assertTrue(failures.tryReceive().isFailure)
    }
}
