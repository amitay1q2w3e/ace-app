package dev.prism.android.playback

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pauses the sound after a while, or when the song or chapter ends, for falling asleep to a book.
 * It lives with [PlaybackService], so it works with the screen off and Ace closed. The last seconds
 * fade out, and the place is kept for next time.
 */
object SleepTimer {
    /** [until] is on the [SystemClock.elapsedRealtime] clock; 0 means "at the end of this one". */
    data class State(val until: Long) { val atEnd get() = until == 0L }

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) set(null)
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && _state.value?.atEnd == true) set(null)
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val s = _state.value ?: return
            val left = s.until - SystemClock.elapsedRealtime()
            if (left <= 0) { player?.pause(); set(null); return }
            player?.volume = volume(left)
            main.postDelayed(this, if (left > FADE_MS) left - FADE_MS else 200L)
        }
    }

    fun attach(p: ExoPlayer) { player = p; p.addListener(listener) }

    fun detach() { set(null); player?.removeListener(listener); player = null }

    fun inMinutes(minutes: Int) = set(State(SystemClock.elapsedRealtime() + minutes * 60_000L))
    fun atEnd() = set(State(0L))
    fun off() = set(null)

    @OptIn(UnstableApi::class)
    private fun set(s: State?) {
        main.removeCallbacks(tick)
        _state.value = s
        player?.volume = 1f
        player?.pauseAtEndOfMediaItems = s?.atEnd == true
        if (s != null && !s.atEnd) main.post(tick)
    }

    /** Full sound until the last [FADE_MS], then down to silence. */
    internal fun volume(left: Long): Float = (left.toFloat() / FADE_MS).coerceIn(0f, 1f)

    /** Minutes still to go, rounded up: "1" until it stops. */
    fun minutesLeft(until: Long, now: Long = SystemClock.elapsedRealtime()): Int = ((until - now + 59_999) / 60_000).toInt().coerceAtLeast(1)

    internal const val FADE_MS = 10_000L
}
