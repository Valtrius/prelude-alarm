package com.preludealarm.android.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import com.preludealarm.android.R
import com.preludealarm.android.ui.alarms.AlarmListScreen
import com.preludealarm.android.ui.stopwatch.StopwatchScreen
import com.preludealarm.android.ui.timers.TimersScreen

enum class HomeTab(@StringRes val title: Int, val icon: ImageVector, @StringRes val shortTitle: Int = title) {
    ALARMS(R.string.alarms, Icons.Outlined.Alarm),
    TIMERS(R.string.timer, Icons.Outlined.HourglassEmpty),
    STOPWATCH(R.string.stopwatch, Icons.Outlined.Timer, R.string.stopwatch_short),
}

@Composable
fun HomeScreen(tab: HomeTab, onTab: (HomeTab) -> Unit, onEditAlarm: (Long) -> Unit, onSettings: () -> Unit, onLog: () -> Unit) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val saved = rememberSaveableStateHolder()
    BackHandler(tab != HomeTab.ALARMS) { onTab(HomeTab.ALARMS) }

    Scaffold(
        contentWindowInsets = WindowInsets(),
        bottomBar = {
            if (!landscape) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    HomeTab.entries.forEach {
                        NavigationBarItem(
                            selected = it == tab,
                            onClick = { onTab(it) },
                            icon = { Icon(it.icon, contentDescription = null) },
                            label = { TabLabel(it) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
            if (landscape) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Spacer(Modifier.weight(1f))
                    HomeTab.entries.forEach {
                        NavigationRailItem(
                            selected = it == tab,
                            onClick = { onTab(it) },
                            icon = { Icon(it.icon, contentDescription = null) },
                            label = { TabLabel(it) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
            val besideRail = if (landscape) Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier
            Box(Modifier.weight(1f).then(besideRail)) {
                saved.SaveableStateProvider(tab) {
                    when (tab) {
                        HomeTab.ALARMS -> AlarmListScreen(onEdit = onEditAlarm, onSettings = onSettings, onLog = onLog)
                        HomeTab.TIMERS -> TimersScreen(onSettings = onSettings)
                        HomeTab.STOPWATCH -> StopwatchScreen(onSettings = onSettings)
                    }
                }
            }
        }
    }
}

@Composable
private fun TabLabel(tab: HomeTab) {
    val title = stringResource(tab.title)
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current
    BoxWithConstraints {
        val fits = measurer.measure(title, style, softWrap = false).size.width <= constraints.maxWidth
        Text(if (fits) title else stringResource(tab.shortTitle), maxLines = 1)
    }
}

@Composable
fun SettingsAction(onSettings: () -> Unit) {
    IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings)) }
}
