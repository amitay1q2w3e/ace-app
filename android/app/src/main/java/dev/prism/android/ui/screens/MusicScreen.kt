package dev.prism.android.ui.screens

import dev.prism.android.ui.components.reducedMotion
import dev.prism.android.ui.components.CoverGlow
import dev.prism.android.ui.components.PlayPauseIcon
import dev.prism.android.ui.components.PlayingBars
import dev.prism.android.ui.components.pressable
import dev.prism.android.ui.components.Entering
import dev.prism.android.ui.components.enter
import dev.prism.android.lang.tr
import dev.prism.android.lang.trn
import dev.prism.android.tour.Spot
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.data.Kind
import dev.prism.android.music.MusicLibrary
import dev.prism.android.music.Song
import dev.prism.android.music.UserPlaylist
import dev.prism.android.ui.Format
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.EmptyState
import dev.prism.android.ui.components.LargeTitleHeader
import dev.prism.android.ui.components.PillButton
import dev.prism.android.ui.components.SegmentedControl
import dev.prism.android.ui.components.themedGlass
import dev.prism.android.ui.components.Thumb
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the Music tab is showing inside one of its lists. */
private sealed interface Open {
    data class Album(val name: String) : Open
    data class Artist(val name: String) : Open
    data class Playlist(val id: String) : Open
}

/**
 * The Music tab: songs Ace downloaded (and every song on the phone, once allowed), by song,
 * album, artist and playlist. Tap a song to play the list from there.
 */
@Composable
fun MusicScreen(vm: MainViewModel, bottomPadding: Dp, onOpenPlayer: () -> Unit) {
    // "My music" (what is on the phone) or "Get music" (find and download from YouTube Music).
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val modes: @Composable () -> Unit = {
        Column {
            LargeTitleHeader(tr("Music")) { dev.prism.android.buddy.BuddySeat(dev.prism.android.buddy.Seat.MUSIC, 72.dp) }
            SegmentedControl(
                listOf(tr("My music"), tr("Get music"), tr("Audiobooks")), mode, onSelect = { mode = it }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                spots = mapOf(1 to Spot.GET_MUSIC, 2 to Spot.AUDIOBOOKS),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val now by vm.nowPlaying.collectAsStateWithLifecycle()
    val link by vm.musicLink.collectAsStateWithLifecycle()
    LaunchedEffect(link) { if (link != null) mode = 1 }
    val part by vm.musicPart.collectAsStateWithLifecycle()
    LaunchedEffect(part) { part?.let { mode = it; vm.musicPart.value = null } }
    val still = reducedMotion(prefs.reduceMotion)
    // The cover that plays colours the top of the screen.
    CoverGlow(now?.track?.artwork, still)
    Entering(mode, still) {
        when (mode) {
            1 -> GetMusicScreen(vm, bottomPadding, header = modes)
            2 -> AudiobooksScreen(vm, bottomPadding, onOpenPlayer, header = modes)
            else -> MyMusic(vm, bottomPadding, onOpenPlayer, modes, still)
        }
    }
}

@Composable
private fun MyMusic(vm: MainViewModel, bottomPadding: Dp, onOpenPlayer: () -> Unit, modes: @Composable () -> Unit, still: Boolean) {
    val music = vm.music
    val songs by music.songs.collectAsStateWithLifecycle()
    val playlists by music.playlists.collectAsStateWithLifecycle()
    val recent by music.recent.collectAsStateWithLifecycle()
    val now by vm.nowPlaying.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var section by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableStateOf<Open?>(null) }
    var addTo by remember { mutableStateOf<Song?>(null) }
    var newPlaylist by remember { mutableStateOf(false) }
    var hasAll by remember { mutableStateOf(music.hasAllMusicPermission()) }
    fun refresh() = scope.launch { withContext(Dispatchers.IO) { music.refresh() }; hasAll = music.hasAllMusicPermission() }
    // New downloads show up by themselves.
    LaunchedEffect(tasks.count { it.kind == Kind.AUDIO && it.contentUri != null }) { refresh() }
    val askAll = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    BackHandler(enabled = open != null) { open = null }

    fun play(list: List<Song>, start: Song? = null, shuffle: Boolean = false) {
        if (list.isEmpty()) return
        val queue = if (shuffle) list.shuffled() else list
        vm.playback.play(queue.map { it.track() }, if (start == null) 0 else queue.indexOf(start).coerceAtLeast(0))
        onOpenPlayer()
    }

    val q = query.trim()
    val match: (Song) -> Boolean = { q.isEmpty() || it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) }

    val (title, list) = when (val o = open) {
        is Open.Album -> o.name to songs.filter { it.album == o.name }
        is Open.Artist -> o.name to songs.filter { it.artist == o.name }
        is Open.Playlist -> {
            val p = playlists.firstOrNull { it.id == o.id }
            (p?.name ?: tr("Playlist")) to (p?.let(music::songsOf) ?: emptyList())
        }
        null -> tr("Music") to songs.filter(match)
    }

    Entering(listOf(section, open), still) {
    LazyColumn(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
        contentPadding = PaddingValues(bottom = bottomPadding + 28.dp),
    ) {
        item(key = "head") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (open != null) {
                    Icon(
                        AceIcons.ArrowBackIosNew, tr("Back"), tint = Prism.colors.accent,
                        modifier = Modifier.padding(start = 8.dp).size(40.dp).clip(RoundedCornerShape(20.dp)).clickable { open = null }.padding(9.dp),
                    )
                }
                if (open != null) LargeTitleHeader(title, Modifier.weight(1f))
            }
            if (open == null) modes()
        }
        // What's playing, always here, also when the mini-player was hidden with its ×.
        if (open == null) now?.let { n ->
            item(key = "now") {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().themedGlass(RoundedCornerShape(16.dp))
                        .pressable(onClick = onOpenPlayer).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    dev.prism.android.ui.components.Thumb(n.track.artwork, null, Kind.AUDIO, Modifier.size(44.dp), corner = 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (n.isPlaying) tr("Now playing") else tr("Paused"), style = PrismType.caption, color = Prism.colors.accent)
                        Text(n.track.title, style = PrismType.body, color = Prism.colors.label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    PlayPauseIcon(
                        n.isPlaying, Prism.colors.label,
                        Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).clickable { vm.playback.toggle() }.padding(9.dp),
                    )
                }
            }
        }
        if (open == null) {
            item(key = "wrapped") { WrappedCard() }
            item(key = "search") {
                MusicSearch(
                    query, onChange = { query = it }, songs = songs,
                    onArtist = { open = Open.Artist(it) }, onAlbum = { open = Open.Album(it) },
                )
            }
            item(key = "tabs") {
                SegmentedControl(listOf(tr("Songs"), tr("Albums"), tr("Artists"), tr("Playlists")), section, onSelect = { section = it }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
            if (!hasAll) {
                item(key = "allow") {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().themedGlass(RoundedCornerShape(16.dp))
                            .clickable { askAll.launch(music.permission()) }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AceIcons.LibraryMusic, null, tint = Prism.colors.accent, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(tr("Showing Ace's downloads. Tap to add all music on this phone."), style = PrismType.footnote, color = Prism.colors.label)
                    }
                }
            }
        }
        val showSongs = open != null || section == 0
        if (showSongs) {
            if (list.isNotEmpty()) {
                item(key = "play") {
                    Row(Modifier.enter().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PillButton(tr("Play"), onClick = { play(list) }, icon = AceIcons.PlayArrow)
                        PillButton(tr("Shuffle"), onClick = { play(list, shuffle = true) }, icon = AceIcons.Shuffle, filled = false)
                        val o = open
                        if (o is Open.Playlist && o.id != MusicLibrary.LIKED) {
                            PillButton(tr("Delete"), onClick = { music.delete(o.id); open = null }, icon = AceIcons.Delete, filled = false)
                        }
                    }
                }
            }
            if (open == null && q.isEmpty() && recent.isNotEmpty()) {
                val played = recent.mapNotNull(music::byId).take(6)
                if (played.isNotEmpty()) {
                    item(key = "recent") { Text(tr("Recently played"), style = PrismType.headline, color = Prism.colors.label, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
                    items(played, key = { "r" + it.id }) { s -> SongRow(s, now?.track?.id == s.id, music, onClick = { play(played, s) }, onAdd = { addTo = s }, vm = vm) }
                    item(key = "all") { Text(tr("All songs"), style = PrismType.headline, color = Prism.colors.label, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) }
                }
            }
            if (list.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        if (open is Open.Playlist) tr("No songs yet") else tr("No music yet"),
                        if (open is Open.Playlist) tr("Add songs from their menu (⋯).") else tr("Download a song (Audio only) and it shows up here."),
                    )
                }
            }
            items(list, key = { it.id }) { s ->
                val o = open
                SongRow(
                    s, now?.track?.id == s.id, music, onClick = { play(list, s) }, onAdd = { addTo = s }, vm = vm,
                    onRemove = if (o is Open.Playlist) ({ music.remove(o.id, s.id) }) else null,
                )
            }
        } else when (section) {
            1 -> items(songs.filter(match).groupBy { it.album }.toList(), key = { "a" + it.first }) { (album, s) ->
                GroupLine(album, trn(s.size, "{0} · {1} song", "{0} · {1} songs", s.first().artist, s.size), s.first().art) { open = Open.Album(album) }
            }
            2 -> items(songs.filter(match).groupBy { it.artist }.toList().sortedBy { it.first.lowercase() }, key = { "t" + it.first }) { (artist, s) ->
                GroupLine(artist, trn(s.size, "{0} song", "{0} songs", s.size), s.first().art) { open = Open.Artist(artist) }
            }
            else -> {
                item(key = "new") {
                    PillButton(tr("New playlist"), onClick = { newPlaylist = true }, icon = AceIcons.Add, filled = false, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                items(playlists, key = { "p" + it.id }) { p ->
                    val first = music.songsOf(p).firstOrNull()
                    GroupLine(p.name, trn(p.songs.size, "{0} song", "{0} songs", p.songs.size) + music.waiting(p).let { if (it > 0) tr(" · {0} not on the phone yet", it) else "" }, first?.art) { open = Open.Playlist(p.id) }
                }
            }
        }
    }
    }

    addTo?.let { s ->
        AlertDialog(
            onDismissRequest = { addTo = null },
            title = { Text(tr("Add to playlist")) },
            text = {
                Column {
                    playlists.forEach { p ->
                        Text(
                            p.name, style = PrismType.body, color = Prism.colors.label,
                            modifier = Modifier.fillMaxWidth().clickable { music.add(p.id, s.id); addTo = null; vm.show(tr("Added to {0}", p.name)) }.padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { addTo = null; newPlaylist = true }) { Text(tr("New playlist")) } },
            dismissButton = { TextButton(onClick = { addTo = null }) { Text(tr("Cancel")) } },
        )
    }
    if (newPlaylist) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newPlaylist = false },
            title = { Text(tr("New playlist")) },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true, placeholder = { Text(tr("Name")) }) },
            confirmButton = { TextButton(onClick = { music.create(name); newPlaylist = false }) { Text(tr("Create")) } },
            dismissButton = { TextButton(onClick = { newPlaylist = false }) { Text(tr("Cancel")) } },
        )
    }
}

@Composable
private fun SongRow(s: Song, playing: Boolean, music: MusicLibrary, onClick: () -> Unit, onAdd: () -> Unit, vm: MainViewModel, onRemove: (() -> Unit)? = null) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().enter().pressable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center) {
            Thumb(s.art, null, Kind.AUDIO, Modifier.size(52.dp), corner = 10.dp)
            if (playing) Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                val live by vm.nowPlaying.collectAsStateWithLifecycle()
                PlayingBars(live?.isPlaying == true, androidx.compose.ui.graphics.Color.White, Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                s.title, style = PrismType.body.copy(fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal),
                color = if (playing) Prism.colors.accent else Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text("${s.artist} · ${Format.clock(s.durationMs / 1000)}", style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            Icon(AceIcons.MoreHoriz, tr("More"), tint = Prism.colors.secondaryLabel, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable { menu = true }.padding(10.dp))
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(tr("Play next")) }, leadingIcon = { Icon(AceIcons.SkipNext, null) }, onClick = { menu = false; vm.playback.playNext(s.track()); vm.show(tr("Plays next")) })
                DropdownMenuItem(text = { Text(tr("Add to queue")) }, leadingIcon = { Icon(AceIcons.QueueMusic, null) }, onClick = { menu = false; vm.playback.enqueue(s.track()); vm.show(tr("Added to the queue")) })
                DropdownMenuItem(text = { Text(tr("Add to playlist")) }, leadingIcon = { Icon(AceIcons.PlaylistAdd, null) }, onClick = { menu = false; onAdd() })
                val liked = music.isLiked(s.id)
                DropdownMenuItem(text = { Text(if (liked) tr("Unlike") else tr("Like")) }, leadingIcon = { Icon(AceIcons.Star, null) }, onClick = { menu = false; music.toggleLike(s.id) })
                if (onRemove != null) DropdownMenuItem(text = { Text(tr("Remove from playlist")) }, leadingIcon = { Icon(AceIcons.Close, null) }, onClick = { menu = false; onRemove() })
            }
        }
    }
}

@Composable
private fun GroupLine(title: String, subtitle: String, art: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().enter().pressable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(art, null, Kind.AUDIO, Modifier.size(56.dp), corner = 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = PrismType.body.copy(fontWeight = FontWeight.Medium), color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1)
        }
        Icon(AceIcons.KeyboardArrowRight, null, tint = Prism.colors.tertiaryLabel, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun MusicSearch(query: String, onChange: (String) -> Unit, songs: List<Song>, onArtist: (String) -> Unit, onAlbum: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val key = dev.prism.android.data.RecentSearches.MY_MUSIC
    val recent by remember { dev.prism.android.data.RecentSearches.flow(context, key) }.collectAsStateWithLifecycle()
    fun done(text: String) {
        focus.clearFocus()
        dev.prism.android.data.RecentSearches.add(context, key, text)
    }
    Column {
        Row(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(38.dp).clip(RoundedCornerShape(10.dp)).background(Prism.colors.fill).padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(AceIcons.Search, null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = query, onValueChange = onChange, singleLine = true,
                textStyle = PrismType.body.copy(color = Prism.colors.label), cursorBrush = SolidColor(Prism.colors.accent),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { done(query) }),
                modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
                decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (query.isEmpty()) Text(tr("Songs, artists, albums"), style = PrismType.body, color = Prism.colors.secondaryLabel); inner() } },
            )
            if (query.isNotEmpty()) {
                Icon(
                    AceIcons.Cancel, tr("Clear"), tint = Prism.colors.tertiaryLabel,
                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(17.dp)).clickable { onChange("") }.padding(8.dp),
                )
            }
        }
        if (focused) {
            val sugg by dev.prism.android.ui.components.rememberSuggestions(
                query, dev.prism.android.search.SearchContext.MUSIC, recent, online = null,
                local = { dev.prism.android.search.Suggestions.music(songs.map { Triple(it.title, it.artist, it.album) }) },
            )
            dev.prism.android.ui.components.SuggestionList(
                sugg, dev.prism.android.search.SearchContext.MUSIC, query,
                onPick = { s ->
                    done(s.text)
                    when (s.detail) {
                        dev.prism.android.search.Suggestions.ARTIST -> { onChange(""); onArtist(s.text) }
                        dev.prism.android.search.Suggestions.ALBUM -> { onChange(""); onAlbum(s.text) }
                        else -> onChange(s.text)
                    }
                },
                onFill = { s -> onChange(s.text) },
                onRemove = { s -> dev.prism.android.data.RecentSearches.remove(context, key, s.text) },
                onClearHistory = { dev.prism.android.data.RecentSearches.clear(context, key) },
            )
        }
    }
}

/** "Ace Wrapped": this year's listening, counted on the phone only. */
@Composable
private fun WrappedCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val all by remember { dev.prism.android.data.ListeningStats.flow(context) }.collectAsStateWithLifecycle()
    val year = dev.prism.android.data.ListeningStats.year()
    val y = all[year] ?: return
    if (y.plays == 0) return
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(dev.prism.android.ui.theme.Brand.purple, dev.prism.android.ui.theme.Brand.pink)))
            .clickable { open = true }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(tr("Ace Wrapped {0}", year), style = PrismType.headline, color = androidx.compose.ui.graphics.Color.White)
            Text(tr("{0} plays", y.plays) + (y.topArtists(1).firstOrNull()?.let { tr(" · most: {0}", it) } ?: ""), style = PrismType.footnote, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f), maxLines = 1)
        }
        Icon(AceIcons.KeyboardArrowRight, null, tint = androidx.compose.ui.graphics.Color.White)
    }
    if (open) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(tr("Your {0} in music", year)) },
            text = {
                Column {
                    Text(tr("{0} plays · {1} songs · {2} artists", y.plays, y.songs.size, y.artists.size), style = PrismType.subhead, color = Prism.colors.secondaryLabel)
                    Spacer(Modifier.height(12.dp))
                    Text(tr("Top songs"), style = PrismType.headline, color = Prism.colors.label)
                    y.topSongs().forEachIndexed { i, (t, a) ->
                        Text("${i + 1}. ${t}" + if (a.isNotBlank()) " · ${a}" else "", style = PrismType.body, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (y.artists.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(tr("Top artists"), style = PrismType.headline, color = Prism.colors.label)
                        y.topArtists().forEachIndexed { i, a -> Text(tr("{0}. {1}  ·  {2} plays", i + 1, a, y.artists[a]), style = PrismType.body, color = Prism.colors.label, maxLines = 1) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(tr("Counted on this phone only."), style = PrismType.caption, color = Prism.colors.secondaryLabel)
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { open = false }) { Text(tr("Done")) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { dev.prism.android.data.ListeningStats.clear(context); open = false }) { Text(tr("Reset"), color = Prism.colors.red) } },
        )
    }
}
