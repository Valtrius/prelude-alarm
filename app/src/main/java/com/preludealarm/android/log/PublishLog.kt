package com.preludealarm.android.log

import com.preludealarm.android.delivery.SendFailure
import kotlinx.serialization.Serializable

@Serializable
data class LogEntry(val at: Long, val topic: String, val outcome: Outcome, val failure: SendFailure? = null)

@Serializable
enum class Outcome { PUBLISHED, DROPPED, TEST }

const val LOG_SIZE = 200

fun List<LogEntry>.plusRecent(entries: List<LogEntry>): List<LogEntry> = (entries.sortedByDescending { it.at } + this).take(LOG_SIZE)
