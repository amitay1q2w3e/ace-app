package dev.prism.android.search

import dev.prism.android.engine.MediaOptions
import dev.prism.android.engine.Playlists
import dev.prism.android.music.SpotifyImport
import dev.prism.android.torrent.Torrents
import java.net.URLEncoder

/** What a person put in the one bar on Home, so Ace can say what it understood and do the right thing. */
object Ask {
    enum class What {
        NOTHING, TORRENT, SPOTIFY, SPOTIFY_LISTS, MANY_LINKS, YOUTUBE, YOUTUBE_LIST, SOUNDCLOUD, LINK,
        /** A site's front page: there is nothing to save there, so it opens in Browse. */
        SITE,
        /** Words that ask something ("how tall is…", "weather"): the web knows, a video list doesn't. */
        QUESTION,
        WORDS,
    }

    fun what(text: String): What {
        val t = text.trim()
        if (t.isEmpty()) return What.NOTHING
        if (Torrents.magnetIn(t) != null) return What.TORRENT
        val links = MediaOptions.links(t)
        val lists = SpotifyImport.idsOf(t)
        if (lists.size > 1 && links.all { SpotifyImport.idOf(it) != null }) return What.SPOTIFY_LISTS
        if (links.size > 1) return What.MANY_LINKS
        if (lists.isNotEmpty() || SpotifyImport.hasShort(t)) return What.SPOTIFY
        if (Playlists.isSearchText(t)) return if (isQuestion(t)) What.QUESTION else What.WORDS
        val url = address(t)
        val rest = url.substringAfter("://")
        val host = rest.substringBefore('/').substringBefore('?').substringBefore(':').lowercase().removePrefix("www.").removePrefix("m.").removePrefix("music.")
        val path = rest.substringAfter('/', "").substringBefore('#')
        return when {
            path.isEmpty() && '?' !in rest -> What.SITE
            path.substringBefore('?').endsWith(".torrent", true) -> What.TORRENT
            host == "youtu.be" || host == "youtube.com" -> if (path.startsWith("playlist")) What.YOUTUBE_LIST else What.YOUTUBE
            host == "soundcloud.com" || host == "on.soundcloud.com" -> What.SOUNDCLOUD
            else -> What.LINK
        }
    }

    /** The link in [text], with https:// when it was typed without it. */
    fun address(text: String): String = MediaOptions.extractUrl(text.trim()) ?: text.trim().let { if ("://" in it) it else "https://$it" }

    fun web(query: String) = "https://www.google.com/search?q=" + URLEncoder.encode(query.trim().take(300), "UTF-8")

    private val ASKING = setOf(
        "how", "what", "why", "when", "where", "who", "which", "weather", "news", "translate",
        "מה", "איך", "למה", "מתי", "איפה", "מי", "כמה", "האם", "חדשות", "תרגום",
    )
    private val WEATHER = listOf("מזג אוויר", "מזג האוויר")

    private fun isQuestion(t: String): Boolean {
        val low = t.lowercase()
        // "What a wonderful world" is a song: a first word alone isn't enough without a few more words or a "?".
        if (low.endsWith("?")) return true
        if (WEATHER.any { it in low }) return true
        val first = low.substringBefore(' ')
        return first in ASKING && (first in setOf("weather", "news", "translate", "חדשות", "תרגום") || Regex("""^\S+ (is|are|do|does|did|to|can|many|much|old|tall|far|זה|זאת|עושים|אפשר|עולה|השעה)(?=\s)""").containsMatchIn(low + " "))
    }
}
