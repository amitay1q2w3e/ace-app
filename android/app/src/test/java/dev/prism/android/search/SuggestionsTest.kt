package dev.prism.android.search

import dev.prism.android.browser.loadError
import dev.prism.android.data.RecentSearches
import dev.prism.android.data.VisitedPages
import dev.prism.android.music.YtMusic
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SuggestionsTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource("suggest/$name")!!.readText()

    @Test fun parsesDuckDuckGoAndYouTube() {
        val ddg = Suggestions.parseOpenSearch(fixture("ddg.json"))
        assertEquals(8, ddg.size)
        assertEquals("daft punk", ddg.first())
        val yt = Suggestions.parseOpenSearch(fixture("yt.json"))
        assertEquals(10, yt.size)
        assertEquals("daft punk get lucky", yt[4])
        assertEquals(emptyList<String>(), Suggestions.parseOpenSearch("<html>blocked</html>"))
        assertEquals(emptyList<String>(), Suggestions.parseOpenSearch("{\"a\":1}"))
    }

    @Test fun parsesYouTubeMusic() {
        val root = Json.parseToJsonElement(fixture("ytmusic.json")) as JsonObject
        val words = YtMusic.parseSuggestions(root)
        assertEquals(6, words.size)
        assertEquals("daft punk", words.first())
        assertTrue("daft punk get lucky" in words)
    }

    @Test fun emptyFieldShowsFiveRecent() {
        val recent = (1..8).map { "song $it" }
        val r = Suggestions.merge("", recent, listOf(Suggestion("song 1", SuggestionKind.LOCAL)), online = { error("not asked") })
        assertEquals(recent.take(5), r.items.map { it.text })
        assertTrue(r.items.all { it.kind == SuggestionKind.RECENT })
    }

    @Test fun mergesWithoutRepeatsInOrder() {
        val r = Suggestions.merge(
            "daft",
            recent = listOf("Daft Punk", "queen"),
            local = listOf(Suggestion("Daft Punk", SuggestionKind.LOCAL, "Artist"), Suggestion("Discovery", SuggestionKind.LOCAL, "Album")),
            online = { listOf("daft punk", "daft punk get lucky", "  ", "daft punk get lucky") },
        )
        assertEquals(listOf("Daft Punk", "daft punk get lucky"), r.items.map { it.text })
        assertEquals(SuggestionKind.RECENT, r.items[0].kind)
        assertEquals(SuggestionKind.ONLINE, r.items[1].kind)
        assertFalse(r.offline)
    }

    @Test fun offlineFallsBackToThePhone() {
        val r = Suggestions.merge("dis", emptyList(), listOf(Suggestion("Discovery", SuggestionKind.LOCAL, "Album")), online = { throw IOException("no network") })
        assertTrue(r.offline)
        assertEquals(listOf("Discovery"), r.items.map { it.text })
    }

    @Test fun addressesAreNotSentOnline() {
        val r = Suggestions.merge("example.com/page", emptyList(), online = { error("must not ask") })
        assertEquals(SuggestionKind.URL, r.items.single().kind)
        assertTrue(Suggestions.looksLikeUrl("https://x.y/z"))
        assertTrue(Suggestions.looksLikeUrl("youtube.com"))
        assertFalse(Suggestions.looksLikeUrl("daft punk"))
        assertFalse(Suggestions.looksLikeUrl("hello"))
    }

    @Test fun onlineAnswersAreCached() {
        var calls = 0
        val src: (String) -> List<String> = { calls++; listOf("$it one") }
        Suggestions.merge("cache me", emptyList(), online = src)
        Suggestions.merge("Cache Me", emptyList(), online = src)
        assertEquals(1, calls)
    }

    @Test fun visitedPageForASuggestionOpensItsAddress() {
        val s = Suggestion("Example", SuggestionKind.VISITED, "https://example.com/")
        assertEquals("https://example.com/", s.value)
        assertEquals("words", Suggestion("words", SuggestionKind.ONLINE).value)
    }

    @Test fun musicSuggestionsArtistsAlbumsSongs() {
        val list = Suggestions.music(
            listOf(Triple("One More Time", "Daft Punk", "Discovery"), Triple("Aerodynamic", "Daft Punk", "Discovery"), Triple("Song", "<unknown>", "")),
        )
        assertEquals(listOf("Daft Punk", "Discovery", "One More Time", "Aerodynamic", "Song"), list.map { it.text })
        assertEquals(Suggestions.ARTIST, list[0].detail)
        assertEquals(Suggestions.ALBUM, list[1].detail)
        assertEquals("Song · Daft Punk", list[2].detail)
    }

    @Test fun visitedPagesKeepOneEntryPerAddress() {
        var list = emptyList<VisitedPages.Page>()
        list = VisitedPages.push(list, VisitedPages.Page("https://a.com/", "A"))
        list = VisitedPages.push(list, VisitedPages.Page("https://b.com", "B"))
        list = VisitedPages.push(list, VisitedPages.Page("https://a.com#top", ""))
        assertEquals(listOf("https://a.com#top", "https://b.com"), list.map { it.url })
        assertEquals("A", list.first().title)
        repeat(80) { list = VisitedPages.push(list, VisitedPages.Page("https://s$it.com", "")) }
        assertEquals(60, list.size)
    }

    @Test fun recentSearchesHaveNoDuplicates() {
        val list = RecentSearches.push(listOf("b", "A", "c"), "a")
        assertEquals(listOf("a", "b", "c"), list)
    }

    @Test fun pageErrorsHaveWords() {
        assertTrue(loadError(android.webkit.WebViewClient.ERROR_HOST_LOOKUP).contains("could not be found"))
        assertTrue(loadError(-999).isNotBlank())
    }
}
