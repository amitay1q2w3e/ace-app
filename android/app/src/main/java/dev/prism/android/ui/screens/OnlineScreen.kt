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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.prism.android.data.Kind
import dev.prism.android.online.ArchiveFilms
import dev.prism.android.online.Film
import dev.prism.android.playback.Track
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.CircleIconButton
import dev.prism.android.ui.components.PillButton
import dev.prism.android.ui.components.Thumb
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Free films online: the Internet Archive's public-domain and freely shared films. Opens on the
 * most watched; search narrows it. Tap a film to play it at once or save it to the phone.
 */
@Composable
fun OnlineScreen(vm: MainViewModel, bottomPadding: Dp, onPlay: (Track) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val focus = LocalFocusManager.current
    var field by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var films by remember { mutableStateOf<List<Film>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(true) }
    var picked by remember { mutableStateOf<Film?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(query, page, attempt) {
        loading = true; failed = false
        val got = withContext(Dispatchers.IO) { runCatching { ArchiveFilms.search(query, page) } }
        got.onSuccess { list ->
            films = if (page == 1) list else (films + list).distinctBy { it.id }
            more = list.size >= ArchiveFilms.PAGE_SIZE
        }.onFailure { failed = true }
        loading = false
    }
    fun submit() {
        focus.clearFocus()
        if (field.trim() != query) { films = emptyList(); page = 1; query = field.trim() }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding + 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircleIconButton(AceIcons.ArrowBackIosNew, tr("Back to My files"), onClick = onClose, background = Color.Transparent, size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(tr("Free films"), style = PrismType.title2.copy(fontWeight = FontWeight.Bold), color = Prism.colors.label)
                        Text(tr("Public-domain and freely shared, from the Internet Archive"), style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 2)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(Prism.colors.fill).padding(start = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AceIcons.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    BasicTextField(
                        value = field, onValueChange = { field = it }, singleLine = true,
                        textStyle = PrismType.body.copy(color = Prism.colors.label), cursorBrush = SolidColor(Prism.colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (field.isEmpty()) Text(tr("Search films, cartoons, classics"), style = PrismType.body, color = Prism.colors.secondaryLabel); inner() } },
                    )
                    if (field.isNotEmpty()) {
                        CircleIconButton(AceIcons.Cancel, tr("Clear"), onClick = { field = ""; if (query.isNotEmpty()) { films = emptyList(); page = 1; query = "" } }, tint = Prism.colors.tertiaryLabel, background = Color.Transparent, size = 32.dp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(if (query.isBlank()) tr("Most watched") else tr("Results for \"{0}\"", query), style = PrismType.footnote.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.secondaryLabel)
            }
        }
        items(films, key = { it.id }) { f ->
            Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { picked = f }) {
                Thumb(f.thumb, null, Kind.VIDEO, Modifier.fillMaxWidth().aspectRatio(4f / 3f), corner = 12.dp)
                Text(f.title, style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                if (f.year.isNotBlank()) Text(f.year, style = PrismType.footnote, color = Prism.colors.secondaryLabel)
            }
        }
        item(key = "foot", span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                when {
                    loading -> CircularProgressIndicator(Modifier.size(28.dp), color = Prism.colors.accent)
                    failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(tr("Couldn't reach the Internet Archive. Check your connection."), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                        TextButton(onClick = { attempt++ }) { Text(tr("Try again")) }
                    }
                    films.isEmpty() -> Text(tr("No films found. Try other words."), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                    more -> PillButton(tr("More films"), onClick = { page++ }, filled = false)
                }
            }
        }
    }

    picked?.let { f ->
        var working by remember(f.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text(f.title, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Thumb(f.thumb, null, Kind.VIDEO, Modifier.fillMaxWidth().aspectRatio(4f / 3f), corner = 12.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(listOfNotNull(f.year.ifBlank { null }, "Internet Archive").joinToString(" · "), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                    if (working) Text(tr("Finding the film…"), style = PrismType.footnote, color = Prism.colors.accent, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = {
                TextButton(enabled = !working, onClick = {
                    working = true
                    vm.filmFile(f) { file ->
                        working = false
                        if (file != null) { picked = null; onPlay(Track("archive:${f.id}", file.url, f.title, "Internet Archive", artwork = f.thumb, isVideo = true)) }
                    }
                }) { Text(tr("Play")) }
            },
            dismissButton = {
                TextButton(enabled = !working, onClick = { picked = null; vm.analyze(ArchiveFilms.torrent(f.id)) }) { Text(tr("Torrent")) }
                TextButton(enabled = !working, onClick = {
                    working = true
                    vm.filmFile(f) { file ->
                        working = false
                        if (file != null) { picked = null; vm.analyze(file.url) }
                    }
                }) { Text(tr("Save to phone")) }
            },
        )
    }
}
