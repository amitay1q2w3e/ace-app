package dev.prism.android.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSnifferTest {
    @Test
    fun addressesWithoutASchemeGetHttps() {
        assertEquals("https://archive.org", MediaSniffer.toUrl("archive.org"))
        assertEquals("https://example.com/path?q=1", MediaSniffer.toUrl("  example.com/path?q=1 "))
        assertEquals("https://m.youtube.com:443/watch", MediaSniffer.toUrl("m.youtube.com:443/watch"))
    }

    @Test
    fun webAddressesStayAsTheyAre() {
        assertEquals("https://vimeo.com/76979871", MediaSniffer.toUrl("https://vimeo.com/76979871"))
        assertEquals("HTTP://EXAMPLE.COM/", MediaSniffer.toUrl("HTTP://EXAMPLE.COM/"))
    }

    @Test
    fun anythingElseIsSearchedNeverOpened() {
        assertEquals("https://duckduckgo.com/?q=big+buck+bunny", MediaSniffer.toUrl("big buck bunny"))
        assertEquals(MediaSniffer.search("file:///etc/passwd"), MediaSniffer.toUrl("file:///etc/passwd"))
        assertEquals(MediaSniffer.search("javascript:alert(document.cookie)"), MediaSniffer.toUrl("javascript:alert(document.cookie)"))
        assertEquals(MediaSniffer.search("content://media/external"), MediaSniffer.toUrl("content://media/external"))
        assertEquals(MediaSniffer.search("192.168.1.1"), MediaSniffer.toUrl("192.168.1.1"))
        assertEquals(MediaSniffer.search("https://exa mple.com"), MediaSniffer.toUrl("https://exa mple.com"))
        assertNull(MediaSniffer.toUrl("   "))
    }

    @Test
    fun playlistsRankAboveFilesAboveSongs() {
        assertEquals(3, MediaSniffer.rank("https://cdn.example.com/hls/master.m3u8?token=abc"))
        assertEquals(3, MediaSniffer.rank("https://cdn.example.com/dash/manifest.mpd"))
        assertEquals(2, MediaSniffer.rank("https://archive.org/download/x/Big_Buck_Bunny.MP4"))
        assertEquals(1, MediaSniffer.rank("https://example.com/song.mp3#t=10"))
        assertEquals(0, MediaSniffer.rank("https://example.com/watch.html"))
        assertEquals(0, MediaSniffer.rank("https://rr1.googlevideo.com/videoplayback?mime=video%2Fmp4"))
        assertEquals(0, MediaSniffer.rank("blob:https://example.com/0f7c"))
        assertEquals(0, MediaSniffer.rank("data:video/mp4;base64,AAAA"))
    }

    @Test
    fun extensionComesFromTheFileNameOnly() {
        assertEquals("", MediaSniffer.extension("https://example.com/v1.2/stream"))
        assertEquals("mp4", MediaSniffer.extension("https://example.com/v1.2/clip.mp4?next=1.m3u8"))
        assertEquals("", MediaSniffer.extension("https://example.com"))
        assertEquals("", MediaSniffer.extension("https://cdn.example.com/"))
    }

    @Test
    fun adServersAreLeftOut() {
        assertTrue(MediaSniffer.isLikelyAd("https://s0.2mdn.net/videoplayback/1/ad.mp4"))
        assertTrue(MediaSniffer.isLikelyAd("https://ads.example.com/v.mp4"))
        assertFalse(MediaSniffer.isLikelyAd("https://archive.org/download/x/x.mp4"))
        assertFalse(MediaSniffer.isLikelyAd("https://roads.example.com/x.mp4"))
        assertFalse(MediaSniffer.isLikelyAd("https://doubleclick.net.example.com/x.mp4"))
        assertTrue(MediaSniffer.isVideoish("https://cdn.example.com/master.m3u8"))
        assertFalse(MediaSniffer.isVideoish("https://cdn.example.com/song.mp3"))
        assertFalse(MediaSniffer.isVideoish("https://pubads.g.doubleclick.net/x.mp4"))
    }

    @Test
    fun candidatesTryThePlayerThenThePageThenTheFiles() {
        val c = MediaSniffer.candidates(
            listOf("https://player.vimeo.com/video/1", "https://news.example.com/story", null),
            listOf("https://s0.2mdn.net/ad.mp4", "https://cdn.example.com/master.m3u8", "https://cdn.example.com/a.mp4", "https://cdn.example.com/b.mp4"),
        )
        assertEquals(
            listOf("https://player.vimeo.com/video/1", "https://news.example.com/story", "https://cdn.example.com/master.m3u8", "https://cdn.example.com/a.mp4"),
            c,
        )
        // The same page twice counts once; non-web links never get through.
        assertEquals(
            listOf("https://archive.org/details/x", "https://archive.org/download/x/x.mp4"),
            MediaSniffer.candidates(listOf("https://archive.org/details/x", "https://archive.org/details/x", "blob:https://archive.org/1"), listOf("https://archive.org/download/x/x.mp4")),
        )
    }

    @Test
    fun addressBarShowsTheRealHost() {
        assertEquals("archive.org", MediaSniffer.displayHost("https://www.archive.org/details/x?y#z"))
        assertEquals("evil.example", MediaSniffer.displayHost("https://bank.example@evil.example/login"))
        assertEquals("https://a.example/x?y", MediaSniffer.pageKey("https://a.example/x?y#t=3"))
    }

    @Test
    fun onlyWebLinksPass() {
        assertTrue(MediaSniffer.isHttp("HTTPS://EXAMPLE.COM/"))
        assertFalse(MediaSniffer.isHttp("https://a b.com"))
        assertFalse(MediaSniffer.isHttp(null))
        assertFalse(MediaSniffer.isHttp("ftp://example.com/file"))
    }

    @Test
    fun foundLabelsSayWhatWasFound() {
        val page = "https://example.com/watch"
        assertEquals("Video found", FoundMedia(page, page, null, "", isVideo = true).label)
        assertEquals("Audio found", FoundMedia(page, page, null, "", isVideo = false).label)
        assertEquals("Video or audio found", FoundMedia(page, page, "$page.m3u8", "", isVideo = null).label)
    }
}
