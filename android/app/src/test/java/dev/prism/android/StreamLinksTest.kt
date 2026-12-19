package dev.prism.android

import dev.prism.android.playback.StreamLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamLinksTest {
    @Test fun addressesRoundTrip() {
        val page = "https://music.youtube.com/watch?v=abc&list=x"
        val uri = StreamLinks.uriFor(page)
        assertTrue(StreamLinks.isStream(uri))
        assertFalse(StreamLinks.isStream("content://media/1"))
        assertEquals(page, StreamLinks.pageOf(uri))
        assertEquals("ace-stream", java.net.URI(uri).scheme)
    }

    @Test fun linksExpireBeforeYouTubeSays() {
        val now = 1_700_000_000_000L
        val exp = now / 1000 + 6 * 3600
        assertEquals(exp * 1000 - 600_000, StreamLinks.expiry("https://r1.googlevideo.com/videoplayback?expire=$exp&itag=140", now))
        assertEquals(now + 7_200_000, StreamLinks.expiry("https://cdn.example/a.m4a", now))
        assertEquals(now + 7_200_000, StreamLinks.expiry("https://x/v?expire=${now / 1000 - 5}", now))
    }
}
