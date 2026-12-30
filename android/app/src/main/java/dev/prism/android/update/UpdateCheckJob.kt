package dev.prism.android.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dev.prism.android.service.Notifications

/**
 * Looks for a new Ace about every hour, also while Ace is closed (Android may wait longer to save battery), and shows one notification per
 * version. It only reads the small update file (about 4 KB); on Wi-Fi the new version is also downloaded, so that Update is instant. Nothing installs until the person asks for it.
 */
class UpdateCheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread({
            val failed = runCatching {
                val r = Updater.check(this)
                if (r != null && Notifications.canPost(this) && Updater.firstMention(this, r.version)) {
                    Notifications.updateAvailable(this, r.version)
                }
                if (r != null) { Updater.prefetch(this, r); Updater.awaitPrefetch() }
            }.isFailure
            jobFinished(params, failed)
        }, "ace-update-check").start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        internal const val JOB_ID = 3011
        internal const val EVERY_MS = 60 * 60 * 1000L

        /** Starts the regular check; does nothing when it is already planned this way (3.0.11 to 3.1.0 planned it every 12 hours). */
        fun schedule(context: Context) {
            if (dev.prism.android.BuildConfig.MOM) return
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(JOB_ID)?.intervalMillis == EVERY_MS) return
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
