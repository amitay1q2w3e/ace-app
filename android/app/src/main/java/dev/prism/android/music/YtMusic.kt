package dev.prism.android.music

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** What a YouTube Music result is. */
enum class MusicKind(val label: String, val params: String) {
    SONG("Songs", "EgWKAQIIAWoKEAoQAxAEEAkQBQ%3D%3D"),
    ALBUM("Albums", "EgWKAQIYAWoKEAoQAxAEEAkQBQ%3D%3D"),
    ARTIST("Artists", "EgWKAQIgAWoKEAoQAxAEEAkQBQ%3D%3D"),
    PLAYLIST("Playlists", "EgeKAQQoAEABagoQChADEAQQCRAF"),
}

/** A song, album, artist or playlist, with what the file's tags need. [id] is a video id for songs, else a browse id. */
data class MusicItem(
    val kind: MusicKind,
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val albumId: String = "",
    val year: String = "",
    val durationSec: Int = 0,
    val cover: String = "",
    val trackNo: Int = 0,
) {
    val url: String get() = when (kind) {
        MusicKind.SONG -> "https://music.youtube.com/watch?v=$id"
        MusicKind.PLAYLIST -> "https://music.youtube.com/playlist?list=${id.removePrefix("VL")}"
        else -> "https://music.youtube.com/browse/$id"
    }
}

/** An album, playlist or artist page: its songs, and for an artist their albums and singles. */
data class MusicPage(
    val kind: MusicKind,
    val title: String,
    val artist: String = "",
    val year: String = "",
    val cover: String = "",
    val tracks: List<MusicItem> = emptyList(),
    val albums: List<MusicItem> = emptyList(),
    val singles: List<MusicItem> = emptyList(),
    /** For an artist: the browse ids behind "Top songs", "Albums" and "Singles" that list all of them. */
    val allSongs: String = "",
    val allAlbums: Browse? = null,
    val allSingles: Browse? = null,
)

/** A browse id and its params: one YouTube Music page. */
data class Browse(val id: String, val params: String = "")

/**
 * A search that hands out [n] results at a time, never the same one twice, reading YouTube Music's
 * next pages as needed. The next batch is read ahead in the background, so "more" is instant.
 */
class MusicSearch(val query: String, val kind: MusicKind) {
    private val seen = HashSet<String>()
    private val buffer = ArrayList<MusicItem>()
    private var token: String? = null
    private var started = false

    /** The next [n] results; [partial] gets the first ones as soon as they arrive. */
    @Synchronized
    fun next(n: Int = BATCH, partial: (List<MusicItem>) -> Unit = {}): List<MusicItem> {
        fill(n) { if (buffer.size < n) partial(buffer.toList()) }
        val out = buffer.take(n)
        buffer.subList(0, out.size).clear()
        return out
    }

    /** Reads ahead so the next [n] are ready. A failure here is ignored: "more" tries again. */
    @Synchronized
    fun prefetch(n: Int = BATCH) {
        runCatching { fill(n) {} }
    }

    /** Whether "more" can bring anything. */
    val hasMore: Boolean @Synchronized get() = buffer.isNotEmpty() || canRead

    private val canRead get() = !started || token != null

    private fun fill(n: Int, after: () -> Unit) {
        var reads = 0
        while (buffer.size < n && canRead && reads++ < 5) {
            // The first page failing is an error; a later one keeps what was found.
            if (!started || buffer.isEmpty()) read() else if (runCatching { read() }.isFailure) break
            after()
        }
    }

    private fun read() {
        val root = if (!started) YtMusic.searchPage(query, kind) else YtMusic.searchMore(token ?: return)
        started = true
        val fresh = YtMusic.parseSearch(root, kind).filter { seen.add(it.id) }
        buffer += fresh
        // A page with nothing new ends the search.
        token = YtMusic.nextToken(root)?.takeIf { fresh.isNotEmpty() }
    }

    companion object { const val BATCH = 30 }
}

/**
 * Reads YouTube Music's own web API (no account, no key) for search, albums, artists and playlists,
 * the way spotDL finds songs. Only the lists and tags come from here; the sound is downloaded by yt-dlp.
 * Blocks: call it from a background thread.
 */
object YtMusic {
    private const val BASE = "https://music.youtube.com/youtubei/v1/"
    private const val CLIENT_VERSION = "1.20241211.07.00"
    private const val MAX_PLAYLIST = 500
    private val json = Json { ignoreUnknownKeys = true }

    fun search(query: String, kind: MusicKind): List<MusicItem> = parseSearch(searchPage(query, kind), kind)

    internal fun searchPage(query: String, kind: MusicKind): JsonObject =
        request("search") { put("query", query.trim().take(150)); put("params", java.net.URLDecoder.decode(kind.params, "UTF-8")) }

    internal fun searchMore(token: String): JsonObject {
        val t = java.net.URLEncoder.encode(token, "UTF-8")
        return request("search?ctoken=$t&continuation=$t&type=next") {}
    }

    internal fun nextToken(root: JsonObject): String? = continuation(root)

    /** Every album (or single) of an artist, from the "Albums" list's own page; falls back to [shown]. */
    fun allOf(more: Browse?, shown: List<MusicItem>, artist: String): List<MusicItem> {
        if (more == null) return shown
        val root = runCatching { request("browse") { put("browseId", more.id); if (more.params.isNotEmpty()) put("params", java.net.URLDecoder.decode(more.params, "UTF-8")) } }
            .getOrNull() ?: return shown
        val list = parseGrid(root, artist)
        return list.ifEmpty { shown }
    }

    /** Opens many albums at once (4 at a time), in their order; an album that fails is left out. */
    fun albums(list: List<MusicItem>, progress: (Int) -> Unit = {}): List<MusicPage> {
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val done = java.util.concurrent.atomic.AtomicInteger()
            val futures = list.map { a -> pool.submit<MusicPage?> { runCatching { album(a.id) }.getOrNull().also { progress(done.incrementAndGet()) } } }
            return futures.mapNotNull { runCatching { it.get() }.getOrNull() }.filter { it.tracks.isNotEmpty() }
        } finally {
            pool.shutdownNow()
        }
    }

    fun album(browseId: String): MusicPage = parseAlbum(request("browse") { put("browseId", browseId) })

    fun artist(browseId: String): MusicPage = parseArtist(request("browse") { put("browseId", browseId) })

    fun playlist(browseId: String): MusicPage {
        val id = if (browseId.startsWith("VL")) browseId else "VL$browseId"
        var root = request("browse") { put("browseId", id) }
        val first = parsePlaylist(root)
        val tracks = first.tracks.toMutableList()
        // Long playlists come in pages of 100.
        var pages = 0
        while (tracks.size < MAX_PLAYLIST && pages++ < 5) {
            val token = continuation(root) ?: break
            // A later page failing keeps the songs already found.
            root = runCatching { request("browse?ctoken=$token&continuation=$token&type=next") {} }.getOrNull() ?: break
            val more = items(root).mapNotNull { item(it, MusicKind.SONG) }.filter { it.kind == MusicKind.SONG }
            if (more.isEmpty()) break
            tracks += more
        }
        return first.copy(tracks = tracks.take(MAX_PLAYLIST))
    }

    /** A row on the music home: a title and its albums, playlists or artists. */
    data class Shelf(val title: String, val items: List<MusicItem>)

    /** The music home: YouTube Music's own rows (hits, moods...) and this week's new albums. */
    fun home(): List<Shelf> {
        val rows = parseShelves(request("browse") { put("browseId", "FEmusic_home") })
        val fresh = runCatching { parseShelves(request("browse") { put("browseId", "FEmusic_new_releases_albums") }, "New releases") }.getOrDefault(emptyList())
        return (fresh + rows).filter { it.items.isNotEmpty() }
    }

    /** Carousel rows below [root]; a plain grid becomes one row called [gridTitle]. */
    internal fun parseShelves(root: JsonObject, gridTitle: String? = null): List<Shelf> {
        val carousels = all(root, "musicCarouselShelfRenderer").filterIsInstance<JsonObject>().mapNotNull { c ->
            val title = text((first(c, "musicCarouselShelfBasicHeaderRenderer") as? JsonObject)?.get("title")).ifBlank { return@mapNotNull null }
            Shelf(title, shelfItems(c))
        }
        if (carousels.isNotEmpty() || gridTitle == null) return carousels
        return listOf(Shelf(gridTitle, shelfItems(root).take(30)))
    }

    private val KIND_WORDS = setOf("album", "single", "ep", "playlist", "artist", "•")

    private fun shelfItems(root: JsonElement): List<MusicItem> =
        all(root, "musicTwoRowItemRenderer").filterIsInstance<JsonObject>().mapNotNull { el ->
            val sub = runs(el["subtitle"]).map { it.text.trim() }.filter { it.isNotEmpty() && it.lowercase() !in KIND_WORDS && !YEAR.matches(it) }
            twoRow(el, sub.firstOrNull().orEmpty())
        }.distinctBy { it.id }

    /** What YouTube Music suggests while typing [input] (words only). */
    fun suggestions(input: String): List<String> =
        parseSuggestions(fetch("music/get_search_suggestions", buildJsonObject {
            putJsonObject("context") { putJsonObject("client") { put("clientName", "WEB_REMIX"); put("clientVersion", CLIENT_VERSION); put("hl", "en") } }
            put("input", input.trim().take(120))
        }.toString()))

    internal fun parseSuggestions(root: JsonObject): List<String> =
        all(root, "searchSuggestionRenderer").filterIsInstance<JsonObject>().map { text(it["suggestion"]) }.filter { it.isNotBlank() }

    /** A YouTube Music link pasted into search: the album, playlist or artist it points to. */
    fun pageIdOf(url: String): Pair<MusicKind, String>? {
        val u = runCatching { URL(url.trim()) }.getOrNull() ?: return null
        if (u.host != "music.youtube.com" && u.host != "www.youtube.com" && u.host != "youtube.com") return null
        val list = u.query?.split('&')?.firstOrNull { it.startsWith("list=") }?.substringAfter('=')
        val path = u.path.trimEnd('/')
        return when {
            path.startsWith("/browse/MPRE") -> MusicKind.ALBUM to path.substringAfterLast('/')
            path.startsWith("/channel/") -> MusicKind.ARTIST to path.substringAfterLast('/')
            path == "/playlist" && list != null -> MusicKind.PLAYLIST to list
            else -> null
        }
    }

    // ---- Network ------------------------------------------------------------------------

    /** Recent answers, so going back, opening a page again or "more" doesn't wait on the network. */
    private val cache = object : LinkedHashMap<String, Pair<Long, JsonObject>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, JsonObject>>) = size > 60
    }
    private const val CACHE_MS = 15 * 60_000L

    private fun request(endpoint: String, fill: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): JsonObject {
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB_REMIX"); put("clientVersion", CLIENT_VERSION)
                    put("hl", "en"); put("gl", java.util.Locale.getDefault().country.ifBlank { "US" })
                }
            }
            fill()
        }.toString()
        val key = endpoint + payload
        synchronized(cache) { cache[key]?.takeIf { System.currentTimeMillis() - it.first < CACHE_MS }?.let { return it.second } }
        return fetch(endpoint, payload).also { synchronized(cache) { cache[key] = System.currentTimeMillis() to it } }
    }

    private fun fetch(endpoint: String, payload: String): JsonObject {
        val sep = if ('?' in endpoint) '&' else '?'
        val c = URL("$BASE$endpoint${sep}prettyPrint=false").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 8_000; c.readTimeout = 15_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Origin", "https://music.youtube.com")
            c.setRequestProperty("User-Agent", dev.prism.android.engine.PageExtractor.DESKTOP_UA)
            c.outputStream.use { it.write(payload.toByteArray()) }
            if (c.responseCode !in 200..299) throw IOException("YouTube Music answered ${c.responseCode}")
            return json.parseToJsonElement(c.inputStream.bufferedReader().use { it.readText() }) as JsonObject
        } finally {
            c.disconnect()
        }
    }

    // ---- Parsing (internal for tests) ----------------------------------------------------

    internal fun parseSearch(root: JsonObject, kind: MusicKind): List<MusicItem> =
        items(root).mapNotNull { item(it, kind) }.filter { it.kind == kind }.distinctBy { it.id }

    internal fun parseAlbum(root: JsonObject): MusicPage {
        val h = first(root, "musicResponsiveHeaderRenderer") as? JsonObject
        val title = h?.let { text(it["title"]) }.orEmpty()
        val artist = h?.let { text(it["straplineTextOne"]) }.orEmpty()
        val year = h?.let { runs(it["subtitle"]).map { r -> r.text }.firstOrNull { t -> YEAR.matches(t) } }.orEmpty()
        val cover = h?.let { cover(it) }.orEmpty()
        val tracks = items(root).mapNotNull { item(it, MusicKind.SONG) }.filter { it.kind == MusicKind.SONG }
            .mapIndexed { i, t ->
                t.copy(
                    artist = t.artist.ifBlank { artist }, album = title, year = t.year.ifBlank { year },
                    cover = cover.ifBlank { t.cover }, trackNo = if (t.trackNo > 0) t.trackNo else i + 1,
                )
            }
        return MusicPage(MusicKind.ALBUM, title, artist, year, cover, tracks)
    }

    internal fun parsePlaylist(root: JsonObject): MusicPage {
        val h = first(root, "musicResponsiveHeaderRenderer") as? JsonObject
        val title = h?.let { text(it["title"]) }.orEmpty()
        val owner = h?.let { text(it["straplineTextOne"]) }.orEmpty()
        val tracks = items(root).mapNotNull { item(it, MusicKind.SONG) }.filter { it.kind == MusicKind.SONG }
        return MusicPage(MusicKind.PLAYLIST, title, owner, "", h?.let { cover(it) }.orEmpty(), tracks)
    }

    internal fun parseArtist(root: JsonObject): MusicPage {
        val h = first(root, "musicImmersiveHeaderRenderer") as? JsonObject ?: first(root, "musicVisualHeaderRenderer") as? JsonObject
        val name = h?.let { text(it["title"]) }.orEmpty()
        val shelf = all(root, "musicShelfRenderer").firstOrNull() as? JsonObject
        val songs = shelf?.let { items(it) }.orEmpty().mapNotNull { item(it, MusicKind.SONG) }.filter { it.kind == MusicKind.SONG }
        val allSongs = shelf?.let { s -> browseOf(s["bottomEndpoint"]) ?: runs(s["title"]).firstNotNullOfOrNull { r -> r.browseId } }
            ?.takeIf { it.startsWith("VL") }.orEmpty()
        var albums = emptyList<MusicItem>()
        var singles = emptyList<MusicItem>()
        var allAlbums: Browse? = null
        var allSingles: Browse? = null
        for (c in all(root, "musicCarouselShelfRenderer").filterIsInstance<JsonObject>()) {
            val header = (c["header"] as? JsonObject)?.get("musicCarouselShelfBasicHeaderRenderer") as? JsonObject
            val head = text(header?.get("title"))
            val list = all(c, "musicTwoRowItemRenderer").filterIsInstance<JsonObject>().mapNotNull { twoRow(it, name) }.filter { it.kind == MusicKind.ALBUM }
            val more = header?.let { moreOf(it) }?.takeIf { it.id.startsWith("MPAD") }
            when {
                head.equals("Albums", true) -> { albums = list; allAlbums = more }
                head.startsWith("Singles", true) -> { singles = list; allSingles = more }
            }
        }
        return MusicPage(MusicKind.ARTIST, name, name, "", h?.let { cover(it) }.orEmpty(), songs, albums, singles, allSongs, allAlbums, allSingles)
    }

    /** The albums on an artist's "Albums" or "Singles" page. */
    internal fun parseGrid(root: JsonObject, artist: String): List<MusicItem> =
        all(root, "musicTwoRowItemRenderer").filterIsInstance<JsonObject>().mapNotNull { twoRow(it, artist) }
            .filter { it.kind == MusicKind.ALBUM }.distinctBy { it.id }

    private fun browseOf(el: JsonElement?): String? =
        ((el as? JsonObject)?.get("browseEndpoint") as? JsonObject)?.let { str(it, "browseId") }

    private fun moreOf(header: JsonObject): Browse? {
        val nav = (((header["moreContentButton"] as? JsonObject)?.get("buttonRenderer") as? JsonObject)?.get("navigationEndpoint") as? JsonObject)
            ?.get("browseEndpoint") as? JsonObject
            ?: (((header["title"] as? JsonObject)?.get("runs") as? JsonArray)?.firstOrNull() as? JsonObject)
                ?.let { (it["navigationEndpoint"] as? JsonObject)?.get("browseEndpoint") as? JsonObject }
            ?: return null
        val id = str(nav, "browseId") ?: return null
        return Browse(id, str(nav, "params").orEmpty())
    }

    private data class Run(val text: String, val pageType: String?, val browseId: String?, val videoId: String?)

    private val YEAR = Regex("""^(19|20)\d{2}$""")
    private val DURATION = Regex("""^\d{1,2}(:\d{2}){1,2}$""")
    private val LABELS = setOf("song", "video", "album", "ep", "single", "playlist", "artist", "episode", "podcast")

    private fun item(el: JsonElement, want: MusicKind): MusicItem? {
        val it = el as? JsonObject ?: return null
        val flex = (it["flexColumns"] as? JsonArray).orEmpty().map { c -> runs(((c as? JsonObject)?.get("musicResponsiveListItemFlexColumnRenderer") as? JsonObject)?.get("text")) }
        val title = flex.firstOrNull()?.firstOrNull()?.text ?: return null
        val nav = ((it["navigationEndpoint"] as? JsonObject)?.get("browseEndpoint") as? JsonObject)
        val pageType = nav?.let { n -> str(n, "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType") }
        val videoId = str(it, "playlistItemData", "videoId") ?: flex.first().firstNotNullOfOrNull { r -> r.videoId }
        val rest = flex.drop(1).flatten()
        val artists = rest.filter { r -> r.pageType == "MUSIC_PAGE_TYPE_ARTIST" || r.pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL" }.map { r -> r.text }
            .ifEmpty {
                // Some lists name the artist without a link: the first plain text that is not a label, year or count.
                rest.map { r -> r.text.trim() }.firstOrNull { t ->
                    t.isNotEmpty() && t != "•" && t != "&" && t != "," && t.lowercase() !in LABELS && !YEAR.matches(t) && !DURATION.matches(t) &&
                        !t.endsWith(" plays") && !t.endsWith(" views") && !t.contains("monthly audience")
                }?.let(::listOf).orEmpty()
            }
        val albumRun = rest.firstOrNull { r -> r.pageType == "MUSIC_PAGE_TYPE_ALBUM" }
        val fixed = (it["fixedColumns"] as? JsonArray).orEmpty().flatMap { c -> runs(((c as? JsonObject)?.get("musicResponsiveListItemFixedColumnRenderer") as? JsonObject)?.get("text")) }
        val duration = (rest + fixed).map { r -> r.text.trim() }.firstOrNull { t -> DURATION.matches(t) }?.let(::seconds) ?: 0
        val track = text((it["index"] as? JsonObject)).toIntOrNull() ?: 0
        val kind = when {
            videoId != null && (want == MusicKind.SONG || pageType == null) -> MusicKind.SONG
            pageType == "MUSIC_PAGE_TYPE_ALBUM" || pageType == "MUSIC_PAGE_TYPE_AUDIOBOOK" -> MusicKind.ALBUM
            pageType == "MUSIC_PAGE_TYPE_ARTIST" -> MusicKind.ARTIST
            pageType == "MUSIC_PAGE_TYPE_PLAYLIST" -> MusicKind.PLAYLIST
            else -> return null
        }
        val id = (if (kind == MusicKind.SONG) videoId else nav?.let { n -> str(n, "browseId") }) ?: return null
        return MusicItem(
            kind, id, title,
            artist = artists.joinToString(", "),
            album = albumRun?.text.orEmpty(), albumId = albumRun?.browseId.orEmpty(),
            year = rest.map { r -> r.text.trim() }.firstOrNull { t -> YEAR.matches(t) }.orEmpty(),
            durationSec = duration, cover = cover(it), trackNo = track,
        )
    }

    private fun twoRow(it: JsonObject, artist: String): MusicItem? {
        val titleRuns = runs(it["title"])
        val title = titleRuns.firstOrNull()?.text ?: return null
        val nav = (it["navigationEndpoint"] as? JsonObject)?.get("browseEndpoint") as? JsonObject ?: return null
        val pageType = str(nav, "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType")
        val sub = runs(it["subtitle"]).map { r -> r.text.trim() }
        val kind = when (pageType) {
            "MUSIC_PAGE_TYPE_ALBUM" -> MusicKind.ALBUM
            "MUSIC_PAGE_TYPE_PLAYLIST" -> MusicKind.PLAYLIST
            "MUSIC_PAGE_TYPE_ARTIST" -> MusicKind.ARTIST
            else -> return null
        }
        return MusicItem(kind, str(nav, "browseId") ?: return null, title, artist = artist, year = sub.firstOrNull { t -> YEAR.matches(t) }.orEmpty(), cover = cover(it))
    }

    private fun continuation(root: JsonObject): String? =
        (first(root, "nextContinuationData") as? JsonObject)?.let { str(it, "continuation") }
            ?: (first(root, "continuationCommand") as? JsonObject)?.let { str(it, "token") }

    /** The list rows anywhere below [root]. */
    private fun items(root: JsonElement) = all(root, "musicResponsiveListItemRenderer")

    /** The largest square picture of a row or header, asked for at 544 px. */
    internal fun cover(el: JsonObject): String {
        val thumbs = (all(el, "thumbnails").firstOrNull() as? JsonArray).orEmpty()
        val url = (thumbs.lastOrNull() as? JsonObject)?.let { str(it, "url") }.orEmpty()
        return bigger(url)
    }

    internal fun bigger(url: String): String = when {
        !url.startsWith("https://") -> ""
        Regex("""=w\d+-h\d+""").containsMatchIn(url) -> url.replace(Regex("""=w\d+-h\d+"""), "=w544-h544")
        Regex("""=s\d+$""").containsMatchIn(url) -> url.replace(Regex("""=s\d+$"""), "=s544")
        else -> url
    }

    private fun seconds(t: String): Int = t.split(':').fold(0) { acc, p -> acc * 60 + (p.toIntOrNull() ?: 0) }

    private fun runs(el: JsonElement?): List<Run> = ((el as? JsonObject)?.get("runs") as? JsonArray).orEmpty().mapNotNull { r ->
        val o = r as? JsonObject ?: return@mapNotNull null
        val nav = o["navigationEndpoint"] as? JsonObject
        val browse = nav?.get("browseEndpoint") as? JsonObject
        Run(
            str(o, "text").orEmpty(),
            browse?.let { str(it, "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType") },
            browse?.let { str(it, "browseId") },
            nav?.let { str(it, "watchEndpoint", "videoId") },
        )
    }

    private fun text(el: JsonElement?): String = runs(el).joinToString("") { it.text }

    private fun str(o: JsonObject, vararg path: String): String? {
        var cur: JsonElement = o
        for (p in path) cur = (cur as? JsonObject)?.get(p) ?: return null
        return runCatching { cur.jsonPrimitive.contentOrNull }.getOrNull()
    }

    private fun first(root: JsonElement, key: String): JsonElement? = all(root, key, 1).firstOrNull()

    /** Every value under [key] anywhere below [root], in document order. */
    private fun all(root: JsonElement, key: String, limit: Int = Int.MAX_VALUE): List<JsonElement> {
        val out = ArrayList<JsonElement>()
        fun walk(e: JsonElement) {
            if (out.size >= limit) return
            when (e) {
                is JsonObject -> for ((k, v) in e) { if (k == key) { out += v; if (out.size >= limit) return } else walk(v) }
                is JsonArray -> for (v in e) walk(v)
                else -> {}
            }
        }
        walk(root)
        return out
    }
}
