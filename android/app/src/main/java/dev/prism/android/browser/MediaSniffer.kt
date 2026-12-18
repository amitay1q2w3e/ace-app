package dev.prism.android.browser

import java.net.URLEncoder

/** Plain-Kotlin helpers for the browser (unit-tested): what the address bar means, and which requests are media. */
object MediaSniffer {
    private val MANIFEST = setOf("m3u8", "mpd")
    private val VIDEO = setOf("mp4", "m4v", "webm", "mkv", "mov", "ogv")
    private val AUDIO = setOf("mp3", "m4a", "aac", "oga", "ogg", "opus", "flac", "wav")
    private val HOST = Regex("^[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)+(:\\d{1,5})?([/?#].*)?$")

    /** An http(s) address that can be passed on as it is. */
    fun isHttp(url: String?): Boolean =
        url != null && url.length in 10..4096 && url.none { it.isWhitespace() } &&
            (url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true))

    /** The extension of the last part of a URL's path, lower case, or "" when there is none. */
    fun extension(url: String): String {
        val path = url.substringAfter("://", "").substringBefore('#').substringBefore('?').substringAfter('/', "")
        val name = path.substringAfterLast('/')
        return if ('.' in name) name.substringAfterLast('.').lowercase() else ""
    }

    /** 3 for a stream playlist, 2 for a video file, 1 for an audio file, 0 for anything else. */
    fun rank(url: String): Int = when {
        !isHttp(url) -> 0
        else -> when (extension(url)) {
            in MANIFEST -> 3
            in VIDEO -> 2
            in AUDIO -> 1
            else -> 0
        }
    }

    fun isMedia(url: String) = rank(url) > 0

    /** Video files and stream playlists: what is worth a pop-up when it is seen on the network. */
    fun isVideoish(url: String) = rank(url) >= 2 && !isLikelyAd(url)

    /**
     * Links to analyze, best first, at most [max]: the given ones (the player, the page, the file
     * that played), then the two best files and playlists the page loaded, ads left out.
     */
    fun candidates(first: List<String?>, loaded: List<String>, max: Int = 4): List<String> =
        (first.filterNotNull() + loaded.filterNot(::isLikelyAd).take(2)).filter(::isHttp).distinct().take(max)

    /** Requests to well-known ad and tracking servers, whose videos are never what the person wants. */
    fun isLikelyAd(url: String): Boolean {
        val host = displayHost(url).substringBefore(':').lowercase()
        return host.startsWith("ads.") || host.startsWith("ad.") || AD_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    private val AD_HOSTS = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "2mdn.net", "imasdk.googleapis.com",
        "adnxs.com", "adsrvr.org", "amazon-adsystem.com", "moatads.com", "advertising.com", "adform.net",
        "criteo.com", "pubmatic.com", "rubiconproject.com", "spotxchange.com", "springserve.com", "teads.tv",
        "taboola.com", "outbrain.com", "innovid.com", "flashtalking.com", "serving-sys.com", "aniview.com",
    )

    /** The page an address belongs to, for "same page" checks: everything before the fragment. */
    fun pageKey(url: String) = url.substringBefore('#')

    /** Short form for the address bar: the host without "www.". */
    fun displayHost(url: String): String =
        url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#').substringAfter('@').removePrefix("www.")

    /**
     * What was typed in the address bar: a web address (https:// is added when missing), or else a
     * DuckDuckGo search. Other schemes (file:, javascript:, content:) are searched for, never opened.
     */
    fun toUrl(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)) {
            return if (isHttp(text)) text else search(text)
        }
        val host = text.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
        val tld = host.substringAfterLast('.', "")
        val looksLikeAddress = HOST.matches(text) && tld.length >= 2 && tld.all { it.isLetter() }
        return if (looksLikeAddress) "https://$text" else search(text)
    }

    fun search(query: String) = "https://duckduckgo.com/?q=" + URLEncoder.encode(query, "UTF-8")
}
