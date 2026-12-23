package com.preludealarm.android.mqtt

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryTest {
    private val pixel = Announcement("ha.local", 1883, "pixel", setOf("heating", "coffee"))

    private fun MqttMessage.components(): JsonObject = Json.parseToJsonElement(String(payload)).jsonObject.getValue("components").jsonObject

    @Test
    fun `announces one event entity per cue, retained`() {
        val message = discoveryMessages(null, pixel).single()
        assertEquals("homeassistant/device/prelude-pixel/config", message.topic)
        assertTrue(message.retained)
        assertEquals(setOf("heating", "coffee"), message.components().keys)
        assertEquals(
            Json.parseToJsonElement(
                """{"platform":"event","unique_id":"prelude/pixel/heating","name":"heating","icon":"mdi:broadcast",
                   "state_topic":"prelude/pixel/heating","event_types":["sent","test"]}""",
            ),
            message.components()["heating"],
        )
    }

    @Test
    fun `a cue no alarm uses any more is removed, then left out`() {
        val (removal, update) = discoveryMessages(pixel, pixel.copy(cues = setOf("heating", "lights")))
        assertEquals(setOf("heating", "lights", "coffee"), removal.components().keys)
        assertEquals(Json.parseToJsonElement("""{"platform":"event"}"""), removal.components()["coffee"])
        assertEquals(setOf("heating", "lights"), update.components().keys)
    }

    @Test
    fun `a wake-up check adds a button that tells when it was pressed, even without cues`() {
        val checked = pixel.copy(cues = emptySet(), wakeUpCheck = true)
        val button = discoveryMessages(null, checked).single().components().values.single()
        assertEquals(
            Json.parseToJsonElement(
                """{"platform":"button","unique_id":"prelude/pixel/wake-up-check/confirmation","name":"I'm up","icon":"mdi:weather-sunny",
                   "command_topic":"prelude/pixel/wake-up-check/confirmation","command_template":"{{ now().isoformat() }}","retain":true,"qos":1}""",
            ),
            button,
        )
        val (removal, update) = discoveryMessages(pixel.copy(wakeUpCheck = true), pixel)
        assertEquals(Json.parseToJsonElement("""{"platform":"button"}"""), removal.components()["CONFIRMATION"])
        assertEquals(setOf("heating", "coffee"), update.components().keys)
        assertEquals(0, discoveryMessages(checked, checked.copy(wakeUpCheck = false)).single().payload.size)
    }

    @Test
    fun `the phone is removed with its last cue`() {
        val message = discoveryMessages(pixel, pixel.copy(cues = emptySet())).single()
        assertTrue(message.retained)
        assertEquals(0, message.payload.size)
        assertTrue(discoveryMessages(null, pixel.copy(cues = emptySet())).isEmpty())
    }

    @Test
    fun `a renamed phone is removed under its former name`() {
        val (removal, update) = discoveryMessages(pixel, pixel.copy(device = "phone"))
        assertEquals("homeassistant/device/prelude-pixel/config", removal.topic)
        assertEquals(0, removal.payload.size)
        assertEquals("homeassistant/device/prelude-phone/config", update.topic)
        assertEquals(setOf("heating", "coffee"), update.components().keys)
    }
}
