package dev.prism.android.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.concurrent.thread

data class BrowserState(
    val url: String = "",
    val title: String = "",
    val progress: Int = 100,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    /** Media files and stream playlists this page requested, best first. */
    val media: List<String> = emptyList(),
    /** Goes up when the WebView is replaced (its page renderer stopped). */
    val generation: Int = 0,
    /** Ads and pop-ups stopped on this page. */
    val blocked: Int = 0,
    /** Why the page itself could not load (no connection, unknown address...), or null. */
    val error: String? = null,
)

/** One browser tab: the page it shows ("" = the start page). Tabs keep their page, not their history. */
@kotlinx.serialization.Serializable
data class BrowserTab(val url: String = "", val title: String = "")

data class Tabs(val list: List<BrowserTab> = listOf(BrowserTab()), val current: Int = 0)

/**
 * A video or song on the page: the frame it plays in, the page, and its file if it has a plain address.
 * [isVideo] is null when it was seen only on the network (a stream playlist can be either).
 */
data class FoundMedia(val frameUrl: String, val pageUrl: String, val mediaUrl: String?, val title: String, val isVideo: Boolean?) {
    val label: String get() = when (isVideo) {
        true -> "Video found"
        false -> "Audio found"
        null -> "Video or audio found"
    }
}

/**
 * Ace's browser. One WebView lives as long as the activity, so switching tabs keeps the page.
 * It notices media two ways: requests for media files and stream playlists, and a small script
 * that reports when a video or song starts playing with sound or controls (in every frame where
 * the WebView supports document-start scripts, otherwise in the main frame).
 */
class BrowserController(private val activity: ComponentActivity) {
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { activity.applicationContext.getSharedPreferences("ace_browser", Context.MODE_PRIVATE) }
    /** Saved pages and the start page's tiles. */
    val bookmarks by lazy { Bookmarks(activity.applicationContext) }
    /** The ad and pop-up blocker; [blockAds] says whether it is on (the Settings switch). */
    val adBlock by lazy { AdBlock(activity.applicationContext) }
    @Volatile var blockAds: () -> Boolean = { true }
    /** The host of the page shown now, read on WebView threads. */
    @Volatile private var pageHost: String? = null
    private val _state = MutableStateFlow(BrowserState())
    val state: StateFlow<BrowserState> = _state.asStateFlow()
    private val _found = MutableStateFlow<FoundMedia?>(null)
    val found: StateFlow<FoundMedia?> = _found.asStateFlow()
    private val _fullscreen = MutableStateFlow<View?>(null)
    val fullscreen: StateFlow<View?> = _fullscreen.asStateFlow()
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var dismissedPage: String? = null
    private var documentStartScript = false

    /** A link the page wants to download (a file link, or a site's own download button). */
    var onDownloadRequest: ((String) -> Unit)? = null
    /** A short message for the person. */
    var onMessage: ((String) -> Unit)? = null

    private val tabsJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val _tabs = MutableStateFlow(readTabs())
    val tabs: StateFlow<Tabs> = _tabs.asStateFlow()

    private fun readTabs(): Tabs = runCatching {
        val list = tabsJson.decodeFromString<List<BrowserTab>>(prefs.getString("tabs", null) ?: return Tabs())
            .filter { it.url.isEmpty() || MediaSniffer.isHttp(it.url) }.take(MAX_TABS)
        if (list.isEmpty()) Tabs() else Tabs(list, prefs.getInt("tab", 0).coerceIn(0, list.lastIndex))
    }.getOrDefault(Tabs())

    private fun saveTabs(t: Tabs) {
        _tabs.value = t
        prefs.edit().putString("tabs", tabsJson.encodeToString(t.list)).putInt("tab", t.current).apply()
    }

    /** Keeps the open tab's page in step with what the WebView shows. */
    private fun syncTab(persist: Boolean = false) {
        if (!restored) return // Browse not opened yet: keep the saved tab as it is
        val s = _state.value
        val t = _tabs.value
        val old = t.list.getOrNull(t.current)
        val now = BrowserTab(s.url, s.title.ifEmpty { if (old?.url == s.url) old.title else "" })
        val next = if (t.list.getOrNull(t.current) == now) t else t.copy(list = t.list.toMutableList().also { it[t.current] = now })
        if (persist) saveTabs(next) else _tabs.value = next
    }

    /** The page the last session left open in this tab, to show when Browse opens. */
    private var restored = false

    fun restoreTab() {
        if (restored) return
        restored = true
        val tab = _tabs.value.list.getOrNull(_tabs.value.current) ?: return
        if (_state.value.url.isEmpty() && tab.url.isNotEmpty()) load(tab.url)
    }

    fun newTab(): Boolean {
        syncTab()
        val t = _tabs.value
        if (t.list.size >= MAX_TABS) return false
        saveTabs(Tabs(t.list + BrowserTab(), t.list.size))
        home()
        return true
    }

    fun switchTab(i: Int) {
        syncTab()
        val t = _tabs.value
        if (i == t.current || i !in t.list.indices) return
        saveTabs(t.copy(current = i))
        show(t.list[i])
    }

    fun closeTab(i: Int) {
        syncTab()
        val t = _tabs.value
        if (i !in t.list.indices) return
        val list = t.list.toMutableList().apply { removeAt(i) }.ifEmpty { mutableListOf(BrowserTab()) }
        val current = when {
            i < t.current -> t.current - 1
            i == t.current -> minOf(i, list.lastIndex)
            else -> t.current
        }
        saveTabs(Tabs(list, current))
        if (i == t.current || t.list.size == 1) show(list[current])
    }

    private fun show(tab: BrowserTab) {
        home()
        if (tab.url.isNotEmpty()) load(tab.url)
    }

    private var view: WebView? = null
    val webView: WebView get() = view ?: create().also { view = it }

    fun load(input: String) {
        val url = MediaSniffer.toUrl(input) ?: return
        restored = true
        newPage(url)
        _state.value = _state.value.copy(progress = 5, error = null)
        syncTab()
        webView.loadUrl(url)
    }

    /** Where a tapped new-window link goes (see onCreateWindow). */
    private fun openWindow(url: String) {
        if (!MediaSniffer.isHttp(url)) return
        val host = Uri.parse(url).host.orEmpty()
        val blocking = blockAds() && pageHost?.let(adBlock::isAllowed) != true
        if (blocking && AdBlock.isAdHost(host)) {
            _state.value = _state.value.copy(blocked = _state.value.blocked + 1)
            return
        }
        val sameSite = pageHost?.let { AdBlock.siteOf(it) == AdBlock.siteOf(host) } == true
        if (!sameSite) newTab()
        load(url)
    }

    /** Pages visited go to the on-phone history (not error pages). */
    private fun remember(url: String, title: String?) {
        if (_state.value.error == null) dev.prism.android.data.VisitedPages.add(activity, url, title)
    }

    fun goBack() { view?.takeIf { it.canGoBack() }?.goBack() }
    fun goForward() { view?.takeIf { it.canGoForward() }?.goForward() }
    fun stop() { view?.stopLoading() }

    fun reload() {
        val v = view
        if (v?.url == null) _state.value.url.takeIf { it.isNotEmpty() }?.let(::load) else v.reload()
    }

    /** Back to the start page, with a fresh WebView (cookies stay). */
    fun home() {
        hideCustomView()
        // The site is left: its pictures and videos in the cache go too (cookies stay, so logins do).
        view?.let { it.stopLoading(); it.clearCache(true); (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        view = null
        _found.value = null
        dismissedPage = null
        _state.value = BrowserState(generation = _state.value.generation + 1)
        syncTab()
    }

    /** Hides the pop-up; it stays away until another page plays something. */
    fun dismissFound() {
        dismissedPage = _found.value?.let { MediaSniffer.pageKey(it.pageUrl) }
        _found.value = null
    }

    /**
     * Links to analyze, best first: the player's own address (often an embed that yt-dlp knows), the
     * page, the file that played, then the best files and playlists the page loaded. With nothing
     * found, the page and what it loaded.
     */
    fun candidates(found: FoundMedia?): List<String> {
        val s = _state.value
        return MediaSniffer.candidates(listOf(found?.frameUrl, found?.pageUrl ?: s.url, found?.mediaUrl), s.media)
    }

    /** Pauses every video and song on the page, for when the Browse tab is left. */
    fun pauseMedia() { view?.evaluateJavascript(PAUSE_ALL, null) }

    /** Whether the Browse tab is on screen. */
    private var shown = false
    /** The page was still loading when Browse was left: it loads again on return. */
    private var cutOff = false

    /** The Browse tab is opened: its page may load and play again. */
    fun enter() {
        shown = true
        view?.run { settings.blockNetworkLoads = false; onResume(); if (cutOff) reload() }
        cutOff = false
    }

    /** The Browse tab is left: the page stops playing and loading at once, and uses no data until it is opened again. */
    fun leave() {
        shown = false
        cutOff = view != null && _state.value.progress < 100
        pauseMedia()
        view?.run { stopLoading(); settings.blockNetworkLoads = true; onPause() }
        syncTab(persist = true)
        keepLogins()
    }

    fun onResume() { if (shown) view?.onResume() }
    fun onPause() { view?.onPause(); syncTab(persist = true); keepLogins() }

    /**
     * Writes cookies to the phone's storage now. By itself the WebView does it a while later, so a
     * sign-in was lost when Ace was closed soon after it.
     */
    private fun keepLogins() {
        if (view == null) return
        thread(name = "ace-keep-logins", isDaemon = true) { runCatching { CookieManager.getInstance().flush() } }
    }

    fun destroy() {
        hideCustomView()
        view?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        view = null
    }

    fun exitFullscreen() {
        fullscreenCallback?.onCustomViewHidden()
        hideCustomView()
    }

    /**
     * Removes cookies, site storage, the cache and the back/forward history, then calls [onDone] on
     * the main thread. It never starts a WebView just for this, because the first WebView loads the
     * whole browser engine: without one, the next WebView clears the cache before it loads anything
     * (a flag that survives restarts), and cookies and storage are cleared on a background thread.
     */
    fun clearData(onDone: () -> Unit) {
        val v = view
        if (v != null) {
            v.clearCache(true) // the cache is shared by every WebView of the app
            v.clearHistory()
        } else {
            prefs.edit { putBoolean(KEY_CLEAR_CACHE, true) }
        }
        _found.value = null
        _state.value = _state.value.copy(canGoBack = false, canGoForward = false)
        thread(name = "ace-clear-browsing", isDaemon = true) {
            dev.prism.android.engine.PageExtractor.clearCookies()
            val cleared = runCatching { clearCookiesAndStorage() }.isSuccess
            main.post {
                if (!cleared) runCatching { clearCookiesAndStorage() } // a WebView that wants the main thread
                onDone()
            }
        }
    }

    private fun clearCookiesAndStorage() {
        CookieManager.getInstance().apply {
            removeAllCookies(null)
            flush()
        }
        WebStorage.getInstance().deleteAllData()
    }

    @SuppressLint("SetJavaScriptEnabled") // Video sites need JavaScript; file and content access stay off.
    private fun create(): WebView = WebView(activity).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(true) // new windows go to onCreateWindow: pop-ups blocked, tapped links opened safely
            setGeolocationEnabled(false)
            builtInZoomControls = true
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        if (prefs.getBoolean(KEY_CLEAR_CACHE, false)) {
            clearCache(true) // asked for while no WebView was open
            prefs.edit { remove(KEY_CLEAR_CACHE) }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        addJavascriptInterface(Bridge(), BRIDGE)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(this, WATCH_SCRIPT, setOf("*"))
            documentStartScript = true
        }
        webViewClient = Client()
        webChromeClient = Chrome()
        setDownloadListener { url, _, _, _, _ -> if (MediaSniffer.isHttp(url)) main.post { onDownloadRequest?.invoke(url) } }
    }

    private fun newPage(url: String) {
        val key = MediaSniffer.pageKey(url)
        if (key == MediaSniffer.pageKey(_state.value.url)) return
        pageHost = Uri.parse(url).host
        _state.value = _state.value.copy(url = url, media = emptyList(), blocked = 0)
        if (_found.value?.let { MediaSniffer.pageKey(it.pageUrl) } != key) _found.value = null
        if (dismissedPage != key) dismissedPage = null
    }

    private fun update(v: WebView) {
        val url = v.url?.takeIf { it != "about:blank" } ?: _state.value.url
        _state.value = _state.value.copy(url = url, title = v.title.orEmpty(), canGoBack = v.canGoBack(), canGoForward = v.canGoForward())
        syncTab()
    }

    private fun addMedia(url: String) {
        val s = _state.value
        if (url in s.media) return
        _state.value = s.copy(media = (s.media + url).sortedByDescending(MediaSniffer::rank).take(MAX_MEDIA))
        // Players that keep their <video> out of the page's reach (shadow DOM, a detached Audio object)
        // never report "play"; their video file or stream playlist still shows up here.
        val page = s.url
        if (_found.value == null && MediaSniffer.isVideoish(url) && MediaSniffer.isHttp(page) && MediaSniffer.pageKey(page) != dismissedPage) {
            _found.value = FoundMedia(frameUrl = page, pageUrl = page, mediaUrl = url, title = s.title, isVideo = null)
        }
    }

    private fun onPlay(media: String?, frame: String?, title: String?, isVideo: Boolean) {
        val page = _state.value.url.takeIf(MediaSniffer::isHttp) ?: frame ?: return
        if (MediaSniffer.pageKey(page) == dismissedPage) return
        media?.let(::addMedia)
        val name = title?.trim()?.takeIf { it.isNotEmpty() } ?: _state.value.title
        _found.value = FoundMedia(frameUrl = frame ?: page, pageUrl = page, mediaUrl = media, title = name, isVideo = isVideo)
    }

    private fun hideCustomView() {
        fullscreenCallback = null
        _fullscreen.value = null
    }

    /** The page renderer stopped (it crashed or the system needed memory): start a fresh WebView instead of crashing. */
    private fun replaceWebView() {
        val old = view ?: return
        hideCustomView()
        (old.parent as? ViewGroup)?.removeView(old)
        old.destroy()
        view = null
        _found.value = null
        _state.value = BrowserState(url = _state.value.url, generation = _state.value.generation + 1)
        onMessage?.invoke("The page stopped working. Tap reload to try again.")
    }

    private fun openOutside(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        runCatching { activity.startActivity(intent) }.onFailure { onMessage?.invoke("No app on this phone opens that link") }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            when (uri.scheme?.lowercase()) {
                "http", "https" -> {
                    // Pop-ups: a jump to an ad server is stopped; so is one in a frame or without a tap.
                    if (!blockAds() || pageHost?.let(adBlock::isAllowed) == true) return false
                    if (AdBlock.isAdHost(uri.host.orEmpty())) {
                        _state.value = _state.value.copy(blocked = _state.value.blocked + 1)
                        return true
                    }
                    return false
                }
                "intent" -> {
                    // Sites link to apps with intent: addresses. Only their web fallback is followed; the intent is never started.
                    val fallback = runCatching { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url") }.getOrNull()
                    if (request.isForMainFrame && MediaSniffer.isHttp(fallback)) view.loadUrl(fallback!!)
                }
                "magnet" -> if (request.isForMainFrame && request.hasGesture()) main.post { onDownloadRequest?.invoke(uri.toString()) }
                in BLOCKED_SCHEMES, null -> Unit
                // mailto:, tel:, market: and app links open in their apps, but only when tapped.
                else -> if (request.isForMainFrame && request.hasGesture()) openOutside(uri)
            }
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (url == "about:blank") return
            newPage(url)
            val p = _state.value.progress
            _state.value = _state.value.copy(progress = if (p >= 100) 10 else p, error = null)
            if (!documentStartScript) view.evaluateJavascript(WATCH_SCRIPT, null)
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (url == "about:blank") return
            if (!documentStartScript) view.evaluateJavascript(WATCH_SCRIPT, null)
            update(view)
            remember(url, view.title)
            keepLogins()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
            if (!request.isForMainFrame) return
            _state.value = _state.value.copy(error = loadError(error.errorCode))
        }

        // Sites that change the address without loading a page (YouTube, for one) land here.
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            if (url == "about:blank") return
            newPage(url)
            update(view)
            if (!isReload) remember(url, null)
            if (!documentStartScript) view.evaluateJavascript(WATCH_SCRIPT, null)
        }

        // Runs on a WebView thread: only look at the address, then hand over to the main thread.
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            if (!request.isForMainFrame && blockAds() && adBlock.blocks(url, pageHost)) {
                main.post { _state.value = _state.value.copy(blocked = _state.value.blocked + 1) }
                return AdBlock.empty()
            }
            if (MediaSniffer.isMedia(url)) main.post { addMedia(url) }
            return null
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            main.post { replaceWebView() }
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            _state.value = _state.value.copy(progress = newProgress)
            if (newProgress == 100) update(view)
        }

        /**
         * A page wants a new window. Without a tap it is a pop-up: blocked. With a tap, the address it
         * wants is read first: an ad server is blocked, the same site opens here, another site opens in
         * a new tab, so the page you were on stays.
         */
        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?): Boolean {
            val msg = resultMsg ?: return false
            val blocking = blockAds() && pageHost?.let(adBlock::isAllowed) != true
            if (!isUserGesture && blocking) {
                _state.value = _state.value.copy(blocked = _state.value.blocked + 1)
                return false
            }
            val probe = WebView(activity)
            probe.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    val target = r.url.toString()
                    main.post { probe.destroy(); openWindow(target) }
                    return true
                }
            }
            val transport = msg.obj as? WebView.WebViewTransport ?: return false.also { probe.destroy() }
            main.postDelayed({ runCatching { probe.destroy() } }, 10_000)
            transport.webView = probe
            msg.sendToTarget()
            return true
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            _state.value = _state.value.copy(title = title.orEmpty())
            view.url?.let { remember(it, title) }
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (_fullscreen.value != null) {
                callback.onCustomViewHidden()
                return
            }
            fullscreenCallback = callback
            _fullscreen.value = view
        }

        override fun onHideCustomView() = hideCustomView()

        // A blank poster instead of the grey placeholder some WebView versions draw before a video starts.
        override fun getDefaultVideoPoster(): Bitmap = createBitmap(1, 1)
    }

    /** What the page script may call. Only strings and a flag come in, and they only suggest a download. */
    private inner class Bridge {
        @JavascriptInterface
        fun onMediaPlay(src: String?, frameUrl: String?, title: String?, isVideo: Boolean) {
            val media = src?.takeIf(MediaSniffer::isHttp)
            val frame = frameUrl?.takeIf(MediaSniffer::isHttp)
            val name = title?.take(200)
            main.post { onPlay(media, frame, name, isVideo) }
        }
    }

    private companion object {
        const val BRIDGE = "AceBridge"
        const val KEY_CLEAR_CACHE = "clearCacheOnNextStart"
        const val MAX_MEDIA = 20
        const val MAX_TABS = 12
        val BLOCKED_SCHEMES = setOf("file", "content", "javascript", "data", "blob", "about", "chrome", "android-app")

        /**
         * Reports a video or song that starts playing with sound or with its controls showing. Muted
         * background loops and silent previews are skipped. Event listeners in the capture phase see
         * "play" from every media element in the document.
         */
        const val WATCH_SCRIPT = """(function () {
  if (window.__aceWatch) return;
  window.__aceWatch = true;
  function report(e) {
    try {
      var m = e.target;
      if (!m || (m.tagName !== 'VIDEO' && m.tagName !== 'AUDIO')) return;
      if (m.muted && !m.controls) return;
      if (typeof $BRIDGE === 'undefined') return;
      $BRIDGE.onMediaPlay(String(m.currentSrc || m.src || ''), String(location.href), String(document.title || ''), m.tagName === 'VIDEO');
    } catch (x) {}
  }
  document.addEventListener('play', report, true);
  document.addEventListener('volumechange', function (e) { if (e.target && !e.target.paused) report(e); }, true);
})();"""

        const val PAUSE_ALL = "document.querySelectorAll('video,audio').forEach(function (m) { try { m.pause(); } catch (x) {} });"
    }
}

/** Words for a page that could not load, by WebViewClient error code. */
internal fun loadError(code: Int): String = when (code) {
    WebViewClient.ERROR_HOST_LOOKUP -> "This address could not be found. Check the spelling, or your connection."
    WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_TIMEOUT -> "The site did not answer. Check your connection and try again."
    WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> "A secure connection to this site could not be made."
    WebViewClient.ERROR_UNSUPPORTED_SCHEME, WebViewClient.ERROR_BAD_URL -> "Ace's browser can't open this kind of address."
    WebViewClient.ERROR_TOO_MANY_REQUESTS -> "The site is getting too many requests. Try again in a minute."
    else -> "This page could not load. Check your connection and try again."
}
