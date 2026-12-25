package com.preludealarm.android

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import androidx.annotation.StringRes
import com.preludealarm.android.delivery.CueDelivery
import com.preludealarm.android.delivery.WakeUpConfirmations
import com.preludealarm.android.delivery.cueNames
import com.preludealarm.android.delivery.hasWakeUpCheck
import com.preludealarm.android.log.LogEntry
import com.preludealarm.android.model.ActivationsSerializer
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.mqtt.Announcement
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.ringing.Ringing
import com.preludealarm.android.ringing.ringing
import com.preludealarm.android.schedule.Scheduler
import com.preludealarm.android.settings.Settings
import com.preludealarm.android.stopwatch.Stopwatch
import com.preludealarm.android.stopwatch.StopwatchState
import com.preludealarm.android.store.JsonFileStore
import com.preludealarm.android.timer.PinnedTimersSerializer
import com.preludealarm.android.timer.TimerState
import com.preludealarm.android.timer.Timers
import com.preludealarm.android.timer.syncTimerShortcuts
import com.preludealarm.android.update.UpdateCheck
import com.preludealarm.android.update.UpdateJob
import com.preludealarm.android.update.Updater
import com.preludealarm.android.update.needsAppWithin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import java.io.File

class PreludeApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Everything lives in device-protected storage, so alarms ring and cues are sent after a reboot before the first unlock. */
    private val deviceStorage by lazy { createDeviceProtectedStorageContext().filesDir }

    val publishLog by lazy { store("log.json", ListSerializer(LogEntry.serializer())) { emptyList() } }

    val scheduler by lazy {
        Scheduler(this, store("scheduler.json", ActivationsSerializer(SchedulerState.serializer()), R.string.alarms_unreadable) { SchedulerState() }, publishLog)
    }

    val timers by lazy {
        Timers(this, store("timers.json", PinnedTimersSerializer(TimerState.serializer(), "pinned"), R.string.timers_unreadable) { TimerState() }, sendCues = scheduler::send)
    }

    val stopwatch by lazy {
        Stopwatch(this, store("stopwatch.json", StopwatchState.serializer()) { StopwatchState() })
    }

    val ringing: Flow<Ringing?> by lazy { combine(scheduler.state, timers.state, ::ringing).distinctUntilChanged() }

    val ringingNow: Ringing? get() = ringing(scheduler.state.value, timers.state.value)

    /** Cues of the same name share one topic, whether alarms or timers send them. */
    val cueNames: Set<String> get() = scheduler.state.value.cueNames + timers.state.value.cueNames

    val cueDelivery by lazy {
        CueDelivery(
            queue = scheduler,
            settings = { settings.state.value },
            cueNames = { cueNames },
            hasWakeUpCheck = { scheduler.state.value.hasWakeUpCheck },
            log = publishLog,
            announced = store("announced.json", Announcement.serializer().nullable) { null },
            onDropped = { Notifications.dropped(this, it) },
        )
    }

    val wakeUpConfirmations by lazy {
        WakeUpConfirmations({ settings.state.value }, onConfirmed = scheduler::confirmUpFromHomeAssistant, onFailure = scheduler::reportListening)
    }

    val updater by lazy {
        Updater(
            context = this,
            store = store("update.json", UpdateCheck.serializer()) { UpdateCheck() },
            neededWithin = { margin ->
                scheduler.state.value.needsAppWithin(margin, System.currentTimeMillis()) ||
                    timers.state.value.needsAppWithin(margin, SystemClock.elapsedRealtime())
            },
        )
    }

    val settings by lazy {
        store("settings.json", Settings.serializer(), R.string.settings_unreadable) {
            Settings(device = Settings.deviceFrom(AndroidSettings.Global.getString(contentResolver, AndroidSettings.Global.DEVICE_NAME) ?: Build.MODEL))
        }
    }

    /** Tells about unreadable data with the title [unreadable], or not at all when the user would not miss it. */
    private fun <T> store(name: String, serializer: KSerializer<T>, @StringRes unreadable: Int? = null, default: () -> T) = JsonFileStore(
        File(deviceStorage, name),
        serializer,
        onUnsaved = { Notifications.unsaved(this) },
        onUnreadable = { if (unreadable != null) Notifications.unreadable(this, unreadable) },
        default,
    )

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        scope.launch { scheduler.reconcile() }
        scope.launch { timers.reconcile() }
        scope.launch { stopwatch.reconcile() }
        scope.launch { timers.state.map { it.pinned }.distinctUntilChanged().collect { syncTimerShortcuts(this@PreludeApp, it) } }
        scope.launch { combine(scheduler.state, timers.state) { alarms, timers -> alarms.cueNames + timers.cueNames to alarms.hasWakeUpCheck }.distinctUntilChanged().collect { cueDelivery.announce() } }
        scope.launch { if (updater.enabled) UpdateJob.schedule(this@PreludeApp) }
    }
}

val Context.app: PreludeApp get() = applicationContext as PreludeApp
