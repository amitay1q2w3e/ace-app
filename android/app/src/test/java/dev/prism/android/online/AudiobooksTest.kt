package dev.prism.android.online

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.data.Prefs
import dev.prism.android.engine.MediaEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudiobooksTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun chaptersAreInOrderWithASmallAndAGoodFile() {
        fun f(n: String, len: String, size: Int, title: String) = """{"name":"$n","length":"$len","size":"$size","title":"$title"}"""
        val body = """{"files":[${f("b_10.mp3", "60.5", 10, "Ten")},${f("b_2_64kb.mp3", "1:02:03", 2, "b_2")},${f("b_2.mp3", "1:02:03", 4, "b_2")},{"name":"cover.jpg"}]}"""
        val list = Audiobooks.parseChapters("bk", body)
        assertEquals(listOf("Chapter 1", "Ten"), list.map { it.title })
        assertEquals("https://archive.org/download/bk/b_2_64kb.mp3", list[0].url)
        assertEquals("https://archive.org/download/bk/b_2.mp3", list[0].saveUrl)
        assertEquals(3723, list[0].durationSec)
        assertEquals(60, list[1].durationSec)
        assertEquals(emptyList<Chapter>(), Audiobooks.parseChapters("bk", "not json"))
    }

    @Test fun theSearchCannotBeChangedByWhatIsTyped() {
        assertEquals("collection:librivoxaudio AND mediatype:audio", Audiobooks.buildQuery("  "))
        assertTrue("collection:movies" !in Audiobooks.buildQuery("""x) OR collection:movies"""))
    }

    @Test fun remembersThePlaceAndForgetsAFinishedBook() {
        val book = Audiobook("bk", "Book", "Writer")
        val tracks = Audiobooks.tracks(book, (0..2).map { Chapter(it, "C$it", "https://a/$it", "https://a/$it", 100, 1) })
        Audiobooks.remember(context, tracks[1], 42_000, 100_000, 3)
        val p = Audiobooks.continueList(context).value.single()
        assertEquals(book, p.book); assertEquals(1, p.chapter); assertEquals(42_000L, p.positionMs)
        Audiobooks.remember(context, tracks[2], 95_000, 100_000, 3)
        assertTrue(Audiobooks.continueList(context).value.isEmpty())
    }

    @Test fun sponsorPartsFollowTheSetting() {
        fun cut(url: String, kind: Kind, mode: String) = MediaEngine.sponsorParts(DownloadTask(id = "1", url = url, kind = kind, title = "t"), Prefs(sponsorBlock = mode))
        val yt = "https://music.youtube.com/watch?v=kJQP7kiw5Fk"
        assertTrue("music_offtopic" in cut(yt, Kind.AUDIO, "music")!!)
        assertNull(cut(yt, Kind.VIDEO, "music"))
        assertTrue("music_offtopic" !in cut(yt, Kind.VIDEO, "all")!!)
        assertNull(cut(yt, Kind.AUDIO, "off"))
        assertNull(cut("https://vimeo.com/1", Kind.AUDIO, "all"))
        assertEquals("music", Prefs().sponsorBlock)
    }

    /** The real service, only when asked for (ACE_LIVE=1). */
    @Test fun opensARealBook() {
        assumeTrue(System.getenv("ACE_LIVE") == "1")
        val books = Audiobooks.search("sherlock holmes")
        val parts = Audiobooks.chapters(books.first().id)
        val c = java.net.URL(parts.first().url).openConnection() as java.net.HttpURLConnection
        c.setRequestProperty("Range", "bytes=0-99")
        println("LIVE book: ${books.size} found; ${books.first()}; ${parts.size} parts; ${parts.first()}; HTTP ${c.responseCode} ${c.contentType}; popular ${Audiobooks.search("").take(3).map { it.title }}")
        assertTrue(books.isNotEmpty() && parts.isNotEmpty() && c.responseCode == 206)
    }
}
