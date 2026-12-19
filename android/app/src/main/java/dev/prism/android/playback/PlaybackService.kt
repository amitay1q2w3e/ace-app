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
        val prefs = prism.settings.prefs.value
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true) // headphones out: pause
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.skipSilenceEnabled = prefs.skipSilence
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

    /** Swiping Ace away stops the music only when nothing is playing. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        sound?.release()
        sound = null
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHOW_PLAYER = "dev.prism.android.SHOW_PLAYER"
    }
}
