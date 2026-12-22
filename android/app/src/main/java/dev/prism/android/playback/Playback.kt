package dev.prism.android.playback

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.prism.android.data.Prefs
import dev.prism.android.data.VideoPlaces
import dev.prism.android.online.Audiobooks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One song or video to play. [id] is stable across launches (used to remember where you stopped). */
data class Track(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    val artwork: String? = null,
    val isVideo: Boolean = false,
    val durationMs: Long = 0,
)

/** What the player is doing, for the UI. */
data class NowPlaying(
    val track: Track,
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val index: Int,
    val queue: List<Track>,
    val shuffle: Boolean,
    val repeat: Int, // Player.REPEAT_MODE_*
    val videoWidth: Int,
    val videoHeight: Int,
)

internal fun <T> deliverControllerResult(
    result: Result<T>,
    onReady: (T) -> Unit,
    onFailure: () -> Unit,
) {
    result.fold(onSuccess = onReady, onFailure = { onFailure() })
}

/**
 * The app's one connection to [PlaybackService]: play a list, control it, and follow its state.
 * Remembers each track's position when [Prefs.resumePlayback] is on.
 */
class Playback(private val context: Context, private val prefs: () -> Prefs) {
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    /** Bumped by [stop], so a controller that connects after a stop is released, not used. */
    private var generation = 0
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private val tracks = mutableMapOf<String, Track>()
    private val positions = context.getSharedPreferences("ace_positions", Context.MODE_PRIVATE)

    /** Called with a short reason when something can't be played. */
    var onError: ((String) -> Unit)? = null

    /** Called with a track's id when it starts (for "Recently played"). */
    var onTrackStarted: ((String) -> Unit)? = null

    private val _now = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = _now.asStateFlow()

    /** The controller, for a video surface (PlayerView). Null until connected. */
    val player: Player? get() = controller

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let { return block(it) }
        pending += block
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        val gen = generation
        future = f
        f.addListener({
            val result = runCatching { f.get() }
            if (gen != generation) { result.getOrNull()?.release(); return@addListener }
            deliverControllerResult(
                result = result,
                onReady = { c ->
                    controller = c
                    c.addListener(listener)
                    pending.toList().forEach { it(c) }
                    pending.clear()
                    publish()
                },
                onFailure = {
                    future = null
                    pending.clear()
                    onError?.invoke("the player didn't start. Try again.")
                },
            )
        }, ContextCompat.getMainExecutor(context))
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish()
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Played to its end: next time it starts from the top.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) lastId?.let { id ->
                positions.edit { remove(id) }
                if (tracks[id]?.isVideo == true && !isWatch(id)) VideoPlaces.finished(context, id)
            }
            lastId = mediaItem?.mediaId
            mediaItem?.let {
                restorePosition(it.mediaId); onTrackStarted?.invoke(it.mediaId)
                prefetchNext()
                tracks[it.mediaId]?.takeUnless { t -> Audiobooks.isBook(t.id) }?.let { t -> dev.prism.android.data.ListeningStats.record(context, t.title, t.artist, t.isVideo) }
            }
        }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            onError?.invoke(error.cause?.message ?: error.message ?: "playback error")
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            savePosition()
            keepSaving(isPlaying)
        }
    }

    private var lastId: String? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val saver = object : Runnable {
        override fun run() { savePosition(); main.postDelayed(this, SAVE_EVERY_MS) }
    }

    /** While something plays, its position is kept every 15 seconds, so nothing is lost if the phone ends Ace. */
    private fun keepSaving(on: Boolean) {
        main.removeCallbacks(saver)
        if (on) main.postDelayed(saver, SAVE_EVERY_MS)
    }

    /** Looks up the stream links of the next two streamed songs, so they start without a wait. */
    private fun prefetchNext() {
        val c = controller ?: return
        val next = (1..2).mapNotNull { k -> (c.currentMediaItemIndex + k).takeIf { it < c.mediaItemCount }?.let { c.getMediaItemAt(it).mediaId } }
            .mapNotNull { id -> tracks[id]?.uri?.takeIf(StreamLinks::isStream)?.let(StreamLinks::pageOf) }
        if (next.isNotEmpty()) StreamLinks.prefetch(context, next)
    }

    private val _plays = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Counts each time the person starts something new (not a skip to the next song). */
    val plays: kotlinx.coroutines.flow.StateFlow<Int> = _plays

    fun play(queue: List<Track>, start: Int = 0) {
        if (queue.isEmpty()) return
        _plays.value++
        queue.forEach { tracks[it.id] = it }
        withController { c ->
            savePosition()
            c.setMediaItems(queue.map(::itemOf), start.coerceIn(0, queue.lastIndex), C_TIME_UNSET)
            c.prepare()
            restorePosition(queue[start.coerceIn(0, queue.lastIndex)].id)
            c.play()
        }
    }

    /** Adds to the end of the queue, or plays at once when nothing is queued. */
    fun enqueue(t: Track) {
        tracks[t.id] = t
        withController { c -> if (c.mediaItemCount == 0) play(listOf(t)) else c.addMediaItem(itemOf(t)) }
    }

    /** Plays [t] right after the current one. */
    fun playNext(t: Track) {
        tracks[t.id] = t
        withController { c -> if (c.mediaItemCount == 0) play(listOf(t)) else c.addMediaItem(c.currentMediaItemIndex + 1, itemOf(t)) }
    }

    /** Puts [t] in place of the item [oldId] (if queued), at the same spot and position, still playing. */
    fun swap(oldId: String, t: Track) = withController { c ->
        val index = (0 until c.mediaItemCount).firstOrNull { c.getMediaItemAt(it).mediaId == oldId } ?: return@withController
        tracks[t.id] = t
        val current = index == c.currentMediaItemIndex
        val pos = c.currentPosition
        c.replaceMediaItem(index, itemOf(t))
        if (current) c.seekTo(index, pos)
    }

    fun toggle() = withController { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_ENDED) it.seekTo(0); it.play() } }
    fun pause() = controller?.pause()
    fun next() = withController { it.seekToNext() }
    fun previous() = withController { it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun skipTo(index: Int) = withController { if (index in 0 until it.mediaItemCount) it.seekToDefaultPosition(index) }
    fun removeAt(index: Int) = withController { if (index in 0 until it.mediaItemCount) it.removeMediaItem(index) }
    fun move(from: Int, to: Int) = withController { if (from in 0 until it.mediaItemCount && to in 0 until it.mediaItemCount) it.moveMediaItem(from, to) }
    fun setShuffle(on: Boolean) = withController { it.shuffleModeEnabled = on }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
    }
    fun setSpeed(speed: Float) = withController { it.setPlaybackSpeed(speed.coerceIn(0.5f, 2f)) }

    /**
     * Fully stops playback: saves the position, clears the queue, releases the controller and
     * stops the service (which releases the player). The next play reconnects from scratch.
     * Used by the mini-player's ×, which used to only hide the mini-player.
     */
    fun stop() {
        savePosition()
        keepSaving(false)
        StreamLinks.cancelAhead()
        generation++
        pending.clear()
        tracks.clear()
        val c = controller
        controller = null
        future = null
        c?.run { stop(); clearMediaItems(); release() }
        _now.value = null
        runCatching { context.stopService(Intent(context, PlaybackService::class.java)) }
    }

    /** The current position, read fresh (the state flow is updated on events, not every frame). */
    fun position(): Long = controller?.currentPosition ?: 0

    fun publish() {
        val c = controller ?: return run { _now.value = null }
        val item = c.currentMediaItem ?: return run { _now.value = null }
        val queue = (0 until c.mediaItemCount).mapNotNull { i -> c.getMediaItemAt(i).let { trackOf(it) } }
        val track = trackOf(item) ?: return
        val size = c.videoSize
        _now.value = NowPlaying(
            track, c.isPlaying, c.currentPosition.coerceAtLeast(0), c.duration.takeIf { it > 0 } ?: track.durationMs,
            c.currentMediaItemIndex, queue, c.shuffleModeEnabled, c.repeatMode, size.width, size.height,
        )
    }

    private fun trackOf(item: MediaItem): Track? = tracks[item.mediaId] ?: item.localConfiguration?.uri?.let { uri ->
        Track(item.mediaId, uri.toString(), item.mediaMetadata.title?.toString() ?: "", item.mediaMetadata.artist?.toString())
    }

    private fun itemOf(t: Track): MediaItem = MediaItem.Builder()
        .setMediaId(t.id)
        .setUri(t.uri.toUri())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(t.title)
                .setArtist(t.artist)
                .setAlbumTitle(t.album)
                .setArtworkUri(t.artwork?.let(Uri::parse))
                .setIsPlayable(true)
                .setMediaType(if (t.isVideo) MediaMetadata.MEDIA_TYPE_VIDEO else MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(Bundle().apply { putBoolean("video", t.isVideo) })
                .build()
        )
        .build()

    private fun savePosition() {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId ?: return
        val pos = c.currentPosition
        val dur = c.duration
        val book = Audiobooks.isBook(id)
        tracks[id]?.let { t ->
            // A stream that is still being saved has no lasting address; its saved file takes over.
            if (t.isVideo && !isWatch(id) && dur > 0 && prefs().resumePlayback) VideoPlaces.remember(context, t, pos, dur)
        }
        if (!book && !prefs().resumePlayback) return
        if (book) tracks[id]?.let { Audiobooks.remember(context, it, pos, dur, c.mediaItemCount) }
        positions.edit {
            // Near the end counts as finished: next time it starts from the top.
            if (dur > 0 && pos > dur - 10_000) remove(id) else if (pos > 5_000) putLong(id, pos)
        }
    }

    private fun restorePosition(id: String) {
        if (!Audiobooks.isBook(id) && !prefs().resumePlayback) return
        val pos = positions.getLong(id, 0)
        if (pos > 0) controller?.seekTo(pos)
    }

    /** Goes up at every [stop]: something being prepared before it must not start after it. */
    val stops: Int get() = generation

    private fun isWatch(id: String) = id.startsWith(WATCH)

    companion object {
        /** Marks a video watched from its stream while it is still being saved. */
        const val WATCH = "watch:"
        private const val SAVE_EVERY_MS = 15_000L
        private const val C_TIME_UNSET = androidx.media3.common.C.TIME_UNSET
    }
}
