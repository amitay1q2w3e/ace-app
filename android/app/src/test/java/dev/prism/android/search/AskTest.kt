package dev.prism.android.search

import dev.prism.android.search.Ask.What
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one bar on Home: what Ace makes of what people paste and type. */
class AskTest {
    private fun check(what: What, vararg texts: String) = texts.forEach { assertEquals(it, what, Ask.what(it)) }

    @Test fun links() {
        check(What.NOTHING, "", "  \n")
        check(What.YOUTUBE, "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "Look at this https://youtu.be/dQw4w9WgXcQ?si=x", "youtube.com/watch?v=dQw4w9WgXcQ", "https://m.youtube.com/shorts/abc")
        check(What.YOUTUBE_LIST, "https://www.youtube.com/playlist?list=PL123")
        check(What.SOUNDCLOUD, "https://soundcloud.com/artist/song")
        check(What.SPOTIFY, "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", "https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC?si=1")
        check(What.SPOTIFY_LISTS, "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M https://open.spotify.com/playlist/37i9dQZF1DX0XUsuxWHRQd")
        check(What.TORRENT, "magnet:?xt=urn:btih:08ada5a7a6183aae1e09d831df6748d566095a10&dn=Sintel", "https://example.org/files/linux.torrent")
        check(What.MANY_LINKS, "https://youtu.be/dQw4w9WgXcQ\nhttps://vimeo.com/76979871")
        check(What.LINK, "https://www.instagram.com/reel/abc/", "https://example.com/film.mp4", "vimeo.com/76979871")
        check(What.SITE, "youtube.com", "https://www.ynet.co.il/", "www.google.com")
    }

    @Test fun words() {
        check(What.WORDS, "bohemian rhapsody", "What a wonderful world", "How deep is your love live", "עומר אדם", "funny cats", "who let the dogs out", "Mr. Brightside")
        check(What.QUESTION, "how to tie a tie", "weather tel aviv", "what is the capital of france", "Where is Paris?", "איך עושים שקשוקה", "מזג אוויר מחר", "מה השעה")
    }

    @Test fun addresses() {
        assertEquals("https://youtube.com", Ask.address("youtube.com"))
        assertEquals("https://youtu.be/x", Ask.address("see https://youtu.be/x"))
        assertEquals("https://www.google.com/search?q=a+%26+b", Ask.web(" a & b "))
    }
}
