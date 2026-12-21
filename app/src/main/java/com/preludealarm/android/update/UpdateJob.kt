package com.preludealarm.android.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.preludealarm.android.app
import com.preludealarm.android.notify.Notifications
import kotlinx.coroutines.launch

/** Tells about new versions when the app is not opened. */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        app.scope.launch {
            app.updater.checkNow()
            Notifications.syncUpdate(this@UpdateJob, app.updater.check.value.offered)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val ID = 1
        private const val PERIOD = 24 * 60 * 60_000L

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            // Scheduling it again would restart its period.
            if (scheduler.getPendingJob(ID) != null) return
            scheduler.schedule(
                JobInfo.Builder(ID, ComponentName(context, UpdateJob::class.java))
                    // Without a flex window, it would first run right away, while the app is open.
                    .setPeriodic(PERIOD, PERIOD / 2)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            )
        }
    }
}
