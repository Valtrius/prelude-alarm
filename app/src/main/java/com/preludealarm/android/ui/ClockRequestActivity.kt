package com.preludealarm.android.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.widget.Toast
import com.preludealarm.android.R
import com.preludealarm.android.app
import com.preludealarm.android.schedule.AlarmSearch
import com.preludealarm.android.schedule.Condition
import com.preludealarm.android.schedule.condition
import com.preludealarm.android.timer.RecentTimer
import kotlinx.coroutines.launch
import java.time.LocalTime

/** Sets and cancels the alarms and starts the timers other apps ask for, such as a voice assistant. */
class ClockRequestActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (intent.action) {
            AlarmClock.ACTION_SET_ALARM -> setAlarm()
            AlarmClock.ACTION_SET_TIMER -> startTimer()
            AlarmClock.ACTION_DISMISS_ALARM -> cancelAlarms()
        }
        finish()
    }

    private fun setAlarm() {
        val hour = intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1)
        val minute = intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0)
        if (hour !in 0..23 || minute !in 0..59) return open(MainActivity.ACTION_NEW_ALARM)
        val days = isoDays(intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS).orEmpty())
        val app = app
        app.scope.launch {
            val id = app.scheduler.request(LocalTime.of(hour, minute), days, label)
            // A toast needs the main thread, and this activity's context for the language chosen for the app.
            mainExecutor.execute { showRingsIn(this@ClockRequestActivity, id) }
        }
        if (!skipUi) open(AlarmClock.ACTION_SHOW_ALARMS)
    }

    private fun startTimer() {
        val seconds = intent.getIntExtra(AlarmClock.EXTRA_LENGTH, 0)
        if (seconds < 1) return open(AlarmClock.ACTION_SHOW_TIMERS)
        val asked = RecentTimer(seconds * 1000L, label)
        val app = app
        val pinned = app.timers.state.value.pinned
            .firstOrNull { it.duration == asked.duration && it.label == asked.label }
            .takeIf { intent.getBooleanExtra(EXTRA_PINNED, false) }
        app.scope.launch { app.timers.start(pinned ?: asked) }
        if (!skipUi) open(AlarmClock.ACTION_SHOW_TIMERS)
    }

    private fun cancelAlarms() {
        val mode = intent.getStringExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE)
        val search = when (mode) {
            null, AlarmClock.ALARM_SEARCH_MODE_ALL -> AlarmSearch.Any
            AlarmClock.ALARM_SEARCH_MODE_NEXT -> AlarmSearch.Next
            AlarmClock.ALARM_SEARCH_MODE_TIME -> searchedTime()?.let(AlarmSearch::At)
            AlarmClock.ALARM_SEARCH_MODE_LABEL -> label.ifEmpty { null }?.let(AlarmSearch::Labelled)
            else -> null
        }
        val app = app
        val found = search?.let { app.scheduler.planner().find(app.scheduler.state.value, it) }.orEmpty()
        if (found.size != 1) open(AlarmClock.ACTION_SHOW_ALARMS)
        if (found.isEmpty() || found.size > 1 && mode != AlarmClock.ALARM_SEARCH_MODE_ALL) return
        app.scope.launch {
            app.scheduler.cancelNext(found.map { it.id })
            if (found.size == 1) mainExecutor.execute { showCancelled(found.single().id) }
        }
    }

    private fun searchedTime(): LocalTime? {
        val hour = intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1)
        val minute = intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0)
        if (hour !in 0..23 || minute !in 0..59) return null
        if (!intent.hasExtra(AlarmClock.EXTRA_IS_PM) || hour > 12) return LocalTime.of(hour, minute)
        return LocalTime.of(hour % 12 + if (intent.getBooleanExtra(AlarmClock.EXTRA_IS_PM, false)) 12 else 0, minute)
    }

    private fun showCancelled(alarmId: Long) {
        val state = app.scheduler.state.value
        val alarm = state.alarm(alarmId) ?: return
        val text = when (app.scheduler.planner().condition(state, alarm, app.scheduler.now()).mode) {
            Condition.Mode.OFF -> getString(R.string.alarm_turned_off)
            Condition.Mode.PAUSED -> state.occurrence(alarmId)?.let { getString(R.string.status_paused, formatDay(this, it.date)) }
            // Only a ringing was stopped.
            Condition.Mode.ON -> return showRingsIn(this, alarmId)
        }
        if (text != null) Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private val label: String get() = intent.getStringExtra(AlarmClock.EXTRA_MESSAGE).orEmpty().trim()

    private val skipUi: Boolean get() = intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)

    private fun open(action: String) = startActivity(
        Intent(this, MainActivity::class.java)
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )

    companion object {
        /** Asks for a pinned timer, with its cue. A timer asked for otherwise never sends one, even if it looks the same. */
        const val EXTRA_PINNED = "com.preludealarm.android.PINNED"
    }
}

/** ISO day numbers of days numbered as in [java.util.Calendar], from Sunday = 1. */
fun isoDays(calendarDays: List<Int>): Set<Int> = calendarDays.filter { it in 1..7 }.mapTo(mutableSetOf()) { (it + 5) % 7 + 1 }
