package dev.prism.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Continue watching, shows from file names, and what the size limit may delete. */
class VideosTest {
    private fun v(id: String, name: String = "$id.mp4", size: Long = 100, status: Status = Status.COMPLETED, kind: Kind = Kind.VIDEO) =
        DownloadTask(id, "https://x/$id", kind, name, status = status, contentUri = "content://m/$id", savedName = name, savedSize = size, finishedAt = 1)
    private fun p(pos: Long, dur: Long = 600_000, id: String = "a", at: Long = 1) = VideoPlace(id, "content://m/$id", id, positionMs = pos, durationMs = dur, at = at)

    @Test fun readsEpisodesFromNames() {
        fun e(name: String) = Episodes.parse(v("a", name))?.let { Triple(it.show, it.season, it.number) }
        assertEquals(Triple("My Show", 1, 2), e("My.Show.S01E02.1080p.mp4"))
        assertEquals(Triple("My Show", 1, 12), e("My Show - 1x12 - Title.mp4"))
        assertEquals(Triple("My Show", 2, 3), e("My Show Season 2 Episode 3.mp4"))
        assertEquals(Triple("הסדרה", 1, 4), e("הסדרה עונה 1 פרק 4.mp4"))
        assertNull(e("Holiday 1920x1080.mp4"))
        assertNull(e("S01E02.mp4"))
        assertNull(e("Plain film.mp4"))
        assertNull(Episodes.parse(v("a", "Song S01E02.mp3", kind = Kind.AUDIO)))
    }

    @Test fun showsAreInOrderAndPlayOn() {
        val list = listOf(v("10", "Show S01E10.mp4"), v("2", "show.s01e02.mp4"), v("s2", "Show S02E01.mp4"), v("x", "Other S01E01.mp4"),
            v("f", "Show S01E03.mp4", status = Status.FAILED))
        assertEquals(listOf(listOf("2", "10", "s2")), Episodes.shows(list).map { s -> s.episodes.map { it.task.id } })
        assertEquals(listOf("10", "s2"), Episodes.from(list[0], list).map { it.id })
        assertEquals(listOf("film"), Episodes.from(v("film"), list).map { it.id })
    }

    @Test fun remembersWhereAVideoStopped() {
        val m = VideoMemory().at(p(60_000)).at(p(90_000, id = "b"))
        assertEquals(listOf("b", "a"), m.places.map { it.id })
        assertEquals(m, m.at(p(2_000)))
        assertTrue(VideoMemory().at(p(20_000, dur = 60_000)).places.isEmpty())
        val end = m.at(p(595_000, at = 7))
        assertEquals(listOf("b"), end.places.map { it.id })
        assertEquals(mapOf("a" to 7L), end.watched)
        // Started again: no longer counted as watched, so the limit leaves it alone.
        assertTrue(end.at(p(60_000)).watched.isEmpty())
        // A very short clip is not "watched" the moment it starts.
        assertTrue(VideoMemory().at(p(5_500, dur = 9_000)).watched.isEmpty())
    }

    @Test fun limitDeletesOnlyWatchedOldestFirst() {
        val list = listOf(v("new"), v("old"), v("kept"), v("playing"), v("unseen"), v("song", kind = Kind.AUDIO))
        val watched = mapOf("new" to 9L, "old" to 2L, "kept" to 1L, "playing" to 1L, "song" to 1L)
        fun ids(limit: Long) = VideoLimit.toDelete(list, limit, watched, setOf("kept"), setOf("playing")).map { it.id }
        assertEquals(emptyList<String>(), ids(0))
        assertEquals(emptyList<String>(), ids(500))
        assertEquals(listOf("old"), ids(450))
        assertEquals(listOf("old", "new"), ids(1))
    }
}
