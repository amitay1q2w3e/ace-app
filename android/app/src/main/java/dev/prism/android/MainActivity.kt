package dev.prism.android

import android.content.ClipDescription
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

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val tabRequests = MutableStateFlow<Tab?>(null)
    private var lastClipStamp = -1L
    /** The Browse tab's WebView lives as long as this activity, so switching tabs keeps the page. */
    private lateinit var browser: BrowserController

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        window.isNavigationBarContrastEnforced = false
        browser = BrowserController(this).apply {
            onDownloadRequest = vm::analyze
            onMessage = vm::show
        }
        // Rotation keeps the activity (see the manifest); anything else that rebuilds it reopens the page.
        savedInstanceState?.getString(KEY_BROWSER_URL)?.takeIf(MediaSniffer::isHttp)?.let(browser::load)
        if (savedInstanceState == null) handle(intent)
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
            PrismTheme(dark) { PrismRoot(vm, browser, tabRequests, onTabHandled = { tabRequests.value = null }) }
        }
    }

    override fun onResume() {
        super.onResume()
        browser.onResume()
        vm.checkOnResume()
    }

    override fun onPause() {
        browser.onPause()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        browser.state.value.url.takeIf(MediaSniffer::isHttp)?.let { outState.putString(KEY_BROWSER_URL, it) }
    }

    override fun onDestroy() {
        browser.destroy()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A link shared from another app opens its analysis. Nothing downloads until the person taps Download. */
    private fun handle(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                val url = MediaOptions.extractUrl(text)
                if (url == null) {
                    vm.show("There's no link in what was shared")
                    return
                }
                tabRequests.value = Tab.DOWNLOADS
                vm.analyze(url)
            }
            Notifications.ACTION_SHOW_LIBRARY -> tabRequests.value = Tab.LIBRARY
            Notifications.ACTION_SHOW_DOWNLOADS -> tabRequests.value = Tab.DOWNLOADS
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) checkClipboard()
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
    }
}
