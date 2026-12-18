package dev.prism.android.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    @Test fun wordsAreSearch() {
        assertTrue(Playlists.isSearchText("lofi hip hop"))
        assertTrue(Playlists.isSearchText("  eminem  "))
        assertTrue(Playlists.isSearchText("שיר חדש"))
    }

    @Test fun linksAreNotSearch() {
        assertFalse(Playlists.isSearchText("https://youtu.be/abc"))
        assertFalse(Playlists.isSearchText("look at this https://x.com/a/status/1"))
        assertFalse(Playlists.isSearchText("example.com/video"))
        assertFalse(Playlists.isSearchText("youtube.com"))
        assertFalse(Playlists.isSearchText("   "))
    }

    @Test fun flatSearchResultsKeepChannelAndThumbnail() {
        val json = """{"title":"q","extractor_key":"YoutubeSearch","entries":[
            {"ie_key":"Youtube","id":"abc123","url":"https://www.youtube.com/watch?v=abc123","title":"Song","duration":201.0,"channel":"Band",
             "thumbnails":[{"url":"https://i.ytimg.com/vi/abc123/hq720.jpg"}]},
            {"ie_key":"Youtube","id":"def456","url":"def456","title":"Other","uploader":"Someone"}]}"""
        val info = Playlists.parse(json, "q")
        assertEquals(2, info.entries.size)
        assertEquals("Band", info.entries[0].uploader)
        assertEquals("https://i.ytimg.com/vi/abc123/hq720.jpg", info.entries[0].thumbnail)
        assertEquals(201, info.entries[0].durationSec)
        assertEquals("https://www.youtube.com/watch?v=def456", info.entries[1].url)
        assertEquals("https://i.ytimg.com/vi/def456/mqdefault.jpg", info.entries[1].thumbnail)
        assertEquals("Someone", info.entries[1].uploader)
    }
}
