package com.preludealarm.android.ui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.preludealarm.android.app
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.ringing.RingingActivity
import com.preludealarm.android.ui.editor.AlarmEditorScreen
import com.preludealarm.android.ui.log.LogScreen
import com.preludealarm.android.ui.settings.SettingsScreen
import com.preludealarm.android.ui.theme.PreludeTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
private object HomeRoute

@Serializable
private data class EditorRoute(val alarmId: Long)

@Serializable
private object SettingsRoute

@Serializable
private object LogRoute

class MainActivity : ComponentActivity() {
    private class Request(val tab: HomeTab, val newAlarm: Boolean = false)

    private val requests = Channel<Request>(Channel.CONFLATED)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PreludeTheme {
                val navController = rememberNavController()
                var tab by rememberSaveable { mutableStateOf(HomeTab.ALARMS) }
                LaunchedEffect(Unit) {
                    for (request in requests) {
                        tab = request.tab
                        // Leaving the editor would lose its changes.
                        if (navController.currentDestination?.hasRoute<EditorRoute>() == true) continue
                        navController.popBackStack<HomeRoute>(inclusive = false)
                        if (request.newAlarm) navController.navigate(EditorRoute(0))
                    }
                }
                // Leaves a screen by its route, so that a second tap while it closes does not also leave the home screen.
                NavHost(navController, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        HomeScreen(
                            tab = tab,
                            onTab = { tab = it },
                            onEditAlarm = { navController.navigate(EditorRoute(it)) },
                            onSettings = { navController.navigate(SettingsRoute) },
                            onLog = { navController.navigate(LogRoute) },
                        )
                    }
                    composable<EditorRoute> { entry ->
                        AlarmEditorScreen(alarmId = entry.toRoute<EditorRoute>().alarmId, onDone = { navController.popBackStack<EditorRoute>(inclusive = true) })
                    }
                    composable<SettingsRoute> { SettingsScreen(onBack = { navController.popBackStack<SettingsRoute>(inclusive = true) }) }
                    composable<LogRoute> { LogScreen(onBack = { navController.popBackStack<LogRoute>(inclusive = true) }) }
                }
            }
        }

        // Neither a recreated activity nor one reopened from the recent apps comes from a tap on the notification.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)

        // The system shows only a heads-up notification while the phone is in use, and nothing at all without
        // notification access: open the ringing screen whenever something rings while the app is visible.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                app.ringing.map { it?.id }.distinctUntilChanged().collect { ringing ->
                    if (ringing != null) startActivity(Intent(this@MainActivity, RingingActivity::class.java))
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.scope.launch { app.updater.checkIfDue() }
    }

    override fun onResume() {
        super.onResume()
        // The update card takes over.
        Notifications.syncUpdate(this, null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        when (intent.action) {
            ACTION_INSTALL_UPDATE -> app.scope.launch { app.updater.installAvailable() }
            ACTION_NEW_ALARM -> requests.trySend(Request(HomeTab.ALARMS, newAlarm = true))
            AlarmClock.ACTION_SHOW_ALARMS -> requests.trySend(Request(HomeTab.ALARMS))
            AlarmClock.ACTION_SHOW_TIMERS -> requests.trySend(Request(HomeTab.TIMERS))
            ACTION_SHOW_STOPWATCH -> requests.trySend(Request(HomeTab.STOPWATCH))
        }
    }

    companion object {
        const val ACTION_NEW_ALARM = "com.preludealarm.android.NEW_ALARM"
        private const val ACTION_INSTALL_UPDATE = "com.preludealarm.android.INSTALL_UPDATE"
        private const val ACTION_SHOW_STOPWATCH = "com.preludealarm.android.SHOW_STOPWATCH"

        /** Goes through the activity so that the progress, and what Android asks to confirm, are visible. */
        fun installUpdate(context: Context): PendingIntent = open(context, ACTION_INSTALL_UPDATE)

        /** Goes back to the screen that was left, rather than opening a second one over it. */
        fun show(context: Context): PendingIntent = open(context, Intent.ACTION_MAIN)

        fun showTimers(context: Context): PendingIntent = open(context, AlarmClock.ACTION_SHOW_TIMERS)

        fun showStopwatch(context: Context): PendingIntent = open(context, ACTION_SHOW_STOPWATCH)

        private fun open(context: Context, action: String): PendingIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java)
                .setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
