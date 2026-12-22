package dev.prism.android.ui.screens

import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import dev.prism.android.lang.trn
import dev.prism.android.tour.Spot
import dev.prism.android.tour.spot
import dev.prism.android.ui.icons.AceIcons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.NetworkState
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.engine.Publisher
import dev.prism.android.data.Prefs
import dev.prism.android.data.Status
import dev.prism.android.ui.Format
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.BarState
import dev.prism.android.ui.components.CircleIconButton
import dev.prism.android.ui.components.EmptyState
import dev.prism.android.ui.components.GroupCard
import dev.prism.android.ui.components.LargeTitleHeader
import dev.prism.android.ui.components.PillButton
import dev.prism.android.ui.components.RowDivider
import dev.prism.android.ui.components.SectionHeader
import dev.prism.android.ui.components.SpectrumProgress
import dev.prism.android.ui.components.Thumb
import dev.prism.android.ui.components.rememberNow
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlin.math.roundToInt

@Composable
fun DownloadsScreen(
    vm: MainViewModel,
    bottomPadding: Dp,
    onOpenLibrary: () -> Unit,
    onOpen: (DownloadTask) -> Unit,
    onPaste: () -> String?,
) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val clip by vm.clip.collectAsStateWithLifecycle()
    val net by vm.network.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val unfinished = tasks.filter { it.status != Status.COMPLETED }
    val finished = tasks.filter { it.status == Status.COMPLETED }.sortedByDescending { it.finishedAt }.take(4)
    val canPause = unfinished.any { it.status.isActive }
    val canResume = unfinished.any { it.status == Status.PAUSED }
    val canClear = unfinished.any { it.status == Status.FAILED || it.status == Status.CANCELED }
    val now = rememberNow()

    LazyColumn(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(bottom = bottomPadding + 28.dp),
    ) {
        item(key = "header") {
            LargeTitleHeader(tr("Downloads")) {
                if (!net.online) {
                    Row(
                        Modifier.padding(bottom = 8.dp, end = 4.dp).clip(RoundedCornerShape(50)).background(Prism.colors.orange.copy(alpha = 0.15f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AceIcons.WifiOff, null, tint = Prism.colors.orange, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(tr("Offline"), style = PrismType.caption.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.orange)
                    }
                }
                HeaderMenu(canPause, canResume, canClear, vm)
            }
        }
        item(key = "batch") {
            val work by vm.batchWork.collectAsStateWithLifecycle()
            val draft by vm.batchDraft.collectAsStateWithLifecycle()
            draft?.let { d -> BatchDialog(d, onAdd = { vm.batchDraft.value = null; vm.downloadBatch(it) }, onDismiss = { vm.batchDraft.value = null }) }
            work?.let { Text(it, style = PrismType.footnote, color = Prism.colors.accent, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)) }
        }
        item(key = "link") { LinkBar(
            onSubmit = vm::analyze, onPaste = onPaste, searches = prefs.search,
            online = if (prefs.search && prefs.onlineSuggestions && prefs.searchSite == "youtube") dev.prism.android.search.Suggestions::youTube else null,
            titles = { tasks.asSequence().filter { it.status == Status.COMPLETED }.map { it.title }.distinct().take(200).toList() },
        ) }
        item(key = "clip") {
            AnimatedVisibility(clip != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                clip?.let { ClipCard(it, onAnalyze = { vm.analyze(it) }, onDismiss = vm::dismissClip) }
            }
        }
        if (tasks.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    tr("Nothing downloading"),
                    tr("Paste a link above, or share one to Ace from any app. Videos, music and files all work."),
                    Modifier.padding(top = 24.dp),
                )
            }
        }
        if (unfinished.isNotEmpty()) {
            item(key = "h-active") { SectionHeader(tr("In progress")) }
            items(unfinished, key = { it.id }) { task ->
                TaskCard(task, prefs, net, vm, Modifier.animateItem().padding(horizontal = 16.dp, vertical = 5.dp))
            }
        }
        if (finished.isNotEmpty()) {
            item(key = "h-done") {
                SectionHeader(tr("Recently finished")) {
                    Text(tr("See all"), style = PrismType.subhead, color = Prism.colors.accent, modifier = Modifier.clip(RoundedCornerShape(6.dp)).combinedClick(onOpenLibrary))
                }
            }
            item(key = "done") {
                GroupCard {
                    finished.forEachIndexed { i, task ->
                        FinishedRow(task, now, onClick = { onOpen(task) })
                        if (i < finished.lastIndex) RowDivider(inset = 76.dp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClick(onClick: () -> Unit, onLongClick: (() -> Unit)? = null) =
    this.combinedClickable(onClick = onClick, onLongClick = onLongClick)

@Composable
private fun HeaderMenu(canPause: Boolean, canResume: Boolean, canClear: Boolean, vm: MainViewModel) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(bottom = 6.dp)) {
        CircleIconButton(AceIcons.MoreHoriz, tr("More"), onClick = { open = true })
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(tr("Add many links")) }, leadingIcon = { Icon(AceIcons.Checklist, null) }, onClick = { open = false; vm.batchDraft.value = "" })
            if (canPause) DropdownMenuItem(text = { Text(tr("Pause all")) }, leadingIcon = { Icon(AceIcons.Pause, null) }, onClick = { open = false; vm.pauseAll() })
            if (canResume) DropdownMenuItem(text = { Text(tr("Resume all")) }, leadingIcon = { Icon(AceIcons.PlayArrow, null) }, onClick = { open = false; vm.resumeAll() })
            if (canClear) DropdownMenuItem(text = { Text(tr("Clear failed and canceled")) }, leadingIcon = { Icon(AceIcons.Close, null) }, onClick = { open = false; vm.clearUnfinished() })
        }
    }
}

@Composable
private fun LinkBar(
    onSubmit: (String) -> Unit,
    onPaste: () -> String?,
    searches: Boolean,
    online: ((String) -> List<String>)?,
    titles: () -> List<String>,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val recent by remember { dev.prism.android.data.RecentSearches.flow(context, dev.prism.android.data.RecentSearches.LINK) }.collectAsStateWithLifecycle()
    fun submit() {
        if (text.isBlank()) return
        focus.clearFocus()
        onSubmit(text)
        text = ""
    }
    Column {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().spot(Spot.LINK).clip(RoundedCornerShape(12.dp)).background(Prism.colors.card)
            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AceIcons.Link, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = PrismType.body.copy(color = Prism.colors.label),
            cursorBrush = SolidColor(Prism.colors.accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Text(tr("Paste a link or search"), style = PrismType.body, color = Prism.colors.tertiaryLabel, maxLines = 1)
                    inner()
                }
            },
        )
        Spacer(Modifier.width(8.dp))
        if (text.isEmpty()) {
            PillButton(tr("Paste"), onClick = { onPaste()?.takeIf { it.isNotBlank() }?.let { onSubmit(it) } }, icon = AceIcons.ContentPaste, filled = false)
        } else {
            CircleIconButton(AceIcons.ArrowUpward, tr("Analyze"), onClick = ::submit, tint = androidx.compose.ui.graphics.Color.White, background = Prism.colors.accent, size = 32.dp)
        }
    }
    // Recent searches when the bar is empty, suggestions while typing words (not links).
    if (searches && focused) {
        val where = dev.prism.android.search.SearchContext.DOWNLOADS
        val sugg by dev.prism.android.ui.components.rememberSuggestions(
            text, where, recent, online,
            local = { titles().map { dev.prism.android.search.Suggestion(it, dev.prism.android.search.SuggestionKind.LOCAL, tr("Downloaded")) } },
        )
        dev.prism.android.ui.components.SuggestionList(
            sugg, where, text,
            onPick = { s -> focus.clearFocus(); text = ""; onSubmit(s.value) },
            onFill = { s -> text = s.value + " " },
            onRemove = { s -> dev.prism.android.data.RecentSearches.remove(context, dev.prism.android.data.RecentSearches.LINK, s.text) },
            onClearHistory = { dev.prism.android.data.RecentSearches.clear(context, dev.prism.android.data.RecentSearches.LINK) },
        )
    }
    }
}

/** Paste many links at once; each is queued with the saved download preset. */
@Composable
private fun BatchDialog(initial: String, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val count = dev.prism.android.engine.MediaOptions.links(text).size
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Add many links")) },
        text = {
            Column {
                Text(tr("Paste links, one per line or mixed with text. Each one gets the download preset from Settings."), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                Spacer(Modifier.height(10.dp))
                BasicTextField(
                    value = text, onValueChange = { text = it },
                    textStyle = PrismType.subhead.copy(color = Prism.colors.label), cursorBrush = SolidColor(Prism.colors.accent),
                    modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(10.dp)).background(Prism.colors.fill).padding(10.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(if (count == 0) tr("No links yet") else trn(count, "{0} link found (50 at most)", "{0} links found (50 at most)", count), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onAdd(text) }, enabled = count > 0) { Text(tr("Add")) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

@Composable
private fun ClipCard(url: String, onAnalyze: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Prism.colors.accent.copy(alpha = 0.10f))
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(Prism.colors.accent), contentAlignment = Alignment.Center) {
            Icon(AceIcons.ContentPaste, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tr("Link on your clipboard"), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
            Text(url.removePrefix("https://").removePrefix("http://"), style = PrismType.subhead, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        PillButton(tr("Analyze"), onClick = onAnalyze)
        CircleIconButton(AceIcons.Close, tr("Dismiss"), onClick = onDismiss, tint = Prism.colors.secondaryLabel, background = androidx.compose.ui.graphics.Color.Transparent, size = 32.dp)
    }
}

/** What a task is doing, in words. */
fun statusLine(t: DownloadTask, prefs: Prefs, net: NetworkState): String {
    val pct = "${(t.progress * 100).roundToInt()}%"
    val sizes = when {
        t.totalBytes > 0 && t.downloadedBytes > 0 -> tr("{0} of {1}", Format.bytes(t.downloadedBytes), Format.bytes(t.totalBytes))
        t.totalBytes > 0 -> Format.bytes(t.totalBytes)
        t.downloadedBytes > 0 -> Format.bytes(t.downloadedBytes)
        else -> null
    }
    return when (t.status) {
        Status.QUEUED -> tr("Waiting for a free slot")
        Status.WAITING_NETWORK -> if (net.online && prefs.wifiOnly && !net.unmetered) tr("Waiting for Wi-Fi") else tr("Waiting for a connection")
        Status.RUNNING -> when (t.phase) {
            "", "Starting" -> tr("Starting…")
            "Downloading" -> listOfNotNull(pct, sizes).joinToString(" · ")
            else -> Lang.any(t.phase) + "…"
        }
        Status.PROCESSING -> tr("Saving to {0}…", folderOf(t.kind))
        Status.PAUSED -> listOfNotNull(if (t.phase == "Interrupted") tr("Interrupted") else tr("Paused"), pct.takeIf { t.progress > 0f }, sizes).joinToString(" · ")
        Status.FAILED -> t.error?.let(Lang::any) ?: tr("Failed")
        Status.CANCELED -> tr("Canceled")
        Status.COMPLETED -> listOfNotNull(Format.bytes(t.savedSize).takeIf { t.savedSize > 0 }, folderOf(t.kind)).joinToString(" · ")
    }
}

fun folderOf(kind: Kind) = when (kind) {
    Kind.VIDEO -> "Movies/${Publisher.FOLDER}"
    Kind.AUDIO -> "Music/${Publisher.FOLDER}"
    Kind.FILE -> "Download/${Publisher.FOLDER}"
}

@Composable
private fun TaskCard(t: DownloadTask, prefs: Prefs, net: NetworkState, vm: MainViewModel, modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf(false) }
    val bar = when (t.status) {
        Status.PAUSED, Status.QUEUED, Status.WAITING_NETWORK, Status.CANCELED -> BarState.PAUSED
        Status.FAILED -> BarState.FAILED
        Status.COMPLETED -> BarState.DONE
        else -> BarState.RUNNING
    }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Prism.colors.card).combinedClick(onClick = {}, onLongClick = { menu = true }).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(t.thumbnail, null, t.kind, Modifier.width(88.dp).aspectRatio(16f / 9f), corner = 8.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.qualityLabel.isNotBlank()) {
                        Text(
                            Lang.any(t.qualityLabel), style = PrismType.caption2, color = Prism.colors.secondaryLabel,
                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Prism.colors.fill).padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(t.site ?: Format.host(t.url), style = PrismType.caption, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            Box {
                when (t.status) {
                    Status.RUNNING, Status.QUEUED, Status.WAITING_NETWORK -> CircleIconButton(AceIcons.Pause, tr("Pause"), onClick = { vm.pause(t.id) })
                    Status.PAUSED -> CircleIconButton(AceIcons.PlayArrow, tr("Resume"), onClick = { vm.resume(t.id) })
                    Status.FAILED, Status.CANCELED -> CircleIconButton(AceIcons.Refresh, tr("Try again"), onClick = { vm.resume(t.id) })
                    Status.PROCESSING -> CircularProgressIndicator(Modifier.size(26.dp), color = Prism.colors.accent, strokeWidth = 2.5.dp)
                    Status.COMPLETED -> {}
                }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    if (t.status.isActive || t.status == Status.PAUSED) {
                        DropdownMenuItem(text = { Text(tr("Cancel download")) }, leadingIcon = { Icon(AceIcons.Close, null) }, onClick = { menu = false; vm.cancel(t.id) })
                    }
                    DropdownMenuItem(text = { Text(tr("Remove from list")) }, leadingIcon = { Icon(AceIcons.Close, null) }, onClick = { menu = false; vm.remove(t.id) })
                }
            }
        }
        Spacer(Modifier.height(11.dp))
        SpectrumProgress(
            progress = t.progress,
            state = bar,
            indeterminate = t.status == Status.RUNNING && (t.phase == "Starting" || t.phase.isEmpty() || (t.progress <= 0f && t.totalBytes <= 0)),
            segments = if (t.direct && t.status != Status.CANCELED) t.segments else emptyList(),
            total = t.totalBytes,
        )
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                statusLine(t, prefs, net),
                style = PrismType.caption,
                color = if (t.status == Status.FAILED) Prism.colors.red else Prism.colors.secondaryLabel,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            if (t.status == Status.RUNNING && t.phase == "Downloading") {
                val right = listOfNotNull(
                    t.speedBps.takeIf { it > 0 }?.let { Format.speed(it) },
                    Format.eta(t.etaSec).takeIf { it.isNotEmpty() },
                    if (t.torrent && t.connections > 0) tr("{0} sharing", t.connections) else if (t.direct && t.connections > 1) tr("{0} connections", t.connections) else null,
                ).joinToString(" · ")
                Text(right, style = PrismType.caption, color = Prism.colors.secondaryLabel, maxLines = 1)
            }
        }
    }
}

@Composable
private fun FinishedRow(t: DownloadTask, now: Long, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClick(onClick).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(t.thumbnail, t.contentUri, t.kind, Modifier.width(52.dp).aspectRatio(1f), corner = 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.savedName ?: t.title, style = PrismType.subhead, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(Format.bytes(t.savedSize).takeIf { t.savedSize > 0 }, folderOf(t.kind), Format.ago(t.finishedAt, now)).joinToString(" · "),
                style = PrismType.caption, color = Prism.colors.secondaryLabel, maxLines = 1,
            )
        }
    }
}
