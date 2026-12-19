package dev.prism.android.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchLinksTest {
    private fun f(id: String, v: String?, a: String?, h: Int, tbr: Int = 100, ext: String = "mp4") = WatchFmt("https://cdn.test/$id", ext, v, a, h, tbr)

    private val youtube = listOf(
        f("18", "avc1.42001E", "mp4a.40.2", 360),
        f("137", "avc1.640028", "none", 1080, 4000),
        f("248", "vp9", "none", 1080, 3000, "webm"),
        f("136", "avc1.4d401f", "none", 720, 2000),
        f("140", "none", "mp4a.40.2", 0, 128, "m4a"),
        f("251", "none", "opus", 0, 160, "webm"),
        WatchFmt("https://manifest.test/x.m3u8", "mp4", "avc1", "mp4a", 1080, 5000),
    )

    @Test fun hdPairsPictureAndSound() {
        val w = WatchLinks.pick(youtube, 1080)!!
        assertEquals("https://cdn.test/137", w.video)
        assertEquals("https://cdn.test/140", w.audio)
    }

    @Test fun respectsChosenHeight() {
        assertEquals("https://cdn.test/136", WatchLinks.pick(youtube, 720)!!.video)
    }

    @Test fun lowQualityUsesTheSingleFile() {
        val w = WatchLinks.pick(youtube, 360)!!
        assertEquals("https://cdn.test/18", w.video)
        assertNull(w.audio)
    }

    @Test fun sharpSingleFileWins() {
        val w = WatchLinks.pick(listOf(f("hd", "avc1", "mp4a", 720), f("v", "avc1", "none", 1080), f("a", "none", "mp4a", 0)), 720)!!
        assertEquals("https://cdn.test/hd", w.video)
        assertNull(w.audio)
    }

    @Test fun manifestsAndEmptyGiveNull() {
        assertNull(WatchLinks.pick(listOf(WatchFmt("https://x/a.m3u8", "mp4", "avc1", "mp4a", 720, 1)), 0))
        assertNull(WatchLinks.pick(emptyList(), 0))
    }

    @Test fun pairAddressRoundTrips() {
        val w = WatchLinks("https://v.test/a?x=1&y=2 3", "https://a.test/b?z=%20")
        assertTrue(WatchLinks.isPair(w.uri()))
        assertEquals(w, WatchLinks.parsePair(w.uri()))
        assertEquals("https://v.test/only", WatchLinks("https://v.test/only").uri())
        assertNull(WatchLinks.parsePair("https://v.test/only"))
    }
}
