package dev.prism.android.service

import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import dev.prism.android.lang.trn
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.prism.android.MainActivity
import dev.prism.android.R
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Status
import dev.prism.android.ui.Format
import kotlin.math.roundToInt

object Notifications {
    const val CHANNEL_PROGRESS = "progress"
    const val CHANNEL_DONE = "done"
    const val CHANNEL_UPDATES = "updates"
    const val ID_FOREGROUND = 1

    const val ACTION_SHOW_DOWNLOADS = "dev.prism.android.SHOW_DOWNLOADS"
    const val ACTION_UPDATE = "dev.prism.android.UPDATE"
    const val ACTION_SHOW_LIBRARY = "dev.prism.android.SHOW_LIBRARY"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, tr("Downloads in progress"), NotificationManager.IMPORTANCE_LOW).apply {
                description = tr("Progress of running downloads")
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, tr("Finished downloads"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("When a download finishes or fails")
            }
        )
    }

    fun canPost(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getActivity(
        context, code,
        Intent(context, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The ongoing notification of the download service: a summary of everything that runs. */
    fun progress(context: Context, tasks: List<DownloadTask>): Notification {
        val running = tasks.filter { it.status == Status.RUNNING || it.status == Status.PROCESSING }
        val waiting = tasks.count { it.status == Status.WAITING_NETWORK }
        val queued = tasks.count { it.status == Status.QUEUED }
        val title = when {
            running.size == 1 -> running[0].title
            running.size > 1 -> tr("Downloading {0} items", running.size)
            waiting > 0 -> tr("Waiting for a network")
            else -> tr("Getting ready")
        }
        val text = when {
            running.size == 1 -> listOfNotNull(
                running[0].phase.takeIf { it.isNotBlank() && it != "Downloading" }?.let(Lang::any),
                "${(running[0].progress * 100).roundToInt()}%",
                running[0].speedBps.takeIf { it > 0 }?.let { Format.speed(it) },
            ).joinToString(" · ")
            running.size > 1 -> running.sumOf { it.speedBps }.takeIf { it > 0 }?.let { tr("{0} in total", Format.speed(it)) } ?: tr("Starting")
            waiting > 0 -> trn(waiting, "{0} download will continue when you're back online", "{0} downloads will continue when you're back online", waiting)
            else -> ""
        }.let { if (queued > 0) tr("{0} · {1} queued", it, queued) else it }.trim(' ', '·')
        val pct = if (running.isEmpty()) 0 else (running.sumOf { it.progress.toDouble() } / running.size * 100).roundToInt()
        val indeterminate = running.isEmpty() || running.all { it.progress <= 0f }
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_ace)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, pct, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open(context, ACTION_SHOW_DOWNLOADS, 1))
            .addAction(
                0, tr("Pause all"),
                PendingIntent.getService(
                    context, 2,
                    Intent(context, DownloadService::class.java).setAction(DownloadService.ACTION_PAUSE_ALL),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
    }

    fun completed(context: Context, task: DownloadTask) = post(context, task, tr("Downloaded"), task.savedName ?: task.title, ACTION_SHOW_LIBRARY)

    fun failed(context: Context, task: DownloadTask) = post(context, task, tr("Download failed"), "${task.title}: ${task.error?.let(Lang::any) ?: tr("something went wrong")}", ACTION_SHOW_DOWNLOADS)

    /** Tells the person a newer Ace is out. Tapping it starts the update. */
    fun updateAvailable(context: Context, version: String) {
        if (!canPost(context)) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_UPDATES, tr("New versions of Ace"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 4,
            Intent(context, MainActivity::class.java).setAction(ACTION_UPDATE).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_ace)
            .setContentTitle(tr("Ace {0} is out", version))
            .setContentText(tr("Tap to update."))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { nm.notify(UPDATE_ID, n) }
    }

    /** The update is in. Android closes an app it updates, so this is the way back in. */
    fun updated(context: Context, version: String) {
        if (!canPost(context)) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_UPDATES, tr("New versions of Ace"), NotificationManager.IMPORTANCE_DEFAULT))
        val n = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_ace)
            .setContentTitle(tr("Ace was updated to {0}", version))
            .setContentText(tr("Tap to open."))
            .setAutoCancel(true)
            .setContentIntent(open(context, Intent.ACTION_MAIN, 5))
            .build()
        runCatching { nm.notify(UPDATE_ID, n) }
    }

    private const val UPDATE_ID = 0x5550

    private fun post(context: Context, task: DownloadTask, title: String, text: String, action: String) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_stat_ace)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open(context, action, 3))
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(task.id.hashCode(), n) }
    }
}
