package dev.prism.android.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Calendar

/** What was played in one year: plays per song ("title\u0001artist") and per artist. */
@Serializable
data class YearStats(val plays: Int = 0, val songs: Map<String, Int> = emptyMap(), val artists: Map<String, Int> = emptyMap()) {
    fun topSongs(n: Int = 5): List<Pair<String, String>> =
        songs.entries.sortedByDescending { it.value }.take(n).map { it.key.substringBefore(SEP) to it.key.substringAfter(SEP, "") }
    fun topArtists(n: Int = 5): List<String> = artists.entries.sortedByDescending { it.value }.take(n).map { it.key }

    companion object { const val SEP = '\u0001' }
}

/** Listening statistics, by year, kept on the phone only. Fed each time a song starts. */
object ListeningStats {
    private const val FILE = "ace_stats"
    private const val KEY = "years"
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile private var state: MutableStateFlow<Map<String, YearStats>>? = null

    fun flow(context: Context): StateFlow<Map<String, YearStats>> = state(context).asStateFlow()

    fun year(): String = Calendar.getInstance().get(Calendar.YEAR).toString()

    fun record(context: Context, title: String, artist: String?, isVideo: Boolean) {
        if (isVideo || title.isBlank()) return
        val s = state(context)
        val next = add(s.value, year(), title, artist)
        s.value = next
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, json.encodeToString(next)).apply()
    }

    fun clear(context: Context) {
        state(context).value = emptyMap()
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply()
    }

    internal fun add(all: Map<String, YearStats>, year: String, title: String, artist: String?): Map<String, YearStats> {
        val y = all[year] ?: YearStats()
        val a = artist?.trim()?.removeSuffix(" - Topic").orEmpty().takeUnless { it.isBlank() || it.equals("<unknown>", true) }
        val key = title.trim() + YearStats.SEP + a.orEmpty()
        val songs = (y.songs + (key to ((y.songs[key] ?: 0) + 1))).let { m -> if (m.size > 2000) m.entries.sortedByDescending { it.value }.take(1500).associate { it.toPair() } else m }
        val artists = if (a == null) y.artists else y.artists + (a to ((y.artists[a] ?: 0) + 1))
        return all + (year to YearStats(y.plays + 1, songs, artists))
    }

    private fun state(context: Context) = state ?: synchronized(this) {
        state ?: MutableStateFlow(load(context)).also { state = it }
    }

    private fun load(context: Context): Map<String, YearStats> = runCatching {
        json.decodeFromString<Map<String, YearStats>>(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: "{}")
    }.getOrDefault(emptyMap())
}
