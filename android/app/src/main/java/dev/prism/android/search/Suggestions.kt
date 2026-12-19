package dev.prism.android.search

import dev.prism.android.browser.MediaSniffer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Where a search field is: decides which sources suggest what. */
enum class SearchContext {
    /** The browser's address bar: websites, addresses and web searches (DuckDuckGo). */
    BROWSE,
    /** The Downloads link bar: links and YouTube searches. */
    DOWNLOADS,
    /** Get music: songs, artists, albums and playlists (YouTube Music). */
    MUSIC,
    /** The phone's own files and music: local only, never online. */
    LIBRARY,
}

/** What a suggestion is. Suggestions are guesses for the field, never search results. */
enum class SuggestionKind { RECENT, RECENT_URL, VISITED, BOOKMARK, LOCAL, ONLINE, URL }

data class Suggestion(val text: String, val kind: SuggestionKind, val detail: String = "") {
    /** What goes into the field when it is picked: a URL for pages, else the words. */
    val value: String get() = if (kind == SuggestionKind.VISITED || kind == SuggestionKind.BOOKMARK) detail.ifBlank { text } else text
}

/**
 * Suggestions while typing: on-phone sources (recent searches, pages visited, bookmarks, the
 * person's files and music) and, where the setting allows, the matching online service's own
 * suggestions. Online answers are cached for a few minutes; when the network fails, the
 * on-phone ones still come, and [Result.offline] says so.
 */
object Suggestions {
    data class Result(val items: List<Suggestion>, val offline: Boolean = false)

    private const val MAX = 8
    private const val CACHE_MS = 5 * 60_000L
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val cache = object : LinkedHashMap<String, Pair<Long, List<String>>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<String>>>) = size > 100
    }

    /**
     * Merges the sources for [query]: an address first when it looks like one, then recent and
     * on-phone matches, then online ones, without repeats (case ignored). [local] is what the
     * screen knows (song titles, file names...), [online] fetches the service's suggestions.
     * Blocks while [online] runs: call it from a background thread.
     */
    fun merge(
        query: String,
        recent: List<String>,
        local: List<Suggestion> = emptyList(),
        online: ((String) -> List<String>)? = null,
    ): Result {
        val q = query.trim()
        val out = ArrayList<Suggestion>()
        if (q.isNotEmpty() && looksLikeUrl(q)) out += Suggestion(q, SuggestionKind.URL)
        val r = recent.filter { q.isEmpty() || it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }
        out += r.take(if (q.isEmpty()) 5 else 3).map { Suggestion(it, if (looksLikeUrl(it)) SuggestionKind.RECENT_URL else SuggestionKind.RECENT) }
        if (q.isNotEmpty()) out += local.filter { it.text.contains(q, ignoreCase = true) || it.detail.contains(q, ignoreCase = true) }.take(4)
        var offline = false
        if (q.length >= 2 && online != null && !looksLikeUrl(q)) {
            val words = runCatching { cached(q, online) }.onFailure { offline = true }.getOrDefault(emptyList())
            out += words.map { Suggestion(it, SuggestionKind.ONLINE) }
        }
        return Result(out.distinctBy { it.value.lowercase().trimEnd('/') }.take(MAX + 2), offline)
    }

    private fun cached(q: String, online: (String) -> List<String>): List<String> {
        val key = "${online.hashCode()}|${q.lowercase()}"
        synchronized(cache) { cache[key]?.takeIf { System.currentTimeMillis() - it.first < CACHE_MS }?.let { return it.second } }
        val words = online(q).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX)
        synchronized(cache) { cache[key] = System.currentTimeMillis() to words }
        return words
    }

    const val ARTIST = "Artist"
    const val ALBUM = "Album"

    /**
     * The person's own music as suggestions: artists first, then albums, then songs ("Song · artist"),
     * each name once. [songs] are (title, artist, album).
     */
    fun music(songs: List<Triple<String, String, String>>): List<Suggestion> {
        val artists = songs.map { it.second }.filter { it.isNotBlank() && !it.equals("<unknown>", true) }.distinct()
        val albums = songs.map { it.third }.filter { it.isNotBlank() && !it.equals("<unknown>", true) }.distinct()
        return artists.map { Suggestion(it, SuggestionKind.LOCAL, ARTIST) } +
            albums.map { Suggestion(it, SuggestionKind.LOCAL, ALBUM) } +
            songs.map { (title, artist, _) -> Suggestion(title, SuggestionKind.LOCAL, if (artist.isBlank()) "Song" else "Song · $artist") }
    }

    fun looksLikeUrl(text: String): Boolean {
        val t = text.trim()
        if (' ' in t) return false
        if (t.startsWith("http://", true) || t.startsWith("https://", true)) return true
        return MediaSniffer.toUrl(t)?.let { !it.startsWith("https://duckduckgo.com/?q=") } == true
    }

    // ---- Online sources -----------------------------------------------------------------

    /** DuckDuckGo's suggestions: the browser searches there, so typing goes to the same place. */
    fun duckDuckGo(q: String): List<String> = parseOpenSearch(get("https://duckduckgo.com/ac/?type=list&q=" + enc(q)))

    /** YouTube's search suggestions, for the link bar (which searches YouTube). */
    fun youTube(q: String): List<String> =
        parseOpenSearch(get("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&ie=utf-8&oe=utf-8&q=" + enc(q)))

    /** YouTube Music's own suggestions, for Get music. */
    fun youTubeMusic(q: String): List<String> = dev.prism.android.music.YtMusic.suggestions(q)

    /** ["query", ["one", "two", ...], ...]: the OpenSearch shape DuckDuckGo and Google answer with. */
    internal fun parseOpenSearch(body: String): List<String> {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonArray ?: return emptyList()
        return (root.getOrNull(1) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }

    private fun enc(q: String) = URLEncoder.encode(q.take(120), "UTF-8")

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 4_000; c.readTimeout = 4_000
            c.setRequestProperty("User-Agent", dev.prism.android.engine.PageExtractor.DESKTOP_UA)
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

}
