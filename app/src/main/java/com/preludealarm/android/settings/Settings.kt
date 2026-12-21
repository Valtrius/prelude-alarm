package com.preludealarm.android.settings

import com.preludealarm.android.mqtt.Broker
import kotlinx.serialization.Serializable

@Serializable
data class Settings(
    val host: String = "",
    val port: Int = 1883,
    val username: String = "",
    val password: String = "",
    val device: String = "",
    val timeEntry: TimeEntry = TimeEntry.DIAL,
    val keypad: KeypadKind = KeypadKind.APP,
) {
    val broker: Broker get() = Broker(host.trim(), port, username, password)
    val isConnectionConfigured: Boolean get() = host.isNotBlank() && port in 1..65535 && isValidDevice(device)

    companion object {
        private val DEVICE = Regex("[a-z0-9_-]+")

        fun isValidDevice(device: String) = DEVICE.matches(device)

        /** A device name usable in a topic, derived from the phone's name. */
        fun deviceFrom(name: String): String =
            name.lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-').ifEmpty { "phone" }
    }
}

@Serializable
enum class TimeEntry { DIAL, KEYPAD }

@Serializable
enum class KeypadKind { APP, SYSTEM }
