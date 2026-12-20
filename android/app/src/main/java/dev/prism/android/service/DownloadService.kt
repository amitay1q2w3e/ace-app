package dev.prism.android.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dev.prism.android.PrismApp
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while downloads run, with an ongoing notification that shows their
 * progress. It stops itself when nothing is left to do. Not exported: only Ace can start it.
 */
class DownloadService : Service() {
    private val scope = MainScope()
    private var wakeLock: PowerManager.WakeLock? = null
    private val manager get() = (application as PrismApp).downloads

    override fun onBind(intent: Intent?): IBinder? = null

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        // Safe mode: the full init was skipped, so there is no download manager. Stop instead of crashing.
        if ((application as PrismApp).safeMode) { stopSelf(); return }
        if (!goForeground()) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Ace:downloads")
            .apply {
                setReferenceCounted(false)
                acquire(MAX_WAKE_MS)
            }
        scope.launch {
            manager.tasks.sample(1_000).collect { tasks ->
                if (tasks.none { it.status.isActive }) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else if (Notifications.canPost(this@DownloadService)) {
                    getSystemService(NotificationManager::class.java)
                        .notify(Notifications.ID_FOREGROUND, Notifications.progress(this@DownloadService, tasks))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if ((application as PrismApp).safeMode) { stopSelf(); return START_NOT_STICKY }
        if (!goForeground()) return START_NOT_STICKY
        if (intent?.action == ACTION_PAUSE_ALL) manager.pauseAll()
        return START_NOT_STICKY
    }

    /** Must happen within seconds of being started. Returns false when Android refuses (app in the background). */
    private fun goForeground(): Boolean = try {
        startForeground(
            Notifications.ID_FOREGROUND,
            Notifications.progress(this, manager.tasks.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        true
    } catch (e: Exception) {
        stopSelf()
        false
    }

    /** Android 15 limits data-sync services to 6 hours a day: pause, so nothing is lost. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        manager.pauseAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        const val ACTION_PAUSE_ALL = "dev.prism.android.PAUSE_ALL"
        private const val MAX_WAKE_MS = 6 * 60 * 60 * 1000L

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
        }
    }
}
