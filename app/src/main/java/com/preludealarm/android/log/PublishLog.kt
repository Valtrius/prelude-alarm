package com.preludealarm.android.log

import com.preludealarm.android.delivery.SendFailure
import kotlinx.serialization.Serializable

@Serializable
data class LogEntry(
    val at: Long,
    /** The label of the alarm for a wake-up check. */
    val topic: String,
    val outcome: Outcome,
    /** For a wake-up check, why Home Assistant could not be heard. */
    val failure: SendFailure? = null,
)

@Serializable
enum class Outcome {
    PUBLISHED, DROPPED, TEST, UP, UP_IN_HOME_ASSISTANT, NOT_UP;

    val isWakeUpCheck: Boolean get() = this == UP || this == UP_IN_HOME_ASSISTANT || this == NOT_UP
}

const val LOG_SIZE = 200

fun List<LogEntry>.plusRecent(entries: List<LogEntry>): List<LogEntry> = (entries.sortedByDescending { it.at } + this).take(LOG_SIZE)
