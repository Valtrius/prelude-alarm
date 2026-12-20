package com.preludealarm.android.ui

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
}
