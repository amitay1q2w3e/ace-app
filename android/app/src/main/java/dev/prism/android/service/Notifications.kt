package dev.prism.android.service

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
    const val ACTION_SHOW_LIBRARY = "dev.prism.android.SHOW_LIBRARY"

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, "Downloads in progress", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress of running downloads"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, "Finished downloads", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a download finishes or fails"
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
            running.size > 1 -> "Downloading ${running.size} items"
            waiting > 0 -> "Waiting for a network"
            else -> "Getting ready"
        }
        val text = when {
            running.size == 1 -> listOfNotNull(
                running[0].phase.takeIf { it.isNotBlank() && it != "Downloading" },
                "${(running[0].progress * 100).roundToInt()}%",
                running[0].speedBps.takeIf { it > 0 }?.let { Format.speed(it) },
            ).joinToString(" · ")
            running.size > 1 -> running.sumOf { it.speedBps }.takeIf { it > 0 }?.let { "${Format.speed(it)} in total" } ?: "Starting"
            waiting > 0 -> "$waiting download${if (waiting > 1) "s" else ""} will continue when you're back online"
            else -> ""
        }.let { if (queued > 0) "$it · $queued queued" else it }.trim(' ', '·')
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
                0, "Pause all",
                PendingIntent.getService(
                    context, 2,
                    Intent(context, DownloadService::class.java).setAction(DownloadService.ACTION_PAUSE_ALL),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
    }

    fun completed(context: Context, task: DownloadTask) = post(context, task, "Downloaded", task.savedName ?: task.title, ACTION_SHOW_LIBRARY)

    fun failed(context: Context, task: DownloadTask) = post(context, task, "Download failed", "${task.title}: ${task.error ?: "something went wrong"}", ACTION_SHOW_DOWNLOADS)

    /** Tells the person a newer Ace is out. Tapping opens Ace, where the update window offers one-tap update. */
    fun updateAvailable(context: Context, version: String) {
        if (!canPost(context)) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_UPDATES, "New versions of Ace", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 4,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_ace)
            .setContentTitle("Ace $version is out")
            .setContentText("Tap to update.")
            .setAutoCancel(true)
            .setContentIntent(open)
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
