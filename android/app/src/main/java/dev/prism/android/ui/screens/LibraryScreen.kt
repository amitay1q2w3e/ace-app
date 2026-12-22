package dev.prism.android.ui.screens

import dev.prism.android.lang.tr
import dev.prism.android.lang.trn
import dev.prism.android.tour.Spot
import dev.prism.android.tour.spot
import dev.prism.android.ui.icons.AceIcons
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.data.Status
import dev.prism.android.engine.Publisher
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import dev.prism.android.ui.Format
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.EmptyState
import dev.prism.android.ui.components.LargeTitleHeader
import dev.prism.android.ui.components.SegmentedControl
import dev.prism.android.ui.components.Thumb
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the Library can do with a finished download. Handled by the root, which can start other apps. */
data class LibraryActions(
    val open: (DownloadTask) -> Unit,
    val openWith: (DownloadTask) -> Unit,
    val share: (DownloadTask) -> Unit,
    val delete: (DownloadTask) -> Unit,
    val forget: (DownloadTask) -> Unit,
    val shareMany: (List<DownloadTask>) -> Unit = {},
    val deleteMany: (List<DownloadTask>) -> Unit = {},
    val playMany: (List<DownloadTask>) -> Unit = {},
    val enqueue: (DownloadTask) -> Unit = {},
    val playNext: (DownloadTask) -> Unit = {},
    val playOnline: (dev.prism.android.playback.Track) -> Unit = {},
)

@Composable
fun LibraryScreen(vm: MainViewModel, bottomPadding: Dp, actions: LibraryActions) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    // Select mode: tap cards to pick several, then play, share or delete them together.
    var selecting by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var sort by rememberSaveable { mutableStateOf(0) }
    var assistant by remember { mutableStateOf(false) }
    BackHandler(enabled = selecting) { selecting = false; picked = emptyList() }
    val all = tasks.filter { it.status == Status.COMPLETED && it.contentUri != null }.sortedByDescending { it.finishedAt }
    val shown = all.filter {
        when (filter) {
            1 -> it.kind == Kind.VIDEO
            2 -> it.kind == Kind.AUDIO
            3 -> it.kind == Kind.FILE
            else -> true
        }
    }.filter { query.isBlank() || (it.savedName ?: it.title).contains(query.trim(), ignoreCase = true) || (it.site ?: "").contains(query.trim(), ignoreCase = true) }
        .let { list ->
            when (sort) {
                1 -> list.sortedBy { it.finishedAt }
                2 -> list.sortedByDescending { it.savedSize }
                3 -> list.sortedBy { (it.savedName ?: it.title).lowercase() }
                else -> list
            }
        }

    // Files deleted in another app: shown dimmed, with "Remove from list".
    val context = LocalContext.current
    val missing by produceState(emptySet<String>(), all.map { it.id }) {
        value = withContext(Dispatchers.IO) { all.filterNot { t -> t.contentUri?.let { Publisher.exists(context, it.toUri()) } ?: false }.map { it.id }.toSet() }
    }
    val total = all.sumOf { it.savedSize }
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var statuses by rememberSaveable { mutableStateOf(false) }
    if (statuses && prefs.statusSaver) return StatusScreen(vm, bottomPadding, onClose = { statuses = false })
    var online by rememberSaveable { mutableStateOf(false) }
    if (online) return OnlineScreen(vm, bottomPadding, onPlay = actions.playOnline, onClose = { online = false })

    val videos by vm.videos.collectAsStateWithLifecycle()
    val shows = remember(tasks) { dev.prism.android.data.Episodes.shows(tasks) }
    var showKey by rememberSaveable { mutableStateOf<String?>(null) }
    shows.firstOrNull { it.key == showKey }?.let { s -> return ShowScreen(s, videos, bottomPadding, onPlay = actions.open, onClose = { showKey = null }) }

    if (assistant) {
        StorageAssistant(
            dev.prism.android.data.StorageCheck.check(tasks, missing, System.currentTimeMillis()),
            onSelect = { ids -> assistant = false; selecting = true; picked = ids; filter = 0; query = "" },
            onForgetMissing = { ids -> ids.forEach(vm::remove); assistant = false },
            onClearIncomplete = { vm.clearUnfinished(); assistant = false },
            onDismiss = { assistant = false },
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(158.dp),
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding + 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                // The grid already insets its content by 16 dp; shift the title back so it lines up with the other tabs.
                // (Compose rejects negative padding, so this must be an offset.)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LargeTitleHeader(tr("My files"), Modifier.offset(x = (-16).dp).weight(1f))
                    if (all.isNotEmpty()) {
                        Text(
                            if (selecting) tr("Done") else tr("Select"), style = PrismType.body.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.accent,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { selecting = !selecting; picked = emptyList() }.padding(8.dp),
                        )
                    }
                }
                if (all.isNotEmpty()) {
                    Row(Modifier.padding(start = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            trn(all.size, "{0} item · {1}", "{0} items · {1}", all.size, Format.bytes(total)),
                            style = PrismType.footnote, color = Prism.colors.secondaryLabel, modifier = Modifier.weight(1f),
                        )
                        Box {
                            var sortMenu by remember { mutableStateOf(false) }
                            Text(
                                SORTS[sort], style = PrismType.footnote, color = Prism.colors.accent,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { sortMenu = true }.padding(6.dp),
                            )
                            androidx.compose.material3.DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                                SORTS.forEachIndexed { i, name ->
                                    androidx.compose.material3.DropdownMenuItem(text = { Text(name) }, onClick = { sortMenu = false; sort = i })
                                }
                            }
                        }
                        Text(
                            tr("Check storage"), style = PrismType.footnote, color = Prism.colors.accent,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { assistant = true }.padding(6.dp),
                        )
                    }
                }
            }
        }
        if (!selecting) item(key = "online", span = { GridItemSpan(maxLineSpan) }) {
            Row(
                Modifier.fillMaxWidth().spot(Spot.FILMS).clip(RoundedCornerShape(12.dp)).background(Prism.colors.card).clickable { online = true }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AceIcons.Movie, null, tint = Prism.colors.accent, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("Free films online"), style = PrismType.body.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label)
                    Text(tr("Classic films and cartoons to watch now or save"), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                }
                Icon(AceIcons.KeyboardArrowRight, null, tint = Prism.colors.tertiaryLabel, modifier = Modifier.size(20.dp))
            }
        }
        if (prefs.statusSaver && !selecting) item(key = "status", span = { GridItemSpan(maxLineSpan) }) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Prism.colors.card).clickable { statuses = true }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AceIcons.PhotoLibrary, null, tint = Prism.colors.green, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("WhatsApp Status"), style = PrismType.body.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label)
                    Text(tr("Save photos and videos from statuses you watched"), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                }
                Icon(AceIcons.KeyboardArrowRight, null, tint = Prism.colors.tertiaryLabel, modifier = Modifier.size(20.dp))
            }
        }
        item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
            SearchField(query, onChange = { query = it }, files = { all.map { (it.savedName ?: it.title) to (it.site ?: "") } })
        }
        item(key = "filter", span = { GridItemSpan(maxLineSpan) }) {
            SegmentedControl(listOf(tr("All"), tr("Videos"), tr("Music"), tr("Files")), filter, onSelect = { filter = it })
        }
        if (!selecting && filter <= 1) items(
            shows.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }, key = { "show:" + it.key }, span = { GridItemSpan(maxLineSpan) },
        ) { s ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Prism.colors.card).clickable { showKey = s.key }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AceIcons.VideoLibrary, null, tint = Prism.colors.accent, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = PrismType.body.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(trn(s.episodes.size, "{0} episode", "{0} episodes", s.episodes.size), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                }
                Icon(AceIcons.KeyboardArrowRight, null, tint = Prism.colors.tertiaryLabel, modifier = Modifier.size(20.dp))
            }
        }
        if (shown.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                if (all.isEmpty()) {
                    EmptyState(tr("Your library is empty"), tr("Finished downloads appear here, and in your phone's gallery, music and files apps."))
                } else {
                    Text(tr("Nothing matches."), style = PrismType.subhead, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(24.dp))
                }
            }
        }
        items(shown, key = { it.id }) { t ->
            if (selecting) {
                val on = t.id in picked
                Box(Modifier.clip(RoundedCornerShape(12.dp)).clickable { picked = if (on) picked - t.id else picked + t.id }) {
                    LibraryCard(t, t.id in missing, actions, enabled = false, kept = t.id in videos.kept)
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp).clip(RoundedCornerShape(50))
                            .background(if (on) Prism.colors.accent else Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) { if (on) Icon(AceIcons.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                }
            } else {
                LibraryCard(t, t.id in missing, actions, kept = t.id in videos.kept, onKeep = { vm.keepVideo(t.id, it) })
            }
        }
    }
    if (selecting) {
        val chosen = shown.filter { it.id in picked }
        Box(Modifier.fillMaxSize()) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = bottomPadding + 8.dp, start = 12.dp, end = 12.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp)).background(Prism.colors.elevated).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (picked.size == shown.size) tr("None") else tr("All"), style = PrismType.subhead, color = Prism.colors.accent,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { picked = if (picked.size == shown.size) emptyList() else shown.map { it.id } }.padding(10.dp),
                )
                Text(tr("{0} picked", chosen.size), style = PrismType.subhead, color = Prism.colors.secondaryLabel, modifier = Modifier.weight(1f))
                val ok = chosen.isNotEmpty()
                SelectAction(AceIcons.PlayArrow, tr("Play"), ok) { actions.playMany(chosen); selecting = false; picked = emptyList() }
                SelectAction(AceIcons.Share, tr("Share"), ok) { actions.shareMany(chosen) }
                SelectAction(AceIcons.Delete, tr("Delete"), ok, Prism.colors.red) { actions.deleteMany(chosen); selecting = false; picked = emptyList() }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, files: () -> List<Pair<String, String>>) {
    val context = LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val key = dev.prism.android.data.RecentSearches.LIBRARY
    val recent by remember { dev.prism.android.data.RecentSearches.flow(context, key) }.collectAsStateWithLifecycle()
    fun done(text: String) {
        focus.clearFocus()
        dev.prism.android.data.RecentSearches.add(context, key, text)
    }
    Column {
        Row(
            Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(10.dp)).background(Prism.colors.fill).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AceIcons.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = query, onValueChange = onChange, singleLine = true,
                textStyle = PrismType.body.copy(color = Prism.colors.label),
                cursorBrush = SolidColor(Prism.colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { done(query) }),
                modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(tr("Search"), style = PrismType.body, color = Prism.colors.secondaryLabel)
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                Icon(
                    AceIcons.Close, tr("Clear"), tint = Prism.colors.secondaryLabel,
                    modifier = Modifier.size(18.dp).clip(RoundedCornerShape(50)).combinedClickableCompat { onChange("") },
                )
            }
        }
        if (focused) {
            val where = dev.prism.android.search.SearchContext.LIBRARY
            val sugg by dev.prism.android.ui.components.rememberSuggestions(
                query, where, recent, online = null,
                local = {
                    val list = files()
                    list.map { it.second }.filter { it.isNotBlank() }.distinct().map { dev.prism.android.search.Suggestion(it, dev.prism.android.search.SuggestionKind.LOCAL, tr("Site")) } +
                        list.map { dev.prism.android.search.Suggestion(it.first, dev.prism.android.search.SuggestionKind.LOCAL, it.second) }
                },
            )
            dev.prism.android.ui.components.SuggestionList(
                sugg, where, query,
                onPick = { s -> done(s.text); onChange(s.text) },
                onFill = { s -> onChange(s.text) },
                onRemove = { s -> dev.prism.android.data.RecentSearches.remove(context, key, s.text) },
                onClearHistory = { dev.prism.android.data.RecentSearches.clear(context, key) },
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onLongClick: (() -> Unit)? = null, onClick: () -> Unit) =
    combinedClickable(onClick = onClick, onLongClick = onLongClick)

@Composable
private fun SelectAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, tint: Color = Prism.colors.accent, onClick: () -> Unit) {
    Icon(
        icon, label, tint = if (enabled) tint else Prism.colors.tertiaryLabel,
        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable(enabled = enabled, onClick = onClick).padding(10.dp),
    )
}

@Composable
private fun LibraryCard(t: DownloadTask, missing: Boolean, actions: LibraryActions, enabled: Boolean = true, kept: Boolean = false, onKeep: (Boolean) -> Unit = {}) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.alpha(if (missing) 0.45f else 1f).clip(RoundedCornerShape(12.dp))
                .then(if (enabled) Modifier.combinedClickableCompat(onLongClick = { menu = true }) { if (missing) menu = true else actions.open(t) } else Modifier)
                // Room under the caption, so the rounded clip (it shapes the press ripple) never cuts the text.
                .padding(bottom = 8.dp),
        ) {
            Box {
                Thumb(t.thumbnail, t.contentUri, t.kind, Modifier.fillMaxWidth().aspectRatio(16f / 10f), corner = 12.dp)
                if (t.durationSec > 0) {
                    Text(
                        Format.clock(t.durationSec.toLong()), style = PrismType.caption2, color = Color.White,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(5.dp)).background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
                if (kept) {
                    Icon(
                        AceIcons.Bookmark, tr("Always kept"), tint = Color.White,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(22.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)).padding(4.dp),
                    )
                }
                if (t.kind == Kind.AUDIO && t.thumbnail != null) {
                    Box(
                        Modifier.align(Alignment.BottomStart).padding(6.dp).size(22.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(AceIcons.MusicNote, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                (t.savedName ?: t.title).substringBeforeLast('.'), style = PrismType.subhead.copy(fontWeight = FontWeight.Medium),
                color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (missing) tr("Deleted in another app") else listOfNotNull(Format.bytes(t.savedSize).takeIf { t.savedSize > 0 }, t.site).joinToString(" · "),
                style = PrismType.caption, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            if (!missing) {
                if (t.kind != Kind.FILE) DropdownMenuItem(text = { Text(tr("Play")) }, leadingIcon = { Icon(AceIcons.PlayArrow, null) }, onClick = { menu = false; actions.open(t) })
                if (t.kind != Kind.FILE) DropdownMenuItem(text = { Text(tr("Play next")) }, leadingIcon = { Icon(AceIcons.SkipNext, null) }, onClick = { menu = false; actions.playNext(t) })
                if (t.kind != Kind.FILE) DropdownMenuItem(text = { Text(tr("Add to queue")) }, leadingIcon = { Icon(AceIcons.QueueMusic, null) }, onClick = { menu = false; actions.enqueue(t) })
                if (t.kind == Kind.VIDEO) DropdownMenuItem(
                    text = { Text(if (kept) tr("Stop always keeping it") else tr("Always keep it")) }, leadingIcon = { Icon(AceIcons.Bookmark, null) },
                    onClick = { menu = false; onKeep(!kept) },
                )
                DropdownMenuItem(text = { Text(tr("Open with…")) }, leadingIcon = { Icon(AceIcons.OpenInNew, null) }, onClick = { menu = false; actions.openWith(t) })
                DropdownMenuItem(text = { Text(tr("Share")) }, leadingIcon = { Icon(AceIcons.Share, null) }, onClick = { menu = false; actions.share(t) })
                DropdownMenuItem(
                    text = { Text(tr("Delete file"), color = Prism.colors.red) }, leadingIcon = { Icon(AceIcons.Delete, null, tint = Prism.colors.red) },
                    onClick = { menu = false; actions.delete(t) },
                )
            }
            DropdownMenuItem(text = { Text(tr("Remove from list")) }, leadingIcon = { Icon(AceIcons.Close, null) }, onClick = { menu = false; actions.forget(t) })
        }
    }
}

private val SORTS get() = listOf(tr("Newest"), tr("Oldest"), tr("Largest"), tr("Name"))

/** Points at large, duplicate, missing, unfinished and old downloads. Nothing is deleted from here without the person choosing it. */
@Composable
private fun StorageAssistant(
    r: dev.prism.android.data.StorageCheck.Report,
    onSelect: (List<String>) -> Unit,
    onForgetMissing: (List<String>) -> Unit,
    onClearIncomplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Storage check")) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                if (r.empty) Text(tr("Nothing to tidy up."), style = PrismType.body, color = Prism.colors.label)
                @Composable
                fun line(title: String, detail: String, action: String, onAction: () -> Unit) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = PrismType.body.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label)
                            Text(detail, style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                        }
                        androidx.compose.material3.TextButton(onClick = onAction) { Text(action) }
                    }
                }
                if (r.large.isNotEmpty()) line(trn(r.large.size, "{0} large file", "{0} large files", r.large.size), tr("200 MB or more · {0}", Format.bytes(r.large.sumOf { it.savedSize })), tr("Select")) { onSelect(r.large.map { it.id }) }
                if (r.duplicates.isNotEmpty()) {
                    val extra = r.duplicates.flatMap { it.drop(1) }
                    line(trn(extra.size, "{0} duplicate", "{0} duplicates", extra.size), tr("Saved more than once · {0}. The newest copy is kept out of the selection.", Format.bytes(extra.sumOf { it.savedSize })), tr("Select")) { onSelect(extra.map { it.id }) }
                }
                if (r.old.isNotEmpty()) line(trn(r.old.size, "{0} old download", "{0} old downloads", r.old.size), tr("Finished more than 90 days ago · {0}", Format.bytes(r.old.sumOf { it.savedSize })), tr("Select")) { onSelect(r.old.map { it.id }) }
                if (r.missing.isNotEmpty()) line(trn(r.missing.size, "{0} missing file", "{0} missing files", r.missing.size), tr("Deleted in another app; only the list entry is left"), tr("Remove")) { onForgetMissing(r.missing.map { it.id }) }
                if (r.incomplete.isNotEmpty()) line(trn(r.incomplete.size, "{0} unfinished download", "{0} unfinished downloads", r.incomplete.size), tr("Failed, canceled or paused (see Home)"), tr("Clear")) { onClearIncomplete() }
                Spacer(Modifier.height(8.dp))
                Text(tr("Select puts the files in a selection so you can look before deleting. Clear removes failed and canceled entries only."), style = PrismType.caption, color = Prism.colors.secondaryLabel)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(tr("Done")) } },
    )
}
