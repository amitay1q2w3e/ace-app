package dev.prism.android.ui.screens

import dev.prism.android.lang.tr
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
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

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.tour.Spot
import dev.prism.android.tour.spot
import dev.prism.android.ui.components.Entering
import dev.prism.android.ui.components.enter
import dev.prism.android.ui.components.pressable
import dev.prism.android.ui.components.reducedMotion
import dev.prism.android.ui.theme.PrismTheme
/** What the Movies tab shows. Kept by the view model, so switching tabs loses nothing. */
class MoviesState {
    var field by mutableStateOf("")
    var query by mutableStateOf("")
    /** The chosen shelf's collection, or null for everything. */
    var shelf by mutableStateOf<String?>(null)
    var films by mutableStateOf<List<Film>>(emptyList())
    var page by mutableIntStateOf(1)
    var attempt by mutableIntStateOf(0)
    var loading by mutableStateOf(true)
    var failed by mutableStateOf(false)
    var more by mutableStateOf(true)
    /** The request [films] answers, so coming back to the tab doesn't ask again. */
    var loaded: List<Any?>? = null
    val grid = LazyGridState()

    fun show(query: String = this.query, shelf: String? = this.shelf) {
        if (query == this.query && shelf == this.shelf) return
        this.query = query; this.shelf = shelf
        restart()
    }

    fun refresh() { restart(); attempt++ }

    private fun restart() { films = emptyList(); page = 1; loaded = null; loading = true; failed = false }
}

private val Charcoal = Brush.verticalGradient(listOf(Color(0xFF1B1822), Color(0xFF0B0A0E), Color(0xFF050506)))

/**
 * Movies: the Internet Archive's public-domain and freely shared films, in a dark cinema look.
 * Browse the shelves or search; tap a film to play it at once or save it to the phone.
 */
@Composable
fun MoviesScreen(vm: MainViewModel, bottomPadding: Dp, onPlay: (Track) -> Unit, backEnabled: Boolean = true) {
    // The status bar's clock must stay readable on the dark page, also in the light theme.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val was = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false
        onDispose { if (was != null) bars.isAppearanceLightStatusBars = was }
    }
    PrismTheme(dark = true) { Movies(vm, bottomPadding, onPlay, backEnabled) }
}

@Composable
private fun Movies(vm: MainViewModel, bottomPadding: Dp, onPlay: (Track) -> Unit, backEnabled: Boolean) {
    val m = vm.movies
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val still = reducedMotion(prefs.reduceMotion)
    val focus = LocalFocusManager.current
    var picked by remember { mutableStateOf<Film?>(null) }
    // Back first leaves the search or the shelf, then the tab.
    BackHandler(enabled = backEnabled && (m.query.isNotEmpty() || m.shelf != null)) { m.field = ""; m.show("", null) }

    val request = listOf(m.query, m.shelf, m.page, m.attempt)
    LaunchedEffect(request) {
        if (m.loaded == request) return@LaunchedEffect
        m.loading = true; m.failed = false
        val got = withContext(Dispatchers.IO) { runCatching { ArchiveFilms.search(m.query, m.page, m.shelf) } }
        got.onSuccess { list ->
            m.films = if (m.page == 1) list else (m.films + list).distinctBy { it.id }
            m.more = list.size >= ArchiveFilms.PAGE_SIZE
            m.loaded = request
        }.onFailure { m.failed = true }
        m.loading = false
    }
    fun submit() { focus.clearFocus(); m.show(query = m.field.trim()) }

    val hero = m.films.firstOrNull().takeIf { m.query.isEmpty() && m.shelf == null }
    Entering(Unit, still) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            state = m.grid,
            modifier = Modifier.fillMaxSize().background(Charcoal).windowInsetsPadding(WindowInsets.statusBars),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding + 28.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.enter()) {
                    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Movies"), style = PrismType.title2.copy(fontWeight = FontWeight.Bold), color = Prism.colors.label)
                            val status = when {
                                m.loading -> tr("Connecting to the Internet Archive…")
                                m.failed -> tr("No connection to the Internet Archive")
                                else -> tr("Public-domain and freely shared, from the Internet Archive")
                            }
                            Text(status, style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 2)
                        }
                        CircleIconButton(AceIcons.Refresh, tr("Refresh"), onClick = { m.refresh() }, background = Prism.colors.fill, size = 40.dp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth().spot(Spot.FILMS).height(48.dp).clip(RoundedCornerShape(14.dp)).background(Prism.colors.fill).padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AceIcons.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        BasicTextField(
                            value = m.field, onValueChange = { m.field = it }, singleLine = true,
                            textStyle = PrismType.body.copy(color = Prism.colors.label), cursorBrush = SolidColor(Prism.colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submit() }),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (m.field.isEmpty()) Text(tr("Search films, cartoons, classics"), style = PrismType.body, color = Prism.colors.secondaryLabel, maxLines = 1); inner() } },
                        )
                        if (m.field.isNotEmpty()) {
                            CircleIconButton(AceIcons.Cancel, tr("Clear"), onClick = { m.field = ""; m.show(query = "") }, tint = Prism.colors.tertiaryLabel, background = Color.Transparent, size = 40.dp)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Shelf(tr("All"), m.shelf == null) { m.show(shelf = null) }
                        ArchiveFilms.SHELVES.forEach { (name, id) -> Shelf(tr(name), m.shelf == id) { m.show(shelf = id) } }
                    }
                }
            }
            if (hero != null) item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.enter().fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp)).pressable { picked = hero }) {
                    Thumb(hero.thumb, null, Kind.VIDEO, Modifier.fillMaxSize(), corner = 18.dp)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Color(0xE6000000)))))
                    Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                        Text(tr("Most watched"), style = PrismType.footnote.copy(fontWeight = FontWeight.SemiBold), color = Color(0xCCFFFFFF))
                        Text(hero.title, style = PrismType.title2.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (m.query.isNotEmpty()) item(key = "results", span = { GridItemSpan(maxLineSpan) }) {
                Text(tr("Results for \"{0}\"", m.query), style = PrismType.footnote.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.secondaryLabel)
            }
            items(if (hero != null) m.films.drop(1) else m.films, key = { it.id }) { f ->
                Column(Modifier.enter().clip(RoundedCornerShape(12.dp)).pressable { picked = f }) {
                    Thumb(f.thumb, null, Kind.VIDEO, Modifier.fillMaxWidth().aspectRatio(4f / 3f), corner = 12.dp)
                    Text(f.title, style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    if (f.year.isNotBlank()) Text(f.year, style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                }
            }
            if (m.loading && m.films.isEmpty()) items(6, key = { "wait$it" }) { Placeholder(still) }
            item(key = "foot", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    when {
                        m.loading -> CircularProgressIndicator(Modifier.size(28.dp), color = Prism.colors.accent)
                        m.failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(tr("Couldn't reach the Internet Archive. Check your connection."), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                            TextButton(onClick = { m.attempt++ }) { Text(tr("Try again")) }
                        }
                        m.films.isEmpty() -> Text(tr("No films found. Try other words."), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                        m.more -> PillButton(tr("More films"), onClick = { m.page++ }, filled = false)
                    }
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

@Composable
private fun Shelf(name: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(40.dp).clip(RoundedCornerShape(50)).background(if (on) Color.White else Prism.colors.fill)
            .selectable(selected = on, role = Role.Tab, onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(name, style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = if (on) Color.Black else Prism.colors.label)
    }
}

/** A grey card that breathes while the first films are on their way. */
@Composable
private fun Placeholder(still: Boolean) {
    val alpha = if (still) 1f else rememberInfiniteTransition(label = "wait").animateFloat(
        0.45f, 1f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "alpha",
    ).value
    Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).alpha(alpha).clip(RoundedCornerShape(12.dp)).background(Prism.colors.fill))
}
