package dev.prism.android.music

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTest {
    private fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject

    @Test fun readsTimedLines() {
        val lines = LyricsSource.parseLrc("[ar:Someone]\n[00:12.50]first line\n[01:02.3]second\n[00:05]\n[00:20.123][00:40.000]twice")
        assertEquals(listOf(5000L, 12500L, 20123L, 40000L, 62300L), lines.map { it.timeMs })
        assertEquals("first line", lines[1].text)
        assertEquals("twice", lines[3].text)
        val l = Lyrics(lines, "")
        assertEquals(-1, l.lineAt(1000))
        assertEquals(1, l.lineAt(15_000))
        assertEquals(4, l.lineAt(999_000))
    }

    @Test fun parsesTheServiceAnswer() {
        val synced = LyricsSource.parse(obj("""{"instrumental":false,"plainLyrics":"a\nb","syncedLyrics":"[00:01.00]a\n[00:02.00]b"}"""))!!
        assertTrue(synced.synced)
        assertEquals("a\nb", synced.plain)
        val plain = LyricsSource.parse(obj("""{"instrumental":false,"plainLyrics":"only words","syncedLyrics":null}"""))!!
        assertFalse(plain.synced)
        assertTrue(LyricsSource.parse(obj("""{"instrumental":true,"plainLyrics":null,"syncedLyrics":null}"""))!!.instrumental)
        assertNull(LyricsSource.parse(obj("""{"instrumental":false,"plainLyrics":"","syncedLyrics":""}""")))
    }

    @Test fun cleansDownloadedTitles() {
        assertEquals("One More Time" to "Daft Punk", LyricsSource.clean("Daft Punk - One More Time (Official Video)", null))
        assertEquals("Song" to "Band", LyricsSource.clean("Song [HD]", "Band - Topic"))
        assertEquals("Song" to "Band", LyricsSource.clean("Band - Song", "Band"))
        assertEquals("A - B" to "Other", LyricsSource.clean("A - B", "Other"))
    }
}

class MusicHomeTest {
    private fun fixture(name: String) = kotlinx.serialization.json.Json.parseToJsonElement(
        javaClass.classLoader!!.getResource("ytmusic/$name.json")!!.readText(),
    ) as kotlinx.serialization.json.JsonObject

    @Test fun readsHomeRows() {
        val rows = YtMusic.parseShelves(fixture("home"))
        assertEquals(listOf("Today's biggest hits", "The holiday season"), rows.map { it.title })
        assertTrue(rows.all { r -> r.items.isNotEmpty() && r.items.all { it.id.isNotBlank() && it.title.isNotBlank() } })
    }

    @Test fun readsNewReleasesGrid() {
        val rows = YtMusic.parseShelves(fixture("new_releases"), "New releases")
        assertEquals("New releases", rows.single().title)
        val first = rows.single().items.first()
        assertEquals(MusicKind.ALBUM, first.kind)
        assertEquals("王菲", first.artist)
        assertTrue(first.cover.startsWith("https://"))
    }
}

class ListeningStatsTest {
    @Test fun countsSongsAndArtistsPerYear() {
        var s = emptyMap<String, dev.prism.android.data.YearStats>()
        s = dev.prism.android.data.ListeningStats.add(s, "2026", "One", "Band - Topic")
        s = dev.prism.android.data.ListeningStats.add(s, "2026", "One", "Band")
        s = dev.prism.android.data.ListeningStats.add(s, "2026", "Two", "Other")
        s = dev.prism.android.data.ListeningStats.add(s, "2026", "Three", "<unknown>")
        s = dev.prism.android.data.ListeningStats.add(s, "2025", "Old", "Band")
        val y = s.getValue("2026")
        assertEquals(4, y.plays)
        assertEquals("One" to "Band", y.topSongs().first())
        assertEquals(listOf("Band", "Other"), y.topArtists())
        assertEquals(1, s.getValue("2025").plays)
    }
}
