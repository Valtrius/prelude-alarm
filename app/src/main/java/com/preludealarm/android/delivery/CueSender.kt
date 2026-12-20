package com.preludealarm.android.delivery

import androidx.annotation.StringRes
import com.preludealarm.android.PreludeApp
import com.preludealarm.android.R
import com.preludealarm.android.model.CueJob
import com.preludealarm.android.mqtt.ConnectionRefused
import com.preludealarm.android.mqtt.CuePayload
import com.preludealarm.android.mqtt.MqttException
import com.preludealarm.android.mqtt.MqttMessage
import com.preludealarm.android.mqtt.MqttPublisher
import com.preludealarm.android.mqtt.cueTopic
import com.preludealarm.android.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.UUID

/** Publishes cues to the broker configured in the settings. */
class CueSender(private val app: PreludeApp, private val publisher: MqttPublisher = MqttPublisher()) {
    /** Publishes due cues in one connection and returns the ids of those the broker acknowledged. */
    suspend fun publish(jobs: List<CueJob>): Set<String> {
        val settings = configuredSettings() ?: return emptySet()
        val zone = ZoneId.systemDefault()
        val messages = jobs.map { job ->
            MqttMessage(
                topic = cueTopic(settings.device, job.cueName),
                payload = CuePayload.of(job.id, job.alarmLabel, job.cueName, job.fireAt, zone, test = false).encode(),
                duplicate = job.attempts > 0,
            )
        }
        val result = withContext(Dispatchers.IO) { publisher.publish(settings.broker, clientId(settings), messages) }
        result.error?.let { android.util.Log.w("CueSender", "Publishing stopped after ${result.acknowledged} cues", it) }
        return jobs.take(result.acknowledged).mapTo(mutableSetOf()) { it.id }
    }

    /** Publishes a cue right away with the test flag set, and returns why it failed if it did. */
    suspend fun sendTest(alarmLabel: String, cueName: String): SendFailure? {
        val settings = configuredSettings() ?: return SendFailure.NOT_CONFIGURED
        val topic = cueTopic(settings.device, cueName)
        val payload = CuePayload.of(UUID.randomUUID().toString(), alarmLabel, cueName, System.currentTimeMillis(), ZoneId.systemDefault(), test = true)
        val result = withContext(Dispatchers.IO) {
            publisher.publish(settings.broker, clientId(settings), listOf(MqttMessage(topic, payload.encode())))
        }
        if (result.acknowledged == 1) {
            app.scheduler.logTest(topic)
            return null
        }
        return when (val error = result.error) {
            is ConnectionRefused -> SendFailure.refused(error.code)
            is MqttException, null -> SendFailure.UNEXPECTED
            else -> SendFailure.UNREACHABLE
        }
    }

    private fun configuredSettings(): Settings? = app.settings.state.value.takeIf { it.isConnectionConfigured }

    private fun clientId(settings: Settings) = "prelude-${settings.device}-${UUID.randomUUID().toString().take(8)}"
}

enum class SendFailure(@StringRes val message: Int) {
    NOT_CONFIGURED(R.string.error_not_configured),
    UNREACHABLE(R.string.error_unreachable),
    UNEXPECTED(R.string.error_unexpected),
    PROTOCOL(R.string.error_protocol),
    CLIENT_ID(R.string.error_client_id),
    UNAVAILABLE(R.string.error_unavailable),
    CREDENTIALS(R.string.error_credentials),
    NOT_AUTHORIZED(R.string.error_not_authorized);

    companion object {
        /** Maps a CONNACK return code. */
        fun refused(code: Int): SendFailure = when (code) {
            1 -> PROTOCOL
            2 -> CLIENT_ID
            3 -> UNAVAILABLE
            4 -> CREDENTIALS
            5 -> NOT_AUTHORIZED
            else -> UNEXPECTED
        }
    }
}
