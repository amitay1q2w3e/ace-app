package dev.prism.android.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dev.prism.android.service.Notifications

/**
 * Looks for a new Ace about twice a day, also while Ace is closed, and shows one notification per
 * version. It only reads the small update file; nothing downloads until the person asks for it.
 */
class UpdateCheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread({
            val failed = runCatching {
                val r = Updater.check(this)
                if (r != null && Notifications.canPost(this) && Updater.firstMention(this, r.version)) {
                    Notifications.updateAvailable(this, r.version)
                }
            }.isFailure
            jobFinished(params, failed)
        }, "ace-update-check").start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        internal const val JOB_ID = 3011
        private const val EVERY_MS = 12 * 60 * 60 * 1000L

        /** Starts the regular check; does nothing when it is already planned. */
        fun schedule(context: Context) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB_ID) != null) return
            js.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, UpdateCheckJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(EVERY_MS)
                    .setPersisted(true)
                    .build()
            )
        }
    }
}
