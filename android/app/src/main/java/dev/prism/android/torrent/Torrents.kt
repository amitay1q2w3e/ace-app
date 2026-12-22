package dev.prism.android.torrent

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class TorrentFile(val index: Int, val path: String, val size: Long) {
    val name: String get() = path.substringAfterLast('/')
}

/** What is inside a torrent. [magnet] finds the same torrent again; [file] is its saved .torrent file. */
data class TorrentInfo(val hash: String, val name: String, val files: List<TorrentFile>, val magnet: String, val file: File)

data class TorrentStats(
    val checking: Boolean, val failed: String?, val done: Long, val total: Long,
    val finished: Boolean, val speedBps: Long, val peers: Int,
)

/** The native engine (native/torrent, over librqbit). Every answer is JSON. */
internal object TorrentNative {
    @JvmStatic external fun inspect(source: String, dir: String, saveTo: String, timeoutSec: Int): String
    @JvmStatic external fun cancelInspect()
    @JvmStatic external fun start(torrent: String, dir: String, out: String, files: String): String
    @JvmStatic external fun stats(id: Int): String
    @JvmStatic external fun stop(id: Int): String
}

/**
 * Torrents from magnet links and .torrent files the person opens. Ace has no torrent search of its
 * own except the Internet Archive's free films. Calls block: use them off the main thread.
 */
object Torrents {
    private const val MAX_FILE = 20 * 1024 * 1024
    private const val INSPECT_SEC = 80
    private val MAGNET = Regex("""magnet:\?[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /** Why the engine can't be loaded, or null when it can. */
    private val loadError: Throwable? by lazy { runCatching { System.loadLibrary("acetorrent") }.exceptionOrNull() }

    /** The magnet link in [text], or null. */
    fun magnetIn(text: String): String? =
        MAGNET.find(text)?.value?.takeIf { it.length <= 8192 && it.contains("xt=urn:btih:", ignoreCase = true) }
            ?.let { "magnet:" + it.substring(7) }

    fun isTorrentFile(name: String, mime: String) =
        name.endsWith(".torrent", ignoreCase = true) || mime.startsWith("application/x-bittorrent", ignoreCase = true)

    /** Reads a magnet link: asks other people's phones and computers what is in it. */
    fun inspectMagnet(context: Context, magnet: String): TorrentInfo = inspect(context, magnet, magnet)

    /** Reads a .torrent file from its bytes. */
    fun inspectFile(context: Context, bytes: ByteArray): TorrentInfo {
        val tmp = File.createTempFile("opened", ".torrent", dir(context))
        try {
            tmp.writeBytes(bytes)
            return inspect(context, tmp.path, null)
        } finally {
            tmp.delete()
        }
    }

    /** Fetches a .torrent file from the web. */
    fun fetch(url: String): ByteArray {
        var at = url
        repeat(6) {
            val c = URL(at).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 15_000; c.readTimeout = 20_000; c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "Ace (https://github.com/amitay1q2w3e/ace-app)")
                if (c.responseCode in 300..399) {
                    val next = URL(URL(at), c.getHeaderField("Location") ?: throw IOException("Bad redirect"))
                    if (next.protocol != "https" && next.protocol != "http") throw IOException("Bad redirect")
                    at = next.toString()
                    return@repeat
                }
                if (c.responseCode != 200) throw IOException("The site answered ${c.responseCode}")
                return c.inputStream.use { readCapped(it) }
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    fun readCapped(input: java.io.InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > MAX_FILE) throw IOException("The .torrent file is too large")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun inspect(context: Context, source: String, magnet: String?): TorrentInfo {
        requireEngine()
        reading = true
        val save = File.createTempFile("meta", ".torrent", dir(context))
        try {
            val info = parseInfo(answer(TorrentNative.inspect(source, dir(context).path, save.path, INSPECT_SEC)), magnet, save)
            val kept = File(dir(context), "${info.hash}.torrent")
            save.copyTo(kept, overwrite = true)
            return info.copy(file = kept)
        } finally {
            reading = false
            save.delete()
        }
    }

    /** Starts or continues a download into [out]; returns its number for [stats] and [stop]. */
    fun start(context: Context, torrent: File, out: File, files: List<Int>): Int {
        requireEngine()
        val r = answer(TorrentNative.start(torrent.path, dir(context).path, out.path, files.joinToString(",")))
        return (r["id"] as? JsonPrimitive)?.longOrNull?.toInt() ?: throw IOException("The torrent engine didn't start")
    }

    fun stats(id: Int): TorrentStats = parseStats(answer(TorrentNative.stats(id)))

    @Volatile private var reading = false

    /** Stops reading a magnet link at once (its window was closed). */
    fun cancelReading() { if (reading) runCatching { TorrentNative.cancelInspect() } }

    /** Removes .torrent files kept from links opened more than a day ago. */
    fun clearOld(context: Context) {
        val old = System.currentTimeMillis() - 24 * 3600_000L
        File(context.cacheDir, "torrents").listFiles()?.filter { it.isFile && it.lastModified() < old }?.forEach { it.delete() }
    }

    fun stop(id: Int) { runCatching { TorrentNative.stop(id) } }

    /** The file [f] inside [out]; refuses paths that would leave that folder. */
    fun resolve(out: File, path: String): File {
        val file = File(out, path).canonicalFile
        if (!file.path.startsWith(out.canonicalPath + File.separator)) throw IOException("Unsafe file name in the torrent")
        return file
    }

    internal fun parseInfo(r: JsonObject, magnet: String?, file: File): TorrentInfo {
        val hash = r.str("hash").lowercase()
        if (!Regex("^[0-9a-f]{40}$").matches(hash)) throw IOException("This torrent can't be read")
        val name = r.str("name").ifBlank { "Torrent" }
        val files = (r["files"] as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val i = (o["index"] as? JsonPrimitive)?.longOrNull?.toInt() ?: return@mapNotNull null
            TorrentFile(i, o.str("path"), (o["size"] as? JsonPrimitive)?.longOrNull ?: 0)
        }.filter { it.path.isNotBlank() && it.size > 0 }
        if (files.isEmpty()) throw IOException("There are no files in this torrent")
        val trackers = (r["trackers"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.take(20)
        val link = magnet ?: ("magnet:?xt=urn:btih:$hash" + trackers.joinToString("") { "&tr=" + URLEncoder.encode(it, "UTF-8") })
        return TorrentInfo(hash, name, files, link, file)
    }

    internal fun parseStats(r: JsonObject): TorrentStats {
        fun n(k: String) = (r[k] as? JsonPrimitive)?.longOrNull ?: 0L
        fun b(k: String) = (r[k] as? JsonPrimitive)?.booleanOrNull ?: false
        val failed = r["failed"]?.takeIf { it !is JsonNull }?.let { (it as? JsonPrimitive)?.contentOrNull }
        return TorrentStats(b("checking"), failed, n("done"), n("total"), b("finished"), n("speed"), n("peers").toInt())
    }

    /** Turns the engine's JSON into an object, or its error into a message a person can act on. */
    internal fun answer(json: String?): JsonObject {
        val r = runCatching { Json.parseToJsonElement(json!!) as JsonObject }.getOrNull() ?: throw IOException("The torrent engine stopped")
        val error = r.str("error")
        if (error.isNotEmpty()) throw IOException(friendly(error))
        return r
    }

    internal fun friendly(e: String): String = when {
        e == "timeout" -> "Nobody is sharing this torrent right now. Try again later, or try another one."
        e == "already" -> "This torrent is already downloading."
        "No space" in e || "os error 28" in e -> "Not enough storage space. Free some space, then tap Retry."
        "infohash" in e || "magnet" in e -> "This magnet link isn't complete or isn't supported."
        "decoding torrent" in e || "deserializ" in e -> "This isn't a working .torrent file."
        else -> "The torrent engine couldn't open it: ${e.take(160)}"
    }

    private fun requireEngine() {
        loadError?.let { throw IOException("Torrents don't work on this phone", it) }
    }

    private fun dir(context: Context) = File(context.cacheDir, "torrents").apply { mkdirs() }
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
}
