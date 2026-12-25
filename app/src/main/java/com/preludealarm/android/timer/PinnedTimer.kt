package com.preludealarm.android.timer

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.contentOrNull

/** Its [id] never changes, unlike the rest, and is never given to another one. */
@Serializable
data class PinnedTimer(val id: String, val duration: Long, val label: String = "", val cue: TimerCue? = null, val sound: TimerSound? = null) {
    constructor(id: String, timer: RecentTimer) : this(id, timer.duration, timer.label, timer.cue, timer.sound)

    val asRecent: RecentTimer get() = RecentTimer(duration, label, cue, sound)
}

/**
 * Also reads what was saved or exported up to 0.7.0, where pinned timers, held in [property], had no id. They get the one
 * their shortcut had, so that those already on the home screen follow them.
 */
class PinnedTimersSerializer<T : Any>(serializer: KSerializer<T>, private val property: String) : JsonTransformingSerializer<T>(serializer) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        val pinned = (element as? JsonObject)?.get(property) as? JsonArray ?: return element
        val shortcuts = mutableSetOf<String>()
        val identified = pinned.mapIndexed { index, timer ->
            if (timer !is JsonObject || "id" in timer) return@mapIndexed timer
            fun text(name: String) = (timer[name] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val shortcut = "timer ${text("duration")} ${text("label")}"
            // Those that only differed by their cue shared the shortcut of the first one.
            JsonObject(timer + ("id" to JsonPrimitive(if (shortcuts.add(shortcut)) shortcut else "$index $shortcut")))
        }
        return JsonObject(element + (property to JsonArray(identified)))
    }
}
