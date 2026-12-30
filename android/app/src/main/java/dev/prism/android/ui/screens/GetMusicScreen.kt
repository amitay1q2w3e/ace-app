package dev.prism.android.ui.screens

import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import dev.prism.android.lang.trn
import androidx.compose.ui.focus.onFocusChanged
import dev.prism.android.search.SearchContext
import dev.prism.android.search.Suggestions
import dev.prism.android.ui.components.SuggestionList
import dev.prism.android.ui.components.rememberSuggestions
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.data.Status
import dev.prism.android.music.MusicItem
import dev.prism.android.music.MusicKind
import dev.prism.android.music.MusicPage
import dev.prism.android.music.MusicSearch
import dev.prism.android.data.RecentSearches
import dev.prism.android.ui.components.RecentChips
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import dev.prism.android.music.SpotifyImport
import dev.prism.android.music.YtMusic
import dev.prism.android.ui.Format
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.PillButton
import dev.prism.android.ui.components.SegmentedControl
import dev.prism.android.ui.components.Thumb
import dev.prism.android.ui.components.glass
import dev.prism.android.ui.components.themedGlass
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where the person is in Get music: the search, or an album, playlist or artist they opened. */
private data class Opened(val kind: MusicKind, val id: String, val title: String)

/**
 * Get music: search YouTube Music for songs, albums, artists and playlists, open one, and download a
 * song or a whole album or playlist in one tap. Every file gets its title, artist, album, track number
 * and cover inside it, so the Music tab and other players show them.
 */
@Composable
fun GetMusicScreen(vm: MainViewModel, bottomPadding: Dp, header: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalStream provides { m: MusicItem, list: List<MusicItem> -> vm.stream(m, list) }) { GetMusicContent(vm, bottomPadding, header) }
}

@Composable
private fun GetMusicContent(vm: MainViewModel, bottomPadding: Dp, header: @Composable () -> Unit) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var kindIdx by rememberSaveable { mutableIntStateOf(0) }
    var stack by remember { mutableStateOf(emptyList<Opened>()) }
    var attempt by remember { mutableIntStateOf(0) }
    val kind = MusicKind.entries[kindIdx]
    BackHandler(enabled = stack.isNotEmpty()) { stack = stack.dropLast(1) }
    val byUrl = remember(tasks) { tasks.filter { it.kind == Kind.AUDIO }.associateBy { it.url } }
    fun download(items: List<MusicItem>, collection: String? = null) = vm.downloadMusic(items, collection)

    val opened = stack.lastOrNull()
    // A Spotify link pasted in Downloads or shared to Ace lands here.
    val link by vm.musicLink.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(link) { link?.let { stack = listOf(Opened(MusicKind.PLAYLIST, it, "")); vm.musicLink.value = null } }
    // Words from the bar on Home.
    val asked by vm.musicSearch.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(asked) {
        asked?.let {
            stack = emptyList(); kindIdx = 0; query = it; submitted = it; vm.musicSearch.value = null
            RecentSearches.add(vm.getApplication(), RecentSearches.MUSIC, it)
        }
    }
    var matching by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { vm.leaveMusicSearch() } }
    if (opened != null) {
        val page by produceState<Result<MusicPage>?>(null, opened, attempt) {
            value = null
            matching = null
            // Interruptible: leaving the page stops the searches for a Spotify list at once.
            value = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
                runCatching {
                    if (SpotifyImport.isId(opened.id)) SpotifyImport.open(opened.id) { done, total -> matching = tr("Finding the songs on YouTube Music: {0} of {1}", done, total) }
                    else when (opened.kind) {
                        MusicKind.ALBUM -> YtMusic.album(opened.id)
                        MusicKind.ARTIST -> YtMusic.artist(opened.id)
                        else -> YtMusic.playlist(opened.id)
                    }
                }
            }
        }
        val artistWork by vm.artistWork.collectAsStateWithLifecycle()
        PageView(
            opened, page, byUrl, bottomPadding, artistWork, matching,
            onBack = { stack = stack.dropLast(1) },
            onRetry = { attempt++ },
            onOpen = { stack = stack + it },
            onDownload = { items, name ->
                // The whole Spotify list also becomes a playlist in My music; a single song from it doesn't.
                if (SpotifyImport.isId(opened.id) && items.size > 1) vm.downloadList(name ?: "Spotify", items) else download(items, name)
            },
            onDownloadArtist = vm::downloadArtist,
        )
        return
    }

    val spotify = "spotify.com" in submitted || "spotify.link" in submitted || submitted.startsWith("spotify:")
    val pasted = remember(submitted) { YtMusic.pageIdOf(submitted) ?: SpotifyImport.idOf(submitted)?.let { MusicKind.PLAYLIST to it } }

    androidx.compose.runtime.LaunchedEffect(pasted) {
        // A YouTube Music album, playlist or artist link: open it straight away.
        if (pasted != null) {
            stack = listOf(Opened(pasted.first, pasted.second, ""))
            submitted = ""
            query = ""
        }
    }
    // 30 results at a time; ♻️ brings the next 30, never the same ones. The next batch is read ahead.
    val pager = remember(submitted, kind, attempt) {
        if (submitted.isBlank() || spotify || pasted != null) null else MusicSearch(submitted, kind)
    }
    var batch by remember(pager) { mutableIntStateOf(0) }
    var more by remember(pager) { mutableStateOf(false) }
    val results by produceState<Result<List<MusicItem>>?>(null, pager, batch) {
        value = null
        val p = pager ?: return@produceState
        val scope = this
        value = withContext(Dispatchers.IO) {
            runCatching { p.next(MusicSearch.BATCH) { first -> scope.launch { if (value == null) value = Result.success(first) } } }
        }
        more = p.hasMore
        withContext(Dispatchers.IO) { p.prefetch() }
        more = p.hasMore
    }
    val listState = rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(batch) { if (batch > 0) listState.scrollToItem(0) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val recent by remember { RecentSearches.flow(context, RecentSearches.MUSIC) }.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val mine by vm.music.songs.collectAsStateWithLifecycle()
    // The music home, read once per visit: YouTube Music's rows and the new albums.
    // "Because you listen to": albums by the two artists played most this year, first.
    val home by produceState<Result<List<YtMusic.Shelf>>?>(null) {
        val top = dev.prism.android.data.ListeningStats.flow(context).value[dev.prism.android.data.ListeningStats.year()]?.topArtists(2).orEmpty()
        value = withContext(Dispatchers.IO) {
            runCatching {
                val mine = top.mapNotNull { a ->
                    runCatching { YtMusic.search(a, MusicKind.ALBUM).take(12) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { YtMusic.Shelf(tr("Because you listen to {0}", a), it) }
                }
                mine + YtMusic.home()
            }
        }
    }
    var queryFocused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun submit(q: String) {
        if (SpotifyImport.hasShort(q)) { query = ""; submitted = ""; return vm.analyze(q) } // opened, then shown here
        if (SpotifyImport.idsOf(q).size > 1) { query = ""; submitted = ""; return vm.importLinks(q) }
        query = q
        submitted = q.trim()
        if (submitted.isNotBlank() && YtMusic.pageIdOf(submitted) == null && "spotify" !in submitted) RecentSearches.add(context, RecentSearches.MUSIC, submitted)
    }

    dev.prism.android.ui.components.Entering(listOf(submitted, kindIdx, batch, results == null, home == null), dev.prism.android.ui.components.reducedMotion(prefs.reduceMotion)) {
    LazyColumn(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomPadding + 28.dp),
    ) {
        item(key = "head") { header() }
        item(key = "search") {
            MusicQuery(query, onChange = { query = it }, onSubmit = { submit(query) }, onFocus = { queryFocused = it })
        }
        if (queryFocused) item(key = "suggest") {
            val sugg by rememberSuggestions(
                query, SearchContext.MUSIC, recent,
                online = if (prefs.onlineSuggestions) Suggestions::youTubeMusic else null,
                local = { Suggestions.music(mine.map { Triple(it.title, it.artist, it.album) }) },
            )
            SuggestionList(
                sugg, SearchContext.MUSIC, query,
                onPick = { s -> focus.clearFocus(); submit(s.text) },
                onFill = { s -> query = s.text + " " },
                onRemove = { s -> RecentSearches.remove(context, RecentSearches.MUSIC, s.text) },
                onClearHistory = { RecentSearches.clear(context, RecentSearches.MUSIC) },
            )
        } else if (query.isEmpty() || submitted.isBlank()) item(key = "recent") {
            RecentChips(recent, onPick = { submit(it) }, onRemove = { RecentSearches.remove(context, RecentSearches.MUSIC, it) })
        }
        item(key = "kinds") {
            SegmentedControl(MusicKind.entries.map { tr(it.label) }, kindIdx, onSelect = { kindIdx = it }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
        item(key = "batch") {
            val work by vm.batchWork.collectAsStateWithLifecycle()
            work?.let { Text(it, style = PrismType.subhead, color = Prism.colors.accent, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
            BatchProgress(tasks)
        }
        if (submitted.isBlank()) item(key = "import") {
            // Many phones don't know the CSV type, so any file can be picked; a wrong one only gives a message.
            val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::importFile) }
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                PillButton(tr("Download playlists from a file (CSV)"), onClick = { runCatching { pick.launch(arrayOf("*/*")) } }, icon = AceIcons.PlaylistAdd, filled = false)
                Text(tr("Or paste one or more Spotify links above: every list downloads at once and becomes a playlist."), style = PrismType.footnote, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(top = 6.dp))
            }
        }
        when {
            spotify -> item(key = "spotify") {
                Note(tr("Ace opens public Spotify playlist, album and song links. This one isn't one of those: in Spotify, tap Share, then Copy link."))
            }
            submitted.isBlank() -> {
                if (recent.isEmpty()) item(key = "hint") {
                    Note(tr("Search an artist, a song, an album or a playlist, or paste a public Spotify playlist link. Download one song, or a whole album or playlist in one tap. Covers and tags are saved inside every file."))
                }
                val rows = home?.getOrNull().orEmpty()
                when {
                    home == null -> item(key = "homeLoading") { Loading() }
                    home!!.isFailure -> item(key = "homeError") { Note(tr("Couldn't load the music home. Search still works.")) }
                }
                for (row in rows) {
                    item(key = "hh${row.title}") { Section(row.title) }
                    item(key = "hr${row.title}") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(row.items, key = { it.id }) { a ->
                                Column(Modifier.width(140.dp).clip(RoundedCornerShape(10.dp)).clickable { stack = stack + Opened(a.kind, a.id, a.title) }) {
                                    Thumb(a.cover.ifBlank { null }, null, Kind.AUDIO, Modifier.fillMaxWidth().aspectRatio(1f), corner = if (a.kind == MusicKind.ARTIST) 70.dp else 10.dp)
                                    Text(a.title, style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                    if (a.artist.isNotBlank()) Text(a.artist, style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            results == null -> item(key = "loading") { Loading(); dev.prism.android.buddy.BuddySearching() }
            results!!.isFailure -> item(key = "error") {
                Failure(results!!.exceptionOrNull(), onRetry = { attempt++ })
            }
            results!!.getOrNull().isNullOrEmpty() -> item(key = "none") { Note(tr("Nothing found. Try other words.")) }
            else -> {
                val list = results!!.getOrThrow()
                val from = batch * MusicSearch.BATCH + 1
                item(key = "range") {
                    Text(
                        if (batch == 0) tr("Top {0}", list.size) else tr("Results {0}–{1}", from, from + list.size - 1),
                        style = PrismType.footnote.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.secondaryLabel,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 2.dp),
                    )
                }
                if (kind == MusicKind.SONG) {
                    item(key = "prefetch") { androidx.compose.runtime.LaunchedEffect(list) { vm.prefetchStreams(list) } }
                    item(key = "all") {
                        DownloadAll(list.size) { download(list) }
                    }
                }
                items(list, key = { it.kind.name + it.id }) { m ->
                    if (m.kind == MusicKind.SONG) SongRow(m, byUrl[m.url], queue = list, onDownload = { download(listOf(m)) })
                    else CollectionRow(m) { stack = stack + Opened(m.kind, m.id, m.title) }
                }
                if (more) item(key = "more") { MoreButton { batch++ } }
            }
        }
    }
    }
}

@Composable
private fun PageView(
    opened: Opened, page: Result<MusicPage>?, byUrl: Map<String, DownloadTask>, bottomPadding: Dp, artistWork: String?, matching: String?,
    onBack: () -> Unit, onRetry: () -> Unit, onOpen: (Opened) -> Unit, onDownload: (List<MusicItem>, String?) -> Unit,
    onDownloadArtist: (MusicPage, Boolean) -> Unit,
) {
    val p0 = page?.getOrNull()
    // An artist's songs, most played first, 30 at a time (♻️ for the next 30).
    val allSongs by produceState<List<MusicItem>?>(null, p0?.allSongs) {
        val id = p0?.allSongs?.takeIf { p0.kind == MusicKind.ARTIST && it.isNotBlank() } ?: return@produceState
        value = withContext(Dispatchers.IO) { runCatching { YtMusic.playlist(id).tracks }.getOrNull() }
    }
    var songBatch by remember(p0?.allSongs) { mutableIntStateOf(0) }
    var askAlbums by remember { mutableStateOf(false) }
    if (askAlbums && p0 != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askAlbums = false },
            title = { Text(tr("Download all of {0}?", p0.title)) },
            text = { Text(tr("Every album, each song with its tags and cover. Singles and EPs too if you like.")) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { askAlbums = false; onDownloadArtist(p0, false) }) { Text(tr("Albums")) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { askAlbums = false; onDownloadArtist(p0, true) }) { Text(tr("Albums + singles")) } },
        )
    }
    LazyColumn(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(bottom = bottomPadding + 28.dp),
    ) {
        item(key = "back") {
            Row(Modifier.clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(AceIcons.ArrowBackIosNew, null, tint = Prism.colors.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr("Back"), style = PrismType.body, color = Prism.colors.accent)
            }
        }
        val p = page?.getOrNull()
        when {
            page == null -> item(key = "loading") { Loading(); dev.prism.android.buddy.BuddySearching(); matching?.let { Note(it) } }
            p == null -> item(key = "error") { Failure(page.exceptionOrNull(), onRetry, if (SpotifyImport.isId(opened.id)) tr("Couldn't open this Spotify link.") else tr("Couldn't reach YouTube Music.")) }
            else -> {
                item(key = "header") {
                  // The cover, blurred, behind a glass frame: the Liquid Glass look of the player.
                  dev.prism.android.ui.components.GlassBackdrop(p.cover.ifBlank { null }, Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(28.dp))) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val shape = if (p.kind == MusicKind.ARTIST) CircleShape else RoundedCornerShape(18.dp)
                        Box(Modifier.size(200.dp).glass(shape, onDark = true).padding(5.dp)) {
                            Thumb(p.cover.ifBlank { null }, null, Kind.AUDIO, Modifier.fillMaxSize().clip(shape), corner = 14.dp)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(p.title.ifBlank { opened.title }, style = PrismType.title2, color = Color.White, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        val sub = listOf(
                            if (p.kind == MusicKind.ARTIST) tr("Artist") else p.artist,
                            p.year, if (p.tracks.isNotEmpty() && p.kind != MusicKind.ARTIST) tr("{0} songs", p.tracks.size) else "",
                        ).filter { it.isNotBlank() }.joinToString(" · ")
                        if (sub.isNotBlank()) Text(sub, style = PrismType.subhead, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center)
                    }
                  }
                  Spacer(Modifier.height(10.dp))
                }
                if (p.kind == MusicKind.ARTIST && (p.albums.isNotEmpty() || p.singles.isNotEmpty())) {
                    item(key = "albums-all") {
                        if (artistWork != null) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().themedGlass(RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(20.dp), color = Prism.colors.accent, strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(artistWork, style = PrismType.subhead, color = Prism.colors.label)
                            }
                        } else {
                            PillButton(
                                tr("Download all albums"), onClick = { askAlbums = true }, icon = AceIcons.Download, large = true, filled = false,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
                            )
                        }
                    }
                }
                val songs = if (p.kind == MusicKind.ARTIST && !allSongs.isNullOrEmpty()) allSongs!! else p.tracks
                val shown = if (p.kind == MusicKind.ARTIST) songs.drop(songBatch * MusicSearch.BATCH).take(MusicSearch.BATCH) else songs
                if (shown.isNotEmpty()) {
                    item(key = "all") {
                        val label = when (p.kind) { MusicKind.ALBUM -> tr("Download album"); MusicKind.ARTIST -> tr("Download these songs"); else -> tr("Download playlist") }
                        DownloadAll(shown.size, label) { onDownload(shown, p.title.takeIf { p.kind != MusicKind.ARTIST }) }
                    }
                    if (p.kind == MusicKind.ARTIST) item(key = "top") {
                        val from = songBatch * MusicSearch.BATCH + 1
                        Section(if (songBatch == 0) tr("Top songs") else tr("Songs {0}–{1}", from, from + shown.size - 1))
                    }
                    items(shown, key = { "t" + it.id }) { m ->
                        SongRow(m, byUrl[m.url], number = m.trackNo.takeIf { p.kind == MusicKind.ALBUM }, queue = shown, onDownload = { onDownload(listOf(m), p.title.takeIf { p.kind != MusicKind.ARTIST }) })
                    }
                    if (p.kind == MusicKind.ARTIST && songs.size > (songBatch + 1) * MusicSearch.BATCH) {
                        item(key = "more") { MoreButton { songBatch++ } }
                    } else if (p.kind == MusicKind.ARTIST && songBatch > 0) {
                        item(key = "again") { MoreButton(tr("♻️  Back to the top songs")) { songBatch = 0 } }
                    }
                }
                for ((name, list) in listOf(tr("Albums") to p.albums, tr("Singles & EPs") to p.singles)) {
                    if (list.isEmpty()) continue
                    item(key = "h${name}") { Section(name) }
                    item(key = "r${name}") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(list, key = { it.id }) { a ->
                                Column(Modifier.width(132.dp).clip(RoundedCornerShape(10.dp)).clickable { onOpen(Opened(a.kind, a.id, a.title)) }) {
                                    Thumb(a.cover.ifBlank { null }, null, Kind.AUDIO, Modifier.fillMaxWidth().aspectRatio(1f), corner = 10.dp)
                                    Text(a.title, style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                    if (a.year.isNotBlank()) Text(a.year, style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongRow(m: MusicItem, task: DownloadTask?, number: Int? = null, queue: List<MusicItem> = listOf(m), onDownload: () -> Unit) {
    val play = LocalStream.current
    val canDownload = task == null || task.status == Status.FAILED || task.status == Status.CANCELED
    Row(
        // Tap a song to listen now (streamed); the arrow saves it.
        Modifier.fillMaxWidth().clickable { if (play != null) play(m, queue) else if (canDownload) onDownload() }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null && number > 0) {
            Text("${number}", style = PrismType.subhead, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center, modifier = Modifier.width(28.dp))
        } else {
            Thumb(m.cover.ifBlank { null }, null, Kind.AUDIO, Modifier.size(48.dp), corner = 6.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = PrismType.body, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(m.artist, m.album, m.durationSec.takeIf { it > 0 }?.let { Format.clock(it.toLong()) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.clip(CircleShape).clickable(enabled = canDownload, onClick = onDownload)) { SongState(task) }
    }
}

/** Plays a song now, streamed; provided by the Get music screen. */
private val LocalStream = androidx.compose.runtime.staticCompositionLocalOf<((MusicItem, List<MusicItem>) -> Unit)?> { null }

/** A download arrow, a progress ring while it downloads, or a tick once it is saved. */
@Composable
private fun SongState(task: DownloadTask?) {
    Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
        when {
            task == null || task.status == Status.FAILED || task.status == Status.CANCELED ->
                Icon(if (task?.status == Status.FAILED) AceIcons.Refresh else AceIcons.Download, tr("Download"), tint = Prism.colors.accent, modifier = Modifier.size(24.dp))
            task.status == Status.COMPLETED -> Icon(AceIcons.Check, tr("Saved"), tint = Prism.colors.green, modifier = Modifier.size(24.dp))
            task.progress > 0f -> CircularProgressIndicator(progress = { task.progress }, modifier = Modifier.size(24.dp), color = Prism.colors.accent, strokeWidth = 2.5.dp)
            else -> CircularProgressIndicator(Modifier.size(24.dp), color = Prism.colors.accent, strokeWidth = 2.5.dp)
        }
    }
}

@Composable
private fun CollectionRow(m: MusicItem, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(m.cover.ifBlank { null }, null, Kind.AUDIO, Modifier.size(56.dp).let { if (m.kind == MusicKind.ARTIST) it.clip(CircleShape) else it }, corner = 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = PrismType.body.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = when (m.kind) {
                MusicKind.ALBUM -> listOf(tr("Album"), m.artist, m.year)
                MusicKind.ARTIST -> listOf(tr("Artist"))
                else -> listOf(tr("Playlist"), m.artist)
            }.filter { it.isNotBlank() }.joinToString(" · ")
            Text(sub, style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(AceIcons.KeyboardArrowRight, null, tint = Prism.colors.tertiaryLabel, modifier = Modifier.size(20.dp))
    }
}

/** Songs from YouTube Music still downloading: how many, and how far along together. */
@Composable
private fun BatchProgress(tasks: List<DownloadTask>) {
    val music = tasks.filter { it.site?.startsWith("YouTube Music") == true }
    val active = music.filter { it.status.isActive || it.status == Status.PAUSED }
    if (active.isEmpty()) return
    val done = music.count { it.status == Status.COMPLETED && it.finishedAt > (active.minOfOrNull { a -> a.createdAt } ?: 0) }
    val total = active.size + done
    val progress = (done + active.sumOf { it.progress.toDouble() }.toFloat()) / total
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().themedGlass(RoundedCornerShape(18.dp)).padding(14.dp)) {
        Text(trn(active.size, "Downloading {0} song · {1} of {2} saved", "Downloading {0} songs · {1} of {2} saved", active.size, done, total), style = PrismType.subhead, color = Prism.colors.label)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), color = Prism.colors.accent, trackColor = Prism.colors.fill)
    }
}

@Composable
private fun DownloadAll(count: Int, label: String = tr("Download all"), onClick: () -> Unit) {
    PillButton(
        "${label} (${count})", onClick = onClick, icon = AceIcons.Download, large = true,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
    )
}

/** ♻️: the next 30, none the same as before. */
@Composable
private fun MoreButton(label: String = tr("♻️  Next 30"), onClick: () -> Unit) {
    PillButton(label, onClick = onClick, filled = false, large = true, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth())
}

@Composable
private fun Section(title: String) {
    Text(title, style = PrismType.title3, color = Prism.colors.label, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, style = PrismType.subhead, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 24.dp))
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Prism.colors.accent) }
}

@Composable
private fun Failure(t: Throwable?, onRetry: () -> Unit, title: String = tr("Couldn't reach YouTube Music.")) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = PrismType.headline, color = Prism.colors.label)
        Text(t?.message?.take(120)?.let(Lang::any) ?: tr("Check your connection."), style = PrismType.footnote, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        PillButton(tr("Try again"), onClick = onRetry, icon = AceIcons.Refresh, filled = false)
    }
}

@Composable
private fun MusicQuery(query: String, onChange: (String) -> Unit, onSubmit: () -> Unit, onFocus: (Boolean) -> Unit) {
    val focus = LocalFocusManager.current
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(44.dp).clip(RoundedCornerShape(50)).background(Prism.colors.fill).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AceIcons.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        BasicTextField(
            value = query, onValueChange = onChange, singleLine = true,
            textStyle = PrismType.body.copy(color = Prism.colors.label), cursorBrush = SolidColor(Prism.colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSubmit() }),
            modifier = Modifier.weight(1f).onFocusChanged { onFocus(it.isFocused) },
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(tr("Artist, song, album or playlist"), style = PrismType.body, color = Prism.colors.secondaryLabel)
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            Icon(
                AceIcons.Cancel, tr("Clear"), tint = Prism.colors.tertiaryLabel,
                modifier = Modifier.size(34.dp).clip(CircleShape).clickable { onChange("") }.padding(8.dp),
            )
            Box(Modifier.size(30.dp).clip(CircleShape).background(Prism.colors.accent).clickable { focus.clearFocus(); onSubmit() }, contentAlignment = Alignment.Center) {
                Icon(AceIcons.Search, tr("Search"), tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}
