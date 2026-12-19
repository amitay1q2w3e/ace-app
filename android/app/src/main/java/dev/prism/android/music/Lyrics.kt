package dev.prism.android.music

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A song's words: lines with times when known (karaoke style), else plain text. */
data class Lyrics(val lines: List<Line>, val plain: String, val instrumental: Boolean = false) {
    data class Line(val timeMs: Long, val text: String)
    val synced: Boolean get() = lines.isNotEmpty()

    /** The line playing at [positionMs], or -1 before the first. */
    fun lineAt(positionMs: Long): Int {
        var i = -1
        for ((n, l) in lines.withIndex()) if (l.timeMs <= positionMs) i = n else break
        return i
    }
}

/**
 * Lyrics from LRCLIB (lrclib.net), a free and open lyrics database with no account or key.
 * Only the song's title, artist, album and length are sent, and only when the person opens Lyrics.
 */
object LyricsSource {
    private const val BASE = "https://lrclib.net/api/"
    private const val UA = "Ace (https://github.com/amitay1q2w3e/ace-app)"
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = object : LinkedHashMap<String, Lyrics?>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Lyrics?>) = size > 40
    }

    /** The lyrics, or null when LRCLIB has none. Throws IOException when it can't be reached. */
    fun find(title: String, artist: String?, album: String?, durationSec: Int): Lyrics? {
        val (t, a) = clean(title, artist)
        val key = "$t|$a|$durationSec".lowercase()
        synchronized(cache) { if (cache.containsKey(key)) return cache[key] }
        val exact = if (a.isNotBlank()) {
            val q = buildString {
                append("get?track_name=").append(enc(t)).append("&artist_name=").append(enc(a))
                if (!album.isNullOrBlank() && !album.equals("<unknown>", true)) append("&album_name=").append(enc(album))
                if (durationSec > 0) append("&duration=").append(durationSec)
            }
            get(q)?.let { parse(json.parseToJsonElement(it) as JsonObject) }
        } else null
        val found = exact ?: get("search?q=" + enc("$a $t".trim()))?.let { body ->
            (json.parseToJsonElement(body) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
                .sortedBy { o -> durationSec.takeIf { it > 0 }?.let { kotlin.math.abs((o["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0) - it) } ?: 0.0 }
                .firstNotNullOfOrNull(::parse)
        }
        synchronized(cache) { cache[key] = found }
        return found
    }

    internal fun parse(o: JsonObject): Lyrics? {
        val instrumental = o["instrumental"]?.jsonPrimitive?.booleanOrNull == true
        val synced = o["syncedLyrics"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val plain = o["plainLyrics"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val lines = parseLrc(synced)
        if (!instrumental && lines.isEmpty() && plain.isBlank()) return null
        return Lyrics(lines, plain.ifBlank { lines.joinToString("\n") { it.text } }, instrumental)
    }

    private val TIME = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    /** "[01:02.50]words" lines, in time order; a line with several times is repeated. */
    internal fun parseLrc(text: String): List<Lyrics.Line> = text.lineSequence().flatMap { raw ->
        val times = TIME.findAll(raw).toList()
        if (times.isEmpty()) return@flatMap emptySequence()
        val words = raw.substring(times.last().range.last + 1).trim()
        times.asSequence().map { m ->
            val frac = m.groupValues[3]
            val ms = when (frac.length) { 0 -> 0; 1 -> frac.toInt() * 100; 2 -> frac.toInt() * 10; else -> frac.take(3).toInt() }
            Lyrics.Line(m.groupValues[1].toLong() * 60_000 + m.groupValues[2].toLong() * 1000 + ms, words)
        }
    }.sortedBy { it.timeMs }.toList()

    private val NOISE = Regex("""\s*[(\[][^)\]]*(official|video|audio|lyric|visuali[sz]er|hd|hq|4k|remaster|explicit|clean)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

    /** Title and artist without "(Official Video)" and the like; "Artist - Title" split when no artist is known. */
    internal fun clean(title: String, artist: String?): Pair<String, String> {
        var t = NOISE.replace(title, "").trim()
        var a = artist.orEmpty().trim().removeSuffix(" - Topic").let { if (it.equals("<unknown>", true) || it.equals("Unknown artist", true)) "" else it }
        if (" - " in t && (a.isEmpty() || t.startsWith("$a - ", ignoreCase = true))) {
            val left = t.substringBefore(" - ").trim()
            t = t.substringAfter(" - ").trim()
            if (a.isEmpty()) a = left
        }
        return t to a
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun get(query: String): String? {
        val c = URL(BASE + query).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000; c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", UA)
            return when (c.responseCode) {
                in 200..299 -> c.inputStream.bufferedReader().use { it.readText() }
                404 -> null
                else -> throw IOException("Lyrics service answered ${c.responseCode}")
            }
        } finally {
            c.disconnect()
        }
    }
}
