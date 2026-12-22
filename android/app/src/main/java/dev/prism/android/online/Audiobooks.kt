package dev.prism.android.online

import android.content.Context
import androidx.core.content.edit
import dev.prism.android.playback.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class Audiobook(val id: String, val title: String, val author: String = "") {
    val cover: String get() = "https://archive.org/services/img/$id"
}

/** One part of a book. [url] is the small file to listen to online, [saveUrl] the better one to keep. */
data class Chapter(val number: Int, val title: String, val url: String, val saveUrl: String, val durationSec: Int, val sizeBytes: Long)

/** Where the person stopped in a book. */
@Serializable
data class BookPlace(val book: Audiobook, val chapter: Int, val chapters: Int, val positionMs: Long, val at: Long)

/**
 * Free audiobooks: LibriVox recordings of public-domain books, read by volunteers, from the Internet
 * Archive's public API. No account. Remembers the chapter and the second for each book, on this phone.
 */
object Audiobooks {
    const val PAGE_SIZE = 30
    private const val TRACK = "book:"
    private val json = Json { ignoreUnknownKeys = true }

    fun search(query: String, page: Int = 1): List<Audiobook> {
        val url = "https://archive.org/advancedsearch.php?q=" + ArchiveFilms.enc(buildQuery(query)) +
            "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&sort%5B%5D=downloads+desc&rows=$PAGE_SIZE&page=${page.coerceAtLeast(1)}&output=json"
        return parseSearch(ArchiveFilms.get(url))
    }

    fun chapters(id: String): List<Chapter> = parseChapters(id, ArchiveFilms.get("https://archive.org/metadata/" + ArchiveFilms.enc(id)))

    internal fun buildQuery(query: String): String {
        val words = query.replace(Regex("""[^\p{L}\p{N}\s]"""), " ").trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(8)
        val base = "collection:librivoxaudio AND mediatype:audio"
        return if (words.isEmpty()) base else "(title:(${words.joinToString(" AND ")}) OR creator:(${words.joinToString(" AND ")})) AND $base"
    }

    private fun JsonObject.text(k: String): String = when (val v = this[k]) {
        is JsonArray -> v.filterIsInstance<JsonPrimitive>().mapNotNull { it.contentOrNull }.joinToString(", ")
        is JsonPrimitive -> v.contentOrNull.orEmpty()
        else -> ""
    }

    internal fun parseSearch(body: String): List<Audiobook> {
        val root = runCatching { json.parseToJsonElement(body) as JsonObject }.getOrNull() ?: return emptyList()
        return ((root["response"] as? JsonObject)?.get("docs") as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { d ->
            val id = d.text("identifier").ifBlank { return@mapNotNull null }
            Audiobook(id, d.text("title").ifBlank { id }, d.text("creator"))
        }.distinctBy { it.id }
    }

    internal fun parseChapters(id: String, body: String): List<Chapter> {
        val root = runCatching { json.parseToJsonElement(body) as JsonObject }.getOrNull() ?: return emptyList()
        val mp3 = (root["files"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filter { it.text("name").endsWith(".mp3", true) }
        // Each chapter comes in several sizes: "ch_01.mp3" and "ch_01_64kb.mp3".
        return mp3.groupBy { it.text("name").removeSuffix(".mp3").removeSuffix("_64kb").removeSuffix("_128kb") }.toSortedMap(NATURAL).values.mapIndexed { i, files ->
            val small = files.firstOrNull { it.text("name").endsWith("_64kb.mp3") } ?: files.first()
            val best = files.firstOrNull { it.text("name").let { n -> !n.endsWith("_64kb.mp3") && !n.endsWith("_128kb.mp3") } } ?: files.firstOrNull { it.text("name").endsWith("_128kb.mp3") } ?: small
            val name = best.text("title").takeIf { it.isNotBlank() && !it.contains('_') } ?: "Chapter ${i + 1}"
            Chapter(i, name, link(id, small.text("name")), link(id, best.text("name")), seconds(best.text("length")), best.text("size").toLongOrNull() ?: 0)
        }
    }

    /** "ch_2" before "ch_10". */
    private val NATURAL = compareBy<String> { it.replace(Regex("""\d+""")) { m -> m.value.padStart(8, '0') } }

    private fun link(id: String, name: String) =
        "https://archive.org/download/${ArchiveFilms.enc(id)}/" + name.split('/').joinToString("/") { ArchiveFilms.enc(it).replace("+", "%20") }

    /** "640.61" or "10:40" or "1:02:03". */
    internal fun seconds(s: String): Int = s.split(':').fold(0.0) { a, p -> a * 60 + (p.toDoubleOrNull() ?: 0.0) }.toInt()

    // ---- Listening --------------------------------------------------------------------------

    fun isBook(trackId: String) = trackId.startsWith(TRACK)

    fun tracks(b: Audiobook, list: List<Chapter>): List<Track> =
        list.map { Track("$TRACK${b.id}:${it.number}", it.url, it.title, b.author.ifBlank { "LibriVox" }, b.title, b.cover, durationMs = it.durationSec * 1000L) }

    private var places: MutableStateFlow<List<BookPlace>>? = null

    /** Books being listened to, the last one first. */
    @Synchronized
    fun continueList(context: Context): StateFlow<List<BookPlace>> = flow(context)

    private fun flow(context: Context) = places ?: MutableStateFlow(
        runCatching { json.decodeFromString<List<BookPlace>>(sp(context).getString("places", "[]")!!) }.getOrDefault(emptyList()),
    ).also { places = it }

    /** Keeps the place in a book. [chapters] is how many are queued. A finished last chapter ends the book. */
    @Synchronized
    fun remember(context: Context, t: Track, positionMs: Long, durationMs: Long, chapters: Int) {
        val rest = t.id.removePrefix(TRACK)
        val book = Audiobook(rest.substringBeforeLast(':'), t.album.orEmpty(), t.artist.orEmpty())
        val chapter = rest.substringAfterLast(':').toIntOrNull() ?: return
        val f = flow(context)
        val others = f.value.filterNot { it.book.id == book.id }
        val over = chapter >= chapters - 1 && durationMs > 0 && positionMs > durationMs - 10_000
        f.value = if (over) others else (listOf(BookPlace(book, chapter, chapters, positionMs, System.currentTimeMillis())) + others).take(30)
        sp(context).edit { putString("places", json.encodeToString(f.value)) }
    }

    @Synchronized
    fun forget(context: Context, id: String) {
        val f = flow(context)
        f.value = f.value.filterNot { it.book.id == id }
        sp(context).edit { putString("places", json.encodeToString(f.value)) }
    }

    private fun sp(context: Context) = context.applicationContext.getSharedPreferences("ace_books", Context.MODE_PRIVATE)
}
