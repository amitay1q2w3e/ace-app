package dev.prism.android.online

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A film in the Internet Archive's free collections. */
data class Film(val id: String, val title: String, val year: String = "", val downloads: Int = 0) {
    val thumb: String get() = "https://archive.org/services/img/$id"
    val page: String get() = "https://archive.org/details/$id"
}

/** The file to play or save: an MP4 the Archive serves. */
data class FilmFile(val url: String, val sizeBytes: Long, val format: String)

/**
 * Free films from the Internet Archive (archive.org): public-domain and freely shared feature
 * films, cartoons, silent films and classic TV, through its official public API. No account or
 * key; nothing to set up. Only films with a playable MP4 are listed, and adult titles are left out.
 */
object ArchiveFilms {
    private const val COLLECTIONS = "collection:(feature_films OR animationandcartoons OR silent_films OR classic_tv OR SciFi_Horror OR Film_Noir OR Comedy_Films)"
    private const val PLAYABLE = "mediatype:movies AND format:(h.264 OR MPEG4)"
    private const val FAMILY = "-subject:(adult OR erotic OR nudity OR sexploitation) -title:(sex OR erotic)"
    const val PAGE_SIZE = 30

    /** The shelves to browse: a name and the Archive's collection. */
    val SHELVES = listOf(
        "Feature films" to "feature_films", "Cartoons" to "animationandcartoons", "Silent films" to "silent_films",
        "Classic TV" to "classic_tv", "Sci-fi and horror" to "SciFi_Horror", "Film noir" to "Film_Noir", "Comedy" to "Comedy_Films",
    )
    private val json = Json { ignoreUnknownKeys = true }

    /** Most watched first; [query] narrows to titles and subjects (blank = the most popular films). */
    fun search(query: String, page: Int = 1, shelf: String? = null): List<Film> {
        val q = buildQuery(query, shelf)
        val url = "https://archive.org/advancedsearch.php?q=" + enc(q) +
            "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=year&fl%5B%5D=downloads" +
            "&sort%5B%5D=downloads+desc&rows=$PAGE_SIZE&page=${page.coerceAtLeast(1)}&output=json"
        return parseSearch(get(url))
    }

    /** The best MP4 to watch: full-quality H.264 first, then the smaller 512 kbit/s copy, then any MP4. */
    fun video(id: String): FilmFile? = pickVideo(id, get("https://archive.org/metadata/" + enc(id)))

    /** The Archive's own torrent of a film: all its files, to pick from. */
    fun torrent(id: String) = "https://archive.org/download/${enc(id)}/${enc(id)}_archive.torrent"

    internal fun buildQuery(query: String, shelf: String? = null): String {
        // Letters, digits and spaces only, so the person's words can't change the search itself.
        val words = query.replace(Regex("""[^\p{L}\p{N}\s']"""), " ").trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(8)
        // Only a shelf from the list, never free text.
        val where = SHELVES.firstOrNull { it.second == shelf }?.let { "collection:(${it.second})" } ?: COLLECTIONS
        val base = "$PLAYABLE AND $where $FAMILY"
        if (words.isEmpty()) return base
        val terms = words.joinToString(" AND ") { it.replace("'", "") }
        return "($terms) AND $base"
    }

    internal fun parseSearch(body: String): List<Film> {
        val root = runCatching { json.parseToJsonElement(body) as JsonObject }.getOrNull() ?: return emptyList()
        val docs = ((root["response"] as? JsonObject)?.get("docs") as? JsonArray).orEmpty()
        return docs.filterIsInstance<JsonObject>().mapNotNull { d ->
            val id = d["identifier"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = when (val t = d["title"]) {
                is JsonArray -> (t.firstOrNull() as? JsonPrimitive)?.contentOrNull
                is JsonPrimitive -> t.contentOrNull
                else -> null
            }?.trim().orEmpty().ifBlank { id }
            val year = (d["year"] as? JsonPrimitive)?.contentOrNull?.take(4).orEmpty()
            val downloads = (d["downloads"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0
            Film(id, title, year, downloads)
        }.distinctBy { it.id }
    }

    internal fun pickVideo(id: String, body: String): FilmFile? {
        val root = runCatching { json.parseToJsonElement(body) as JsonObject }.getOrNull() ?: return null
        val files = (root["files"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { f ->
            val name = f["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (!name.endsWith(".mp4", ignoreCase = true)) return@mapNotNull null
            Triple(name, f["format"]?.jsonPrimitive?.contentOrNull.orEmpty(), f["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: -1L)
        }
        val rank = { fmt: String -> when { fmt.equals("h.264", true) -> 0; fmt.contains("h.264", true) -> 1; fmt.contains("512Kb", true) -> 2; else -> 3 } }
        val best = files.minByOrNull { rank(it.second) } ?: return null
        val path = best.first.split('/').joinToString("/") { enc(it).replace("+", "%20") }
        return FilmFile("https://archive.org/download/${enc(id)}/$path", best.third, best.second)
    }

    internal fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    internal fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "Ace (https://github.com/amitay1q2w3e/ace-app)")
            if (c.responseCode !in 200..299) throw IOException("The Internet Archive answered ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
