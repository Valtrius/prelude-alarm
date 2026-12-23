package com.preludealarm.android.delivery

import android.util.Log
import com.preludealarm.android.log.LogEntry
import com.preludealarm.android.log.Outcome
import com.preludealarm.android.log.plusRecent
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.mqtt.Announcement
import com.preludealarm.android.mqtt.CuePayload
import com.preludealarm.android.mqtt.MqttMessage
import com.preludealarm.android.mqtt.MqttClient
import com.preludealarm.android.mqtt.PublishResult
import com.preludealarm.android.mqtt.cueTopic
import com.preludealarm.android.mqtt.discoveryMessages
import com.preludealarm.android.schedule.ClaimedCues
import com.preludealarm.android.schedule.SettledCues
import com.preludealarm.android.settings.Settings
import com.preludealarm.android.store.JsonFileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.UUID

/** The cues waiting for their time or for the broker. */
interface CueQueue {
    /** Takes the cues to publish now. They become due again if their delivery is never reported. */
    suspend fun claimDue(): ClaimedCues

    suspend fun reportDelivery(claimed: List<CueJob>, delivered: Set<String>, failure: SendFailure?): SettledCues
}

/** Publishes cues to the broker of the settings, logs what became of them and keeps Home Assistant's list of them up to date. */
class CueDelivery(
    private val queue: CueQueue,
    private val settings: () -> Settings,
    private val cueNames: () -> Set<String>,
    private val hasWakeUpCheck: () -> Boolean,
    private val log: JsonFileStore<List<LogEntry>>,
    private val announced: JsonFileStore<Announcement?>,
    private val onDropped: (CueJob) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val client: MqttClient = MqttClient(),
) {
    private val delivering = Mutex()
    private val announcing = Mutex()

    /** Publishes the due cues, and those that become due meanwhile. Those that fail are due again later, until their retry window ends. */
    suspend fun deliverDue() {
        var reached = false
        delivering.withLock {
            while (true) {
                val due = claimDue()
                if (due.isEmpty()) break
                val complete = deliver(due)
                if (!complete) break
                reached = true
            }
        }
        // The broker is reachable, which it may not have been when the cues changed.
        if (reached) announce()
    }

    /** Publishes a cue right away with the test flag set, and returns why it failed if it did. */
    suspend fun sendTest(alarmLabel: String, cueName: String): SendFailure? {
        val settings = configuredSettings() ?: return SendFailure.NOT_CONFIGURED
        val topic = cueTopic(settings.device, cueName)
        val payload = CuePayload.of(UUID.randomUUID().toString(), alarmLabel, cueName, clock(), ZoneId.systemDefault(), test = true)
        val result = send(settings, listOf(MqttMessage(topic, payload.encode())))
        if (result.acknowledged == 1) {
            log.update { it.plusRecent(listOf(LogEntry(clock(), topic, Outcome.TEST))) }
            return null
        }
        return result.error?.let(SendFailure::of) ?: SendFailure.UNEXPECTED
    }

    /** Connects to the broker of [settings], which may not be saved yet, and returns why it failed if it did. */
    suspend fun testConnection(settings: Settings): SendFailure? {
        if (!settings.isConnectionConfigured) return SendFailure.NOT_CONFIGURED
        return send(settings, emptyList()).error?.let(SendFailure::of)
    }

    /**
     * Announces the cues and the wake-up check if they changed since the last time it succeeded, or if [again] in case the broker lost them.
     * A failure is made up for the next time this is called, or once cues are delivered.
     */
    suspend fun announce(again: Boolean = false) = announcing.withLock {
        val settings = configuredSettings() ?: return@withLock
        val wanted = Announcement(settings.broker.host, settings.broker.port, settings.device, cueNames(), hasWakeUpCheck())
        val last = announced.state.value
        if (wanted == last && !again) return@withLock
        val messages = discoveryMessages(last, wanted)
        if (messages.isEmpty() || send(settings, messages).error == null) announced.update { wanted }
    }

    // A cue that leaves the queue is always logged, even if the service is stopped meanwhile.
    private suspend fun claimDue(): List<CueJob> = withContext(NonCancellable) {
        val claimed = queue.claimDue()
        record(published = emptyList(), dropped = claimed.expired)
        claimed.due
    }

    /** Publishes [due] in one connection, and returns whether the broker acknowledged them all. */
    private suspend fun deliver(due: List<CueJob>): Boolean {
        val settings = configuredSettings()
        val result = settings?.let { send(it, due.map { job -> message(it, job) }) }
        result?.error?.let { Log.w("CueDelivery", "Publishing stopped after ${result.acknowledged} cues", it) }
        val delivered = due.take(result?.acknowledged ?: 0).mapTo(mutableSetOf()) { it.id }
        val failure = if (result == null) SendFailure.NOT_CONFIGURED else result.error?.let(SendFailure::of)
        withContext(NonCancellable) {
            val settled = queue.reportDelivery(due, delivered, failure)
            record(settled.published, settled.dropped)
        }
        return delivered.size == due.size
    }

    private fun message(settings: Settings, job: CueJob) = MqttMessage(
        topic = cueTopic(settings.device, job.cueName),
        payload = CuePayload.of(job.id, job.alarmLabel, job.cueName, job.fireAt, ZoneId.systemDefault(), test = false).encode(),
        duplicate = job.attempts > 0,
    )

    private suspend fun record(published: List<CueJob>, dropped: List<CueJob>) {
        val now = clock()
        val device = settings().device
        val entries = published.map { LogEntry(now, cueTopic(device, it.cueName), Outcome.PUBLISHED) } +
            dropped.map { LogEntry(now, cueTopic(device, it.cueName), Outcome.DROPPED, it.failure) }
        if (entries.isNotEmpty()) log.update { it.plusRecent(entries) }
        dropped.forEach(onDropped)
    }

    private suspend fun send(settings: Settings, messages: List<MqttMessage>): PublishResult =
        withContext(Dispatchers.IO) { client.publish(settings.broker, newClientId(settings), messages) }

    private fun configuredSettings(): Settings? = settings().takeIf { it.isConnectionConfigured }

}

fun newClientId(settings: Settings) = "prelude-${settings.device}-${UUID.randomUUID().toString().take(8)}"

/** Cues of the same name share one topic, whatever the alarm. */
val SchedulerState.cueNames: Set<String> get() = alarms.flatMapTo(mutableSetOf()) { alarm -> alarm.cues.map { it.name } }

val SchedulerState.hasWakeUpCheck: Boolean get() = alarms.any { !it.silent && it.wakeUpCheckMinutes > 0 }
