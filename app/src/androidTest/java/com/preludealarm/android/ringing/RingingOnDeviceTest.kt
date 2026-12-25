package com.preludealarm.android.ringing

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.preludealarm.android.PreludeApp
import com.preludealarm.android.R
import com.preludealarm.android.log.Outcome
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.mqtt.FakeBroker
import com.preludealarm.android.mqtt.confirmationTopic
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.schedule.AlarmEdit
import com.preludealarm.android.timer.RecentTimer
import com.preludealarm.android.timer.TimerCue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/** Rings and sends cues for real, from AlarmManager to the sound and the broker. The clock is moved forward rather than waited for. */
@RunWith(AndroidJUnit4::class)
class RingingOnDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = instrumentation.targetContext.applicationContext as PreludeApp
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val audio = app.getSystemService(AudioManager::class.java)

    private var bootedAt = 0L
    private var automaticTime = 0

    @Before
    fun setUp() {
        check(device.executeShellCommand("getprop ro.boot.qemu").trim() == "1") { "Changes the clock and erases the alarms: emulators only" }
        instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        automaticTime = Settings.Global.getInt(app.contentResolver, Settings.Global.AUTO_TIME, 0)
        setAutomaticTime(0)
        bootedAt = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        clear()
    }

    @After
    fun tearDown() {
        clear()
        setClock(bootedAt + SystemClock.elapsedRealtime())
        setAutomaticTime(automaticTime)
        device.wakeUp()
    }

    @Test
    fun alarmWakesThePhoneAndRingsAgainAfterItsSnooze() {
        device.sleep()
        val alarmTime = saveAlarm()

        moveClockCloseTo(alarmTime)
        awaitSound(playing = true)
        await("the screen to turn on") { app.getSystemService(PowerManager::class.java).isInteractive }
        press(RingingAction.SNOOZE)
        awaitSound(playing = false)

        device.sleep()
        val snoozeEnd = checkNotNull(app.scheduler.state.value.nextRingAt)
        moveClockCloseTo(snoozeEnd)
        awaitSound(playing = true)
        press(RingingAction.DISMISS)
        awaitSilence()
    }

    @Test
    fun alarmRingsAfterItsEarlyRingIsDismissed() {
        device.sleep()
        val alarmTime = saveAlarm(earlyRingMinutes = 5)
        moveClockCloseTo(alarmTime - 5 * 60_000)
        awaitSound(playing = true)
        press(RingingAction.DISMISS)
        awaitSilence()

        device.sleep()
        moveClockCloseTo(alarmTime)
        awaitSound(playing = true)
        press(RingingAction.DISMISS)
        awaitSilence()
    }

    @Test
    fun alarmIsSnoozedThenDismissedFromItsNotifications() {
        device.wakeUp()
        moveClockCloseTo(saveAlarm())
        awaitSound(playing = true)

        pressInNotification(RingingAction.SNOOZE)
        awaitSilence()
        pressInNotification(RingingAction.DISMISS)
        await("the alarm to be over") { app.scheduler.state.value.nextRingAt == null }
    }

    @Test
    fun alarmRingsAgainUntilTheUserIsUp() {
        device.sleep()
        moveClockCloseTo(saveAlarm(wakeUpCheckMinutes = 5))
        awaitSound(playing = true)
        press(RingingAction.DISMISS)
        awaitSilence()

        device.sleep()
        setClock(checkNotNull(app.scheduler.state.value.wakeUpCheck).askAt - 5_000)
        val question = awaitNotificationAction(app.getString(R.string.im_up))
        moveClockCloseTo(checkNotNull(app.scheduler.state.value.wakeUpCheck).ringsAt)
        awaitSound(playing = true)
        // Too late: only the ringing screen stops it from now on.
        question.actionIntent.send()
        press(RingingAction.DISMISS)
        awaitSilence()

        setClock(checkNotNull(app.scheduler.state.value.wakeUpCheck).askAt - 5_000)
        awaitNotificationAction(app.getString(R.string.im_up)).actionIntent.send()
        await("the user to be up") { app.scheduler.state.value.wakeUpCheck == null }
        await("the question to go") { notifications.activeNotifications.isEmpty() }
        await("both checks to be logged") { app.publishLog.state.value.take(2).map { it.outcome } == listOf(Outcome.UP, Outcome.NOT_UP) }
        assertTrue(app.scheduler.state.value.rings.isEmpty())
    }

    @Test
    fun homeAssistantConfirmsThatTheUserIsUp() = withBroker { broker ->
        device.sleep()
        moveClockCloseTo(saveAlarm(wakeUpCheckMinutes = 5))
        awaitSound(playing = true)
        val topic = confirmationTopic("test")
        broker.send(topic, OffsetDateTime.now().minusHours(1).toString())
        press(RingingAction.DISMISS)
        awaitSilence()

        device.sleep()
        setClock(checkNotNull(app.scheduler.state.value.wakeUpCheck).askAt - 20_000)
        awaitNotificationAction(app.getString(R.string.im_up))
        broker.send(topic, OffsetDateTime.now().toString())
        await("the user to be up") { app.scheduler.state.value.wakeUpCheck == null }
        await("the question and the listening to go") { notifications.activeNotifications.isEmpty() }
        await("the check to be logged") { app.publishLog.state.value.first().outcome == Outcome.UP_IN_HOME_ASSISTANT }
    }

    @Test
    fun alarmStopsOnItsOwnAndSendsItsMissedCue() = withBroker { broker ->
        device.wakeUp()
        moveClockCloseTo(saveAlarm(listOf(Cue(1, "coffee", Anchor.DISMISSAL, 0), Cue(2, "siren", Anchor.MISSED, 0))))
        awaitSound(playing = true)

        val state = app.scheduler.state.value
        val ring = checkNotNull(state.ringing)
        setClock(ring.at + checkNotNull(state.alarm(ring.alarmId)).ringingOptions.ringLength - 5_000)
        awaitCue(broker, "siren")
        await("the delivery to end") { notifications.activeNotifications.none { it.id == Notifications.ID_DELIVERY } }
        awaitSilence()
        assertTrue(app.scheduler.state.value.rings.isEmpty())
        assertTrue(broker.published.none { it.topic == "prelude/test/coffee" })
    }

    @Test
    fun cuesAreSentAtTheAlarmTimeAndAtTheDismissal() = withBroker { broker ->
        device.sleep()
        moveClockCloseTo(saveAlarm(listOf(Cue(1, "lights", Anchor.ALARM_TIME, 0), Cue(2, "coffee", Anchor.DISMISSAL, 0))))
        awaitCue(broker, "lights")
        awaitSound(playing = true)
        press(RingingAction.DISMISS)
        awaitCue(broker, "coffee")
        await("the cues to be logged") {
            app.publishLog.state.value.take(2).map { it.topic to it.outcome } ==
                listOf("prelude/test/coffee" to Outcome.PUBLISHED, "prelude/test/lights" to Outcome.PUBLISHED)
        }
        await("the delivery to end") { notifications.activeNotifications.none { it.id == Notifications.ID_DELIVERY } }
        awaitSilence()
    }

    @Test
    fun timerRingsUntilStopped() {
        device.sleep()
        runBlocking { app.timers.start(RecentTimer(2_000, "Tea")) }

        await("the timer to ring") { app.timers.state.value.ringing != null }
        awaitSound(playing = true)
        press(RingingAction.STOP)
        awaitSilence()
    }

    @Test
    fun timerSendsItsCueWhenItEnds() = withBroker { broker ->
        device.sleep()
        runBlocking { app.timers.start(RecentTimer(3_000, "Laundry", TimerCue("laundry-done"))) }
        assertTrue(broker.published.none { it.topic == "prelude/test/laundry-done" })

        awaitCue(broker, "laundry-done")
        awaitSound(playing = true)
        press(RingingAction.STOP)
        awaitSilence()
        await("the cue to be handed over") { app.timers.state.value.dueCues.isEmpty() && app.scheduler.state.value.jobs.isEmpty() }
        await("the delivery to end") { notifications.activeNotifications.none { it.id == Notifications.ID_DELIVERY } }
    }

    private fun awaitCue(broker: FakeBroker, name: String) = await("the cue $name") { broker.published.any { it.topic == "prelude/test/$name" } }

    private fun withBroker(test: (FakeBroker) -> Unit) {
        val settings = app.settings.state.value
        FakeBroker().use { broker ->
            try {
                runBlocking { app.settings.update { it.copy(host = broker.address.host, port = broker.address.port, device = "test") } }
                test(broker)
            } finally {
                runBlocking { app.settings.update { settings } }
            }
        }
    }

    /** An alarm with a sound of its own, since a new emulator may not have chosen its default one yet. */
    private fun saveAlarm(cues: List<Cue> = emptyList(), wakeUpCheckMinutes: Int = 0, earlyRingMinutes: Int = 0): Long {
        val time = LocalDateTime.now().plusMinutes(2L + earlyRingMinutes).withSecond(0).withNano(0)
        val sound = Uri.fromFile(File(app.cacheDir, "alarm.wav").apply { writeBytes(silentWav()) })
        runBlocking {
            val alarm = Alarm(id = 0, hour = time.hour, minute = time.minute, soundUri = sound.toString(), snoozeMinutes = 2, wakeUpCheckMinutes = wakeUpCheckMinutes, cues = cues)
            val earlyRings = if (earlyRingMinutes > 0) listOf(EarlyRing(1, earlyRingMinutes, alarm.ringingOptions)) else emptyList()
            app.scheduler.save(AlarmEdit(alarm.copy(earlyRings = earlyRings)))
        }
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    /** Stops short of [time], for AlarmManager to be what makes the phone ring. */
    private fun moveClockCloseTo(time: Long) {
        await("the system to know the alarm") {
            app.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime == time
        }
        setClock(time - 5_000)
    }

    private fun setClock(time: Long) {
        device.executeShellCommand("cmd alarm set-time $time")
        await("the clock to change") { System.currentTimeMillis() in time..time + TIMEOUT }
    }

    private fun setAutomaticTime(value: Int) {
        device.executeShellCommand("settings put global ${Settings.Global.AUTO_TIME} $value")
    }

    private fun press(action: RingingAction) {
        val button = device.wait(Until.findObject(By.pkg(app.packageName).textStartsWith(app.getString(action.label))), TIMEOUT)
        if (button == null) {
            val screen = ByteArrayOutputStream().also(device::dumpWindowHierarchy)
            throw AssertionError("No $action on the screen, which shows: $screen")
        }
        button.click()
    }

    private fun pressInNotification(action: RingingAction) = awaitNotificationAction(app.getString(action.label)).actionIntent.send()

    private fun awaitNotificationAction(name: String): Notification.Action {
        fun find() = notifications.activeNotifications.flatMap { it.notification.actions.orEmpty().asList() }.firstOrNull { it.title.startsWith(name) }
        await("a notification to offer $name") { find() != null }
        return checkNotNull(find())
    }

    private fun awaitSound(playing: Boolean) = await(if (playing) "the alarm sound" else "the alarm sound to stop") {
        audio.activePlaybackConfigurations.any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM } == playing
    }

    private fun awaitSilence() {
        awaitSound(playing = false)
        await("the ringing notification to go") { notifications.activeNotifications.none { it.id == Notifications.ID_RINGING } }
        assertTrue("The ringing screen is still there", device.wait(Until.gone(By.pkg(app.packageName)), TIMEOUT))
    }

    /** One second in 8-bit mono, which makes 128 the silence. */
    private fun silentWav(): ByteArray {
        val rate = 8_000
        return ByteBuffer.allocate(44 + rate).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".encodeToByteArray()).putInt(36 + rate).put("WAVE".encodeToByteArray())
            .put("fmt ".encodeToByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate).putShort(1).putShort(8)
            .put("data".encodeToByteArray()).putInt(rate).put(ByteArray(rate) { 128.toByte() })
            .array()
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT
        while (!condition()) {
            check(SystemClock.elapsedRealtime() < deadline) { "Waited in vain for $what" }
            SystemClock.sleep(50)
        }
    }

    private fun clear() {
        runBlocking {
            app.scheduler.delete(app.scheduler.state.value.alarms.map { it.id })
            app.timers.state.value.timers.forEach { app.timers.remove(it.id) }
        }
        notifications.cancelAll()
    }

    private companion object {
        const val TIMEOUT = 30_000L
    }
}
