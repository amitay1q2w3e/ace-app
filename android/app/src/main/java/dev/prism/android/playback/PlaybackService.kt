package dev.prism.android.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import dev.prism.android.MainActivity
import dev.prism.android.prism
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Plays songs and videos for the whole app, so music keeps going with the screen off or in other
 * apps. Media3 shows the notification and lock-screen controls by itself.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var sound: Sound? = null
    private val scope = kotlinx.coroutines.MainScope()

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // Safe mode: the full init was skipped, so there are no settings to read. Stop instead of crashing.
        if (prism.safeMode) { stopSelf(); return }
        val prefs = prism.settings.prefs.value
        // Streamed songs: their ace-stream: address becomes the real link only when the player opens it.
        val app = applicationContext
        val http = androidx.media3.datasource.DefaultHttpDataSource.Factory()
            .setUserAgent(dev.prism.android.engine.PageExtractor.DESKTOP_UA)
            .setConnectTimeoutMs(10_000).setReadTimeoutMs(15_000).setAllowCrossProtocolRedirects(true)
        val resolving = androidx.media3.datasource.ResolvingDataSource.Factory(androidx.media3.datasource.DefaultDataSource.Factory(this, http)) { spec ->
            val uri = spec.uri.toString()
            if (StreamLinks.isStream(uri)) spec.withUri(android.net.Uri.parse(StreamLinks.get(app, StreamLinks.pageOf(uri)))) else spec
        }
        // Start after 1 s of sound instead of 2.5 s (after a stall: 2 s instead of 5 s).
        val load = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 50_000, 1_000, 2_000)
            .build()
        val sources = PairedSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(resolving), resolving)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(sources)
            .setLoadControl(load)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true) // headphones out: pause
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.skipSilenceEnabled = prefs.skipSilence
        SleepTimer.attach(player)
        // A session of Ace's own, so the equalizer and bass boost act on Ace's sound only.
        val audioSession = (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).generateAudioSessionId()
        player.setAudioSessionId(audioSession)
        val fx = Sound(audioSession).also { sound = it }
        scope.launch {
            prism.settings.prefs.collect { p ->
                player.skipSilenceEnabled = p.skipSilence
                fx.apply(p.eqPreset, p.bassBoost)
            }
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).setAction(ACTION_SHOW_PLAYER).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Swiping Ace away stops the service when nothing is playing or shown; playing music keeps going. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || shouldStopOnTaskRemoved(p.playWhenReady, p.mediaItemCount, p.playbackState == androidx.media3.common.Player.STATE_ENDED)) {
            p?.run { stop(); clearMediaItems() }
            stopSelf()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        SleepTimer.detach()
        sound?.release()
        sound = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    /**
     * Opens an `ace-pair:` address (a video watched while it downloads, whose picture and sound are
     * separate streams, as YouTube's HD is) as one source that plays both together; anything else
     * goes to the usual factory.
     */
    @OptIn(UnstableApi::class)
    private class PairedSourceFactory(
        private val inner: androidx.media3.exoplayer.source.MediaSource.Factory,
        private val data: androidx.media3.datasource.DataSource.Factory,
    ) : androidx.media3.exoplayer.source.MediaSource.Factory by inner {
        override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): androidx.media3.exoplayer.source.MediaSource {
            val pair = mediaItem.localConfiguration?.uri?.toString()?.let(dev.prism.android.engine.WatchLinks::parsePair)
                ?: return inner.createMediaSource(mediaItem)
            val progressive = androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(data)
            val picture = progressive.createMediaSource(mediaItem.buildUpon().setUri(pair.video).build())
            val sound = progressive.createMediaSource(androidx.media3.common.MediaItem.Builder().setMediaId(mediaItem.mediaId + "#a").setUri(pair.audio).build())
            return WrappedItem(androidx.media3.exoplayer.source.MergingMediaSource(true, true, picture, sound), mediaItem)
        }
    }

    /** Keeps the queued item (with its `ace-pair:` address) as the source's item, so the queue matches. */
    @OptIn(UnstableApi::class)
    private class WrappedItem(source: androidx.media3.exoplayer.source.MediaSource, private val item: androidx.media3.common.MediaItem) :
        androidx.media3.exoplayer.source.WrappingMediaSource(source) {
        override fun getMediaItem(): androidx.media3.common.MediaItem = item
    }

    companion object {
        const val ACTION_SHOW_PLAYER = "dev.prism.android.SHOW_PLAYER"

        /** Nothing queued, paused, or finished: swipe-away stops the service. Buffering/playing keeps it. */
        internal fun shouldStopOnTaskRemoved(playWhenReady: Boolean, mediaItemCount: Int, ended: Boolean) =
            mediaItemCount == 0 || !playWhenReady || ended
    }
}
