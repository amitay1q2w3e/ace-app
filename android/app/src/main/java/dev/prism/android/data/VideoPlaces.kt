package dev.prism.android.data

import android.content.Context
import androidx.core.content.edit
import dev.prism.android.playback.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Where the person stopped in a video. */
@Serializable
data class VideoPlace(
    val id: String, val uri: String, val title: String, val artist: String? = null, val artwork: String? = null,
    val positionMs: Long, val durationMs: Long, val at: Long,
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    fun track() = Track(id, uri, title, artist, artwork = artwork, isVideo = true, durationMs = durationMs)
}

/** [places]: started, the last one first. [watched]: seen to the end, and when. [kept]: never deleted by the size limit. */
@Serializable
data class VideoMemory(val places: List<VideoPlace> = emptyList(), val watched: Map<String, Long> = emptyMap(), val kept: Set<String> = emptySet()) {

    fun at(p: VideoPlace): VideoMemory {
        val others = places.filterNot { it.id == p.id }
        val over = p.durationMs > 0 && p.positionMs > p.durationMs - minOf(END_MS, p.durationMs / 20)
        return when {
            over -> finished(p.id, p.at)
            // Watching it again: it is not a "watched" video until it ends once more.
            p.positionMs <= START_MS -> this
            p.durationMs < SHORT_MS -> copy(places = others, watched = watched - p.id)
            else -> copy(places = (listOf(p) + others).take(30), watched = watched - p.id)
        }
    }

    fun finished(id: String, now: Long) = copy(places = places.filterNot { it.id == id }, watched = watched + (id to now))
    fun without(id: String) = copy(places = places.filterNot { it.id == id }, watched = watched - id, kept = kept - id)

    companion object {
        const val START_MS = 5_000L
        const val END_MS = 10_000L
        /** Shorter clips are not offered under "Continue watching". */
        const val SHORT_MS = 120_000L
    }
}

/** The videos' memory, on this phone only. */
object VideoPlaces {
    private val json = Json { ignoreUnknownKeys = true }
    private var state: MutableStateFlow<VideoMemory>? = null

    @Synchronized
    fun flow(context: Context): StateFlow<VideoMemory> = mutable(context)

    private fun mutable(context: Context) = state ?: MutableStateFlow(
        runCatching { json.decodeFromString<VideoMemory>(sp(context).getString("memory", "{}")!!) }.getOrDefault(VideoMemory()),
    ).also { state = it }

    fun remember(context: Context, t: Track, positionMs: Long, durationMs: Long) = change(context) {
        it.at(VideoPlace(t.id, t.uri, t.title, t.artist, t.artwork, positionMs, durationMs, System.currentTimeMillis()))
    }
    fun finished(context: Context, id: String) = change(context) { it.finished(id, System.currentTimeMillis()) }
    fun hide(context: Context, id: String) = change(context) { m -> m.copy(places = m.places.filterNot { it.id == id }) }
    fun keep(context: Context, id: String, on: Boolean) = change(context) { it.copy(kept = if (on) it.kept + id else it.kept - id) }
    fun forget(context: Context, id: String) = change(context) { it.without(id) }

    @Synchronized
    private fun change(context: Context, how: (VideoMemory) -> VideoMemory) {
        val f = mutable(context)
        val new = how(f.value)
        if (new == f.value) return
        f.value = new
        sp(context).edit { putString("memory", json.encodeToString(new)) }
    }

    private fun sp(context: Context) = context.applicationContext.getSharedPreferences("ace_videos", Context.MODE_PRIVATE)
}
