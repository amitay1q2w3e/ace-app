package dev.prism.android.online

import dev.prism.android.browser.AdBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveFilmsTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun parsesSearchResults() {
        val films = ArchiveFilms.parseSearch(fixture("archive_search.json"))
        assertEquals(4, films.size)
        val chaplin = films.first { it.id == "charlie_chaplin_film_fest" }
        assertTrue(chaplin.title.isNotBlank())
        assertEquals("https://archive.org/services/img/charlie_chaplin_film_fest", chaplin.thumb)
    }

    @Test fun badSearchBodyGivesNothing() {
        assertTrue(ArchiveFilms.parseSearch("<html>").isEmpty())
        assertTrue(ArchiveFilms.parseSearch("{}").isEmpty())
    }

    @Test fun picksTheH264Copy() {
        val file = ArchiveFilms.pickVideo("charlie_chaplin_film_fest", fixture("archive_meta.json"))
        assertNotNull(file)
        assertEquals("https://archive.org/download/charlie_chaplin_film_fest/charlie_chaplin_film_fest.mp4", file!!.url)
        assertEquals("h.264", file.format)
    }

    @Test fun noVideoGivesNull() {
        assertNull(ArchiveFilms.pickVideo("x", """{"files":[{"name":"a.txt","format":"Text"}]}"""))
        assertNull(ArchiveFilms.pickVideo("x", "nope"))
    }

    @Test fun queryKeepsFiltersAndDropsSymbols() {
        val q = ArchiveFilms.buildQuery("chaplin) OR (x:*")
        assertTrue(q.contains("collection:(feature_films"))
        assertTrue(q.contains("-subject:(adult"))
        assertFalse(q.contains("x:*"))
        assertTrue(q.contains("chaplin"))
    }

    @Test fun adHostsMatchBySuffix() {
        assertTrue(AdBlock.isAdHost("pagead2.googlesyndication.com"))
        assertTrue(AdBlock.isAdHost("doubleclick.net"))
        assertFalse(AdBlock.isAdHost("example.com"))
        assertFalse(AdBlock.isAdHost("archive.org"))
    }

    @Test fun siteOfStripsMobileAndWww() {
        assertEquals("example.co.uk", AdBlock.siteOf("m.example.co.uk"))
        assertEquals("site.com", AdBlock.siteOf("www.site.com"))
        assertEquals("site.com", AdBlock.siteOf("video.site.com"))
    }
}
