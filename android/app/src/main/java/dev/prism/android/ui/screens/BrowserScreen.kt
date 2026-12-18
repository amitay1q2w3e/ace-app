package dev.prism.android.ui.screens

import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.browser.BrowserController
import dev.prism.android.browser.FoundMedia
import dev.prism.android.browser.MediaSniffer
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.AceLogo
import dev.prism.android.ui.components.CircleIconButton
import dev.prism.android.ui.components.GroupCard
import dev.prism.android.ui.components.LargeTitleHeader
import dev.prism.android.ui.components.PillButton
import dev.prism.android.ui.components.SectionFooter
import dev.prism.android.ui.components.SectionHeader
import dev.prism.android.ui.theme.Brand
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import dev.prism.android.ui.theme.Spectrum

private class Site(val name: String, val url: String, val color: Color)

private val SITES = listOf(
    Site("YouTube", "https://m.youtube.com", Brand.pink),
    Site("Vimeo", "https://vimeo.com/watch", Brand.sky),
    Site("Dailymotion", "https://www.dailymotion.com", Brand.violet),
    Site("Internet Archive", "https://archive.org/details/movies", Brand.purple),
    Site("SoundCloud", "https://soundcloud.com/discover", Brand.orange),
    Site("TED", "https://www.ted.com/talks", Brand.deepTeal),
    Site("Bandcamp", "https://bandcamp.com", Brand.teal),
    Site("Reddit", "https://www.reddit.com/r/videos", Brand.amber),
)

/**
 * The Browse tab: a web browser that notices videos and songs. When one starts playing, a card
 * offers to download it; Download opens the same quality picker as a pasted link.
 */
@Composable
fun BrowserScreen(browser: BrowserController, vm: MainViewModel, bottomPadding: Dp) {
    val state by browser.state.collectAsStateWithLifecycle()
    val found by browser.found.collectAsStateWithLifecycle()
    val onStart = state.url.isEmpty()
    // Registered before the address bar's handler, so a back press first closes the address bar.
    BackHandler(enabled = !onStart) { if (state.canGoBack) browser.goBack() else browser.home() }
    DisposableEffect(Unit) {
        browser.onResume()
        onDispose { browser.pauseMedia() } // leaving the tab stops the sound
    }
    // The keyboard covers the tab bar: whichever is taller decides where the page ends.
    val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val bottom = if (ime > bottomPadding) ime else bottomPadding

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(bottom = bottom)) {
        if (onStart) {
            LargeTitleHeader("Browse")
            AddressBar(state.url, loading = false, onSubmit = browser::load, onReload = {}, onStop = {}, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            StartPage(onOpen = browser::load, modifier = Modifier.weight(1f))
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(
                    Icons.Rounded.ArrowBackIosNew, if (state.canGoBack) "Back" else "Start page",
                    onClick = { if (state.canGoBack) browser.goBack() else browser.home() },
                    background = Color.Transparent, size = 40.dp,
                )
                AddressBar(
                    state.url, loading = state.progress < 100,
                    onSubmit = browser::load, onReload = browser::reload, onStop = browser::stop,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                CircleIconButton(
                    Icons.Rounded.Download, "Download from this page",
                    onClick = { vm.analyzeAny(browser.candidates(found)) },
                    tint = Color.White, background = Prism.colors.accent, size = 38.dp,
                )
            }
            LoadingLine(state.progress)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // A new generation means the old WebView was thrown away (its renderer stopped).
                key(state.generation) {
                    AndroidView(
                        factory = { browser.webView.also { (it.parent as? ViewGroup)?.removeView(it) } },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                FoundPopup(
                    found, fallbackTitle = state.title,
                    onDownload = { f ->
                        vm.analyzeAny(browser.candidates(f))
                        browser.dismissFound()
                    },
                    onDismiss = browser::dismissFound,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

@Composable
private fun AddressBar(url: String, loading: Boolean, onSubmit: (String) -> Unit, onReload: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    BackHandler(enabled = editing) {
        editing = false
        focusManager.clearFocus()
    }
    Row(
        modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(12.dp)).background(Prism.colors.card).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (editing) {
            // A fresh field with the whole address selected, focused from code, so typing replaces it.
            val requester = remember { FocusRequester() }
            var field by remember { mutableStateOf(TextFieldValue(url, TextRange(0, url.length))) }
            var hadFocus by remember { mutableStateOf(false) }
            Icon(Icons.Rounded.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = field,
                onValueChange = { field = it },
                singleLine = true,
                textStyle = PrismType.body.copy(color = Prism.colors.label),
                cursorBrush = SolidColor(Prism.colors.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = {
                    editing = false
                    focusManager.clearFocus()
                    if (field.text.isNotBlank()) onSubmit(field.text)
                }),
                modifier = Modifier.weight(1f).focusRequester(requester).onFocusChanged {
                    if (it.isFocused) hadFocus = true else if (hadFocus) editing = false
                },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (field.text.isEmpty()) Text(PLACEHOLDER, style = PrismType.body, color = Prism.colors.tertiaryLabel, maxLines = 1)
                        inner()
                    }
                },
            )
            if (field.text.isNotEmpty()) {
                CircleIconButton(Icons.Rounded.Cancel, "Clear", onClick = { field = TextFieldValue("") }, tint = Prism.colors.tertiaryLabel, background = Color.Transparent, size = 32.dp)
            }
            LaunchedEffect(Unit) { requester.requestFocus() }
        } else {
            Row(
                Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClickLabel = "Edit address") { editing = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (url.isEmpty()) {
                    Icon(Icons.Rounded.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(PLACEHOLDER, style = PrismType.body, color = Prism.colors.tertiaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    if (url.startsWith("https://", ignoreCase = true)) {
                        Icon(Icons.Rounded.Lock, "Secure", tint = Prism.colors.secondaryLabel, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(MediaSniffer.displayHost(url), style = PrismType.body, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (url.isNotEmpty()) {
                CircleIconButton(
                    if (loading) Icons.Rounded.Close else Icons.Rounded.Refresh, if (loading) "Stop loading" else "Reload",
                    onClick = if (loading) onStop else onReload, tint = Prism.colors.label, background = Color.Transparent, size = 34.dp,
                )
            }
        }
    }
}

/** A thin bar in the Ace colours while a page loads. */
@Composable
private fun LoadingLine(progress: Int) {
    val shown = progress < 100
    val fraction by animateFloatAsState(if (shown) progress.coerceIn(5, 100) / 100f else 1f, label = "page progress")
    Box(Modifier.fillMaxWidth().height(2.dp)) {
        if (shown) Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Brush.horizontalGradient(listOf(Brand.teal, Brand.violet, Brand.pink, Brand.orange))))
    }
}

/** The "Video found" card: slides up over the page, and stays (with its last content) while it slides away. */
@Composable
private fun FoundPopup(found: FoundMedia?, fallbackTitle: String, onDownload: (FoundMedia) -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        found != null,
        modifier = modifier,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        var last by remember { mutableStateOf<FoundMedia?>(null) }
        found?.let { last = it }
        last?.let { f -> FoundCard(f, fallbackTitle, onDownload = { onDownload(f) }, onDismiss = onDismiss) }
    }
}

@Composable
private fun FoundCard(found: FoundMedia, fallbackTitle: String, onDownload: () -> Unit, onDismiss: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .fillMaxWidth()
            .shadow(14.dp, shape)
            .clip(shape)
            .background(Prism.colors.elevated)
            .border(1.5.dp, Brush.linearGradient(Spectrum), shape)
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AceLogo(Modifier.size(44.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(found.label.uppercase(), style = PrismType.caption.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.accent)
                val title = found.title.ifBlank { fallbackTitle }.ifBlank { MediaSniffer.displayHost(found.pageUrl) }
                Text(title, style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            CircleIconButton(Icons.Rounded.Close, "Not now", onClick = onDismiss, tint = Prism.colors.secondaryLabel, background = Color.Transparent, size = 34.dp)
        }
        Spacer(Modifier.height(12.dp))
        PillButton(
            "Download · choose quality", onClick = onDownload, icon = Icons.Rounded.Download, large = true,
            modifier = Modifier.padding(end = 8.dp).fillMaxWidth(),
        )
    }
}

@Composable
private fun StartPage(onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
        SectionHeader("Favourites")
        SITES.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { site -> SiteTile(site, Modifier.weight(1f)) { onOpen(site.url) } }
            }
        }
        Spacer(Modifier.height(18.dp))
        GroupCard {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                AceLogo(Modifier.size(48.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Play it, then save it", style = PrismType.headline, color = Prism.colors.label)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "When a video or song starts playing, Ace offers to download it in every quality the site has. " +
                            "On any page, the download button looks for videos too.",
                        style = PrismType.footnote, color = Prism.colors.secondaryLabel,
                    )
                }
            }
        }
        SectionFooter("Only save what you have the right to. Ace's browser blocks cross-site cookies and opens other apps only when you tap a link.")
    }
}

@Composable
private fun SiteTile(site: Site, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(58.dp).clip(RoundedCornerShape(15.dp)).background(site.color), contentAlignment = Alignment.Center) {
            Text(site.name.take(1), style = PrismType.title2, color = Color.White)
        }
        Spacer(Modifier.height(6.dp))
        Text(site.name, style = PrismType.caption, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A video the page put in full screen: shown over everything, with the system bars hidden and rotation allowed. */
@Composable
fun FullscreenVideo(view: View, onExit: () -> Unit) {
    val activity = LocalActivity.current
    BackHandler(onBack = onExit)
    DisposableEffect(view) {
        val window = activity?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        val orientation = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        onDispose {
            bars?.show(WindowInsetsCompat.Type.systemBars())
            if (orientation != null) activity?.requestedOrientation = orientation
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { view.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = Modifier.fillMaxSize())
    }
}

private const val PLACEHOLDER = "Search or type a web address"
