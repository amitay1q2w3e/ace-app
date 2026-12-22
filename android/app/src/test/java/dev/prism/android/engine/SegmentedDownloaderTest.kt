package dev.prism.android.engine

import dev.prism.android.data.SegmentState
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/** A minimal HTTP/1.1 server on plain sockets, with switchable bad behaviour. */
class TestServer(size: Int) {
    @Volatile var data: ByteArray = Random(42).nextBytes(size)
    @Volatile var etag = "\"v1\""
    @Volatile var ranges = true
    @Volatile var dropAfterBytes = -1L      // close the connection after this many bytes...
    val dropsLeft = AtomicInteger(0)        // ...for this many responses
    @Volatile var busyEvery = 0             // answer 503 to every n-th request
    @Volatile var delayPerChunkMs = 0L
    @Volatile var maxPart = Long.MAX_VALUE  // never more than this many bytes for one range
    val shiftRange = AtomicInteger(0)       // this many partial answers start one byte too late
    val requests = AtomicInteger(0)
    val bytesServed = AtomicLong(0)
    private val socket = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool()

    val url get() = "http://127.0.0.1:${socket.localPort}/files/sample%2Bfile.bin"

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val s = try { socket.accept() } catch (_: IOException) { break }
                pool.execute { runCatching { s.use { handle(it) } } }
            }
        }
    }

    private fun handle(s: Socket) {
        val input = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
        input.readLine() ?: return
        val headers = HashMap<String, String>()
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val out = s.getOutputStream()
        val n = requests.incrementAndGet()
        if (busyEvery > 0 && n > 1 && n % busyEvery == 0) {
            out.write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); out.flush(); return
        }
        val body = data
        val range = headers["range"]
        val ifRange = headers["if-range"]
        var from = 0L
        var to = body.size - 1L
        var partial = false
        if (ranges && range != null && (ifRange == null || ifRange == etag)) {
            val m = Regex("bytes=(\\d+)-(\\d*)").find(range)!!
            from = m.groupValues[1].toLong()
            if (m.groupValues[2].isNotEmpty()) to = minOf(to, m.groupValues[2].toLong())
            if (shiftRange.getAndDecrement() > 0) from++
            if (maxPart < to - from + 1) to = from + maxPart - 1
            partial = true
        }
        val head = StringBuilder()
        head.append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
        head.append("Content-Type: application/octet-stream\r\nETag: $etag\r\nConnection: close\r\n")
        if (ranges) head.append("Accept-Ranges: bytes\r\n")
        if (partial) head.append("Content-Range: bytes $from-$to/${body.size}\r\n")
        head.append("Content-Length: ${to - from + 1}\r\n\r\n")
        out.write(head.toString().toByteArray(Charsets.ISO_8859_1))
        val drop = if (dropsLeft.getAndDecrement() > 0) dropAfterBytes else -1L
        var pos = from
        var sent = 0L
        while (pos <= to) {
            if (drop >= 0 && sent >= drop) return // close mid-body
            val chunk = minOf(16 * 1024L, to - pos + 1).toInt()
            out.write(body, pos.toInt(), chunk)
            out.flush()
            pos += chunk; sent += chunk
            bytesServed.addAndGet(chunk.toLong())
            if (delayPerChunkMs > 0) Thread.sleep(delayPerChunkMs)
        }
    }

    fun stop() { socket.close(); pool.shutdownNow() }
}

class SegmentedDownloaderTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: TestServer
    private lateinit var target: File

    @Before fun setUp() {
        server = TestServer(6 * 1024 * 1024 + 123)
        target = File(tmp.root, "out.bin")
    }

    @After fun tearDown() = server.stop()

    private fun download(connections: Int, resume: List<SegmentState> = emptyList(), validator: String? = null, onProgress: (FileProgress) -> Unit = {}): SegmentedDownloader {
        val probe = SegmentedDownloader.probe(server.url)
        return SegmentedDownloader(probe, validator ?: probe.validator, target, connections, resume, onProgress = onProgress)
    }

    @Test fun probeReadsSizeNameAndValidator() {
        val p = SegmentedDownloader.probe(server.url)
        assertEquals(server.data.size.toLong(), p.totalBytes)
        assertTrue(p.acceptsRanges)
        assertEquals("sample+file.bin", p.fileName) // %2B is a plus sign, not a space
        assertEquals("\"v1\"", p.validator)
    }

    @Test fun checksTheRangeBeforeWriting() {
        fun check(header: String?) = runCatching { SegmentedDownloader.validateContentRange(header, 100, 200, 1000) }.exceptionOrNull()
        // As asked, in capitals, an unknown total, and a shorter part: all allowed by HTTP.
        listOf("bytes 100-199/1000", "BYTES 100-199/1000", "bytes 100-199/*", "bytes 100-149/1000").forEach { assertNull(it, check(it)) }
        // Not the bytes asked for: try again, and keep what is saved.
        listOf(null, "not a range", "bytes 101-199/1000", "bytes 100-200/1000", "bytes 100-99/1000", "bytes 100-199/1000 more").forEach {
            val e = check(it)
            assertTrue("$it: $e", e is IOException && e !is FileChangedException)
        }
        assertTrue(check("bytes 100-199/1001") is FileChangedException)
    }

    @Test fun aWrongRangeIsNeverWritten() {
        val d = download(1)
        server.shiftRange.set(1)
        d.run()
        assertArrayEquals(server.data, target.readBytes())
    }

    @Test fun aServerThatSendsShorterPartsStillWorks() {
        val d = download(8)
        server.maxPart = 512 * 1024L
        d.run()
        assertArrayEquals(server.data, target.readBytes())
    }

    @Test fun downloadsWithManyConnections() {
        var last: FileProgress? = null
        download(8) { last = it }.run()
        assertArrayEquals(server.data, target.readBytes())
        assertEquals(server.data.size.toLong(), last!!.downloaded)
        assertTrue(last!!.segments.all { it.done == it.end })
        assertTrue("used several connections", server.requests.get() >= 8)
    }

    @Test fun fallsBackToOneStreamWithoutRanges() {
        server.ranges = false
        download(8).run()
        assertArrayEquals(server.data, target.readBytes())
    }

    @Test fun survivesDroppedConnections() {
        server.dropAfterBytes = 300 * 1024L
        server.dropsLeft.set(10)
        download(6).run()
        assertArrayEquals(server.data, target.readBytes())
    }

    @Test fun retriesADroppedStreamWithoutRanges() {
        server.ranges = false
        server.dropAfterBytes = 1024 * 1024L
        server.dropsLeft.set(3)
        download(4).run()
        assertArrayEquals(server.data, target.readBytes())
    }

    @Test fun survivesABusyServer() {
        server.busyEvery = 3
        download(8).run()
        assertArrayEquals(server.data, target.readBytes())
    }

    @Test fun pausesAndResumesWithoutStartingOver() {
        server.delayPerChunkMs = 25 // about 1.3 MB/s per connection: the run takes several seconds
        var saved: List<SegmentState> = emptyList()
        val first = download(2) { saved = it.segments }
        val t = Thread {
            try { first.run(); fail("should have been canceled") } catch (_: DownloadCanceledException) {}
        }
        t.start()
        Thread.sleep(3_000) // past the first flush (2 s)
        first.cancel()
        t.join(15_000)
        assertFalse("pause must be quick", t.isAlive)
        val safeBytes = saved.sumOf { it.done - it.start }
        assertTrue("some progress was saved", safeBytes > 0)
        assertTrue("not finished yet", safeBytes < server.data.size)

        // Resume at a network-like pace (about 3 MB/s per connection) rather than instantly over
        // loopback, where the server would fill megabytes of socket buffers ahead of the reader.
        server.delayPerChunkMs = 5
        val servedBefore = server.bytesServed.get()
        val second = download(4, resume = saved, validator = "\"v1\"")
        assertTrue(second.resumed)
        second.run()
        assertArrayEquals(server.data, target.readBytes())
        val servedForResume = server.bytesServed.get() - servedBefore
        val detail = "fetched=$servedForResume total=${server.data.size} safe=$safeBytes missing=${server.data.size - safeBytes} saved=$saved requests=${server.requests.get()}"
        println(detail)
        // What was saved is never fetched again; a split range can overlap by what is in flight.
        assertTrue("resume fetched only what was missing: $detail", servedForResume <= server.data.size - safeBytes + 512 * 1024)
    }

    @Test fun refusesToMixTwoVersionsOfAFile() {
        server.delayPerChunkMs = 25
        var saved: List<SegmentState> = emptyList()
        val first = download(2) { saved = it.segments }
        val t = Thread { runCatching { first.run() } }
        t.start(); Thread.sleep(3_000); first.cancel(); t.join(15_000)
        assertTrue(saved.sumOf { it.done - it.start } > 0)

        // The file is replaced on the server (same size, new content and ETag).
        server.delayPerChunkMs = 0
        server.data = Random(7).nextBytes(server.data.size)
        server.etag = "\"v2\""
        try {
            download(4, resume = saved, validator = "\"v1\"").run()
            fail("expected FileChangedException")
        } catch (_: FileChangedException) {
        }
    }

    @Test fun ignoresInconsistentResumeState() {
        // Saved ranges that do not cover the file are discarded: the download starts clean.
        val bogus = listOf(SegmentState(0, 100, 50))
        val d = download(4, resume = bogus)
        assertFalse(d.resumed)
        d.run()
        assertArrayEquals(server.data, target.readBytes())
    }

    @Test fun fileNamesCannotEscapeTheirFolder() {
        assertEquals("_.._etc_passwd", SegmentedDownloader.sanitize("../../etc/passwd"))
        assertEquals("download", SegmentedDownloader.sanitize("..."))
        assertEquals("a_b", SegmentedDownloader.sanitize("a\u0000b"))
        val long = SegmentedDownloader.sanitize("x".repeat(300) + ".mp4")
        assertTrue(long.endsWith(".mp4") && long.length <= 150)
        val name = SegmentedDownloader.fileNameOf("attachment; filename*=UTF-8''%E2%9C%93%20report.pdf", URL("https://h/x"), "application/pdf")
        assertEquals("✓ report.pdf", name)
        assertEquals("download.zip", SegmentedDownloader.fileNameOf(null, URL("https://h/"), "application/zip"))
    }
}
