package com.preludealarm.android.ringing

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectIndexed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Plays the sound and vibration of what rings, from local sources only. */
class AlarmPlayer(private val context: Context, private val scope: CoroutineScope) {
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attributes).build()

    /** Outlives a sound that takes too long to load, to release it. */
    private val loader = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var player: MediaPlayer? = null
    private var playing: Job? = null

    /** Plays [sound], or its fallback then the default alarm sound when it has none, or when it cannot be loaded or fails. */
    fun start(sound: Ringing.Sound) {
        stop()
        audioManager.requestAudioFocus(focus)
        val candidates = listOfNotNull(
            sound.uri?.let(Uri::parse),
            sound.fallback?.let(Uri::parse),
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM),
            Settings.System.DEFAULT_ALARM_ALERT_URI,
        )
        playing = scope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            candidates.forEach { uri -> load(uri)?.let { playUntilFailure(it, sound, startedAt) } }
            if (sound.vibrate) vibrate()
            beep()
        }
    }

    fun stop() {
        playing?.cancel()
        playing = null
        releasePlayer()
        vibrator.cancel()
        audioManager.abandonAudioFocusRequest(focus)
    }

    private fun releasePlayer() {
        player?.run {
            val _ = runCatching { stop() }
            release()
        }
        player = null
    }

    /** Gives up on a sound that is not ready soon, such as one whose app does not answer. */
    private suspend fun load(uri: Uri): MediaPlayer? {
        val loading = loader.async { prepare(uri) }
        var loaded: MediaPlayer? = null
        try {
            loaded = withTimeoutOrNull(LOAD_TIMEOUT) { loading.await() }
            return loaded
        } finally {
            if (loaded == null) loader.launch { loading.await()?.release() }
        }
    }

    private suspend fun playUntilFailure(mediaPlayer: MediaPlayer, sound: Ringing.Sound, startedAt: Long) = coroutineScope {
        val failure = CompletableDeferred<Unit>()
        val fadeInMillis = sound.fadeInSeconds * 1000L
        player = mediaPlayer
        mediaPlayer.setOnErrorListener { _, what, extra ->
            Log.w("AlarmPlayer", "Playback failed ($what, $extra)")
            failure.complete(Unit)
        }
        val effects = launch {
            // Any earlier, it would wake at once what the fade-in wakes gently.
            if (sound.vibrate) launch { delay(startedAt + fadeInMillis - SystemClock.elapsedRealtime()); vibrate() }
            try {
                combine(fadeIn(fadeInMillis, startedAt), inCall) { level, inCall -> if (inCall) level * IN_CALL_LEVEL else level }
                    .collectIndexed { index, level ->
                        mediaPlayer.setVolume(level, level)
                        if (index == 0) mediaPlayer.start()
                    }
            } catch (e: IllegalStateException) {
                if (e is CancellationException) throw e
                Log.w("AlarmPlayer", "Playback failed", e)
                failure.complete(Unit)
            }
        }
        failure.await()
        effects.cancel()
        releasePlayer()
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

    /** The volume, counted from when it [startedAt], so that a sound replacing one that failed goes on from the same one. */
    private fun fadeIn(length: Long, startedAt: Long): Flow<Float> = flow {
        while (true) {
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            if (elapsed >= length) break
            emit((elapsed.toFloat() / length).let { it * it })
            delay(100)
        }
        emit(1f)
    }

    /** Whether the user is on a call, with the phone or another app. */
    private val inCall: Flow<Boolean> = callbackFlow {
        val listener = AudioManager.OnModeChangedListener { trySend(it) }
        audioManager.addOnModeChangedListener(context.mainExecutor, listener)
        trySend(audioManager.mode)
        awaitClose { audioManager.removeOnModeChangedListener(listener) }
    }.map { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION }.distinctUntilChanged()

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

    private companion object {
        const val LOAD_TIMEOUT = 5_000L

        /** The phone may be against the user's ear. */
        const val IN_CALL_LEVEL = 0.125f
    }
}
