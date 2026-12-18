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

class SongTagsTest {
    @Test fun metaArgEscapesPercentAndColon() {
        assertEquals("before_dl:ace RAM\\: 10%%:ace (?P<meta_album>.+)", MediaEngine.metaArg("meta_album", "RAM: 10%"))
        assertEquals("before_dl:ace Discovery:ace (?P<meta_album>.+)", MediaEngine.metaArg("meta_album", "Discovery"))
        assertEquals("before_dl:ace a b:ace (?P<meta_title>.+)", MediaEngine.metaArg("meta_title", " a\nb "))
    }

    @Test fun tagsOnlyWhenKnown() {
        val t = dev.prism.android.data.DownloadTask(id = "1", url = "u", kind = dev.prism.android.data.Kind.AUDIO, title = "x",
            tagTitle = "One More Time", tagArtist = "Daft Punk", tagAlbum = "Discovery", tagTrack = 1)
        val tags = MediaEngine.songTags(t).toMap()
        assertEquals("One More Time", tags["meta_title"])
        assertEquals("Daft Punk", tags["meta_album_artist"])
        assertEquals("1", tags["meta_track"])
        assertEquals(null, tags["meta_date"])
        assertTrue(MediaEngine.songTags(t.copy(tagTitle = "", tagArtist = "", tagAlbum = "", tagTrack = 0)).isEmpty())
    }

    @Test fun songFileNameIsSafe() {
        val t = dev.prism.android.data.DownloadTask(id = "1", url = "u", kind = dev.prism.android.data.Kind.AUDIO, title = "x",
            tagTitle = "What? / Why: <yes>", tagArtist = "AC/DC")
        assertEquals("AC_DC - What_ _ Why_ _yes_.mp3", dev.prism.android.DownloadManager.songFileName(t, "mp3"))
    }
}
