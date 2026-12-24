package com.preludealarm.android.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.booleanOrNull
import java.time.LocalDate
import java.time.LocalTime

/** An alarm that is on, with what became of its occurrences to come. An alarm without one is off. */
@Serializable
data class Activation(
    val alarmId: Long,
    /** Occurrences dated before this day are skipped. */
    @Serializable(with = LocalDateSerializer::class)
    val resumeOn: LocalDate? = null,
    /** Alarm time of the occurrence dismissed before it rang, so that planning again does not bring it back. */
    val dismissedEarly: Long? = null,
    /** Kept once their occurrence is over, so that planning again does not bring it back at the usual time. */
    val changedTimes: List<ChangedTime> = emptyList(),
) {
    fun isPaused(today: LocalDate): Boolean = resumeOn != null && resumeOn > today

    fun changedTimeOn(date: LocalDate): LocalTime? = changedTimes.firstOrNull { it.date == date }?.time
}

/** The alarm time of the occurrence of [date] only, instead of the usual one. */
@Serializable
data class ChangedTime(
    @Serializable(with = LocalDateSerializer::class)
    val date: LocalDate,
    @Serializable(with = LocalTimeSerializer::class)
    val time: LocalTime,
)

/** The user's choice to skip the occurrences before [resumeOn], or none when it is null. */
@Serializable
data class Pause(
    @Serializable(with = LocalDateSerializer::class)
    val resumeOn: LocalDate?,
)

/** Also reads what was saved or exported up to 0.4, where each alarm told by itself whether it was on. */
class ActivationsSerializer<T : Any>(serializer: KSerializer<T>) : JsonTransformingSerializer<T>(serializer) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        if (element !is JsonObject || "activations" in element) return element
        val alarms = (element["alarms"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        val activations = alarms.filter { (it["enabled"] as? JsonPrimitive)?.booleanOrNull != false }.map { alarm ->
            JsonObject(alarm.filterKeys { it == "resumeOn" || it == "dismissedEarly" } + ("alarmId" to (alarm["id"] ?: JsonPrimitive(0))))
        }
        return JsonObject(element + ("activations" to JsonArray(activations)))
    }
}
