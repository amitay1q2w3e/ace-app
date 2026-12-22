package dev.prism.android.ui.screens

import dev.prism.android.lang.tr
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.data.Kind
import dev.prism.android.online.Audiobook
import dev.prism.android.online.Audiobooks
import dev.prism.android.online.BookPlace
import dev.prism.android.online.Chapter
import dev.prism.android.ui.Format
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.CircleIconButton
import dev.prism.android.ui.components.PillButton
import dev.prism.android.ui.components.Thumb
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Free audiobooks (LibriVox): the books being listened to first, then the most popular, or a search. */
@Composable
fun AudiobooksScreen(vm: MainViewModel, bottomPadding: Dp, onOpenPlayer: () -> Unit, header: @Composable () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val places by remember { Audiobooks.continueList(context) }.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<Audiobook?>(null) }
    var field by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var books by remember { mutableStateOf<List<Audiobook>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }

    LaunchedEffect(query, page, attempt) {
        loading = true; failed = false
        try {
            val list = withContext(Dispatchers.IO) { Audiobooks.search(query, page) }
            books = if (page == 1) list else (books + list).distinctBy { it.id }
            more = list.size >= Audiobooks.PAGE_SIZE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
        loading = false
    }
    fun search(q: String) { focus.clearFocus(); if (q != query) { books = emptyList(); page = 1; query = q } }

    open?.let { b ->
        BackHandler { open = null }
        BookPage(vm, b, places.firstOrNull { it.book.id == b.id }, bottomPadding, onOpenPlayer, onBack = { open = null })
        return
    }

    LazyColumn(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), contentPadding = PaddingValues(bottom = bottomPadding + 28.dp)) {
        item(key = "head") { header() }
        item(key = "search") {
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(42.dp).clip(RoundedCornerShape(10.dp)).background(Prism.colors.fill).padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(AceIcons.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                BasicTextField(
                    value = field, onValueChange = { field = it }, singleLine = true,
                    textStyle = PrismType.body.copy(color = Prism.colors.label), cursorBrush = SolidColor(Prism.colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search(field.trim()) }),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (field.isEmpty()) Text(tr("Search books or writers"), style = PrismType.body, color = Prism.colors.secondaryLabel); inner() } },
                )
                if (field.isNotEmpty()) CircleIconButton(AceIcons.Cancel, tr("Clear"), onClick = { field = ""; search("") }, tint = Prism.colors.tertiaryLabel, background = Color.Transparent, size = 32.dp)
            }
        }
        if (query.isEmpty() && places.isNotEmpty()) {
            item(key = "h-continue") { Heading(tr("Continue listening")) }
            items(places.take(5), key = { "c" + it.book.id }) { p ->
                BookRow(p.book, tr("Part {0} of {1} · {2}", p.chapter + 1, p.chapters, Format.clock(p.positionMs / 1000)), onRemove = { Audiobooks.forget(context, p.book.id) }) { open = p.book }
            }
        }
        item(key = "h-books") { Heading(if (query.isEmpty()) tr("Popular") else tr("Results for “{0}”", query)) }
        items(books, key = { it.id }) { b -> BookRow(b, b.author) { open = b } }
        item(key = "foot") {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                when {
                    loading -> CircularProgressIndicator(Modifier.size(28.dp), color = Prism.colors.accent)
                    failed -> Offline { attempt++ }
                    books.isEmpty() -> Text(tr("No books found. Try other words."), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                    more -> PillButton(tr("More books"), onClick = { page++ }, filled = false)
                }
            }
        }
        item(key = "credit") {
            Text(
                tr("Public-domain books read by LibriVox volunteers, from the Internet Archive."), style = PrismType.footnote, color = Prism.colors.tertiaryLabel,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
            )
        }
    }
}

@Composable
private fun BookPage(vm: MainViewModel, b: Audiobook, place: BookPlace?, bottomPadding: Dp, onOpenPlayer: () -> Unit, onBack: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    val got by produceState<Result<List<Chapter>>?>(null, b.id, attempt) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { Audiobooks.chapters(b.id) } }
    }
    val now by vm.nowPlaying.collectAsStateWithLifecycle()
    fun play(list: List<Chapter>, start: Int) { vm.playback.play(Audiobooks.tracks(b, list), start); onOpenPlayer() }

    LazyColumn(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), contentPadding = PaddingValues(bottom = bottomPadding + 28.dp)) {
        item(key = "back") {
            Row(Modifier.clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(AceIcons.ArrowBackIosNew, null, tint = Prism.colors.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr("Audiobooks"), style = PrismType.body, color = Prism.colors.accent)
            }
        }
        item(key = "book") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Thumb(b.cover, null, Kind.AUDIO, Modifier.size(170.dp), corner = 14.dp)
                Text(b.title, style = PrismType.title3, color = Prism.colors.label, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
                if (b.author.isNotBlank()) Text(b.author, style = PrismType.subhead, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center)
            }
        }
        val list = got?.getOrNull()
        when {
            got == null -> item(key = "loading") { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Prism.colors.accent) } }
            list == null -> item(key = "error") { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { Offline { attempt++ } } }
            list.isEmpty() -> item(key = "none") {
                Text(tr("This book has nothing to play. Try another one."), style = PrismType.subhead, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
            }
            else -> {
                item(key = "play") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                        PillButton(if (place != null) tr("Continue") else tr("Listen"), onClick = { play(list, place?.chapter ?: 0) }, icon = AceIcons.PlayArrow)
                        PillButton(tr("Save the book"), onClick = { vm.downloadBook(b, list) }, icon = AceIcons.Download, filled = false)
                    }
                }
                items(list, key = { it.number }) { c ->
                    val on = now?.track?.id == "book:${b.id}:${c.number}"
                    Row(Modifier.fillMaxWidth().clickable { play(list, c.number) }.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${c.number + 1}", style = PrismType.subhead, color = Prism.colors.secondaryLabel, modifier = Modifier.width(34.dp))
                        Text(c.title, style = PrismType.body, color = if (on) Prism.colors.accent else Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (c.durationSec > 0) Text(Format.clock(c.durationSec.toLong()), style = PrismType.footnote, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, style = PrismType.title3, color = Prism.colors.label, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp))

@Composable
private fun Offline(onRetry: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(tr("Couldn't reach the Internet Archive. Check your connection."), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
        TextButton(onClick = onRetry) { Text(tr("Try again")) }
    }
}

@Composable
private fun BookRow(b: Audiobook, sub: String, onRemove: (() -> Unit)? = null, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(b.cover, null, Kind.AUDIO, Modifier.size(56.dp), corner = 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(b.title, style = PrismType.body.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onRemove != null) CircleIconButton(AceIcons.Close, tr("Remove from Continue listening"), onClick = onRemove, tint = Prism.colors.tertiaryLabel, background = Color.Transparent, size = 40.dp)
        else Icon(AceIcons.KeyboardArrowRight, null, tint = Prism.colors.tertiaryLabel, modifier = Modifier.size(20.dp))
    }
}
