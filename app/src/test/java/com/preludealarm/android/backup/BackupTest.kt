package com.preludealarm.android.backup

import com.preludealarm.android.model.Activation
import com.preludealarm.android.model.ChangedTime
import com.preludealarm.android.model.Alarm
import com.preludealarm.android.model.Anchor
import com.preludealarm.android.model.Cue
import com.preludealarm.android.model.EarlyRing
import com.preludealarm.android.model.RingingOptions
import com.preludealarm.android.settings.Settings
import com.preludealarm.android.timer.PinnedTimer
import com.preludealarm.android.timer.RecentTimer
import com.preludealarm.android.timer.TimerCue
import com.preludealarm.android.timer.TimerSound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class BackupTest {
    private val settings = Settings(host = "broker.local", username = "prelude", password = "secret", device = "pixel")
    private val alarm = Alarm(
        id = 4, hour = 6, minute = 30, label = "Work", days = setOf(1, 2),
        cues = listOf(Cue(1, "heating", Anchor.ALARM_TIME, -45)),
        earlyRings = listOf(EarlyRing(1, 20, RingingOptions(soundUri = "content://birds", fadeInSeconds = 60))),
    )
    private val backup = Backup(
        exportedAt = 1_000,
        alarms = listOf(alarm, Alarm(id = 5, hour = 4, minute = 45, date = LocalDate.of(2026, 12, 31))),
        activations = listOf(Activation(4, resumeOn = LocalDate.of(2026, 12, 28), changedTimes = listOf(ChangedTime(LocalDate.of(2026, 12, 29), LocalTime.of(6, 5))))),
        pinnedTimers = listOf(PinnedTimer("1", 240_000, "Tea"), PinnedTimer("2", 2_700_000, "Laundry", TimerCue("laundry-done", 30), TimerSound("content://birds", "Birds"))),
        settings = settings,
        resumeOn = LocalDate.of(2026, 12, 28),
    )

    @Test
    fun `an export gives everything back but the password`() {
        val text = backup.encode()
        assertFalse("secret" in text)
        assertEquals(backup.copy(settings = settings.copy(password = "")), Backup.decode(text))
    }

    @Test
    fun `reads an export of 0_4, where alarms told whether they were on`() {
        val text = """{"exportedAt":1000,"alarms":[
            {"id":4,"hour":6,"minute":30,"days":[1],"enabled":true,"resumeOn":"2026-12-28","dismissedEarly":null},
            {"id":5,"hour":7,"minute":0,"enabled":false,"resumeOn":null,"dismissedEarly":null}
        ],"pinnedTimers":[{"duration":240000,"label":"Tea"}],"settings":{}}"""
        val decoded = Backup.decode(text)!!
        assertEquals(listOf(Alarm(4, 6, 30, days = setOf(1)), Alarm(5, 7, 0)), decoded.alarms)
        assertEquals(listOf(Activation(4, resumeOn = LocalDate.of(2026, 12, 28))), decoded.activations)
        assertEquals(listOf(RecentTimer(240_000, "Tea")), decoded.pinnedTimers.map { it.asRecent })
    }

    @Test
    fun `refuses files that are not a backup`() {
        listOf("", "{}", "[]", "not json", backup.encode().dropLast(5)).forEach { assertNull(it, Backup.decode(it)) }
    }

    @Test
    fun `refuses values the app cannot use`() {
        val unusable = listOf(
            alarm.copy(hour = 24),
            alarm.copy(minute = -1),
            alarm.copy(days = setOf(8)),
            alarm.copy(snoozeMinutes = 0),
            alarm.copy(ringMinutes = 0),
            alarm.copy(earlyRings = listOf(EarlyRing(1, 0))),
            alarm.copy(earlyRings = listOf(EarlyRing(1, 121))),
            alarm.copy(earlyRings = listOf(EarlyRing(1, 10), EarlyRing(2, 10))),
            alarm.copy(earlyRings = listOf(EarlyRing(1, 10, RingingOptions(snoozeMinutes = 0)))),
            alarm.copy(cues = listOf(Cue(1, "Not a topic", Anchor.ALARM_TIME, 0))),
        )
        unusable.forEach { assertNull(it.toString(), Backup.decode(backup.copy(alarms = listOf(it)).encode())) }
        assertNull(Backup.decode(backup.copy(pinnedTimers = listOf(PinnedTimer("1", 0))).encode()))
        assertNull(Backup.decode(backup.copy(pinnedTimers = listOf(PinnedTimer("1", 1_000, cue = TimerCue("Not a topic")))).encode()))
        assertNull(Backup.decode(backup.copy(pinnedTimers = listOf(PinnedTimer("1", 1_000), PinnedTimer("1", 2_000))).encode()))
        assertNull(Backup.decode(backup.encode().replace("2026-12-28", "2026-12-8")))
        assertNull(Backup.decode(backup.encode().replace("06:05", "24:05")))
    }

    @Test
    fun `keeps the current password only for the same broker and user`() {
        val imported = backup.copy(settings = settings.copy(password = "", device = "old-phone"))
        assertEquals(settings.copy(device = "old-phone"), imported.settingsOver(settings))
        listOf(settings.copy(host = "other.local"), settings.copy(port = 1884), settings.copy(username = "other")).forEach {
            assertEquals("", imported.settingsOver(it).password)
        }
    }
}
