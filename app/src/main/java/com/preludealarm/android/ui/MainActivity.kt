package com.preludealarm.android.ui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.preludealarm.android.app
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.ringing.RingingActivity
import com.preludealarm.android.ui.alarms.AlarmListScreen
import com.preludealarm.android.ui.editor.AlarmEditorScreen
import com.preludealarm.android.ui.log.LogScreen
import com.preludealarm.android.ui.settings.SettingsScreen
import com.preludealarm.android.ui.theme.PreludeTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
private object AlarmsRoute

@Serializable
private data class EditorRoute(val alarmId: Long)

@Serializable
private object SettingsRoute

@Serializable
private object LogRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PreludeTheme {
                val navController = rememberNavController()
                NavHost(navController, startDestination = AlarmsRoute) {
                    composable<AlarmsRoute> {
                        AlarmListScreen(
                            onEdit = { navController.navigate(EditorRoute(it)) },
                            onSettings = { navController.navigate(SettingsRoute) },
                            onLog = { navController.navigate(LogRoute) },
                        )
                    }
                    composable<EditorRoute> { entry ->
                        AlarmEditorScreen(alarmId = entry.toRoute<EditorRoute>().alarmId, onDone = { navController.popBackStack() })
                    }
                    composable<SettingsRoute> { SettingsScreen(onBack = { navController.popBackStack() }) }
                    composable<LogRoute> { LogScreen(onBack = { navController.popBackStack() }) }
                }
            }
        }

        // Neither a recreated activity nor one reopened from the recent apps comes from a tap on the notification.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)

        // The system shows only a heads-up notification while the phone is in use, and nothing at all without
        // notification access: open the ringing screen whenever an occurrence rings while the app is visible.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                app.scheduler.state.map { it.ringing }.distinctUntilChanged().collect { ring ->
                    if (ring != null) startActivity(Intent(this@MainActivity, RingingActivity::class.java))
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
        if (intent.action == ACTION_INSTALL_UPDATE) app.scope.launch { app.updater.installAvailable() }
    }

    companion object {
        private const val ACTION_INSTALL_UPDATE = "com.preludealarm.android.INSTALL_UPDATE"

        /** Goes through the activity so that the progress, and what Android asks to confirm, are visible. */
        fun installUpdate(context: Context): PendingIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_INSTALL_UPDATE)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
