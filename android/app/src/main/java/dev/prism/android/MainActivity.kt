package dev.prism.android

import android.app.PictureInPictureParams
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import android.content.ClipDescription
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.util.Rational
import dev.prism.android.playback.PlaybackService
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.textclassifier.TextClassifier
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.browser.BrowserController
import dev.prism.android.browser.MediaSniffer
import dev.prism.android.engine.MediaOptions
import dev.prism.android.service.Notifications
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.PrismRoot
import dev.prism.android.ui.components.Tab
import dev.prism.android.ui.theme.PrismTheme
import kotlinx.coroutines.flow.MutableStateFlow

internal fun isExternalLaunchAction(action: String?): Boolean = when (action) {
    Intent.ACTION_SEND, PlaybackService.ACTION_SHOW_PLAYER,
    Notifications.ACTION_SHOW_LIBRARY, Notifications.ACTION_SHOW_DOWNLOADS -> true
    else -> false
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val tabRequests = MutableStateFlow<Tab?>(null)
    private val playerRequests = MutableStateFlow(false)
    /** True when Ace was opened from outside (a shared link, a notification): the first-run guide waits. */
    private val externalLaunch = MutableStateFlow(false)
    private val inPip = MutableStateFlow(false)
    private var lastClipStamp = -1L
    /** The Browse tab's WebView lives as long as this activity, so switching tabs keeps the page. */
    private lateinit var browser: BrowserController

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The last launch closed while starting: open the safe screen, which can fetch a fixed version.
        if (dev.prism.android.safe.CrashGuard.crashedLastTime(this)) {
            startActivity(Intent(this, dev.prism.android.safe.SafeModeActivity::class.java))
            finish()
            return
        }
        // After a safe-screen launch the heavy init was skipped; run it now, before anything uses it.
        prism.ensureInitialized()
        window.isNavigationBarContrastEnforced = false
        browser = BrowserController(this).apply {
            onDownloadRequest = vm::analyze
            onMessage = vm::show
            blockAds = { vm.prefs.value.blockAds }
        }
        // Rotation keeps the activity (see the manifest); anything else that rebuilds it reopens the page.
        savedInstanceState?.getString(KEY_BROWSER_URL)?.takeIf(MediaSniffer::isHttp)?.let(browser::load)
        externalLaunch.value = savedInstanceState?.getBoolean(KEY_EXTERNAL_LAUNCH) ?: false
        if (savedInstanceState == null) handle(intent)
        // Keep the floating-window settings current, so Android knows when it may shrink a playing video.
        lifecycleScope.launch {
            combine(vm.videoOnScreen, vm.nowPlaying, vm.prefs) { _, _, _ -> }.collect {
                if (packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) runCatching { setPictureInPictureParams(pipParams()) }
            }
        }
        setContent {
            val prefs by vm.prefs.collectAsStateWithLifecycle()
            val dark = when (prefs.theme) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            PrismTheme(dark) {
                PrismRoot(
                    vm, browser, tabRequests, onTabHandled = { tabRequests.value = null },
                    pip = inPip, playerRequests = playerRequests, onPlayerHandled = { playerRequests.value = false },
                    externalLaunch = externalLaunch,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::browser.isInitialized) return
        browser.onResume()
        vm.checkOnResume()
        // Eight seconds on screen without closing: this version starts fine.
        window.decorView.removeCallbacks(markHealthy)
        window.decorView.postDelayed(markHealthy, 8_000)
    }

    private val markHealthy = Runnable { dev.prism.android.safe.CrashGuard.markHealthy(this) }

    override fun onPause() {
        if (::browser.isInitialized) {
            window.decorView.removeCallbacks(markHealthy)
            browser.onPause()
        }
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_EXTERNAL_LAUNCH, externalLaunch.value)
        if (!::browser.isInitialized) return
        browser.state.value.url.takeIf(MediaSniffer::isHttp)?.let { outState.putString(KEY_BROWSER_URL, it) }
    }

    override fun onDestroy() {
        if (::browser.isInitialized) browser.destroy()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A link shared from another app opens its analysis. Nothing downloads until the person taps Download. */
    private fun handle(intent: Intent?) {
        externalLaunch.value = isExternalLaunchAction(intent?.action)
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                val url = MediaOptions.extractUrl(text)
                if (MediaOptions.links(text).size > 1) {
                    // Several links: the batch box opens with them, so the person sees what will be added.
                    tabRequests.value = Tab.DOWNLOADS
                    vm.batchDraft.value = text
                    return
                }
                if (url == null) {
                    vm.show("There's no link in what was shared")
                    return
                }
                tabRequests.value = Tab.DOWNLOADS
                vm.analyze(url)
            }
            PlaybackService.ACTION_SHOW_PLAYER -> playerRequests.value = true
            Notifications.ACTION_SHOW_LIBRARY -> tabRequests.value = Tab.LIBRARY
            Notifications.ACTION_SHOW_DOWNLOADS -> tabRequests.value = Tab.DOWNLOADS
        }
    }

    /** Leaving Ace while a video plays shrinks it into a floating window (Settings → Floating video window). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!::browser.isInitialized) return
        // Android 12+ enters by itself (auto-enter); older versions need the call.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && wantsPip()) runCatching { enterPictureInPictureMode(pipParams()) }
    }

    private fun wantsPip() = vm.prefs.value.pipVideo && vm.videoOnScreen.value && vm.nowPlaying.value?.isPlaying == true &&
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun pipParams(): PictureInPictureParams {
        val n = vm.nowPlaying.value
        val ratio = if (n != null && n.videoWidth > 0 && n.videoHeight > 0) {
            // Android allows ratios between 1:2.39 and 2.39:1.
            val r = n.videoWidth.toFloat() / n.videoHeight
            when { r > 2.39f -> Rational(239, 100); r < 1 / 2.39f -> Rational(100, 239); else -> Rational(n.videoWidth, n.videoHeight) }
        } else Rational(16, 9)
        return PictureInPictureParams.Builder().setAspectRatio(ratio).apply {
            // Android 12+: shrink smoothly on the home gesture, without waiting for onUserLeaveHint.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setAutoEnterEnabled(wantsPip())
        }.build()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip.value = isInPictureInPictureMode
        prism.inPictureInPicture = isInPictureInPictureMode
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::browser.isInitialized) checkClipboard()
    }

    /**
     * Offers a copied link. On Android 12 and newer the clipboard is read only when the system
     * has already classified the copied text as a link, so reading never shows the "Ace pasted
     * from your clipboard" notice for other text. Text marked sensitive (passwords) is never read.
     */
    private fun checkClipboard() {
        if (!vm.prefs.value.clipboardDetect) return
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        val desc = cm.primaryClipDescription ?: return
        if (!desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) && !desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST) &&
            !desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
        ) return
        if (desc.extras?.getBoolean(EXTRA_IS_SENSITIVE, false) == true) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (desc.timestamp == lastClipStamp) return
            lastClipStamp = desc.timestamp
            if (desc.classificationStatus != ClipDescription.CLASSIFICATION_COMPLETE) return
            if (desc.getConfidenceScore(TextClassifier.TYPE_URL) < 0.5f) return
        }
        val text = runCatching { cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull() ?: return
        val url = MediaOptions.extractUrl(text) ?: return
        val state = getSharedPreferences("prism_state", Context.MODE_PRIVATE)
        if (state.getString("lastOfferedClip", null) == url) return
        state.edit { putString("lastOfferedClip", url) }
        vm.offerClip(url)
    }

    private companion object {
        const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
        const val KEY_BROWSER_URL = "browserUrl"
        const val KEY_EXTERNAL_LAUNCH = "externalLaunch"
    }
}
