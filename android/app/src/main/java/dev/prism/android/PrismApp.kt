package dev.prism.android

import android.app.Application
import android.content.Context
import dev.prism.android.data.Settings
import dev.prism.android.engine.MediaEngine
import dev.prism.android.service.DownloadService
import dev.prism.android.service.Notifications
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class PrismApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var downloads: DownloadManager
        private set

    private val scope = MainScope()

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        Notifications.ensureChannels(this)
        downloads = DownloadManager(this, settings)
        // The service keeps downloads going with the screen off; it stops itself when all are done.
        scope.launch {
            downloads.tasks.map { list -> list.any { it.status.isActive } }.distinctUntilChanged().collect { busy ->
                if (busy) DownloadService.start(this@PrismApp)
            }
        }
        // Unpack Python and ffmpeg early (first launch only takes a few seconds), so analysis starts at once,
        // then refresh yt-dlp if a day has passed and the network is unmetered.
        Thread({
            runCatching { MediaEngine.ensureReady(this) }
            MediaEngine.autoUpdate(this)
        }, "prism-engine-init").start()
    }
}

val Context.prism: PrismApp get() = applicationContext as PrismApp
