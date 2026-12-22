package com.preludealarm.android.mqtt

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The cues of a phone Home Assistant is told about, and the broker they are announced on. */
@Serializable
data class Announcement(val host: String, val port: Int, val device: String, val cues: Set<String>)

private fun discoveryTopic(device: String) = "homeassistant/device/prelude-$device/config"

/**
 * The messages that make Home Assistant show the phone with one event entity per cue, given what was [announced]
 * before. They are retained, so that Home Assistant finds them again when it restarts.
 */
fun discoveryMessages(announced: Announcement?, wanted: Announcement): List<MqttMessage> = buildList {
    if (announced != null && announced.device != wanted.device) add(retained(announced.device, ""))
    val removed = if (announced?.device == wanted.device) announced.cues - wanted.cues else emptySet()
    when {
        wanted.cues.isNotEmpty() -> {
            // Leaving a cue out does not remove it: it must first be announced without its settings.
            if (removed.isNotEmpty()) add(retained(wanted.device, discoveryPayload(wanted, removed)))
            add(retained(wanted.device, discoveryPayload(wanted, emptySet())))
        }
        removed.isNotEmpty() -> add(retained(wanted.device, ""))
    }
}

private fun retained(device: String, payload: String) = MqttMessage(discoveryTopic(device), payload.encodeToByteArray(), retained = true)

private fun discoveryPayload(announcement: Announcement, removed: Set<String>): String = buildJsonObject {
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
        removed.sorted().forEach { cue -> putJsonObject(cue) { put("platform", "event") } }
    }
}.toString()
