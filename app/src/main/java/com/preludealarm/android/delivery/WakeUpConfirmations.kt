package com.preludealarm.android.delivery

import android.util.Log
import com.preludealarm.android.mqtt.MqttClient
import com.preludealarm.android.mqtt.confirmationTopic
import com.preludealarm.android.settings.Settings
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.time.DateTimeException
import java.time.OffsetDateTime

/**
 * Hears from Home Assistant that the user is up. The broker keeps the last confirmation, so one sent
 * while the phone was not listening is heard too, with its time to tell whether it still counts.
 */
class WakeUpConfirmations(
    private val settings: () -> Settings,
    private val onConfirmed: suspend (at: Long) -> Unit,
    /** Told why the broker cannot be listened to, then null once it is. */
    private val onFailure: suspend (SendFailure?) -> Unit,
    private val retryDelay: Long = 5_000,
    private val client: MqttClient = MqttClient(),
) {
    /** Listens until cancelled. */
    suspend fun listen(): Nothing {
        while (true) {
            val settings = settings()
            try {
                client.listen(settings.broker, newClientId(settings), confirmationTopic(settings.device), onListening = { onFailure(null) }) { payload ->
                    timeOf(payload)?.let { onConfirmed(it) }
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                Log.w("WakeUpConfirmations", "Listening stopped", e)
                onFailure(SendFailure.of(e))
            }
            delay(retryDelay)
        }
    }

    private fun timeOf(payload: String): Long? = try {
        OffsetDateTime.parse(payload).toInstant().toEpochMilli()
    } catch (_: DateTimeException) {
        null
    }
}
