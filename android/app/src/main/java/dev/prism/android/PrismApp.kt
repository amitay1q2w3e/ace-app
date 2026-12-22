package dev.prism.android

import android.app.Application
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import dev.prism.android.data.Settings
import dev.prism.android.playback.Playback
import dev.prism.android.music.MusicLibrary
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
    lateinit var playback: Playback
        private set
    lateinit var music: MusicLibrary
        private set
    /** True while the video plays in the small floating window: leaving Ace must not pause it then. */
    @Volatile var inPictureInPicture = false

    /**
     * True when the last launch closed while starting. Heavy init is skipped in that case, so
     * [dev.prism.android.safe.SafeModeActivity] can open even when the crash is in the init below
     * (settings, downloads, playback, music, engine). [ensureInitialized] runs it later, once the
     * person chooses to open the full app again.
     */
    @Volatile var safeMode = false
        private set

    @Volatile private var initialized = false

    private val scope = MainScope()

    override fun onCreate() {
        super.onCreate()
        dev.prism.android.safe.CrashGuard.install(this)
        runCatching { dev.prism.android.lang.Lang.init(this) } // before the safe screen too; falls back to English
        if (dev.prism.android.safe.CrashGuard.crashedLastTime(this)) {
            safeMode = true
            return
        }
        ensureInitialized()
    }

    /** Runs the full app init once. Safe to call again; later calls do nothing. */
    fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            init()
            initialized = true
            safeMode = false
        }
    }

    private fun init() {
        settings = Settings(this)
        Notifications.ensureChannels(this)
        runCatching { dev.prism.android.update.UpdateCheckJob.schedule(this) }
        runCatching { dev.prism.android.appicon.AppIcons.apply(this) } // ends a special icon whose days are over
        downloads = DownloadManager(this, settings)
        playback = Playback(this) { settings.prefs.value }
        music = MusicLibrary(this)
        playback.onTrackStarted = music::played
        dev.prism.android.playback.StreamLinks.init { settings.prefs.value.youtubePoToken }
        // With background play off, leaving Ace pauses whatever plays (the floating video window excepted).
        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP && !settings.prefs.value.backgroundAudio && !inPictureInPicture) playback.pause()
        })
        // The service keeps downloads going with the screen off; it stops itself when all are done.
        scope.launch {
            downloads.tasks.map { list -> list.any { it.status.isActive } }.distinctUntilChanged().collect { busy ->
                if (busy) DownloadService.start(this@PrismApp)
            }
        }
        // Unpack Python and ffmpeg early (first launch only takes a few seconds), so analysis starts at once,
        // then refresh yt-dlp if a day has passed and the network is unmetered. The first screen comes
        // first: this waits a moment and runs at a lower priority. A link opened sooner starts it itself.
        Thread({
            android.os.Process.setThreadPriority(5) // below the screen, but not starved: a link may wait for it
            Thread.sleep(1_500)
            runCatching { dev.prism.android.update.Updater.clearOldFiles(this) }
            runCatching { dev.prism.android.torrent.Torrents.clearOld(this) }
            runCatching { MediaEngine.ensureReady(this) }
            Thread.sleep(5_000)
            MediaEngine.autoUpdate(this)
        }, "prism-engine-init").start()
    }
}

val Context.prism: PrismApp get() = applicationContext as PrismApp
