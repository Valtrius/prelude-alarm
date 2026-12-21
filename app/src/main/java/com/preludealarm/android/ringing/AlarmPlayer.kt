package com.preludealarm.android.ringing

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Plays the sound and vibration of what rings, from local sources only. */
class AlarmPlayer(private val context: Context, private val scope: CoroutineScope) {
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).build()
    private var player: MediaPlayer? = null
    private var effects: Job? = null

    /** Plays [sound], or the default alarm sound when it has none or it is unreadable. */
    fun start(sound: Ringing.Sound) {
        stop()
        audioManager.requestAudioFocus(focus)
        val candidates = listOfNotNull(
            sound.uri?.let(Uri::parse),
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM),
            Settings.System.DEFAULT_ALARM_ALERT_URI,
        )
        player = candidates.firstNotNullOfOrNull(::prepare)
        effects = scope.launch {
            val mediaPlayer = player
            if (mediaPlayer != null) fadeIn(mediaPlayer, sound.fadeInSeconds)
            // Any earlier, it would wake at once what the fade-in wakes gently.
            if (sound.vibrate) vibrate()
            if (mediaPlayer == null) beep()
        }
    }

    fun stop() {
        effects?.cancel()
        effects = null
        player?.run {
            runCatching { stop() }
            release()
        }
        player = null
        vibrator.cancel()
        audioManager.abandonAudioFocusRequest(focus)
    }

    private fun prepare(uri: Uri): MediaPlayer? {
        val mediaPlayer = MediaPlayer()
        return try {
            mediaPlayer.setAudioAttributes(attributes)
            mediaPlayer.setDataSource(context, uri)
            mediaPlayer.isLooping = true
            mediaPlayer.prepare()
            mediaPlayer
        } catch (e: Exception) {
            Log.w("AlarmPlayer", "Cannot play $uri", e)
            mediaPlayer.release()
            null
        }
    }

    private fun vibrate() = vibrator.vibrate(
        VibrationEffect.createWaveform(longArrayOf(0, 700, 700), 0),
        VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
    )

    private suspend fun fadeIn(mediaPlayer: MediaPlayer, seconds: Int) {
        if (seconds <= 0) {
            mediaPlayer.start()
            return
        }
        mediaPlayer.setVolume(0f, 0f)
        mediaPlayer.start()
        val steps = seconds * 10
        for (step in 1..steps) {
            delay(100)
            val level = (step.toFloat() / steps).let { it * it }
            mediaPlayer.setVolume(level, level)
        }
    }

    /** Last resort when no sound file can be read, such as before the first unlock after a reboot. */
    private suspend fun beep() {
        val tone = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME)
        try {
            while (true) {
                tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 600)
                delay(1_200)
            }
        } finally {
            tone.release()
        }
    }
}
