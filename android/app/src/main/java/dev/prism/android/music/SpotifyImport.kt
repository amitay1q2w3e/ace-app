package dev.prism.android.music

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Opens a public Spotify playlist, album or song from its link, without an account: only the song
 * names are read, from the small player page Spotify offers for showing on other sites. Each song is
 * then found on YouTube Music. Nothing is downloaded from Spotify.
 */
object SpotifyImport {
    data class Wanted(val title: String, val artist: String, val durationSec: Int)
    data class Source(val name: String, val by: String, val cover: String, val songs: List<Wanted>)

    /** Spotify's player page lists at most this many songs. */
    const val LIMIT = 100
    private const val PREFIX = "spotify:"
    private const val MAX_PAGE = 4 * 1024 * 1024
    private val LINK = Regex("""(?:https?://)?open\.spotify\.com/(?:intl-[a-z-]+/)?(?:embed/)?(playlist|album|track)/([A-Za-z0-9]{22})""", RegexOption.IGNORE_CASE)
    private val URI = Regex("""spotify:(playlist|album|track):([A-Za-z0-9]{22})""")

    /** "spotify:playlist:ID" for a Spotify link or address, or null. */
    fun idOf(text: String): String? =
        (LINK.find(text) ?: URI.find(text))?.let { PREFIX + it.groupValues[1].lowercase() + ":" + it.groupValues[2] }

    /** Every Spotify link in [text], each once. */
    fun idsOf(text: String): List<String> = (LINK.findAll(text) + URI.findAll(text)).sortedBy { it.range.first }
        .map { PREFIX + it.groupValues[1].lowercase() + ":" + it.groupValues[2] }.distinct().toList()

    fun isId(id: String) = id.startsWith(PREFIX)

    /** Spotify's short share links (spotify.link/…), which some phones copy in place of the full link. */
    private val SHORT = Regex("""(?:https?://)?(?:spotify\.link|spotify\.app\.link)/[A-Za-z0-9_-]+""", RegexOption.IGNORE_CASE)

    /** True when [text] has a short Spotify link and no full one. */
    fun hasShort(text: String) = SHORT.containsMatchIn(text) && idsOf(text).isEmpty()

    /**
     * [text] with each short Spotify link replaced by the full link it opens. Blocks (it asks Spotify);
     * a link that can't be opened stays as it was.
     */
    fun expand(text: String): String = SHORT.replace(text) { m -> runCatching { follow(m.value) }.getOrNull() ?: m.value }

    private fun follow(short: String): String? {
        var url = if ("://" in short) short else "https://$short"
        repeat(6) {
            if (LINK.containsMatchIn(url)) return LINK.find(url)!!.value
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 10_000; c.readTimeout = 15_000
                c.setRequestProperty("User-Agent", "curl/8.5.0") // a browser gets a page with a script in place of the redirect
                val to = c.getHeaderField("Location")
                if (c.responseCode in 300..399 && to != null) { url = URL(URL(url), to).toString(); return@repeat }
                if (c.responseCode !in 200..299) return null
                val page = c.inputStream.use { i ->
                    val out = java.io.ByteArrayOutputStream(); val b = ByteArray(16 * 1024)
                    while (out.size() < 512 * 1024) { val n = i.read(b); if (n < 0) break; out.write(b, 0, n) }
                    out.toString("UTF-8")
                }
                return LINK.find(page.replace("\\/", "/"))?.value
            } finally {
                c.disconnect()
            }
        }
        return LINK.find(url)?.value
    }

    /** Songs found on YouTube Music, in the list's order, and the ones that weren't. [offline]: some couldn't be looked up. */
    data class Matched(val found: List<MusicItem>, val missing: List<Wanted>, val offline: Boolean)

    /** Reads the names behind a link. Blocks. */
    fun read(id: String): Source {
        val (_, type, key) = id.split(':')
        return parse(get("https://open.spotify.com/embed/$type/$key"))
    }

    /** Finds each song on YouTube Music, four at a time. Blocks; an interrupt stops it. */
    fun match(songs: List<Wanted>, progress: (Int, Int) -> Unit = { _, _ -> }): Matched {
        val pool = Executors.newFixedThreadPool(4)
        val failed = AtomicInteger()
        try {
            val done = AtomicInteger()
            val got = songs.map { w ->
                pool.submit<MusicItem?> {
                    val look = { YtMusic.search("${w.title} ${w.artist}", MusicKind.SONG) }
                    runCatching(look).recoverCatching { Thread.sleep(1_500); look() } // one slow answer shouldn't lose a song
                        .onFailure { failed.incrementAndGet() }.getOrNull()?.let { pick(w, it) }.also { progress(done.incrementAndGet(), songs.size) }
                }
            }.map { it.get() }
            return Matched(got.filterNotNull().distinctBy { it.id }, songs.filterIndexed { i, _ -> got[i] == null }, failed.get() > 0)
        } finally {
            pool.shutdownNow()
        }
    }

    /** The playlist with each song matched on YouTube Music. Blocks; an interrupt stops it. [progress] gets the songs done and the total. */
    fun open(id: String, progress: (Int, Int) -> Unit = { _, _ -> }): MusicPage {
        val src = read(id)
        val m = match(src.songs, progress)
        if (m.found.isEmpty()) throw IOException(if (m.offline) "YouTube Music couldn't be reached" else "None of these songs were found")
        val note = if (src.songs.size >= LIMIT) "Spotify shows only the first $LIMIT songs" else src.by
        return MusicPage(
            MusicKind.PLAYLIST, src.name, listOf(note, "${m.found.size} of ${src.songs.size} found").filter { it.isNotBlank() }.joinToString(" · "),
            cover = src.cover, tracks = m.found,
        )
    }

    private val DATA = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    internal fun parse(html: String): Source {
        val body = DATA.find(html)?.groupValues?.get(1) ?: throw IOException("Spotify's page couldn't be read")
        var o: JsonObject? = runCatching { Json.parseToJsonElement(body) as JsonObject }.getOrNull()
        for (k in listOf("props", "pageProps", "state", "data", "entity")) o = o?.get(k) as? JsonObject
        val e = o ?: throw IOException("This Spotify link isn't public, or it no longer exists")
        val list = (e["trackList"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        val songs = if (list.isNotEmpty()) list.map { Wanted(it.s("title"), it.s("subtitle"), it.sec()) }
            else listOf(Wanted(e.s("title").ifBlank { e.s("name") }, (e["artists"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().joinToString(", ") { it.s("name") }, e.sec()))
        val good = songs.map { it.copy(title = tidy(it.title), artist = tidy(it.artist)) }.filter { it.title.isNotBlank() }
        if (good.isEmpty()) throw IOException("There are no songs behind this link")
        val cover = ((e["coverArt"] as? JsonObject)?.get("sources") as? JsonArray)?.filterIsInstance<JsonObject>()?.firstOrNull()?.s("url").orEmpty()
        return Source(e.s("name").ifBlank { e.s("title") }, tidy(e.s("subtitle")), cover.takeIf { it.startsWith("https://") }.orEmpty(), good.take(LIMIT))
    }

    /** The result that is really this song: same title and artist, or same title and length. Null when unsure. */
    internal fun pick(w: Wanted, results: List<MusicItem>): MusicItem? {
        val title = key(w.title)
        val artists = w.artist.split(',', '&', ';').map(::key).filter { it.isNotEmpty() }
        fun off(m: MusicItem) = if (w.durationSec > 0 && m.durationSec > 0) abs(m.durationSec - w.durationSec) else 0
        return results.take(10).filter { m ->
            val t = key(m.title)
            val a = key(m.artist)
            val sameTitle = t == title || (minOf(t.length, title.length) >= 4 && (t.startsWith(title) || title.startsWith(t)))
            val sameArtist = artists.any { it in a || (a.length >= 3 && a in it) }
            sameTitle && (sameArtist && off(m) <= 25 || !sameArtist && w.durationSec > 0 && m.durationSec > 0 && off(m) <= 2)
        }.minByOrNull { m -> off(m) + if (key(m.title) == title) 0 else 10 }
    }

    /** Letters and digits only, without "(feat. …)" and " - Remastered", so small differences don't matter. */
    internal fun key(s: String): String {
        val base = s.lowercase().replace(Regex("""\s*[(\[].*?[)\]]"""), "").substringBefore(" - ")
        return java.text.Normalizer.normalize(base.ifBlank { s.lowercase() }, java.text.Normalizer.Form.NFKD).filter { it.isLetterOrDigit() }
    }

    private fun tidy(s: String) = s.replace('\u00a0', ' ').trim()
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.sec() = (((this["duration"] as? JsonPrimitive)?.longOrNull ?: 0L) / 1000).toInt()

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
            if (c.responseCode == 404) throw IOException("This Spotify link isn't public, or it no longer exists")
            if (c.responseCode !in 200..299) throw IOException("Spotify answered ${c.responseCode}")
            val out = java.io.ByteArrayOutputStream()
            c.inputStream.use { i -> val b = ByteArray(16 * 1024); while (true) { val n = i.read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > MAX_PAGE) throw IOException("Spotify's page couldn't be read") } }
            return out.toString("UTF-8")
        } finally {
            c.disconnect()
        }
    }
}
