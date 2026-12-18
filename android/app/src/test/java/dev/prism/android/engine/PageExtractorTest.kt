package dev.prism.android.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageExtractorTest {
    @Test
    fun supportedSitesOnly() {
        assertEquals("Instagram", PageExtractor.siteOf("https://www.instagram.com/reel/abc/"))
        assertEquals("TikTok", PageExtractor.siteOf("https://vm.tiktok.com/ZM123/"))
        assertEquals("Facebook", PageExtractor.siteOf("https://fb.watch/xyz/"))
        assertEquals("Facebook", PageExtractor.siteOf("https://m.facebook.com/watch/?v=1"))
        assertEquals("X", PageExtractor.siteOf("https://x.com/a/status/1"))
        assertEquals("X", PageExtractor.siteOf("https://twitter.com/a/status/1"))
        assertNull(PageExtractor.siteOf("https://www.youtube.com/watch?v=1"))
        assertNull(PageExtractor.siteOf("https://notinstagram.com/reel/1"))
        assertNull(PageExtractor.siteOf("https://instagram.com.evil.example/reel/1"))
        assertFalse(PageExtractor.supports("javascript:alert(1)"))
    }

    @Test
    fun readsWhatTheScriptCollected() {
        // evaluateJavascript hands back the returned string as a JSON string literal.
        val inner = """{"found":[
            {"url":"https://cdn.example/v/low.mp4","w":360,"h":640,"br":0,"src":"versions"},
            {"url":"https://cdn.example/v/high.mp4","w":720,"h":1280,"br":0,"src":"versions"},
            {"url":"https://googleads.g.doubleclick.net/ad.mp4","w":0,"h":0,"br":0,"src":"video"},
            {"url":"blob:https://x.com/1","w":0,"h":0,"br":0,"src":"video"}
          ],"meta":{"title":"  A reel  ","image":"https://cdn.example/p.jpg"},"ready":"complete"}"""
        val raw = kotlinx.serialization.json.Json.encodeToString(kotlinx.serialization.serializer<String>(), inner)
        val snap = PageExtractor.parseCollected(raw)
        assertNotNull(snap)
        snap!!
        assertEquals(listOf("https://cdn.example/v/high.mp4", "https://cdn.example/v/low.mp4"), snap.videos.map { it.url })
        assertEquals("A reel", snap.title)
        assertEquals("https://cdn.example/p.jpg", snap.image)
        assertTrue(snap.ready)
    }

    @Test
    fun badResultsAreIgnored() {
        assertNull(PageExtractor.parseCollected(null))
        assertNull(PageExtractor.parseCollected("null"))
        assertNull(PageExtractor.parseCollected("\"not json\""))
    }

    @Test
    fun ranksTallestThenBitrateAndPicksClosest() {
        val v = listOf(
            PageVideo("https://a/1", height = 720, bitrate = 1_000),
            PageVideo("https://a/2", height = 720, bitrate = 2_000),
            PageVideo("https://a/3", height = 1080),
            PageVideo("https://a/4", height = 360),
            PageVideo("https://a/1", height = 720, bitrate = 1_000),
        )
        assertEquals(listOf("https://a/3", "https://a/2", "https://a/1", "https://a/4"), PageExtractor.rank(v).map { it.url })
        assertEquals(listOf(1080, 720, 360), PageExtractor.choices(v).map { it.height })
        assertEquals("https://a/2", PageExtractor.closest(v, 700)?.url)
        assertEquals("https://a/3", PageExtractor.closest(v, 0)?.url)
    }

    @Test
    fun fileNamesFromTitles() {
        assertEquals("Sunset at the beach.mp4", PageExtractor.fileName("Sunset at the beach #travel @friend\nsecond line", "Instagram"))
        assertEquals("TikTok video.mp4", PageExtractor.fileName("   ", "TikTok"))
        assertFalse(PageExtractor.fileName("a/b\\c:d", "X").contains('/'))
    }
}
