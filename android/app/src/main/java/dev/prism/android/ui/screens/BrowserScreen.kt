package dev.prism.android.ui.screens

import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import dev.prism.android.tour.Spot
import dev.prism.android.tour.spot
import dev.prism.android.ui.icons.AceIcons
import android.content.Intent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import dev.prism.android.data.RecentSearches
import dev.prism.android.data.VisitedPages
import dev.prism.android.search.SearchContext
import dev.prism.android.search.Suggestion
import dev.prism.android.search.SuggestionKind
import dev.prism.android.search.Suggestions
import dev.prism.android.ui.components.SuggestionList
import dev.prism.android.ui.components.rememberSuggestions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import dev.prism.android.ui.Format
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import dev.prism.android.browser.Bookmark
import dev.prism.android.browser.Bookmarks
import dev.prism.android.ui.components.GroupRow
import dev.prism.android.ui.components.RowDivider
import dev.prism.android.browser.BrowserController
import dev.prism.android.feedback.Feedback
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
        browser.enter()
        browser.restoreTab()
        onDispose { browser.leave() }
    }
    // The keyboard covers the tab bar: whichever is taller decides where the page ends.
    val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val bottom = if (ime > bottomPadding) ime else bottomPadding

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var editing by rememberSaveable { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue("")) }
    fun startEditing() {
        field = TextFieldValue(state.url, TextRange(0, state.url.length))
        editing = true
    }
    fun stopEditing() {
        editing = false
        focusManager.clearFocus()
    }
    // Words or an address typed by the person: remembered as a recent search, then opened.
    fun submit(text: String) {
        stopEditing()
        if (text.isBlank()) return
        RecentSearches.add(context, RecentSearches.BROWSE, text)
        browser.load(text)
    }
    val suggestions: @Composable (Modifier) -> Unit = { mod ->
        BrowseSuggestions(
            query = if (field.text == state.url) "" else field.text, browser = browser, vm = vm,
            onSubmit = ::submit,
            onOpen = { url -> stopEditing(); browser.load(url) },
            onFill = { text -> field = TextFieldValue(text, TextRange(text.length)) },
            modifier = mod,
        )
    }
    val bar: @Composable (Modifier, Boolean) -> Unit = { mod, loading ->
        AddressBar(
            state.url, loading = loading, editing = editing, field = field,
            onStartEditing = ::startEditing, onStopEditing = { editing = false },
            onField = { field = it }, onSubmit = { submit(field.text) },
            onReload = browser::reload, onStop = browser::stop, modifier = mod,
        )
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(bottom = bottom)) {
        if (onStart) {
            LargeTitleHeader(tr("Browse"))
            Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                bar(Modifier.weight(1f), false)
                TabsButton(browser, vm)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                StartPage(browser.bookmarks, onOpen = browser::load, onSearch = ::submit, modifier = Modifier.fillMaxSize())
                if (editing) suggestions(Modifier.fillMaxSize())
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(
                    AceIcons.ArrowBackIosNew, if (state.canGoBack) tr("Back") else tr("Start page"),
                    onClick = { if (state.canGoBack) browser.goBack() else browser.home() },
                    background = Color.Transparent, size = 40.dp,
                )
                bar(Modifier.weight(1f), state.progress < 100)
                Box {
                    var menu by remember { mutableStateOf(false) }
                    val saved by browser.bookmarks.all.collectAsStateWithLifecycle()
                    val marked = saved.any { !it.tile && MediaSniffer.pageKey(it.url).trimEnd('/') == MediaSniffer.pageKey(state.url).trimEnd('/') }
                    CircleIconButton(
                        AceIcons.MoreHoriz, tr("More"),
                        onClick = { menu = true }, background = Color.Transparent, size = 40.dp,
                        tint = if (marked) Prism.colors.accent else Prism.colors.label,
                    )
                    DropdownMenu(menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(tr("Forward")) },
                            enabled = state.canGoForward,
                            leadingIcon = { Icon(AceIcons.ArrowBackIosNew, null, Modifier.size(18.dp).rotate(180f)) },
                            onClick = { menu = false; browser.goForward() },
                        )
                        val prefs by vm.prefs.collectAsStateWithLifecycle()
                        if (prefs.blockAds) {
                            val host = android.net.Uri.parse(state.url).host.orEmpty()
                            var allowed by remember(host) { mutableStateOf(browser.adBlock.isAllowed(host)) }
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(if (allowed) tr("Block ads on this site") else tr("Allow ads on this site"))
                                        if (!allowed) Text(tr("{0} blocked on this page", state.blocked), style = PrismType.caption, color = Prism.colors.secondaryLabel)
                                    }
                                },
                                leadingIcon = { Icon(if (allowed) AceIcons.LockOpen else AceIcons.Lock, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menu = false
                                    browser.adBlock.setAllowed(host, !allowed)
                                    allowed = !allowed
                                    vm.show(if (allowed) tr("Ads allowed on {0}", AdBlockSite(host)) else tr("Ads blocked on {0}", AdBlockSite(host)))
                                    browser.reload()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(tr("Share page")) },
                            leadingIcon = { Icon(AceIcons.Share, null, Modifier.size(18.dp)) },
                            onClick = {
                                menu = false
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_TEXT, state.url)
                                    .putExtra(Intent.EXTRA_SUBJECT, state.title)
                                runCatching { context.startActivity(Intent.createChooser(send, tr("Share page"))) }
                            },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(if (marked) AceIcons.Bookmark else AceIcons.BookmarkAdd, null, Modifier.size(18.dp)) },
                            text = { Text(if (marked) tr("Remove bookmark") else tr("Bookmark this page")) },
                            onClick = { menu = false; vm.show(if (browser.bookmarks.toggle(state.title, state.url)) tr("Bookmarked") else tr("Bookmark removed")) },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(AceIcons.Star, null, Modifier.size(18.dp)) },
                            text = { Text(tr("Add to start page")) },
                            onClick = { menu = false; browser.bookmarks.addTile(state.title, state.url); vm.show(tr("Added to the start page")) },
                        )
                    }
                }
                TabsButton(browser, vm)
                CircleIconButton(
                    AceIcons.Download, tr("Download from this page"),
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
                state.error?.let(Lang::any)?.let { message ->
                    LoadErrorCard(message, state.url, onRetry = browser::reload, onHome = browser::home, modifier = Modifier.fillMaxSize())
                }
                if (editing) suggestions(Modifier.fillMaxSize())
            }
        }
    }
}

/** The open tabs: a square with their count; tap for the list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabsButton(browser: BrowserController, vm: MainViewModel) {
    val tabs by browser.tabs.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.padding(horizontal = 4.dp).size(40.dp).clip(CircleShape).clickable { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(22.dp).border(1.8.dp, Prism.colors.label, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
            Text("${tabs.list.size}", style = PrismType.caption.copy(fontWeight = FontWeight.Bold), color = Prism.colors.label)
        }
    }
    if (!open) return
    ModalBottomSheet(
        onDismissRequest = { open = false },
        containerColor = if (Prism.colors.isDark) Prism.colors.card else Prism.colors.background,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Tabs"), style = PrismType.title3, color = Prism.colors.label, modifier = Modifier.weight(1f))
                PillButton(tr("New tab"), onClick = {
                    open = false
                    if (!browser.newTab()) vm.show(tr("Close a tab first (12 at most)"))
                }, icon = AceIcons.Add, filled = false)
            }
            Spacer(Modifier.height(8.dp))
            GroupCard {
                tabs.list.forEachIndexed { i, t ->
                    val current = i == tabs.current
                    Row(
                        Modifier.fillMaxWidth().clickable { open = false; browser.switchTab(i) }
                            .background(if (current) Prism.colors.accent.copy(alpha = 0.12f) else Color.Transparent)
                            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AceIcons.Tab, null, tint = if (current) Prism.colors.accent else Prism.colors.secondaryLabel, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                t.title.ifBlank { if (t.url.isEmpty()) tr("Start page") else Format.host(t.url) },
                                style = PrismType.body, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            if (t.url.isNotEmpty()) Text(Format.host(t.url), style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1)
                        }
                        CircleIconButton(AceIcons.Close, tr("Close tab"), onClick = { browser.closeTab(i) }, tint = Prism.colors.secondaryLabel, background = Color.Transparent, size = 36.dp)
                    }
                    if (i < tabs.list.lastIndex) RowDivider(inset = 46.dp)
                }
            }
        }
    }
}

@Composable
private fun AddressBar(
    url: String,
    loading: Boolean,
    editing: Boolean,
    field: TextFieldValue,
    onStartEditing: () -> Unit,
    onStopEditing: () -> Unit,
    onField: (TextFieldValue) -> Unit,
    onSubmit: () -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    BackHandler(enabled = editing) {
        onStopEditing()
        focusManager.clearFocus()
    }
    Row(
        modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(12.dp)).background(Prism.colors.card).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (editing) {
            // A fresh field with the whole address selected, focused from code, so typing replaces it.
            val requester = remember { FocusRequester() }
            var hadFocus by remember { mutableStateOf(false) }
            Icon(AceIcons.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = field,
                onValueChange = onField,
                singleLine = true,
                textStyle = PrismType.body.copy(color = Prism.colors.label),
                cursorBrush = SolidColor(Prism.colors.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                modifier = Modifier.weight(1f).focusRequester(requester).onFocusChanged {
                    if (it.isFocused) hadFocus = true else if (hadFocus) onStopEditing()
                },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (field.text.isEmpty()) Text(tr(PLACEHOLDER), style = PrismType.body, color = Prism.colors.tertiaryLabel, maxLines = 1)
                        inner()
                    }
                },
            )
            if (field.text.isNotEmpty()) {
                CircleIconButton(AceIcons.Cancel, tr("Clear"), onClick = { onField(TextFieldValue("")) }, tint = Prism.colors.tertiaryLabel, background = Color.Transparent, size = 32.dp)
            }
            LaunchedEffect(Unit) { requester.requestFocus() }
        } else {
            Row(
                Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClickLabel = tr("Edit address")) { onStartEditing() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (url.isEmpty()) {
                    Icon(AceIcons.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr(PLACEHOLDER), style = PrismType.body, color = Prism.colors.tertiaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    if (url.startsWith("https://", ignoreCase = true)) {
                        Icon(AceIcons.Lock, tr("Secure"), tint = Prism.colors.secondaryLabel, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(MediaSniffer.displayHost(url), style = PrismType.body, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (url.isNotEmpty()) {
                CircleIconButton(
                    if (loading) AceIcons.Close else AceIcons.Refresh, if (loading) tr("Stop loading") else tr("Reload"),
                    onClick = if (loading) onStop else onReload, tint = Prism.colors.label, background = Color.Transparent, size = 34.dp,
                )
            }
        }
    }
}

/** While the address bar is being edited: recent searches, then suggestions as the person types. */
@Composable
private fun BrowseSuggestions(
    query: String,
    browser: BrowserController,
    vm: MainViewModel,
    onSubmit: (String) -> Unit,
    onOpen: (String) -> Unit,
    onFill: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val recent by remember { RecentSearches.flow(context, RecentSearches.BROWSE) }.collectAsStateWithLifecycle()
    val visited by remember { VisitedPages.flow(context) }.collectAsStateWithLifecycle()
    val marks by browser.bookmarks.all.collectAsStateWithLifecycle()
    val state by rememberSuggestions(
        query, SearchContext.BROWSE, recent,
        online = if (prefs.onlineSuggestions) Suggestions::duckDuckGo else null,
        local = {
            marks.map { Suggestion(it.title, SuggestionKind.BOOKMARK, it.url) } +
                visited.map { Suggestion(it.title.ifBlank { MediaSniffer.displayHost(it.url) }, SuggestionKind.VISITED, it.url) }
        },
    )
    Column(modifier.background(Prism.colors.background).verticalScroll(rememberScrollState())) {
        SuggestionList(
            state, SearchContext.BROWSE, query,
            onPick = { s ->
                when (s.kind) {
                    SuggestionKind.VISITED, SuggestionKind.BOOKMARK -> onOpen(s.value)
                    else -> onSubmit(s.value)
                }
            },
            onFill = { s -> onFill(if (Suggestions.looksLikeUrl(s.value)) s.value else s.value + " ") },
            onRemove = { s ->
                if (s.kind == SuggestionKind.VISITED) VisitedPages.remove(context, s.value)
                else RecentSearches.remove(context, RecentSearches.BROWSE, s.text)
            },
            onClearHistory = { RecentSearches.clear(context, RecentSearches.BROWSE) },
        )
        if (state.items.isEmpty() && !state.loading) {
            Text(
                if (query.isBlank()) tr("Your searches will show here.") else tr("Press Go to search for \"{0}\".", query.trim()),
                style = PrismType.footnote, color = Prism.colors.secondaryLabel,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
            )
        }
    }
}

/** Shown over the page when the page itself could not load. */
@Composable
private fun LoadErrorCard(message: String, url: String, onRetry: () -> Unit, onHome: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.background(Prism.colors.background).padding(horizontal = 28.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(AceIcons.WifiOff, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(14.dp))
        Text(tr("Can't open this page"), style = PrismType.title3, color = Prism.colors.label)
        Spacer(Modifier.height(6.dp))
        Text(message, style = PrismType.subhead, color = Prism.colors.secondaryLabel)
        if (url.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(MediaSniffer.displayHost(url), style = PrismType.footnote, color = Prism.colors.tertiaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(tr("Try again"), onClick = onRetry, icon = AceIcons.Refresh)
            PillButton(tr("Start page"), onClick = onHome, filled = false)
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
                Text(tr(found.label).uppercase(), style = PrismType.caption.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.accent)
                val title = found.title.ifBlank { fallbackTitle }.ifBlank { MediaSniffer.displayHost(found.pageUrl) }
                Text(title, style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            CircleIconButton(AceIcons.Close, tr("Not now"), onClick = onDismiss, tint = Prism.colors.secondaryLabel, background = Color.Transparent, size = 34.dp)
        }
        Spacer(Modifier.height(12.dp))
        PillButton(
            tr("Download · choose quality"), onClick = onDownload, icon = AceIcons.Download, large = true,
            modifier = Modifier.padding(end = 8.dp).fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StartPage(bookmarks: Bookmarks, onOpen: (String) -> Unit, onSearch: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val all by bookmarks.all.collectAsStateWithLifecycle()
    val recent by remember { RecentSearches.flow(context, RecentSearches.BROWSE) }.collectAsStateWithLifecycle()
    val visited by remember { VisitedPages.flow(context) }.collectAsStateWithLifecycle()
    val tiles = all.filter { it.tile }
    val marks = all.filterNot { it.tile }
    var editing by remember { mutableStateOf<Bookmark?>(null) }
    var adding by remember { mutableStateOf(false) }
    var editMode by rememberSaveable { mutableStateOf(false) }
    var noEmailApp by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
        SectionHeader(tr("Saved sites")) {
            Text(
                if (editMode) tr("Done") else tr("Edit"), style = PrismType.footnote, color = Prism.colors.accent,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { editMode = !editMode }.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        if (tiles.isEmpty()) {
            Text(
                tr("Restore the usual sites"), style = PrismType.subhead, color = Prism.colors.accent,
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp).clickable { bookmarks.restoreDefaults() },
            )
        }
        val cells: List<Bookmark?> = if (editMode) tiles + listOf(null) else tiles
        Column(Modifier.spot(Spot.SITES)) { cells.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { b ->
                    if (b == null) AddTile(Modifier.weight(1f)) { adding = true }
                    else SiteTile(b, Modifier.weight(1f), editMode, onClick = { if (editMode) editing = b else onOpen(b.url) }, onLongClick = { editing = b })
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        } }
        SectionFooter(if (editMode) tr("Tap a site to rename it, change its address, move it or remove it. Tap + to add one.") else tr("Tap Edit to add, rename, move or remove sites. Touch and hold a site to edit it."))
        if (recent.isNotEmpty()) {
            SectionHeader(tr("Recent searches")) { ClearLink { RecentSearches.clear(context, RecentSearches.BROWSE) } }
            GroupCard {
                val five = recent.take(5)
                five.forEachIndexed { i, q ->
                    val isUrl = Suggestions.looksLikeUrl(q)
                    HistoryRow(
                        q, if (isUrl) AceIcons.Link else AceIcons.History, if (isUrl) tr("Address") else null,
                        onClick = { onSearch(q) }, onRemove = { RecentSearches.remove(context, RecentSearches.BROWSE, q) },
                    )
                    if (i < five.lastIndex) RowDivider(inset = 46.dp)
                }
            }
        }
        if (visited.isNotEmpty()) {
            SectionHeader(tr("Recently visited")) { ClearLink { VisitedPages.clear(context) } }
            GroupCard {
                val five = visited.take(5)
                five.forEachIndexed { i, p ->
                    HistoryRow(
                        p.title.ifBlank { MediaSniffer.displayHost(p.url) }, AceIcons.Explore, MediaSniffer.displayHost(p.url),
                        onClick = { onOpen(p.url) }, onRemove = { VisitedPages.remove(context, p.url) },
                    )
                    if (i < five.lastIndex) RowDivider(inset = 46.dp)
                }
            }
        }
        if (marks.isNotEmpty()) {
            SectionHeader(tr("Bookmarks"))
            GroupCard {
                marks.forEachIndexed { i, b ->
                    GroupRow(
                        b.title, icon = AceIcons.Bookmark, iconColor = Brand.violet, subtitle = MediaSniffer.displayHost(b.url),
                        modifier = Modifier.combinedClickable(onClick = { onOpen(b.url) }, onLongClick = { editing = b }),
                    )
                    if (i < marks.lastIndex) RowDivider(inset = 59.dp)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        GroupCard {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                AceLogo(Modifier.size(48.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Play it, then save it"), style = PrismType.headline, color = Prism.colors.label)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tr("When a video or song starts playing, Ace offers to download it in every quality the site has. On any page, the download button looks for videos too."),
                        style = PrismType.footnote, color = Prism.colors.secondaryLabel,
                    )
                }
            }
        }
        SectionFooter(tr("Only save what you have the right to. Ace's browser blocks cross-site cookies and opens other apps only when you tap a link."))
        Spacer(Modifier.height(18.dp))
        GroupCard {
            GroupRow(
                tr("Report a bug / Suggest improvement"), icon = AceIcons.ErrorOutline, iconColor = Brand.amber,
                subtitle = tr("Opens your email app with the details filled in"), chevron = true,
                onClick = { if (!Feedback.open(context)) noEmailApp = true },
            )
        }
    }
    if (noEmailApp) {
        AlertDialog(
            onDismissRequest = { noEmailApp = false },
            confirmButton = { TextButton(onClick = { noEmailApp = false }) { Text(tr("OK")) } },
            title = { Text(tr("No email app found")) },
            text = { Text(tr("Install or set up an email app, then try again. Nothing was sent.")) },
        )
    }
    editing?.let { b ->
        SiteEditor(
            title = if (b.tile) tr("Edit site") else tr("Edit bookmark"), initialName = b.title, initialUrl = b.url,
            onSave = { name, url -> bookmarks.update(b, name, url).also { if (it) editing = null } },
            onDelete = { bookmarks.remove(b); editing = null },
            onMove = if (b.tile) { d -> bookmarks.move(b, d) } else null,
            onDismiss = { editing = null },
        )
    }
    if (adding) {
        SiteEditor(
            title = tr("Add site"), initialName = "", initialUrl = "",
            onSave = { name, url -> bookmarks.addSite(name, url).also { if (it) adding = false } },
            onDelete = null, onMove = null, onDismiss = { adding = false },
        )
    }
}

@Composable
private fun ClearLink(onClick: () -> Unit) {
    Text(
        tr("Clear"), style = PrismType.footnote, color = Prism.colors.accent,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
private fun HistoryRow(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, subtitle: String?, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(text, style = PrismType.body, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CircleIconButton(AceIcons.Close, tr("Forget"), onClick = onRemove, tint = Prism.colors.tertiaryLabel, background = Color.Transparent, size = 36.dp)
    }
}

@Composable
private fun AddTile(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(58.dp).clip(RoundedCornerShape(15.dp)).border(1.5.dp, Prism.colors.separator, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
            Icon(AceIcons.Add, tr("Add site"), tint = Prism.colors.accent, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(tr("Add"), style = PrismType.caption, color = Prism.colors.label, maxLines = 1)
    }
}

/** Name and address of a saved site; Save checks the address. Move and Remove when editing a quick-access site. */
@Composable
private fun SiteEditor(
    title: String,
    initialName: String,
    initialUrl: String,
    onSave: (String, String) -> Boolean,
    onDelete: (() -> Unit)?,
    onMove: ((Int) -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var url by remember { mutableStateOf(initialUrl) }
    var bad by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                EditorField(tr("Name"), name, KeyboardType.Text) { name = it }
                Spacer(Modifier.height(10.dp))
                EditorField(tr("Address"), url, KeyboardType.Uri) { url = it; bad = false }
                if (bad) Text(tr("That isn't a web address. Try something like example.com"), style = PrismType.footnote, color = Prism.colors.red, modifier = Modifier.padding(top = 6.dp))
                if (onMove != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(tr("Move left"), onClick = { onMove(if (Lang.rtl) 1 else -1) }, filled = false)
                        PillButton(tr("Move right"), onClick = { onMove(if (Lang.rtl) -1 else 1) }, filled = false)
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete, modifier = Modifier.padding(top = 6.dp)) { Text(tr("Remove"), color = Prism.colors.red) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (!onSave(name, url)) bad = true }, enabled = url.isNotBlank()) { Text(tr("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

@Composable
private fun EditorField(label: String, value: String, type: KeyboardType, onChange: (String) -> Unit) {
    Column {
        Text(label, style = PrismType.caption, color = Prism.colors.secondaryLabel)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = PrismType.body.copy(color = Prism.colors.label), cursorBrush = SolidColor(Prism.colors.accent),
            keyboardOptions = KeyboardOptions(keyboardType = type, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(10.dp)).background(Prism.colors.fill).padding(10.dp),
        )
    }
}

private fun AdBlockSite(host: String) = dev.prism.android.browser.AdBlock.siteOf(host)

private val TILE_COLORS = listOf(Brand.pink, Brand.sky, Brand.violet, Brand.purple, Brand.orange, Brand.deepTeal, Brand.teal, Brand.amber)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SiteTile(site: Bookmark, modifier: Modifier = Modifier, editMode: Boolean = false, onClick: () -> Unit, onLongClick: () -> Unit) {
    val color = TILE_COLORS[(MediaSniffer.displayHost(site.url).hashCode() and 0x7fffffff) % TILE_COLORS.size]
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(58.dp).clip(RoundedCornerShape(15.dp)).background(color), contentAlignment = Alignment.Center) {
            Text(site.title.take(1).uppercase(), style = PrismType.title2, color = Color.White)
            if (editMode) {
                Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(18.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    Icon(AceIcons.MoreHoriz, tr("Edit"), tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(site.title, style = PrismType.caption, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
