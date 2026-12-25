package com.preludealarm.android

import android.app.Activity
import android.os.Bundle
import android.view.WindowInsets
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.Ring
import com.preludealarm.android.model.RingState
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.ringing.Ringing
import com.preludealarm.android.ringing.RingingContent
import com.preludealarm.android.schedule.AlarmEdit
import com.preludealarm.android.schedule.earlyDismissal
import com.preludealarm.android.timer.RecentTimer
import com.preludealarm.android.timer.TimerCue
import com.preludealarm.android.ui.MainActivity
import com.preludealarm.android.ui.alarms.AlarmListScreen
import com.preludealarm.android.ui.alarms.EarlyDismissalSheet
import com.preludealarm.android.ui.formatTime
import com.preludealarm.android.ui.theme.PreludeTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * Shows the screens of the README screenshots. Run through scripts/screenshots.sh, which prepares
 * the device and captures each screen.
 */
@RunWith(AndroidJUnit4::class)
class ReadmeScreenshots {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as PreludeApp

    @Test
    fun capture() {
        runBlocking {
            seed()
            seedTimers()
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity(::hideSystemBars)
            compose.onNodeWithText("Work", substring = true).assertExists()
            screenshot("alarms")

            compose.onNodeWithText("Timer").performClick()
            screenshot("timers")
            compose.onNodeWithText("Alarms").performClick()

            compose.onNodeWithText("Work", substring = true).performClick()
            compose.onNodeWithText("coffee").performScrollTo()
            screenshot("alarm")
            compose.onNodeWithText("The alarm rings").performClick()
            screenshot("ringing-options")
            compose.onNodeWithText("The alarm rings").performClick()

            compose.onNodeWithText("heating").performClick()
            compose.waitForIdle()
            scenario.onActivity { hideSheetSystemBars() }
            screenshot("cue")
        }

        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            val state = app.scheduler.state.value
            scenario.onActivity { activity -> show(activity) { EarlyDismissal(state) } }
            compose.waitForIdle()
            scenario.onActivity { hideSheetSystemBars() }
            screenshot("early-dismissal")

            runBlocking { app.scheduler.pauseAll(LocalDate.now().plusDays(10)) }
            scenario.onActivity { activity -> show(activity) { AlarmListScreen(onEdit = {}, onSettings = {}, onLog = {}) } }
            screenshot("pause")

            scenario.onActivity { activity -> show(activity) { RingingAlarm() } }
            screenshot("ringing")
        }
    }

    private suspend fun save(alarm: Alarm): Long = app.scheduler.save(AlarmEdit(alarm))

    private suspend fun seed() {
        app.settings.update { it.copy(host = "homeassistant.local", username = "prelude", password = "prelude", device = "pixel") }
        val weekdays = setOf(1, 2, 3, 4, 5)
        save(
            Alarm(
                id = 0, hour = 6, minute = 30, label = "Work", days = weekdays,
                cues = listOf(
                    Cue(1, "heating", Anchor.ALARM_TIME, -45),
                    Cue(2, "lights", Anchor.ALARM_TIME, 0),
                    Cue(3, "coffee", Anchor.DISMISSAL, 0),
                    Cue(4, "radio", Anchor.DISMISSAL, 10),
                    Cue(5, "all-lights", Anchor.MISSED, 0),
                    Cue(6, "siren", Anchor.MISSED, 5),
                ),
                earlyRings = listOf(EarlyRing(1, minutesBefore = 20), EarlyRing(2, minutesBefore = 10)),
            ),
        )
        val gym = save(Alarm(id = 0, hour = 7, minute = 15, label = "Gym", days = setOf(2, 4)))
        app.scheduler.setEnabled(listOf(gym), enabled = false)
        save(
            Alarm(id = 0, hour = 9, minute = 0, label = "Weekend", days = setOf(6, 7), cues = listOf(Cue(1, "coffee", Anchor.DISMISSAL, 0))),
        )
        save(
            Alarm(
                id = 0, hour = 22, minute = 30, label = "Night", days = (1..7).toSet(), silent = true,
                cues = listOf(Cue(1, "night-mode", Anchor.ALARM_TIME, 0)),
            ),
        )
    }

    private suspend fun seedTimers() {
        listOf(RecentTimer(45 * 60_000L, "Laundry"), RecentTimer(20 * 60_000L), RecentTimer(4 * 60_000L, "Tea")).forEachIndexed { index, timer ->
            app.timers.start(timer)
            app.timers.remove(index + 1L)
        }
        val laundry = RecentTimer(45 * 60_000L, "Laundry")
        app.timers.pin(RecentTimer(4 * 60_000L, "Tea"))
        app.timers.pin(laundry)
        app.timers.editPinned(app.timers.state.value.pinned.last().id, laundry.copy(cue = TimerCue("laundry-done")))
        app.timers.start(RecentTimer(25 * 60_000L, "Bread"))
        app.timers.start(RecentTimer(9 * 60_000L, "Pasta"))
        app.timers.pause(5)
    }

    private fun show(activity: ComponentActivity, content: @Composable () -> Unit) {
        activity.enableEdgeToEdge()
        hideSystemBars(activity)
        activity.setContent { PreludeTheme(content) }
    }

    @Composable
    private fun RingingAlarm() {
        val alarm = Alarm(id = 1, hour = 6, minute = 30, label = "Work")
        val ring = Ring(alarm.id, alarmTime = 0, cuesEnabled = true, state = RingState.RINGING, at = 0)
        RingingContent(formatTime(LocalContext.current, 6, 30), alarm.label, Ringing.OfAlarm(alarm, ring), onAction = {})
    }

    /** The first alarm being dismissed between its first cue and its time, whatever the time is now. */
    @Composable
    private fun EarlyDismissal(state: SchedulerState) {
        AlarmListScreen(onEdit = {}, onSettings = {}, onLog = {})
        val alarm = state.alarms.first()
        val occurrence = state.occurrences.first { it.alarmId == alarm.id }
        val dismissal = checkNotNull(app.scheduler.planner().earlyDismissal(state, alarm.id, now = occurrence.alarmTime - 25 * 60_000L))
        EarlyDismissalSheet(dismissal.copy(next = null), onDismiss = {}, onConfirm = {})
    }

    /** Keeps the device's own status and notifications out of the screenshots. */
    private fun hideSystemBars(activity: Activity) {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).hide(WindowInsetsCompat.Type.systemBars())
    }

    /** A sheet opens in a window of its own, which brings the bars back. */
    private fun hideSheetSystemBars() {
        WindowInspector.getGlobalWindowViews().forEach { it.windowInsetsController?.hide(WindowInsets.Type.systemBars()) }
    }

    /**
     * Asks the script, through the instrumentation output, to capture the screen, dialogs included,
     * and waits until it has.
     */
    private fun screenshot(name: String) {
        compose.waitForIdle()
        Thread.sleep(SETTLE_MILLIS)
        val taken = File(app.filesDir, TAKEN_FILE).apply { delete() }
        instrumentation.sendStatus(0, Bundle().apply { putString("screenshot", name) })
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (!taken.exists()) {
            check(System.currentTimeMillis() < deadline) { "No screenshot of $name: run scripts/screenshots.sh" }
            Thread.sleep(100)
        }
        taken.delete()
    }

    private companion object {
        /** Created by the script once it has captured the screen. */
        const val TAKEN_FILE = "screenshot-taken"
        const val SETTLE_MILLIS = 500L
        const val TIMEOUT_MILLIS = 30_000L
    }
}
