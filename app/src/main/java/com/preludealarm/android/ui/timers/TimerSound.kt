package com.preludealarm.android.ui.timers

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.preludealarm.android.R
import com.preludealarm.android.timer.TimerSound
import com.preludealarm.android.ui.IconText
import com.preludealarm.android.ui.editor.SoundMenu

@Composable
fun TimerSoundButton(sound: TimerSound?, onChoose: (uri: String?, title: String?) -> Unit, modifier: Modifier = Modifier) {
    var menu by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        TextButton(onClick = { menu = true }) { IconText(Icons.Outlined.MusicNote, sound?.title ?: stringResource(R.string.sound), shrinks = sound == null) }
        SoundMenu(
            expanded = menu,
            onDismiss = { menu = false },
            uri = sound?.uri,
            defaultName = stringResource(R.string.default_timer_sound),
            defaultIcon = Icons.Outlined.Timer,
            defaultUri = null,
            onChoose = onChoose,
        )
    }
}
