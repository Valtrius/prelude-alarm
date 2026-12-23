package com.preludealarm.android.mqtt

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** What Home Assistant is told about a phone, and the broker it is announced on. */
@Serializable
data class Announcement(val host: String, val port: Int, val device: String, val cues: Set<String>, val wakeUpCheck: Boolean = false) {
    /** The platform of each entity by its key: a name for cues, which are lowercase. */
    val entities: Map<String, String> get() = cues.sorted().associateWith { "event" } + if (wakeUpCheck) mapOf(CONFIRMATION to "button") else emptyMap()
}

private const val CONFIRMATION = "CONFIRMATION"

/** Where Home Assistant tells that the user is up. Deeper than the topics of cues, which may have any name. */
fun confirmationTopic(device: String) = "prelude/$device/wake-up-check/confirmation"

private fun discoveryTopic(device: String) = "homeassistant/device/prelude-$device/config"

/**
 * The messages that make Home Assistant show the phone with one event entity per cue, and a button to confirm that the
 * user is up, given what was [announced] before. They are retained, so that Home Assistant finds them again when it restarts.
 */
fun discoveryMessages(announced: Announcement?, wanted: Announcement): List<MqttMessage> = buildList {
    if (announced != null && announced.device != wanted.device) add(retained(announced.device, ""))
    val removed = if (announced?.device == wanted.device) announced.entities - wanted.entities.keys else emptyMap()
    when {
        wanted.entities.isNotEmpty() -> {
            // Leaving an entity out does not remove it: it must first be announced without its settings.
            if (removed.isNotEmpty()) add(retained(wanted.device, discoveryPayload(wanted, removed)))
            add(retained(wanted.device, discoveryPayload(wanted, emptyMap())))
        }
        removed.isNotEmpty() -> add(retained(wanted.device, ""))
    }
}

private fun retained(device: String, payload: String) = MqttMessage(discoveryTopic(device), payload.encodeToByteArray(), retained = true)

private fun discoveryPayload(announcement: Announcement, removed: Map<String, String>): String = buildJsonObject {
    val device = announcement.device
    putJsonObject("device") {
        putJsonArray("identifiers") { add("prelude-$device") }
        put("name", device)
        put("model", "Prelude Alarm")
    }
    putJsonObject("origin") { put("name", "Prelude Alarm") }
    putJsonObject("components") {
        announcement.cues.sorted().forEach { cue ->
            putJsonObject(cue) {
                put("platform", "event")
                put("unique_id", cueTopic(device, cue))
                put("name", cue)
                put("icon", "mdi:broadcast")
                put("state_topic", cueTopic(device, cue))
                putJsonArray("event_types") {
                    add(CuePayload.SENT)
                    add(CuePayload.TEST)
                }
            }
        }
        if (announcement.wakeUpCheck) {
            putJsonObject(CONFIRMATION) {
                put("platform", "button")
                put("unique_id", confirmationTopic(device))
                put("name", "I'm up")
                put("icon", "mdi:weather-sunny")
                put("command_topic", confirmationTopic(device))
                // Kept by the broker for the phone to read later: the time tells which alarm it is about.
                put("command_template", "{{ now().isoformat() }}")
                put("retain", true)
                put("qos", 1)
            }
        }
        removed.forEach { (key, platform) -> putJsonObject(key) { put("platform", platform) } }
    }
}.toString()
