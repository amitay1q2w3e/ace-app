package dev.prism.android.music

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parsers checked against trimmed real YouTube Music answers (src/test/resources/ytmusic). */
class YtMusicTest {
    private fun load(name: String) =
        Json.parseToJsonElement(javaClass.classLoader!!.getResource("ytmusic/$name.json")!!.readText()) as JsonObject

    @Test fun songSearchHasArtistAlbumDurationCover() {
        val songs = YtMusic.parseSearch(load("songs"), MusicKind.SONG)
        assertTrue(songs.isNotEmpty())
        val s = songs.first()
        assertEquals("Harder, Better, Faster, Stronger", s.title)
        assertEquals("JhulBGMA7G4", s.id)
        assertEquals("Daft Punk", s.artist)
        assertEquals("Discovery", s.album)
        assertEquals(227, s.durationSec)
        assertTrue(s.cover, s.cover.contains("=w544-h544"))
        assertEquals("https://music.youtube.com/watch?v=JhulBGMA7G4", s.url)
    }

    @Test fun albumAndArtistAndPlaylistSearch() {
        val albums = YtMusic.parseSearch(load("albums"), MusicKind.ALBUM)
        assertEquals("Random Access Memories", albums.first().title)
        assertEquals("Daft Punk", albums.first().artist)
        assertEquals("2013", albums.first().year)
        assertTrue(albums.first().id.startsWith("MPREb_"))
        val artists = YtMusic.parseSearch(load("artists"), MusicKind.ARTIST)
        assertEquals("Daft Punk", artists.first().title)
        assertTrue(artists.first().id.startsWith("UC"))
        val lists = YtMusic.parseSearch(load("playlists"), MusicKind.PLAYLIST)
        assertTrue(lists.first().id.startsWith("VL"))
        assertTrue(lists.first().url.startsWith("https://music.youtube.com/playlist?list=PL"))
    }

    @Test fun albumPageFillsTagsFromHeader() {
        val p = YtMusic.parseAlbum(load("album"))
        assertEquals("Discovery", p.title)
        assertEquals("Daft Punk", p.artist)
        assertEquals("2001", p.year)
        assertTrue(p.cover.isNotEmpty())
        val t = p.tracks.first()
        assertEquals("One More Time", t.title)
        assertEquals("FGBhQbmPwH8", t.id)
        assertEquals(1, t.trackNo)
        assertEquals("Daft Punk", t.artist)
        assertEquals("Discovery", t.album)
        assertEquals(321, t.durationSec)
        assertEquals(p.cover, t.cover)
        assertEquals(2, p.tracks[1].trackNo)
    }

    @Test fun artistPageHasTopSongsAndAlbums() {
        val p = YtMusic.parseArtist(load("artist"))
        assertEquals("Daft Punk", p.title)
        assertTrue(p.tracks.isNotEmpty())
        assertTrue(p.tracks.first().artist.startsWith("Daft Punk"))
        assertTrue(p.tracks.first().album.isNotEmpty())
        assertTrue(p.albums.isNotEmpty())
        assertTrue(p.albums.all { it.kind == MusicKind.ALBUM && it.id.startsWith("MPREb_") })
    }

    @Test fun playlistPageTracksHaveArtists() {
        val p = YtMusic.parsePlaylist(load("playlist"))
        assertEquals("Daft Punk. Mejores Canciones", p.title)
        assertTrue(p.tracks.size >= 3)
        assertEquals("Daft Punk", p.tracks.first().artist)
        assertEquals(249, p.tracks.first().durationSec)
    }

    @Test fun coverUrlsAreEnlarged() {
        assertEquals("https://a.googleusercontent.com/x=w544-h544-l90-rj", YtMusic.bigger("https://a.googleusercontent.com/x=w120-h120-l90-rj"))
        assertEquals("https://yt3.ggpht.com/abc=s544", YtMusic.bigger("https://yt3.ggpht.com/abc=s192"))
        assertEquals("", YtMusic.bigger("http://insecure/x"))
    }

    @Test fun pastedLinks() {
        assertEquals(MusicKind.ALBUM to "MPREb_7ltM34kr0mH", YtMusic.pageIdOf("https://music.youtube.com/browse/MPREb_7ltM34kr0mH"))
        assertEquals(MusicKind.PLAYLIST to "PLabc", YtMusic.pageIdOf("https://music.youtube.com/playlist?list=PLabc&si=x"))
        assertEquals(MusicKind.ARTIST to "UCRr1xG_2WIDs18a6cIiCxeA", YtMusic.pageIdOf("https://music.youtube.com/channel/UCRr1xG_2WIDs18a6cIiCxeA"))
        assertEquals(null, YtMusic.pageIdOf("daft punk"))
    }

    @Test fun searchHasANextPageAndTheNextPageParses() {
        assertTrue(YtMusic.nextToken(load("songs")) != null)
        val more = load("search_songs_more")
        val songs = YtMusic.parseSearch(more, MusicKind.SONG)
        assertTrue(songs.isNotEmpty())
        assertTrue(songs.all { it.kind == MusicKind.SONG && it.id.length == 11 })
        assertTrue(YtMusic.nextToken(more) != null)
    }

    @Test fun artistPageLinksToAllSongsAndAllAlbums() {
        val p = YtMusic.parseArtist(load("artist"))
        assertTrue(p.allSongs, p.allSongs.startsWith("VL"))
        assertTrue(p.allAlbums?.id.orEmpty().startsWith("MPAD"))
        assertTrue(p.allAlbums?.params.orEmpty().isNotEmpty())
    }

    @Test fun allAlbumsGridParses() {
        val albums = YtMusic.parseGrid(load("artist_albums"), "Daft Punk")
        assertEquals(3, albums.size)
        assertTrue(albums.all { it.kind == MusicKind.ALBUM && it.id.startsWith("MPRE") && it.artist == "Daft Punk" })
        assertTrue(albums.first().cover.contains("=w544-h544"))
        assertTrue(albums.any { it.year.length == 4 })
    }
}
