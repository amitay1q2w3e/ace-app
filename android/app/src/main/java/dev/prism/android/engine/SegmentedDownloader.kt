package dev.prism.android.engine

import dev.prism.android.data.SegmentState
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min

/** What a first request learned about a link. */
data class ProbeResult(
    val finalUrl: String,
    val totalBytes: Long,
    val acceptsRanges: Boolean,
    val fileName: String,
    val mimeType: String,
    val etag: String?,
    val lastModified: String?,
) {
    val isWebPage get() = mimeType.startsWith("text/html") || mimeType.startsWith("application/xhtml")
    val isStreamManifest get() = mimeType in STREAM_TYPES
    /** What If-Range sends on later requests: a strong ETag, else Last-Modified. */
    val validator get() = etag ?: lastModified

    private companion object {
        val STREAM_TYPES = setOf(
            "application/vnd.apple.mpegurl", "application/x-mpegurl", "audio/mpegurl", "audio/x-mpegurl", "application/dash+xml",
        )
    }
}

data class FileProgress(
    val downloaded: Long,
    val total: Long,
    val speedBps: Long,
    val activeConnections: Int,
    /** Ranges whose [SegmentState.done] bytes are flushed to disk: safe to resume from. */
    val segments: List<SegmentState>,
)

class FileChangedException : IOException("The file changed on the server since the download started")
class DownloadCanceledException : IOException("Canceled")
class ServerBusyException(code: Int) : IOException("The server is busy (HTTP $code)")
class NoSpaceException : IOException("Not enough storage space")

/**
 * Multi-connection HTTP downloader.
 *
 * The file is split into ranges, one per connection. A connection that finishes its range takes
 * over the second half of the largest range still left, so every connection stays busy to the
 * last byte. A range is reported as done only after its bytes are flushed to disk, and every
 * later request carries If-Range with the validator of the FIRST probe, so a resumed download
 * never mixes two versions of a file.
 *
 * Pure JVM code (java.net only): unit-tested without Android.
 */
class SegmentedDownloader(
    private val probe: ProbeResult,
    /** Validator saved when this download first started; null when the server gave none. */
    private val validator: String?,
    private val target: File,
    private val connections: Int,
    resume: List<SegmentState>,
    private val userAgent: String = USER_AGENT,
    /** Extra request headers (Referer, Cookie) for links found on a page. */
    private val headers: Map<String, String> = emptyMap(),
    private val onProgress: (FileProgress) -> Unit,
) {
    private class Seg(val start: Long, var end: Long, var claimed: Long, var done: Long) {
        var busy = false
    }

    private val ranged = probe.acceptsRanges && probe.totalBytes > 0
    private val lock = Any()
    private val segs = ArrayList<Seg>() // guarded by lock, ordered by start
    private val canceled = AtomicBoolean(false)
    private val active = AtomicInteger(0)
    private val wake = CountDownLatch(1) // released on cancel or on a fatal error, to end back-off waits
    private val conns = CopyOnWriteArrayList<HttpURLConnection>()
    @Volatile private var fatal: Throwable? = null

    /** True when this run continues an earlier one instead of starting from byte 0. */
    val resumed: Boolean

    init {
        val usable = ranged && resume.isNotEmpty() &&
            resume.first().start == 0L && resume.last().end == probe.totalBytes &&
            resume.zipWithNext().all { (a, b) -> a.end == b.start } &&
            resume.all { it.done in it.start..it.end } &&
            target.length() == probe.totalBytes
        resumed = usable
        when {
            usable -> resume.forEach { segs += Seg(it.start, it.end, it.done, it.done) }
            ranged -> {
                val n = max(1, min(connections.toLong(), probe.totalBytes / MIN_SPLIT).toInt())
                val size = probe.totalBytes / n
                for (i in 0 until n) {
                    val s = i * size
                    segs += Seg(s, if (i == n - 1) probe.totalBytes else s + size, s, s)
                }
            }
            else -> segs += Seg(0, Long.MAX_VALUE, 0, 0)
        }
    }

    fun cancel() {
        canceled.set(true)
        wake.countDown()
        conns.forEach { runCatching { it.disconnect() } }
    }

    private fun fail(t: Throwable) {
        synchronized(lock) { if (fatal == null) fatal = t }
        wake.countDown()
        conns.forEach { runCatching { it.disconnect() } }
    }

    private fun stopped() = canceled.get() || fatal != null

    private fun downloaded() = synchronized(lock) { segs.sumOf { it.done - it.start } }

    /** The ranges, with finished neighbours merged, so the saved state stays small. */
    private fun compact(): List<SegmentState> = synchronized(lock) {
        val out = ArrayList<SegmentState>(segs.size)
        for (s in segs) {
            val last = out.lastOrNull()
            if (last != null && last.done == last.end && last.end == s.start) out[out.size - 1] = SegmentState(last.start, s.end, s.done)
            else out += SegmentState(s.start, s.end, s.done)
        }
        out
    }

    /** Blocks until the file is complete. Throws [DownloadCanceledException] after [cancel]. */
    fun run() {
        target.parentFile?.mkdirs()
        RandomAccessFile(target, "rw").use { raf ->
            if (!ranged) raf.setLength(0) else if (raf.length() != probe.totalBytes) raf.setLength(probe.totalBytes)
            val channel = raf.channel
            val threads = List(if (ranged) max(1, connections) else 1) { i ->
                Thread({ worker(channel) }, "prism-conn-$i").apply { isDaemon = true }
            }
            var safe = compact()
            var lastFlush = System.nanoTime()
            var lastBytes = downloaded()
            var lastTick = lastFlush
            var speed = 0.0
            threads.forEach { it.start() }
            try {
                while (true) {
                    val alive = threads.firstOrNull { it.isAlive } ?: break
                    alive.join(TICK_MS)
                    val now = System.nanoTime()
                    if (now - lastFlush >= FLUSH_NS) {
                        val snap = compact()   // 1. note what has been written,
                        channel.force(false)   // 2. make it durable,
                        safe = snap            // 3. only then call it resumable.
                        lastFlush = now
                    }
                    val bytes = downloaded()
                    val inst = (bytes - lastBytes) * 1e9 / max(1L, now - lastTick)
                    speed = if (speed == 0.0) inst else speed * 0.7 + inst * 0.3
                    lastBytes = bytes
                    lastTick = now
                    onProgress(FileProgress(bytes, if (ranged) probe.totalBytes else -1, speed.toLong(), active.get(), safe))
                }
            } catch (e: InterruptedException) {
                cancel()
                throw DownloadCanceledException()
            } finally {
                if (threads.any { it.isAlive }) {
                    cancel()
                    threads.forEach { it.join(10_000) }
                }
            }
            channel.force(true)
            if (canceled.get()) throw DownloadCanceledException()
            fatal?.let { throw it }
            if (!synchronized(lock) { segs.all { it.done >= it.end } }) throw IOException("The server stopped sending data")
            val got = downloaded()
            if (!ranged) {
                if (probe.totalBytes > 0 && got != probe.totalBytes) throw IOException("The download ended early")
                raf.setLength(got)
            }
            onProgress(FileProgress(got, got, 0, 0, compact()))
        }
    }

    private fun take(): Seg? = synchronized(lock) {
        if (stopped()) return null
        segs.firstOrNull { !it.busy && it.done < it.end }?.let { it.busy = true; return it }
        if (!ranged) return null
        // Nothing free: split the largest range in progress and take its second half.
        val big = segs.filter { it.busy }.maxByOrNull { it.end - it.claimed } ?: return null
        val left = big.end - big.claimed
        if (left < MIN_SPLIT * 2) return null
        val mid = big.claimed + left / 2
        val seg = Seg(mid, big.end, mid, mid).also { it.busy = true }
        big.end = mid
        segs.add(segs.indexOf(big) + 1, seg)
        seg
    }

    private fun worker(channel: FileChannel) {
        var failures = 0
        while (!stopped()) {
            val seg = take() ?: return
            active.incrementAndGet()
            val error: Throwable? = try {
                fetch(seg, channel)
                null
            } catch (t: Throwable) {
                t
            } finally {
                active.decrementAndGet()
                // Give the range back (nothing claimed beyond what is written) before any wait.
                synchronized(lock) { seg.claimed = seg.done; seg.busy = false }
            }
            if (error == null) { failures = 0; continue }
            if (canceled.get()) return
            when {
                error is FileChangedException -> { fail(error); return }
                isNoSpace(error) -> { fail(NoSpaceException()); return }
                // The server limits connections: this one leaves while others keep going.
                error is ServerBusyException && active.get() > 0 -> return
            }
            failures++
            if (failures > MAX_RETRIES || error !is IOException) { fail(error); return }
            if (wake.await(backoffMs(failures), TimeUnit.MILLISECONDS)) return
        }
    }

    private fun fetch(seg: Seg, channel: FileChannel) {
        val from: Long
        val until: Long
        synchronized(lock) {
            if (!ranged) { seg.done = 0; seg.end = Long.MAX_VALUE } // no ranges: always from the start
            seg.claimed = seg.done
            from = seg.done
            until = seg.end
        }
        if (ranged && from >= until) return
        val conn = open(if (ranged) "bytes=$from-${until - 1}" else null)
        conns.add(conn)
        var drained = false // the whole response was read: the connection can be reused
        try {
            if (stopped()) return
            val code = conn.responseCode
            if (code == 429 || code == 503) throw ServerBusyException(code)
            if (ranged) {
                when (code) {
                    206 -> Unit
                    200, 412, 416 -> throw FileChangedException() // If-Range failed or the size changed
                    else -> throw IOException("HTTP $code")
                }
                validateContentRange(conn.getHeaderField("Content-Range"), from, until, probe.totalBytes)
            } else if (code !in 200..299) {
                throw IOException("HTTP $code")
            }
            conn.inputStream.use { input ->
                val buf = ByteArray(BUF)
                while (!stopped()) {
                    val n = input.read(buf)
                    if (n < 0) { drained = true; break }
                    var pos: Long
                    var len: Int
                    synchronized(lock) {
                        pos = seg.claimed
                        len = min(n.toLong(), seg.end - pos).toInt() // the end may have moved: a steal
                        seg.claimed = pos + len
                    }
                    if (len > 0) {
                        val bb = ByteBuffer.wrap(buf, 0, len)
                        var p = pos
                        while (bb.hasRemaining()) p += channel.write(bb, p)
                    }
                    val finished = synchronized(lock) {
                        seg.done = pos + len
                        ranged && seg.done >= seg.end
                    }
                    if (finished) break
                }
            }
            if (canceled.get()) throw DownloadCanceledException()
            synchronized(lock) {
                if (ranged && seg.done < seg.end) throw IOException("The connection closed early")
                if (!ranged) {
                    // One stream with a known size: a short body is a dropped connection, so retry.
                    if (probe.totalBytes > 0 && seg.done != probe.totalBytes) throw IOException("The connection closed early")
                    seg.end = seg.done
                }
            }
        } finally {
            conns.remove(conn)
            if (!drained) conn.disconnect() // a half-read response cannot go back to the pool
        }
    }

    private fun open(range: String?): HttpURLConnection {
        val c = URL(probe.finalUrl).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.useCaches = false
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", userAgent)
        c.setRequestProperty("Accept-Encoding", "identity")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (range != null) {
            c.setRequestProperty("Range", range)
            validator?.let { c.setRequestProperty("If-Range", it) }
        }
        return c
    }

    companion object {
        const val MIN_SPLIT = 512L * 1024
        private const val BUF = 64 * 1024
        private const val TICK_MS = 400L
        private const val FLUSH_NS = 2_000_000_000L
        private const val MAX_RETRIES = 8
        private val CONTENT_RANGE = Regex("bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)", RegexOption.IGNORE_CASE)

        /**
         * Checks that a 206 answer holds the bytes asked for ([from] until [until]) before any is written.
         * A wrong or missing range is tried again and keeps what is saved; only another total size means the
         * file changed. A shorter range and an unknown total ("*") are allowed by HTTP: the rest is asked for next.
         */
        internal fun validateContentRange(header: String?, from: Long, until: Long, total: Long) {
            val m = CONTENT_RANGE.matchEntire(header?.trim().orEmpty()) ?: throw IOException("The server sent the wrong range")
            val start = m.groupValues[1].toLongOrNull()
            val end = m.groupValues[2].toLongOrNull()
            if (m.groupValues[3] != "*" && m.groupValues[3].toLongOrNull() != total) throw FileChangedException()
            if (start != from || end == null || end < from || end >= until) throw IOException("The server sent the wrong range")
        }
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"

        private fun backoffMs(failures: Int) = min(30_000L, 500L shl min(failures, 6))

        internal fun isNoSpace(t: Throwable): Boolean {
            var e: Throwable? = t
            while (e != null) {
                if (e is NoSpaceException) return true
                val m = e.message ?: ""
                if ("ENOSPC" in m || "No space left" in m) return true
                e = e.cause
            }
            return false
        }

        /** First request: GET bytes=0-0, following up to 10 redirects, also between http and https. */
        fun probe(url: String, userAgent: String = USER_AGENT, headers: Map<String, String> = emptyMap()): ProbeResult {
            var current = url
            repeat(10) {
                val u = URL(current)
                require(u.protocol == "http" || u.protocol == "https") { "Only http and https links are supported" }
                val c = u.openConnection() as HttpURLConnection
                c.instanceFollowRedirects = false
                c.connectTimeout = 15_000
                c.readTimeout = 20_000
                c.useCaches = false
                c.setRequestProperty("User-Agent", userAgent)
                c.setRequestProperty("Accept-Encoding", "identity")
                // A cookie is only for the host it was given for, not for a server we are sent on to.
                headers.forEach { (k, v) -> if (!k.equals("Cookie", true) || u.host == URL(url).host) c.setRequestProperty(k, v) }
                c.setRequestProperty("Range", "bytes=0-0")
                try {
                    val code = c.responseCode
                    if (code in 300..399) {
                        val loc = c.getHeaderField("Location") ?: throw IOException("Redirect without a target")
                        current = URL(u, loc).toString()
                        return@repeat
                    }
                    if (code >= 400) throw IOException("The server answered HTTP $code")
                    val ranges = code == 206
                    val total = if (ranges) CONTENT_RANGE.find(c.getHeaderField("Content-Range") ?: "")?.groupValues?.get(3)?.toLongOrNull() ?: -1
                    else c.contentLengthLong
                    val mime = (c.contentType ?: "application/octet-stream").substringBefore(';').trim().lowercase()
                    return ProbeResult(
                        finalUrl = current,
                        totalBytes = total,
                        acceptsRanges = ranges && total > 0,
                        fileName = fileNameOf(c.getHeaderField("Content-Disposition"), URL(current), mime),
                        mimeType = mime,
                        etag = c.getHeaderField("ETag")?.takeIf { !it.startsWith("W/") }, // weak ETags are not allowed in If-Range
                        lastModified = c.getHeaderField("Last-Modified"),
                    )
                } finally {
                    c.disconnect()
                }
            }
            throw IOException("Too many redirects")
        }

        private fun decode(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)

        fun fileNameOf(disposition: String?, url: URL, mime: String): String {
            val fromHeader = disposition?.let { d ->
                Regex("filename\\*\\s*=\\s*(?:UTF-8|utf-8)''([^;]+)").find(d)?.groupValues?.get(1)?.let(::decode)
                    ?: Regex("filename\\s*=\\s*\"?([^\";]+)\"?").find(d)?.groupValues?.get(1)
            }
            val fromPath = url.path.substringAfterLast('/').takeIf { it.isNotBlank() }?.let(::decode)
            var name = sanitize(fromHeader ?: fromPath ?: "download")
            if (!name.contains('.')) mimeExt(mime)?.let { name += ".$it" }
            return name
        }

        /** No separators, control characters, or leading/trailing dots: a name can never leave its folder. */
        fun sanitize(name: String): String {
            var clean = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.', ' ')
            if (clean.isEmpty()) return "download"
            if (clean.length > 150) {
                val dot = clean.lastIndexOf('.')
                val ext = if (dot > 0 && clean.length - dot <= 10) clean.substring(dot) else ""
                var base = clean.take(150 - ext.length)
                if (base.isNotEmpty() && Character.isHighSurrogate(base.last())) base = base.dropLast(1)
                clean = base.trimEnd() + ext
            }
            return clean
        }

        private fun mimeExt(mime: String) = when (mime) {
            "application/zip" -> "zip"; "application/pdf" -> "pdf"; "video/mp4" -> "mp4"; "video/webm" -> "webm"
            "audio/mpeg" -> "mp3"; "audio/mp4" -> "m4a"; "image/jpeg" -> "jpg"; "image/png" -> "png"
            "application/vnd.android.package-archive" -> "apk"
            else -> null
        }
    }
}
