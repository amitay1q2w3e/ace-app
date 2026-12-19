package dev.prism.android.engine

import dev.prism.android.data.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3Test {
    private fun v(h: Int) = QualityOption("v$h", Kind.VIDEO, "${h}p", "", -1, "sel", height = h)
    private val opts = listOf(v(1080), v(720), v(480), v(360), v(240),
        QualityOption("mp3", Kind.AUDIO, "MP3", "", -1, "ba", audioFormat = "mp3"),
        QualityOption("m4a", Kind.AUDIO, "M4A", "", -1, "ba", audioFormat = "m4a"))

    @Test fun presetsPickOnlyWhatIsOffered() {
        assertEquals("mp3", MediaOptions.forPreset(opts, "music", 1080)!!.id)
        assertEquals("v720", MediaOptions.forPreset(opts, "video", 720)!!.id)
        assertEquals("v360", MediaOptions.forPreset(opts, "lowdata", 1080)!!.id)
        assertEquals("v1080", MediaOptions.forPreset(opts, "original", 720)!!.id)
        assertEquals("v720", MediaOptions.forPreset(opts, "ask", 720)!!.id)
        val audioOnly = opts.filter { it.kind == Kind.AUDIO }
        assertEquals("m4a", MediaOptions.forPreset(audioOnly, "original", 720)!!.id)
        assertEquals("mp3", MediaOptions.forPreset(audioOnly, "lowdata", 720)!!.id)
        assertEquals("v144", MediaOptions.forPreset(listOf(v(240), v(144)), "lowdata", 0)!!.id)
        assertNull(MediaOptions.forPreset(emptyList(), "music", 0))
    }

    @Test fun findsEveryLinkOnce() {
        val text = "watch https://youtu.be/abc123, and (https://vimeo.com/123456).\nhttps://youtu.be/abc123 again http://x.co"
        assertEquals(listOf("https://youtu.be/abc123", "https://vimeo.com/123456", "http://x.co"), MediaOptions.links(text))
        assertEquals(50, MediaOptions.links((1..80).joinToString(" ") { "https://site.com/v$it" }).size)
    }

    @Test fun eachPlatformHasItsAdapter() {
        assertEquals("instagram", Sites.of("https://www.instagram.com/reel/x")!!.id)
        assertEquals(Sites.Way.PAGE, Sites.of("https://vm.tiktok.com/x")!!.way)
        assertEquals("youtube", Sites.of("https://m.youtube.com/watch?v=x")!!.id)
        assertEquals(Sites.Way.ENGINE, Sites.of("https://old.reddit.com/r/a/comments/b")!!.way)
        assertEquals("soundcloud", Sites.of("https://soundcloud.com/a/b")!!.id)
        assertNull(Sites.of("https://example.com/file.mp4"))
        assertNull(Sites.of("ftp://youtube.com/x"))
        assertTrue(MediaEngine.isYouTube("https://youtu.be/x"))
        assertEquals("X", PageExtractor.siteOf("https://twitter.com/a/status/1"))
        assertNull(PageExtractor.siteOf("https://vimeo.com/1"))
    }
}
