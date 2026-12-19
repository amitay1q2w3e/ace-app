package dev.prism.android.engine

import dev.prism.android.browser.MediaSniffer

/**
 * One adapter per platform: which way Ace reads it and what to tell the person. Each site is
 * judged on its own; a site not listed here still goes to yt-dlp, which knows over a thousand.
 */
object Sites {
    enum class Way {
        /** The post's own page, read on the phone like a browser; yt-dlp after it if allowed. */
        PAGE,
        /** yt-dlp straight away. */
        ENGINE,
    }

    data class Site(
        val id: String,
        val name: String,
        val hosts: List<String>,
        val way: Way,
        /** Some posts are only visible to signed-in people. */
        val mayNeedSignIn: Boolean = false,
        /** Several client attempts and engine updates help (YouTube changes often). */
        val clientRetries: Boolean = false,
    )

    val ALL = listOf(
        Site("instagram", "Instagram", listOf("instagram.com"), Way.PAGE, mayNeedSignIn = true),
        Site("tiktok", "TikTok", listOf("tiktok.com"), Way.PAGE),
        Site("facebook", "Facebook", listOf("facebook.com", "fb.watch"), Way.PAGE, mayNeedSignIn = true),
        Site("x", "X", listOf("x.com", "twitter.com"), Way.PAGE),
        Site("youtube", "YouTube", listOf("youtube.com", "youtu.be", "youtube-nocookie.com"), Way.ENGINE, clientRetries = true),
        Site("reddit", "Reddit", listOf("reddit.com", "redd.it"), Way.ENGINE),
        Site("vimeo", "Vimeo", listOf("vimeo.com"), Way.ENGINE),
        Site("soundcloud", "SoundCloud", listOf("soundcloud.com"), Way.ENGINE),
    )

    /** The adapter for [url], or null for any other site (yt-dlp, or a direct file). */
    fun of(url: String): Site? {
        if (!MediaSniffer.isHttp(url)) return null
        val host = MediaSniffer.displayHost(url).substringBefore(':').lowercase()
        return ALL.firstOrNull { s -> s.hosts.any { host == it || host.endsWith(".$it") } }
    }
}
