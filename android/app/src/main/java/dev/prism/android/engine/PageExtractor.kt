package dev.prism.android.engine

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import dev.prism.android.browser.MediaSniffer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** The site showed a sign-in page instead of the post: waiting longer won't help. */
class LoginRequiredException(val site: String) : IOException(
    "$site shows this post only to signed-in people (a private account, an age limit, or $site asked to log in). " +
        "Ace saves public posts without an account. If you can see it when signed in, open ${site.lowercase()}.com in Ace's Browse tab, " +
        "sign in there, and try again: the sign-in stays on this phone.",
)

/** One video file found on a page. [height] 0 = unknown. */
@Serializable
data class PageVideo(val url: String, val width: Int = 0, val height: Int = 0, val bitrate: Long = 0, val source: String = "")

/** What a page holds: the post's video files, best first, and its title and picture. */
data class PageMedia(
    val pageUrl: String,
    val title: String,
    val thumbnail: String?,
    val site: String,
    val videos: List<PageVideo>,
    val userAgent: String,
)

/**
 * Ace's main way to download from Instagram, TikTok, Facebook and X: it opens the post in a
 * hidden browser, the way a person would, and reads the video link from the data the page loads
 * for itself ([PageScript]). The file is then downloaded by [SegmentedDownloader], in parts.
 * Nothing is signed in: only what a logged-out visitor can see. The hidden browser has its own
 * cookies ([cookies]), so a sign-in made in Browse never reaches it or the downloader.
 */
object PageExtractor {
    /** A desktop browser gets the page versions that carry the full video data. */
    const val DESKTOP_UA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15"

    private val SITES = Sites.ALL.filter { it.way == Sites.Way.PAGE }.flatMap { s -> s.hosts.map { it to s.name } }.toMap()

    private const val PROFILE = "ace-reader"

    /** Cookie names that mean somebody is signed in (Instagram, TikTok, Facebook, X). */
    private val SIGN_IN = setOf("sessionid", "sessionid_ss", "sid_tt", "c_user", "xs", "auth_token")

    internal fun isSignedIn(cookies: String?) = cookies.orEmpty().split(';').any { it.substringBefore('=').trim() in SIGN_IN }

    private val separate get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    @Volatile private var own: CookieManager? = null

    /** The hidden browser's own cookie store; null on an old WebView that has only one for the whole app. */
    private fun ownCookies(): CookieManager? {
        own?.let { return it }
        if (!separate) return null
        // Profiles may only be asked for on the main thread.
        val get = { own = ProfileStore.getInstance().getOrCreateProfile(PROFILE).cookieManager }
        if (Looper.myLooper() == Looper.getMainLooper()) get() else {
            val ready = CountDownLatch(1)
            Handler(Looper.getMainLooper()).post { try { get() } finally { ready.countDown() } }
            ready.await(5, TimeUnit.SECONDS)
        }
        return own
    }

    /**
     * The cookies to send with a file found on a page: the hidden browser's own, never a sign-in.
     * On an old WebView the store is shared with Browse, so anything with a sign-in in it is left out.
     */
    fun cookies(url: String): String? = runCatching {
        if (separate) ownCookies()?.getCookie(url)
        else CookieManager.getInstance().getCookie(url)?.takeUnless(::isSignedIn)
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /** Forgets the hidden browser's cookies ("Clear browsing data"). */
    fun clearCookies() {
        runCatching { ownCookies()?.apply { removeAllCookies(null); flush() } }
    }

    /** True when the only cookie store there is holds a sign-in for this page's site. */
    private fun sharedSignIn(url: String): Boolean = !separate && runCatching {
        val host = Uri.parse(url).host.orEmpty()
        isSignedIn(CookieManager.getInstance().getCookie(url)) ||
            SITES.keys.filter { SITES[it] == siteOf(url) || host.endsWith(it) }.any { isSignedIn(CookieManager.getInstance().getCookie("https://www.$it")) }
    }.getOrDefault(true)

    /** The site name when [url] is on a site this works for, else null. */
    fun siteOf(url: String): String? = Sites.of(url)?.takeIf { it.way == Sites.Way.PAGE }?.name

    fun supports(url: String) = MediaSniffer.isHttp(url) && siteOf(url) != null

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Serializable private data class Raw(val url: String = "", val w: Int = 0, val h: Int = 0, val br: Long = 0, val src: String = "")
    @Serializable private data class Collected(val found: List<Raw> = emptyList(), val meta: Map<String, String> = emptyMap(), val ready: String = "")

    internal data class Snapshot(val videos: List<PageVideo>, val title: String?, val image: String?, val ready: Boolean)

    /** Reads what [PageScript.COLLECT] returned (evaluateJavascript wraps the string in JSON once more). */
    internal fun parseCollected(result: String?): Snapshot? {
        if (result.isNullOrBlank() || result == "null") return null
        val inner = runCatching { json.decodeFromString<String>(result) }.getOrNull() ?: result
        val c = runCatching { json.decodeFromString<Collected>(inner) }.getOrNull() ?: return null
        val videos = c.found.filter { MediaSniffer.isHttp(it.url) && !MediaSniffer.isLikelyAd(it.url) }
            .map { PageVideo(it.url, it.w, it.h, it.br, it.src) }
        return Snapshot(rank(videos), c.meta["title"]?.trim()?.takeIf { it.isNotEmpty() }, c.meta["image"]?.takeIf(MediaSniffer::isHttp), c.ready == "complete")
    }

    /** Best first: the tallest picture, then the highest bitrate. Links found in the page's data come before <video> tags. */
    internal fun rank(videos: List<PageVideo>): List<PageVideo> =
        videos.distinctBy { it.url }.sortedWith(
            compareByDescending<PageVideo> { it.height }.thenByDescending { it.bitrate }.thenBy { if (it.source == "video" || it.source == "og") 1 else 0 }
        )

    /** One choice per picture height, best first: what the quality list shows. */
    fun choices(videos: List<PageVideo>): List<PageVideo> = rank(videos).distinctBy { it.height }

    /** The choice closest to [height] (used when a saved link has expired and the page is read again). */
    fun closest(videos: List<PageVideo>, height: Int): PageVideo? =
        rank(videos).minByOrNull { if (height <= 0) -it.height else kotlin.math.abs(it.height - height) }

    /** A file name from the post's title: short, and safe on every file system. */
    fun fileName(title: String, site: String): String {
        val base = title.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().replace(Regex("[#@]\\S+"), "").trim().take(80)
        return SegmentedDownloader.sanitize(base.ifBlank { "$site video" }) + ".mp4"
    }

    /**
     * Opens [url] in a hidden browser and waits up to [timeoutMs] for the post's video.
     * Blocks the calling thread: never call it on the main thread.
     */
    fun extract(context: Context, url: String, timeoutMs: Long = 25_000): PageMedia {
        check(Looper.myLooper() != Looper.getMainLooper()) { "PageExtractor.extract blocks: call it off the main thread" }
        val site = siteOf(url) ?: throw IOException("Not a supported site")
        // Never read a page as a signed-in person; the other way in (yt-dlp) has no cookies.
        if (sharedSignIn(url)) throw IOException("Couldn't read the page.")
        val main = Handler(Looper.getMainLooper())
        val done = CountDownLatch(1)
        val result = AtomicReference<Snapshot?>()
        val view = AtomicReference<WebView?>()
        val login = java.util.concurrent.atomic.AtomicBoolean(false)
        main.post { view.set(start(context.applicationContext, url, main, timeoutMs, result, done, login)) }
        val finished = try {
            done.await(timeoutMs + 5_000, TimeUnit.MILLISECONDS)
        } finally {
            main.post { view.getAndSet(null)?.let(::destroy) }
        }
        val snap = result.get()
        if (snap?.videos.isNullOrEmpty() && login.get()) throw LoginRequiredException(site)
        if (!finished || snap == null || snap.videos.isEmpty()) {
            throw IOException("Couldn't find the video on this $site page. The post may be private, removed, or need a sign-in.")
        }
        return PageMedia(url, snap.title ?: "$site video", snap.image, site, snap.videos, DESKTOP_UA)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun start(
        context: Context, url: String, main: Handler, timeoutMs: Long,
        result: AtomicReference<Snapshot?>, done: CountDownLatch, login: java.util.concurrent.atomic.AtomicBoolean,
    ): WebView {
        val web = WebView(context)
        // Before anything else is done with the view.
        if (separate) WebViewCompat.setProfile(web, PROFILE)
        val startedAt = System.currentTimeMillis()
        var pageDoneAt = 0L
        var lastCount = 0
        var stableSince = 0L
        val sniffed = java.util.Collections.synchronizedList(mutableListOf<String>())
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            userAgentString = DESKTOP_UA
            mediaPlaybackRequiresUserGesture = true // never plays sound in the background
            blockNetworkImage = true // pictures are not needed to find the video
            allowFileAccess = false
            allowContentAccess = false
        }
        (ownCookies() ?: CookieManager.getInstance()).setAcceptThirdPartyCookies(web, true)
        // A desktop-size page, so sites send their desktop layout.
        web.layout(0, 0, 1280, 900)
        // Only on the supported sites (short links like fb.watch lead on to facebook.com).
        val origins = SITES.keys.flatMap { listOf("https://$it", "https://*.$it") }.toSet()
        val hookedEarly = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) &&
            runCatching { WebViewCompat.addDocumentStartJavaScript(web, PageScript.HOOK, origins) }.isSuccess
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, u: String?, favicon: android.graphics.Bitmap?) {
                if (!hookedEarly) view.evaluateJavascript(PageScript.HOOK, null)
            }
            override fun onPageFinished(view: WebView, u: String?) {
                if (!hookedEarly) view.evaluateJavascript(PageScript.HOOK, null)
                if (pageDoneAt == 0L) pageDoneAt = System.currentTimeMillis()
            }
            // Only web pages: no app links, no downloads, no other schemes.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !MediaSniffer.isHttp(request.url.toString())
            // The hidden page's renderer crashed or was killed for memory: give up on this page, keep Ace running.
            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                done.countDown()
                return true
            }
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url.toString()
                if (MediaSniffer.isVideoish(u) && "bytestart" !in u && MediaSniffer.extension(u) != "m3u8" && MediaSniffer.extension(u) != "mpd") sniffed += u
                return null
            }
        }
        val poll = object : Runnable {
            override fun run() {
                if (done.count == 0L) return
                if (System.currentTimeMillis() - startedAt > timeoutMs + 2_000) return done.countDown()
                // A sign-in page instead of the post: stop now, with the real reason.
                if (isLoginPage(web.url)) { login.set(true); return done.countDown() }
                web.evaluateJavascript(PageScript.COLLECT) { raw ->
                    if (done.count == 0L) return@evaluateJavascript
                    val now = System.currentTimeMillis()
                    var snap = parseCollected(raw)
                    // Files the page requested on its own count too, after what its data named.
                    val extra = synchronized(sniffed) { sniffed.toList() }.map { PageVideo(it, source = "network") }
                    if (snap != null && extra.isNotEmpty()) snap = snap.copy(videos = rank(snap.videos + extra))
                    val count = snap?.videos?.size ?: 0
                    if (count != lastCount) { lastCount = count; stableSince = now }
                    result.set(snap)
                    val settled = count > 0 && now - stableSince > 1_500 && (snap?.ready == true || now - startedAt > 8_000)
                    val nothing = count == 0 && pageDoneAt > 0 && now - pageDoneAt > 10_000
                    if (settled || nothing || now - startedAt > timeoutMs) return@evaluateJavascript done.countDown()
                    if (count == 0 && pageDoneAt > 0 && now - pageDoneAt > 2_500) {
                        // The page loaded but shows a password box and no video: a login wall.
                        web.evaluateJavascript(PageScript.LOGIN_WALL) { wall ->
                            if (done.count == 0L) return@evaluateJavascript
                            if (wall == "true" && (result.get()?.videos.isNullOrEmpty())) { login.set(true); done.countDown() }
                            else main.postDelayed(this, 700)
                        }
                    } else {
                        main.postDelayed(this, 700)
                    }
                }
            }
        }
        web.loadUrl(url)
        main.postDelayed(poll, 1_500)
        return web
    }

    /** Sign-in pages of the supported sites. */
    internal fun isLoginPage(url: String?): Boolean {
        val u = url?.lowercase() ?: return false
        return "instagram.com/accounts/login" in u || "instagram.com/challenge" in u || "facebook.com/login" in u ||
            "/i/flow/login" in u || "tiktok.com/login" in u || "facebook.com/checkpoint" in u
    }

    private fun destroy(web: WebView) {
        runCatching {
            web.stopLoading()
            web.loadUrl("about:blank")
            web.destroy()
        }
    }
}
