package com.preludealarm.android.mqtt

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Serializable
data class CuePayload(
    /** Read by the event entities of Home Assistant. */
    @SerialName("event_type") val eventType: String,
    val id: String,
    val alarm: String,
    val cue: String,
    @SerialName("scheduled_at") val scheduledAt: String,
    val test: Boolean,
) {
    fun encode(): ByteArray = Json.encodeToString(serializer(), this).toByteArray(Charsets.UTF_8)

    companion object {
        const val SENT = "sent"
        const val TEST = "test"
        fun of(id: String, alarm: String, cue: String, scheduledAt: Long, zone: ZoneId, test: Boolean) = CuePayload(
            eventType = if (test) TEST else SENT,
            id = id,
            alarm = alarm,
            cue = cue,
            scheduledAt = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(scheduledAt).truncatedTo(ChronoUnit.SECONDS).atZone(zone)),
            test = test,
        )
    }
}

fun cueTopic(device: String, cueName: String) = "prelude/$device/$cueName"
