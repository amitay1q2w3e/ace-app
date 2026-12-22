package dev.prism.android.ui.screens

import dev.prism.android.lang.trn
import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import dev.prism.android.ui.icons.AceIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.prism.android.data.Kind
import dev.prism.android.data.Prefs
import dev.prism.android.engine.Analysis
import dev.prism.android.engine.MediaInfo
import dev.prism.android.engine.MediaOptions
import dev.prism.android.engine.PlaylistInfo
import dev.prism.android.engine.QualityOption
import dev.prism.android.ui.Format
import dev.prism.android.ui.components.GroupCard
import dev.prism.android.ui.components.GroupRow
import dev.prism.android.ui.components.KindTile
import dev.prism.android.ui.components.PillButton
import dev.prism.android.ui.components.RowDivider
import dev.prism.android.ui.components.SegmentedControl
import dev.prism.android.ui.components.Thumb
import dev.prism.android.engine.PageExtractor
import dev.prism.android.engine.PageMedia
import dev.prism.android.engine.PageVideo
import dev.prism.android.engine.Publisher
import androidx.compose.runtime.remember
import dev.prism.android.torrent.TorrentFile
import dev.prism.android.torrent.TorrentInfo
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyzeSheet(
    analysis: Analysis,
    prefs: Prefs,
    onDismiss: () -> Unit,
    onDownload: (MediaInfo, QualityOption) -> Unit,
    onDownloadFile: (Analysis.File) -> Unit,
    onRetry: (String) -> Unit,
    onUpdateEngine: () -> Unit,
    onDownloadPlaylist: (PlaylistInfo, Boolean) -> Unit = { _, _ -> },
    onDownloadPage: (PageMedia, PageVideo, Boolean) -> Unit = { _, _, _ -> },
    onDownloadTorrent: (TorrentInfo, List<TorrentFile>) -> Unit = { _, _ -> },
    onClassic: (String) -> Unit = {},
    onOpenResult: (String) -> Unit = {},
    onSearch: (String, String) -> Unit = { _, _ -> },
    onWeb: (String) -> Unit = {},
    onSongs: (String) -> Unit = {},
    canGoBack: Boolean = false,
    onBack: () -> Unit = {},
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = if (Prism.colors.isDark) Prism.colors.card else Prism.colors.background,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Prism.colors.tertiaryLabel) },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(min = 260.dp).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            if (canGoBack && analysis !is Analysis.Search) {
                Row(
                    Modifier.clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AceIcons.ArrowBackIosNew, null, tint = Prism.colors.accent, modifier = Modifier.size(18.dp))
                    Text(tr("Results"), style = PrismType.body, color = Prism.colors.accent)
                }
            }
            when (analysis) {
                is Analysis.Loading -> Loading(analysis.url)
                is Analysis.Media -> MediaChoice(analysis.info, prefs, onDownload)
                is Analysis.File -> FileChoice(analysis, onDownloadFile)
                is Analysis.Playlist -> PlaylistChoice(analysis.info, prefs, onDownloadPlaylist)
                is Analysis.Page -> PageChoice(analysis.media, prefs, onDownloadPage, onClassic)
                is Analysis.Torrent -> TorrentChoice(analysis.info, onDownloadTorrent)
                is Analysis.Search -> SearchChoice(analysis, prefs, onOpenResult, onSearch, onDownloadPlaylist, onWeb, onSongs)
                is Analysis.Failed -> Failed(analysis, onRetry, onUpdateEngine, onWeb)
            }
        }
    }
}

@Composable
private fun Loading(url: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(40.dp), color = Prism.colors.accent, strokeWidth = 3.dp)
        Spacer(Modifier.height(20.dp))
        val torrent = url.startsWith("magnet:") || url.startsWith("content:")
        val words = !torrent && !url.startsWith("http", ignoreCase = true)
        Text(if (torrent) tr("Reading the torrent…") else if (words) tr("Searching…") else tr("Looking at the link…"), style = PrismType.headline, color = Prism.colors.label)
        Spacer(Modifier.height(4.dp))
        Text(if (torrent) tr("Asking others what is in it") else if (words) "“${url}”" else Format.host(url), style = PrismType.subhead, color = Prism.colors.secondaryLabel, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(16.dp))
        Text(
            if (torrent) tr("This can take a minute. Rare torrents take longer.") else tr("The very first time takes a little longer while the video engine starts."),
            style = PrismType.footnote, color = Prism.colors.tertiaryLabel, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun NotEncrypted() {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Prism.colors.orange.copy(alpha = 0.14f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AceIcons.LockOpen, null, tint = Prism.colors.orange, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(tr("Not encrypted (http). Others on this network could see or change what you download."), style = PrismType.footnote, color = Prism.colors.label)
    }
}

@Composable
private fun MediaChoice(info: MediaInfo, prefs: Prefs, onDownload: (MediaInfo, QualityOption) -> Unit) {
    val videos = info.options.filter { it.kind == Kind.VIDEO }
    val audios = info.options.filter { it.kind == Kind.AUDIO }
    val hasBoth = videos.isNotEmpty() && audios.isNotEmpty()
    // A saved preset picks the first choice (and the tab); the person can still change it.
    val preset = MediaOptions.forPreset(info.options, prefs.preset, prefs.videoQuality, prefs.audioFormat)
    var tab by rememberSaveable(info.url) { mutableIntStateOf(if (videos.isEmpty() || preset?.kind == Kind.AUDIO) 1 else 0) }
    val defaultVideo = preset?.takeIf { it.kind == Kind.VIDEO } ?: MediaOptions.defaultOption(videos, prefs.videoQuality)
    val defaultAudio = preset?.takeIf { it.kind == Kind.AUDIO } ?: audios.firstOrNull { it.audioFormat == prefs.audioFormat } ?: audios.firstOrNull()
    var chosenId by rememberSaveable(info.url) { mutableStateOf(preset?.id ?: (defaultVideo ?: defaultAudio)?.id) }
    val shown = if (tab == 0 && videos.isNotEmpty()) videos else audios
    val chosen = shown.firstOrNull { it.id == chosenId } ?: (if (tab == 0) defaultVideo else defaultAudio) ?: shown.firstOrNull()

    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(info.thumbnail, null, Kind.VIDEO, Modifier.width(132.dp).aspectRatio(16f / 9f), corner = 10.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(info.title, style = PrismType.headline, color = Prism.colors.label, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(
                listOfNotNull(info.uploader, info.site, info.durationSec.takeIf { it > 0 }?.let { Format.clock(it.toLong()) }).joinToString(" · "),
                style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (info.url.startsWith("http://", ignoreCase = true)) NotEncrypted()
    // Two plain choices first; every size and format is one tap further.
    var more by rememberSaveable(info.url) { mutableStateOf(false) }
    val video = defaultVideo ?: videos.firstOrNull()
    val sound = defaultAudio ?: audios.firstOrNull()
    if (!more) {
        TwoChoices(
            video = video?.let { v -> { onDownload(info, v) } }, videoDetail = video?.let(::optionLine).orEmpty(),
            sound = sound?.let { a -> { onDownload(info, a) } }, soundDetail = sound?.let(::optionLine).orEmpty(),
            soundFirst = preset?.kind == Kind.AUDIO, onMore = if (info.options.size > listOfNotNull(video, sound).size) ({ more = true }) else null,
        )
        return
    }
    if (hasBoth) {
        SegmentedControl(
            listOf(tr("Video"), tr("Audio only")), tab,
            onSelect = { tab = it; chosenId = (if (it == 0) defaultVideo else defaultAudio)?.id },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    } else {
        Spacer(Modifier.height(8.dp))
    }
    GroupCard {
        shown.forEachIndexed { i, option ->
            OptionRow(option, selected = option.id == chosen?.id, onClick = { chosenId = option.id })
            if (i < shown.lastIndex) RowDivider(inset = 52.dp)
        }
    }
    Spacer(Modifier.height(16.dp))
    if (chosen != null) {
        PillButton(
            text = tr("Download") + if (chosen.sizeBytes > 0) " · ${Format.bytes(chosen.sizeBytes)}" else "",
            onClick = { onDownload(info, chosen) },
            icon = AceIcons.Download,
            large = true,
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        )
        Text(
            tr("Saved to {0}, so it shows up in your gallery and music apps.", folderOf(chosen.kind)),
            style = PrismType.footnote, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
        )
    }
}

private fun optionLine(o: QualityOption) = listOf(Lang.any(o.label), if (o.sizeBytes > 0) Format.bytes(o.sizeBytes) else "").filter { it.isNotBlank() }.joinToString(" · ")

/** "Save the video" or "Only the sound": one tap starts the download. */
@Composable
private fun TwoChoices(
    video: (() -> Unit)?, videoDetail: String, sound: (() -> Unit)?, soundDetail: String,
    soundFirst: Boolean, onMore: (() -> Unit)?, moreText: String = tr("More choices"),
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val v: @Composable (Boolean) -> Unit = { main ->
            if (video != null) if (main) BigButton(tr("Save the video"), AceIcons.Movie, detail = videoDetail, onClick = video) else BigSecondButton(tr("Save the video"), AceIcons.Movie, detail = videoDetail, onClick = video)
        }
        val a: @Composable (Boolean) -> Unit = { main ->
            if (sound != null) if (main) BigButton(tr("Only the sound"), AceIcons.MusicNote, detail = soundDetail, onClick = sound) else BigSecondButton(tr("Only the sound"), AceIcons.MusicNote, detail = soundDetail, onClick = sound)
        }
        if (soundFirst || video == null) { a(true); v(false) } else { v(true); a(false) }
        if (onMore != null) Text(
            moreText, style = PrismType.headline, color = Prism.colors.accent, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onMore).padding(14.dp),
        )
        Text(tr("It's saved on your phone. You'll find it in My files."), style = PrismType.subhead, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun OptionRow(option: QualityOption, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(24.dp).clip(CircleShape)
                .then(if (selected) Modifier.background(Prism.colors.accent) else Modifier.border(1.5.dp, Prism.colors.tertiaryLabel, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(AceIcons.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(Lang.any(option.label), style = PrismType.body.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label)
            Text(Lang.any(option.detail), style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (option.sizeBytes > 0) Format.bytes(option.sizeBytes) else "", style = PrismType.subhead, color = Prism.colors.secondaryLabel)
    }
}

@Composable
private fun FileChoice(a: Analysis.File, onDownloadFile: (Analysis.File) -> Unit) {
    val p = a.probe
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        KindTile(a.kind, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.fileName, style = PrismType.headline, color = Prism.colors.label, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(Format.host(p.finalUrl), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
        }
    }
    if (a.url.startsWith("http://", ignoreCase = true) || p.finalUrl.startsWith("http://", ignoreCase = true)) NotEncrypted()
    Spacer(Modifier.height(8.dp))
    GroupCard {
        GroupRow(tr("Size"), value = if (p.totalBytes > 0) Format.bytes(p.totalBytes) else tr("Unknown"))
        RowDivider()
        GroupRow(tr("Type"), value = p.mimeType)
        RowDivider()
        GroupRow(
            tr("Download"),
            value = if (p.acceptsRanges) tr("Several connections, resumable") else tr("One connection"),
        )
        RowDivider()
        GroupRow(tr("Saved to"), value = folderOf(a.kind))
    }
    if (!p.acceptsRanges) {
        Text(
            tr("This server sends the file in one piece, so a paused download starts over."),
            style = PrismType.footnote, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
        )
    }
    Spacer(Modifier.height(16.dp))
    PillButton(
        text = tr("Download") + if (p.totalBytes > 0) " · ${Format.bytes(p.totalBytes)}" else "",
        onClick = { onDownloadFile(a) }, icon = AceIcons.Download, large = true,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
    )
}

@Composable
private fun Failed(a: Analysis.Failed, onRetry: (String) -> Unit, onUpdateEngine: () -> Unit, onWeb: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(AceIcons.ErrorOutline, null, tint = Prism.colors.red, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(12.dp))
        Text(tr("Couldn't open this link"), style = PrismType.title3, color = Prism.colors.label)
        Spacer(Modifier.height(6.dp))
        Text(Lang.any(a.message), style = PrismType.subhead, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        if (a.details != null) {
            Text(tr("Details: {0}", a.details), style = PrismType.footnote, color = Prism.colors.tertiaryLabel, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
        }
        Text(a.url, style = PrismType.caption, color = Prism.colors.tertiaryLabel, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        val torrent = a.url.startsWith("magnet:") || a.url.startsWith("content:")
        if (!torrent) {
            val link = a.url.startsWith("http", ignoreCase = true)
            BigButton(if (link) tr("Open the page") else tr("Search the web"), AceIcons.Explore, detail = if (link) tr("Press play there and Ace offers to save it") else "") { onWeb(a.url) }
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(tr("Try again"), onClick = { onRetry(a.url) }, icon = AceIcons.Refresh, filled = false)
            if ("Update the video engine" in a.message || "Update it in Settings" in a.message) PillButton(tr("Update engine"), onClick = onUpdateEngine, icon = AceIcons.SystemUpdate)
        }
    }
}

@Composable
private fun PlaylistChoice(info: PlaylistInfo, prefs: Prefs, onDownload: (PlaylistInfo, Boolean) -> Unit) {
    var audio by rememberSaveable(info.title) { mutableIntStateOf(0) }
    // Every item starts picked; tap to leave one out.
    var off by rememberSaveable(info.title) { mutableStateOf(emptyList<Int>()) }
    var showAll by rememberSaveable(info.title) { mutableStateOf(false) }
    val picked = info.entries.indices.filterNot { it in off }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(info.title, style = PrismType.headline, color = Prism.colors.label, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(info.site, tr("{0} items", info.entries.size), tr("{0} picked", picked.size)).joinToString(" · "), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
    }
    var choose by rememberSaveable(info.title) { mutableStateOf(false) }
    if (!choose) {
        TwoChoices(
            video = { onDownload(info, false) }, videoDetail = trn(info.entries.size, "{0} video", "All {0} videos", info.entries.size),
            sound = { onDownload(info, true) }, soundDetail = trn(info.entries.size, "{0} song", "All {0}, as music", info.entries.size),
            soundFirst = prefs.preset == "music" || info.site == "SoundCloud", onMore = { choose = true }, moreText = tr("Choose which ones"),
        )
        return
    }
    SegmentedControl(listOf(tr("Video"), tr("Audio only")), audio, onSelect = { audio = it }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton(tr("Pick all"), onClick = { off = emptyList() }, filled = false)
        PillButton(tr("Pick none"), onClick = { off = info.entries.indices.toList() }, filled = false)
    }
    Spacer(Modifier.height(8.dp))
    val shown = if (showAll) info.entries.size else minOf(info.entries.size, 12)
    GroupCard {
        info.entries.take(shown).forEachIndexed { i, e ->
            val on = i !in off
            Row(
                Modifier.fillMaxWidth().clickable { off = if (on) off + i else off - i }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CheckDot(on)
                Spacer(Modifier.width(12.dp))
                Text("${i + 1}. ${e.title}", style = PrismType.body, color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                e.durationSec.takeIf { it > 0 }?.let { Text(Format.clock(it.toLong()), style = PrismType.footnote, color = Prism.colors.secondaryLabel) }
            }
            if (i < shown - 1) RowDivider(inset = 50.dp)
        }
        if (!showAll && info.entries.size > shown) { RowDivider(); GroupRow(tr("Show all {0}", info.entries.size), onClick = { showAll = true }) }
    }
    Spacer(Modifier.height(16.dp))
    PillButton(
        text = if (picked.size == info.entries.size) tr("Download all {0}", picked.size) else tr("Download {0}", picked.size),
        onClick = { if (picked.isNotEmpty()) onDownload(info.copy(entries = picked.map { info.entries[it] }), audio == 1) },
        icon = AceIcons.Download, large = true,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
    )
    Text(
        if (audio == 1) tr("Each item as {0}.", prefs.audioFormat.uppercase()) else tr("Each item in the best quality up to {0}.", if (prefs.videoQuality > 0) "${prefs.videoQuality}p" else tr("the highest")),
        style = PrismType.footnote, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
    )
}

/** Search results: tap one to pick its quality, or select several and download them together. */
@Composable
private fun SearchChoice(
    a: Analysis.Search, prefs: Prefs,
    onOpen: (String) -> Unit, onSearch: (String, String) -> Unit, onDownload: (PlaylistInfo, Boolean) -> Unit,
    onWeb: (String) -> Unit, onSongs: (String) -> Unit,
) {
    val info = a.info
    var selecting by rememberSaveable(a.url, a.site) { mutableStateOf(false) }
    var picked by rememberSaveable(a.url, a.site) { mutableStateOf(emptyList<Int>()) }
    var audio by rememberSaveable(a.url) { mutableIntStateOf(if (a.site == "soundcloud") 1 else 0) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("“${a.url}”", style = PrismType.headline, color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (info.entries.isEmpty()) tr("{0} results on {1}", 0, info.site ?: "YouTube") else tr("Tap the one you want"), style = PrismType.subhead, color = Prism.colors.secondaryLabel)
    }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton(tr("Songs"), onClick = { onSongs(a.url) }, icon = AceIcons.MusicNote, filled = false)
        PillButton(tr("Web"), onClick = { onWeb(a.url) }, icon = AceIcons.Explore, filled = false)
    }
    SegmentedControl(
        listOf("YouTube", "SoundCloud"), if (a.site == "soundcloud") 1 else 0,
        onSelect = { i -> val site = if (i == 1) "soundcloud" else "youtube"; if (site != a.site) onSearch(a.url, site) },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton(if (selecting) tr("Done") else tr("Select"), onClick = { selecting = !selecting; picked = emptyList() }, icon = AceIcons.Checklist, filled = false)
        if (selecting) PillButton(tr("Pick all"), onClick = { picked = info.entries.indices.toList() }, filled = false)
    }
    Spacer(Modifier.height(8.dp))
    if (info.entries.isEmpty()) {
        Text(tr("Nothing found. Try other words."), style = PrismType.body, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(24.dp))
        return
    }
    GroupCard {
        info.entries.forEachIndexed { i, e ->
            val on = i in picked
            Row(
                Modifier.fillMaxWidth()
                    .clickable { if (selecting) picked = if (on) picked - i else picked + i else onOpen(e.url) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selecting) { CheckDot(on); Spacer(Modifier.width(10.dp)) }
                Box {
                    Thumb(e.thumbnail.ifBlank { null }, null, if (a.site == "soundcloud") Kind.AUDIO else Kind.VIDEO,
                        Modifier.width(if (a.site == "soundcloud") 56.dp else 96.dp).aspectRatio(if (a.site == "soundcloud") 1f else 16f / 9f), corner = 8.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.title, style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(e.uploader.ifBlank { null }, e.durationSec.takeIf { it > 0 }?.let { Format.clock(it.toLong()) }).joinToString(" · "),
                        style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!selecting) Icon(AceIcons.KeyboardArrowRight, null, tint = Prism.colors.tertiaryLabel, modifier = Modifier.size(18.dp))
            }
            if (i < info.entries.lastIndex) RowDivider(inset = 12.dp)
        }
    }
    if (selecting) {
        SegmentedControl(listOf(tr("Video"), tr("Audio only")), audio, onSelect = { audio = it }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        PillButton(
            text = tr("Download {0}", picked.size),
            onClick = { if (picked.isNotEmpty()) onDownload(info.copy(entries = picked.sorted().map { info.entries[it] }), audio == 1) },
            icon = AceIcons.Download, large = true,
            modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        )
        Text(
            if (audio == 1) tr("Each as {0}.", prefs.audioFormat.uppercase()) else tr("Each in the best quality up to {0}.", if (prefs.videoQuality > 0) "${prefs.videoQuality}p" else tr("the highest")),
            style = PrismType.footnote, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun CheckDot(on: Boolean) {
    Box(
        Modifier.size(24.dp).clip(CircleShape)
            .then(if (on) Modifier.background(Prism.colors.accent) else Modifier.border(1.5.dp, Prism.colors.tertiaryLabel, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Icon(AceIcons.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
    }
}

/** A video read from the post's page: pick a size, or keep only the sound. */
@Composable
private fun PageChoice(m: PageMedia, prefs: Prefs, onDownload: (PageMedia, PageVideo, Boolean) -> Unit, onClassic: (String) -> Unit) {
    val choices = remember(m) { PageExtractor.choices(m.videos) }
    var tab by rememberSaveable(m.pageUrl) { mutableIntStateOf(0) }
    val default = PageExtractor.closest(choices, prefs.videoQuality) ?: choices.first()
    var chosenUrl by rememberSaveable(m.pageUrl) { mutableStateOf(default.url) }
    val chosen = choices.firstOrNull { it.url == chosenUrl } ?: default
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(m.thumbnail, null, Kind.VIDEO, Modifier.width(110.dp).aspectRatio(9f / 12f), corner = 10.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = PrismType.headline, color = Prism.colors.label, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(tr("{0} · read from the page", m.site), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
        }
    }
    var more by rememberSaveable(m.pageUrl) { mutableStateOf(false) }
    if (!more) {
        TwoChoices(
            video = { onDownload(m, default, false) }, videoDetail = if (default.height > 0) "${default.height}p" else tr("Original"),
            sound = { onDownload(m, default, true) }, soundDetail = "M4A", soundFirst = prefs.preset == "music", onMore = { more = true },
        )
        return
    }
    SegmentedControl(listOf(tr("Video"), tr("Audio only")), tab, onSelect = { tab = it }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
    if (tab == 0) {
        GroupCard {
            choices.forEachIndexed { i, v ->
                Row(
                    Modifier.fillMaxWidth().clickable { chosenUrl = v.url }.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CheckDot(v.url == chosen.url)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (v.height > 0) "${v.height}p" else tr("Original"), style = PrismType.body.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label)
                        Text(
                            listOfNotNull("MP4", v.width.takeIf { it > 0 && v.height > 0 }?.let { "${it}×${v.height}" }, v.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" }).joinToString(" · "),
                            style = PrismType.footnote, color = Prism.colors.secondaryLabel,
                        )
                    }
                }
                if (i < choices.lastIndex) RowDivider(inset = 52.dp)
            }
        }
    } else {
        GroupCard { GroupRow(tr("Sound only"), value = tr("M4A, same quality as the video")) }
    }
    Spacer(Modifier.height(16.dp))
    PillButton(
        text = tr("Download"), onClick = { onDownload(m, chosen, tab == 1) }, icon = AceIcons.Download, large = true,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
    )
    Text(
        tr("Downloaded in {0} parts at once. Saved to {1}.", prefs.fileConnections, if (prefs.saveTreeUri.isNotEmpty()) Publisher.folderLabel(prefs.saveTreeUri) else folderOf(if (tab == 1) Kind.AUDIO else Kind.VIDEO)),
        style = PrismType.footnote, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
    )
    Text(
        tr("More formats (yt-dlp)"), style = PrismType.subhead, color = Prism.colors.accent, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clickable { onClassic(m.pageUrl) }.padding(10.dp),
    )
}

/** A torrent: every file starts picked; tap to leave one out. */
@Composable
private fun TorrentChoice(info: TorrentInfo, onDownload: (TorrentInfo, List<TorrentFile>) -> Unit) {
    var off by rememberSaveable(info.hash) { mutableStateOf(emptyList<Int>()) }
    var showAll by rememberSaveable(info.hash) { mutableStateOf(false) }
    val picked = info.files.filterNot { it.index in off }
    val size = picked.sumOf { it.size }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(info.name, style = PrismType.headline, color = Prism.colors.label, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(
            listOf(tr("Torrent"), if (info.files.size == 1) tr("1 file") else tr("{0} files", info.files.size), Format.bytes(info.files.sumOf { it.size })).joinToString(" · "),
            style = PrismType.footnote, color = Prism.colors.secondaryLabel,
        )
    }
    if (info.files.size > 1) {
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(tr("Pick all"), onClick = { off = emptyList() }, filled = false)
            PillButton(tr("Pick none"), onClick = { off = info.files.map { it.index } }, filled = false)
        }
        Spacer(Modifier.height(8.dp))
    }
    val shown = if (showAll) info.files.take(500) else info.files.take(12)
    GroupCard {
        shown.forEachIndexed { i, f ->
            val on = f.index !in off
            Row(
                Modifier.fillMaxWidth().clickable { off = if (on) off + f.index else off - f.index }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CheckDot(on)
                Spacer(Modifier.width(12.dp))
                Text(f.name, style = PrismType.body, color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(Format.bytes(f.size), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
            }
            if (i < shown.lastIndex) RowDivider(inset = 50.dp)
        }
        if (!showAll && info.files.size > shown.size) { RowDivider(); GroupRow(tr("Show all {0}", info.files.size), onClick = { showAll = true }) }
    }
    Spacer(Modifier.height(16.dp))
    PillButton(
        text = if (picked.isEmpty()) tr("Pick a file") else tr("Download · {0}", Format.bytes(size)),
        onClick = { onDownload(info, picked) }, icon = AceIcons.Download, large = true,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
    )
    Text(
        tr("Download only what you have the right to. While it downloads, your phone also shares the parts it has, and the others can see your IP address. Sharing stops when the download ends."),
        style = PrismType.footnote, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
    )
}
