package com.preludealarm.android.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.util.Log
import androidx.annotation.StringRes
import com.preludealarm.android.BuildConfig
import com.preludealarm.android.R
import com.preludealarm.android.model.SchedulerState
import com.preludealarm.android.schedule.wakeUps
import com.preludealarm.android.notify.Notifications
import com.preludealarm.android.store.JsonFileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

@Serializable
enum class UpdateChannel {
    STABLE,

    /** Offers the newest version, pre-release or not. */
    BETA,
}

@Serializable
data class UpdateCheck(
    val checkedAt: Long = 0,
    val latest: Release? = null,
    val skippedVersion: String? = null,
    val channel: UpdateChannel = UpdateChannel.STABLE,
) {
    val available: Release? get() = latest?.takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }

    /** What is available, unless the user chose to skip it. */
    val offered: Release? get() = available?.takeIf { it.version != skippedVersion }
}

sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus
    /** [bytesPerSecond] is null until it has been measured. */
    data class Downloading(val received: Long, val total: Long, val bytesPerSecond: Long?) : UpdateStatus
    data object Installing : UpdateStatus
    data object CheckFailed : UpdateStatus
    data class InstallFailed(val reason: InstallFailure) : UpdateStatus

    val inProgress: Boolean get() = this is Checking || this is Downloading || this is Installing
}

enum class InstallFailure(@StringRes val message: Int) {
    ALARM_SOON(R.string.update_error_alarm_soon),
    DOWNLOAD(R.string.update_error_download),
    INSTALL(R.string.update_error_install),
}

/** Finds new versions of the app in its GitHub releases and installs them over the running one. */
class Updater(
    private val context: Context,
    private val store: JsonFileStore<UpdateCheck>,
    /** Whether something rings or sends cues within a margin in milliseconds. */
    private val neededWithin: (Long) -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Debug builds have another application id and signature than releases, which cannot replace them. */
    val enabled = !BuildConfig.DEBUG

    val check: StateFlow<UpdateCheck> = store.state
    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status: StateFlow<UpdateStatus> = _status.asStateFlow()

    @Volatile
    private var committedSession: Int? = null

    suspend fun checkIfDue() {
        // A check dated in the future comes from a clock that was set back.
        if (enabled && clock() - store.state.value.checkedAt !in 0 until CHECK_INTERVAL) checkNow()
    }

    suspend fun checkNow() {
        if (!begin(UpdateStatus.Checking)) return
        _status.value = try {
            do {
                val channel = store.state.value.channel
                val latest = withContext(Dispatchers.IO) { fetchLatest(channel) }
                // The user may have switched channels in the meantime.
                val stored = store.updateAndGet { if (it.channel == channel) it.copy(checkedAt = clock(), latest = latest) to true else it to false }
            } while (!stored)
            UpdateStatus.Idle
        } catch (e: Exception) {
            Log.w(TAG, "Update check failed", e)
            UpdateStatus.CheckFailed
        }
    }

    suspend fun switchTo(channel: UpdateChannel) {
        store.update { if (it.channel == channel) it else it.copy(channel = channel, checkedAt = 0, latest = null) }
        Notifications.syncUpdate(context, null)
        checkNow()
    }

    suspend fun skip(version: String) = store.update { it.copy(skippedVersion = version) }

    suspend fun installAvailable() {
        // Opening the app may have started a check, during which nothing can be installed.
        status.first { it != UpdateStatus.Checking }
        check.value.available?.let { install(it, force = false) }
    }

    /** Unless [force] is set, refuses to replace the app while it is needed. */
    suspend fun install(release: Release, force: Boolean) {
        if (!begin(UpdateStatus.Downloading(0, release.apkSize, null))) return
        val failure = withContext(Dispatchers.IO) { downloadAndCommit(release, force) }
        if (failure != null) _status.value = UpdateStatus.InstallFailed(failure)
    }

    /** Returns why the installation could not be handed to the system, if it could not. */
    private fun downloadAndCommit(release: Release, force: Boolean): InstallFailure? {
        if (!force && neededWithin(INSTALL_MARGIN)) return InstallFailure.ALARM_SOON
        val installer = context.packageManager.packageInstaller
        // Left by a download the process did not survive, or by a confirmation the user walked away from.
        installer.mySessions.forEach { val _ = runCatching { installer.abandonSession(it.sessionId) } }

        var sessionId: Int? = null
        val failure = try {
            sessionId = installer.createSession(sessionParams(release))
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, release.apkSize).use { output ->
                    download(release, output::write)
                    session.fsync(output)
                }
                // The alarm may have come closer during the download.
                if (!force && neededWithin(INSTALL_MARGIN)) {
                    InstallFailure.ALARM_SOON
                } else {
                    _status.value = UpdateStatus.Installing
                    committedSession = sessionId
                    session.commit(InstallReceiver.sender(context, sessionId))
                    null
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Download of ${release.version} failed", e)
            InstallFailure.DOWNLOAD
        } catch (e: Exception) {
            Log.w(TAG, "Installation of ${release.version} failed", e)
            InstallFailure.INSTALL
        }
        if (failure != null && sessionId != null) {
            val _ = runCatching { installer.abandonSession(sessionId) }
        }
        return failure
    }

    /** Success is never seen here: the system kills the app to replace it. */
    fun onInstallStatus(sessionId: Int, status: Int, message: String?, confirmation: Intent?) {
        if (sessionId != committedSession) return
        _status.value = when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (confirmation != null) context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                UpdateStatus.Idle
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> UpdateStatus.Idle
            else -> {
                Log.w(TAG, "Installation failed with status $status: $message")
                UpdateStatus.InstallFailed(InstallFailure.INSTALL)
            }
        }
    }

    private fun begin(next: UpdateStatus): Boolean {
        val current = _status.value
        return !current.inProgress && _status.compareAndSet(current, next)
    }

    private fun sessionParams(release: Release) =
        PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(release.apkSize)
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }

    private fun fetchLatest(channel: UpdateChannel): Release = when (channel) {
        UpdateChannel.STABLE -> Release.parse(fetch("$RELEASES_URL/latest"))
        UpdateChannel.BETA -> Release.parseNewest(fetch(RELEASES_URL))
    }

    private fun fetch(url: String): String = open(url) { connection ->
        connection.inputStream.use { it.readBytes().decodeToString() }
    }

    private fun download(release: Release, write: (ByteArray, Int, Int) -> Unit) = open(release.apkUrl) { connection ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        val speed = SpeedMeter()
        var received = 0L
        connection.inputStream.use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                write(buffer, 0, count)
                digest.update(buffer, 0, count)
                received += count
                _status.value = UpdateStatus.Downloading(received, release.apkSize, speed.measure(received))
            }
        }
        if (digest.digest().toHexString() != release.apkSha256) throw IOException("Digest mismatch for ${release.apkUrl}")
    }

    private fun <T> open(url: String, use: (HttpURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT
            connection.readTimeout = TIMEOUT
            // The default one tells the phone's model.
            connection.setRequestProperty("User-Agent", "prelude-alarm")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode} for $url")
            return use(connection)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val RELEASES_PAGE = "https://github.com/Valtrius/prelude-alarm/releases"
        private const val TAG = "Updater"
        private const val RELEASES_URL = "https://api.github.com/repos/Valtrius/prelude-alarm/releases"
        private const val CHECK_INTERVAL = 24 * 60 * 60_000L
        private const val TIMEOUT = 15_000
        private const val INSTALL_MARGIN = 5 * 60_000L
    }
}

/** Replacing the app kills it for a few seconds, which delays whatever it is doing or about to do. */
fun SchedulerState.needsAppWithin(margin: Long, now: Long): Boolean =
    rings.isNotEmpty() || wakeUps.any { it.at - now < margin }
