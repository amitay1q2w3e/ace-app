package dev.prism.android.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.IOException

class SpotifyImportTest {
    private fun song(title: String, artist: String, sec: Int) = MusicItem(kind = MusicKind.SONG, id = title + artist + sec, title = title, artist = artist, durationSec = sec)

    @Test fun readsLinks() {
        val id = "37i9dQZF1DXcBWIGoYBM5M"
        assertEquals("spotify:playlist:$id", SpotifyImport.idOf("https://open.spotify.com/playlist/$id?si=abc"))
        assertEquals("spotify:album:$id", SpotifyImport.idOf("Listen: https://open.spotify.com/intl-de/album/$id"))
        assertEquals("spotify:track:$id", SpotifyImport.idOf("spotify:track:$id"))
        assertNull(SpotifyImport.idOf("https://open.spotify.com/artist/$id"))
        assertNull(SpotifyImport.idOf("spotify songs"))
        assertNull(SpotifyImport.idOf("https://example.com/playlist/$id"))
    }

    @Test fun readsThePlaylistPage() {
        val html = """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{"name":"Mix","subtitle":"Me",
            "coverArt":{"sources":[{"url":"https://i.scdn.co/a"}]},"trackList":[{"title":"One","subtitle":"A,\u00a0B","duration":200500},{"title":"","subtitle":"x","duration":1}]}}}}}}</script></html>"""
        val s = SpotifyImport.parse(html)
        assertEquals("Mix", s.name)
        assertEquals(listOf(SpotifyImport.Wanted("One", "A, B", 200)), s.songs)
        assertThrows(IOException::class.java) { SpotifyImport.parse("<html>nothing</html>") }
        assertThrows(IOException::class.java) { SpotifyImport.parse("""<script id="__NEXT_DATA__">{"props":{"pageProps":{"status":404}}}</script>""") }
    }

    @Test fun picksTheRightSongOrNone() {
        val want = SpotifyImport.Wanted("Hello - Remastered 2011", "Adele", 295)
        val right = song("Hello", "Adele", 296)
        assertEquals(right, SpotifyImport.pick(want, listOf(song("Hello", "Lionel Richie", 250), song("Hello (Live)", "Adele", 340), right)))
        assertNull(SpotifyImport.pick(want, listOf(song("Goodbye", "Adele", 295), song("Hello", "Somebody", 200))))
        // Titles in other alphabets still match.
        val hebrew = song("שיר", "זמר", 180)
        assertEquals(hebrew, SpotifyImport.pick(SpotifyImport.Wanted("שיר", "זמר", 181), listOf(hebrew)))
    }

    @Test fun readsSeveralLinksEvenWhenTheyRunTogether() {
        val a = "37i9dQZF1DXcBWIGoYBM5M"; val b = "37i9dQZF1DX0XUsuxWHRQd"
        assertEquals(listOf("spotify:playlist:$a", "spotify:album:$b"), SpotifyImport.idsOf("https://open.spotify.com/playlist/${a}https://open.spotify.com/album/$b?si=1 https://open.spotify.com/playlist/$a"))
    }

    @Test fun readsSongListFiles() {
        val l = SongList.parse("\uFEFFPlaylist,Song,Artist\r\nGym,\"Hello, Again\",\"A \"\"B\"\"\"\r\nCar,Two,C\r\nGym,Three,D\r\n", "x.csv")
        assertEquals(listOf("Gym", "Car"), l.map { it.name })
        assertEquals(listOf(SpotifyImport.Wanted("Hello, Again", "A \"B\"", 0), SpotifyImport.Wanted("Three", "D", 0)), l[0].songs)
        // An exporter's file: other column names, no playlist column.
        val e = SongList.parse("\"Track URI\",\"Track Name\",\"Artist Name(s)\",\"Duration (ms)\"\n\"spotify:track:1\",\"One\",\"A;B\",\"200500\"", "Road trip.csv").single()
        assertEquals("Road trip", e.name); assertEquals(SpotifyImport.Wanted("One", "A;B", 200), e.songs.single())
        // No column names, and semicolons.
        assertEquals(SpotifyImport.Wanted("S", "A", 0), SongList.parse("P;S;A", "f").single().songs.single())
        assertThrows(IOException::class.java) { SongList.parse("", "f") }
        assertThrows(IOException::class.java) { SongList.parse("just some words\nmore words", "f") }
    }

    /** The real services, only when asked for (ACE_LIVE=1). */
    @Test fun opensARealPlaylist() {
        assumeTrue(System.getenv("ACE_LIVE") == "1")
        var last = 0 to 0
        val p = SpotifyImport.open("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M") { d, t -> last = maxOf(last.first, d) to t }
        println("LIVE spotify: ${p.title} · ${p.artist} · ${p.tracks.size} matched, progress $last; " + p.tracks.take(3).joinToString { "${it.artist} - ${it.title}" })
        assertTrue(p.tracks.size >= last.second / 2)
        assertEquals(last.second, last.first)
    }

    @Test fun matchesARealSongList() {
        assumeTrue(System.getenv("ACE_LIVE") == "1")
        val l = SongList.parse("Playlist,Song,Artist\nA,Bohemian Rhapsody,Queen\nA,Billie Jean,Michael Jackson\nB,Hello,Adele\nB,Zzqx Nothing Here,Nobodyqq", "f")
        val m = l.map { SpotifyImport.match(it.songs) }
        println("LIVE list: " + m.map { r -> r.found.map { "${it.artist} - ${it.title} [${it.album}] ${it.cover.take(30)}" } to r.missing })
        assertEquals(listOf(2, 1), m.map { it.found.size })
        assertEquals("Zzqx Nothing Here", m[1].missing.single().title)
    }
}
