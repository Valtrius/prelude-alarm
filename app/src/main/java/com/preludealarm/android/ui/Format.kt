package com.preludealarm.android.ui

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import com.preludealarm.android.R
import com.preludealarm.android.timer.RecentTimer
import com.preludealarm.android.timer.Timer
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

fun formatTime(context: Context, hour: Int, minute: Int): String {
    val skeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "hm"
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)
    return LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

fun formatTime(context: Context, epochMillis: Long): String {
    val time = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalTime()
    return formatTime(context, time.hour, time.minute)
}

/** Today, tomorrow or a short date such as "Mon 21 Dec". */
fun formatDay(context: Context, date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> context.getString(R.string.today)
    today.plusDays(1) -> context.getString(R.string.tomorrow)
    else -> {
        val skeleton = if (date.year == today.year) "EEEdMMM" else "EEEdMMMy"
        val locale = context.resources.configuration.locales[0]
        date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale))
    }
}

fun formatDateTime(context: Context, epochMillis: Long): String {
    val date = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    return "${formatDay(context, date)} ${formatTime(context, epochMillis)}"
}

/** A date such as "January 3". */
fun formatDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "dMMMM"), Locale.getDefault()))

/** Days of the week, starting on the locale's first day. */
fun week(): List<DayOfWeek> {
    val first = java.time.temporal.WeekFields.of(Locale.getDefault()).firstDayOfWeek
    return List(7) { first.plus(it.toLong()) }
}

fun dayInitial(day: DayOfWeek): String = day.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault())

fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())

fun formatDays(context: Context, days: Set<Int>): String = when {
    days.isEmpty() -> context.getString(R.string.days_once)
    days.size == 7 -> context.getString(R.string.days_every_day)
    days == setOf(1, 2, 3, 4, 5) -> context.getString(R.string.days_weekdays)
    days == setOf(6, 7) -> context.getString(R.string.days_weekends)
    else -> week().filter { it.value in days }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
}

fun formatDuration(context: Context, minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> context.getString(R.string.duration_minutes, rest)
        rest == 0 -> context.getString(R.string.duration_hours, hours)
        else -> context.getString(R.string.duration_hours_minutes, hours, rest)
    }
}

/** Rounded up to the minute, or down to the hour from a day on. */
fun formatTimeUntil(context: Context, epochMillis: Long, now: Long): String {
    val minutes = (-Math.floorDiv(now - epochMillis, 60_000L)).coerceAtLeast(1).toInt()
    val days = minutes / (24 * 60)
    val hours = minutes / 60 % 24
    return when {
        days == 0 -> formatDuration(context, minutes)
        hours == 0 -> context.getString(R.string.duration_days, days)
        else -> context.getString(R.string.duration_days_hours, days, hours)
    }
}

fun formatSeconds(context: Context, seconds: Int): String {
    val rest = seconds % 60
    return listOfNotNull(
        if (seconds >= 60) formatDuration(context, seconds / 60) else null,
        if (rest > 0 || seconds == 0) context.getString(R.string.duration_seconds, rest) else null,
    ).joinToString(" ")
}

fun formatTimerDuration(context: Context, millis: Long): String = formatSeconds(context, (millis / 1000).toInt())

fun labelOrDuration(context: Context, timer: RecentTimer): String = timer.label.ifBlank { formatTimerDuration(context, timer.duration) }

fun labelAndDuration(context: Context, timer: RecentTimer): String =
    listOf(timer.label, formatTimerDuration(context, timer.duration)).filter { it.isNotBlank() }.joinToString(" · ")

/** Its label, or what tells it from the others without one. */
fun timerName(context: Context, timer: Timer): String =
    timer.label.ifBlank { "${context.getString(R.string.timer)} · ${formatTimerDuration(context, timer.duration)}" }

/** Such as "01:02.45". */
fun formatElapsed(millis: Long): String {
    val separator = DecimalFormatSymbols.getInstance().decimalSeparator
    return DateUtils.formatElapsedTime(millis / 1000) + separator + String.format(Locale.getDefault(), "%02d", millis % 1000 / 10)
}

/** A countdown such as "04:59", rounded up so it reaches zero when it ends, then negative. */
fun formatRemaining(millis: Long): String {
    val seconds = -Math.floorDiv(-millis, 1000L)
    return if (seconds < 0) "\u2212" + DateUtils.formatElapsedTime(-seconds) else DateUtils.formatElapsedTime(seconds)
}
