package dev.prism.android.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewFixesTest {
    private fun b(vararg x: Int) = ByteArray(x.size) { x[it].toByte() }

    @Test fun mediaMagic() {
        assertTrue(MediaCheck.looksLikeMedia(b(0, 0, 0, 0x20) + "ftypisom".toByteArray()))
        assertTrue(MediaCheck.looksLikeMedia(b(0x1A, 0x45, 0xDF, 0xA3, 1)))
        assertTrue(MediaCheck.looksLikeMedia("ID3\u0004".toByteArray()))
        assertFalse(MediaCheck.looksLikeMedia("{\"error\":\"expired\"}".toByteArray()))
        assertFalse(MediaCheck.looksLikeMedia("<html>".toByteArray()))
    }

    @Test fun textDetection() {
        assertTrue(MediaCheck.looksLikeText("{\"status\":\"fail\",\"message\":\"bad signature\"}".toByteArray()))
        assertFalse(MediaCheck.looksLikeText(b(0, 0, 0, 0x20, 0x66, 0x74, 0x79, 0x70, 0, 1, 2, 3, 0x80, 0x90)))
    }

    @Test fun sixtyEightByteJsonIsRejected() {
        val f = java.io.File.createTempFile("ace", ".mp4")
        f.writeText("{\"error\":{\"message\":\"URL signature expired\",\"code\":403},\"x\":1}")
        val e = runCatching { MediaCheck.requireMedia(f) }.exceptionOrNull()
        assertTrue(e is NotMediaException)
        f.delete()
    }

    @Test fun parserUncertaintyAndUnknownLargeFilesAreRejected() {
        val f = java.io.File.createTempFile("ace", ".mp4")
        val header = byteArrayOf(0, 0, 0, 16, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        f.writeBytes(header + ByteArray(MediaCheck.MIN_MEDIA_BYTES.toInt() - header.size))
        try {
            val known = MediaCheck.Probe(video = true, audio = true, durationUs = 0, width = 640, height = 360)
            assertEquals(known, MediaCheck.requireVerifiedMedia(f, wantVideo = true, wantAudio = false) { known })

            val error = runCatching {
                MediaCheck.requireVerifiedMedia(f, wantVideo = true, wantAudio = false) { null }
            }.exceptionOrNull()
            assertTrue(error is NotMediaException)
            assertTrue(error!!.message!!.contains("couldn't verify"))

            f.writeBytes(ByteArray(MediaCheck.MIN_MEDIA_BYTES.toInt()) { (it * 7 + 1).toByte() })
            assertTrue(runCatching { MediaCheck.requireMedia(f) }.exceptionOrNull() is NotMediaException)
        } finally {
            f.delete()
        }
    }

    @Test fun playlistLinks() {
        assertTrue(Playlists.isPlaylistLink("https://www.youtube.com/playlist?list=PL123"))
        assertTrue(Playlists.isPlaylistLink("https://www.youtube.com/@someone/videos"))
        assertTrue(Playlists.isPlaylistLink("https://www.instagram.com/someone/reels/"))
        assertFalse(Playlists.isPlaylistLink("https://www.youtube.com/watch?v=abc&list=PL123"))
        assertFalse(Playlists.isPlaylistLink("https://www.instagram.com/reel/Cabc/"))
    }

    @Test fun playlistParse() {
        val json = """noise {"title":"My list","extractor_key":"YoutubeTab","entries":[
            {"url":"abc123","ie_key":"Youtube","title":"One","duration":61},
            {"url":"https://www.youtube.com/watch?v=def","title":"Two"},
            {"url":"not a link"}]}"""
        val p = Playlists.parse(json, "x")
        assertEquals("My list", p.title)
        assertEquals(2, p.entries.size)
        assertEquals("https://www.youtube.com/watch?v=abc123", p.entries[0].url)
        assertEquals(61, p.entries[0].durationSec)
    }

    @Test fun clientFallbackArgs() {
        assertNull(MediaEngine.youtubeArgs(0, ""))
        assertEquals("youtube:player_client=tv,web_safari", MediaEngine.youtubeArgs(1, ""))
        val tok = "A".repeat(40)
        assertEquals("youtube:po_token=web.gvs+$tok", MediaEngine.youtubeArgs(0, tok))
        assertEquals("youtube:player_client=android_vr,ios,mweb;po_token=web.gvs+$tok", MediaEngine.youtubeArgs(2, "web.gvs+$tok"))
        assertNull(MediaEngine.youtubeArgs(0, "bad token; --exec rm"))
    }

    @Test fun retryableErrors() {
        assertTrue(MediaEngine.isRetryable(Exception("ERROR: unable to download video data: HTTP Error 403: Forbidden")))
        assertTrue(MediaEngine.isRetryable(Exception("ERROR: [youtube] x: Sign in to confirm you’re not a bot")))
        assertFalse(MediaEngine.isRetryable(Exception("ERROR: Unsupported URL: https://x")))
    }

    @Test fun realFileProbe() {
        fun probe(mime: String, size: Long) = ProbeResult(
            finalUrl = "https://x/y", totalBytes = size, acceptsRanges = true, mimeType = mime,
            fileName = "y", etag = null, lastModified = null,
        )
        assertFalse(Analyzer.isRealFile(probe("application/json", 68)))
        assertFalse(Analyzer.isRealFile(probe("video/mp4", 68)))
        assertTrue(Analyzer.isRealFile(probe("video/mp4", 50_000_000)))
        assertTrue(Analyzer.isRealFile(probe("application/zip", 300)))
    }
}
