package dev.prism.android.ui.screens

import dev.prism.android.tour.Spot
import dev.prism.android.tour.Welcome
import dev.prism.android.tour.spot
import dev.prism.android.ui.icons.AceIcons
import androidx.compose.material3.OutlinedTextField
import android.content.Intent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.core.graphics.drawable.toBitmap
import dev.prism.android.appicon.AppIcon
import dev.prism.android.appicon.AppIcons
import dev.prism.android.ui.components.PillButton
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.BuildConfig
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.GroupCard
import dev.prism.android.ui.components.GroupRow
import dev.prism.android.ui.components.LargeTitleHeader
import dev.prism.android.ui.components.PrismSwitch
import dev.prism.android.ui.components.RowDivider
import dev.prism.android.ui.components.SectionFooter
import dev.prism.android.ui.components.SectionHeader
import dev.prism.android.ui.components.SegmentedControl
import dev.prism.android.ui.components.Stepper
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import dev.prism.android.ui.components.AceLogo
import dev.prism.android.ui.theme.Brand
import dev.prism.android.data.Kind
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import dev.prism.android.engine.Publisher
import dev.prism.android.feedback.Feedback

private const val FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

private val QUALITIES = listOf(0 to "Best available", 2160 to "2160p (4K)", 1440 to "1440p", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p")

@Composable
fun SettingsScreen(vm: MainViewModel, bottomPadding: Dp, onClearBrowsing: () -> Unit) {
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val version by vm.engineVersion.collectAsStateWithLifecycle()
    var goBackTo by remember { mutableStateOf<dev.prism.android.update.Updater.Previous?>(null) }
    val busy by vm.engineBusy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var qualityMenu by remember { mutableStateOf(false) }
    var licenses by remember { mutableStateOf(false) }
    var noEmailApp by remember { mutableStateOf(false) }
    val pickMusicFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, FLAGS) }
            vm.updatePrefs { it.copy(musicTreeUri = uri.toString()) }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, FLAGS) }
            vm.updatePrefs { it.copy(saveTreeUri = uri.toString()) }
        }
    }
    LaunchedEffect(Unit) { vm.loadEngineVersion() }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).verticalScroll(rememberScrollState()).padding(bottom = bottomPadding + 28.dp)) {
        LargeTitleHeader("Settings")

        SectionHeader("Downloads")
        GroupCard {
            Box {
                var presetMenu by remember { mutableStateOf(false) }
                GroupRow(
                    "Download preset", icon = AceIcons.Bolt, iconColor = Brand.amber,
                    value = dev.prism.android.engine.MediaOptions.presetName(prefs.preset), chevron = true, onClick = { presetMenu = true },
                )
                DropdownMenu(presetMenu, onDismissRequest = { presetMenu = false }) {
                    dev.prism.android.engine.MediaOptions.PRESETS.forEach { id ->
                        DropdownMenuItem(
                            text = { Text(dev.prism.android.engine.MediaOptions.presetName(id)) },
                            onClick = { presetMenu = false; vm.updatePrefs { it.copy(preset = id) } },
                        )
                    }
                }
            }
            RowDivider(inset = 59.dp)
            val allTasks by vm.tasks.collectAsStateWithLifecycle()
            val done = allTasks.filter { it.status == dev.prism.android.data.Status.COMPLETED && it.savedSize > 0 }
            GroupRow(
                "Space used by downloads", icon = AceIcons.Folder, iconColor = Brand.gray,
                value = "${dev.prism.android.ui.Format.bytes(done.sumOf { it.savedSize })} · ${done.size} file${if (done.size == 1) "" else "s"}",
            )
        }
        SectionFooter("A preset picks the first choice when you open a link, and is used for links added in a batch. Only qualities the site really has are offered.")

        SectionHeader("Video")
        GroupCard {
            GroupRow("Watch while it downloads", icon = AceIcons.PlayArrow, iconColor = Brand.violet) {
                PrismSwitch(prefs.watchWhileSaving) { on -> vm.updatePrefs { it.copy(watchWhileSaving = on) } }
            }
            RowDivider(inset = 59.dp)
            Box {
                GroupRow(
                    "Preferred quality", icon = AceIcons.HighQuality, iconColor = Brand.violet,
                    value = QUALITIES.firstOrNull { it.first == prefs.videoQuality }?.second ?: "${prefs.videoQuality}p",
                    chevron = true, onClick = { qualityMenu = true },
                )
                DropdownMenu(qualityMenu, onDismissRequest = { qualityMenu = false }) {
                    QUALITIES.forEach { (h, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { qualityMenu = false; vm.updatePrefs { it.copy(videoQuality = h) } })
                    }
                }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Most compatible (H.264)", icon = AceIcons.Movie, iconColor = Brand.orange) {
                PrismSwitch(prefs.preferH264) { on -> vm.updatePrefs { it.copy(preferH264 = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Audio format", icon = AceIcons.MusicNote, iconColor = Brand.pink) {
                Box(Modifier.size(width = 132.dp, height = 34.dp)) {
                    SegmentedControl(listOf("MP3", "M4A"), if (prefs.audioFormat == "m4a") 1 else 0, onSelect = { i ->
                        vm.updatePrefs { it.copy(audioFormat = if (i == 1) "m4a" else "mp3") }
                    })
                }
            }
        }
        SectionFooter("H.264 plays on every phone and TV. Turn it off for smaller VP9 or AV1 files.")

        SectionHeader("Downloads")
        GroupCard {
            GroupRow("At the same time", icon = AceIcons.Download, iconColor = Prism.colors.accent, value = "${prefs.maxParallel}  ") {
                Stepper(prefs.maxParallel, 1..4) { n -> vm.updatePrefs { it.copy(maxParallel = n) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Connections per file", icon = AceIcons.Lan, iconColor = Brand.purple, value = "${prefs.fileConnections}  ") {
                Stepper(prefs.fileConnections, 1..16) { n -> vm.updatePrefs { it.copy(fileConnections = n) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Stream fragments", icon = AceIcons.Bolt, iconColor = Brand.amber, value = "${prefs.streamFragments}  ") {
                Stepper(prefs.streamFragments, 1..16) { n -> vm.updatePrefs { it.copy(streamFragments = n) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Wi-Fi only", icon = AceIcons.Wifi, iconColor = Brand.sky) {
                PrismSwitch(prefs.wifiOnly) { on -> vm.updatePrefs { it.copy(wifiOnly = on) } }
            }
        }
        SectionFooter("More connections help on servers that slow down each one. Downloads pause on mobile data with Wi-Fi only on, and continue on Wi-Fi.")

        SectionHeader("Instagram, TikTok, Facebook, X")
        GroupCard {
            GroupRow("Read the video from the page", icon = AceIcons.Bolt, iconColor = Brand.orange) {
                PrismSwitch(prefs.pageFirst) { on -> vm.updatePrefs { it.copy(pageFirst = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("If that fails, try yt-dlp", icon = AceIcons.Refresh, iconColor = Brand.violet) {
                PrismSwitch(prefs.ytdlpFallback) { on -> vm.updatePrefs { it.copy(ytdlpFallback = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Wait for the page", icon = AceIcons.Info, iconColor = Brand.gray) {
                Box(Modifier.size(width = 186.dp, height = 34.dp)) {
                    val steps = listOf(15, 25, 40)
                    SegmentedControl(steps.map { "$it s" }, steps.indexOf(prefs.pageTimeoutSec).coerceAtLeast(1), onSelect = { i ->
                        vm.updatePrefs { it.copy(pageTimeoutSec = steps[i]) }
                    })
                }
            }
        }
        SectionFooter("Ace opens the post in a hidden browser, finds the video the page shows, and downloads it in parts (Connections per file). Nothing is signed in: only public posts.")

        SectionHeader("Search")
        GroupCard {
            GroupRow("Search from the link bar", icon = AceIcons.Search, iconColor = Brand.sky) {
                PrismSwitch(prefs.search) { on -> vm.updatePrefs { it.copy(search = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Search on", icon = AceIcons.Explore, iconColor = Brand.gray) {
                Box(Modifier.size(width = 206.dp, height = 34.dp)) {
                    SegmentedControl(listOf("YouTube", "SoundCloud"), if (prefs.searchSite == "soundcloud") 1 else 0, onSelect = { i ->
                        vm.updatePrefs { it.copy(searchSite = if (i == 1) "soundcloud" else "youtube") }
                    })
                }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Results", icon = AceIcons.Sort, iconColor = Brand.gray) {
                Box(Modifier.size(width = 186.dp, height = 34.dp)) {
                    val steps = listOf(10, 20, 40)
                    SegmentedControl(steps.map { "$it" }, steps.indexOf(prefs.searchResults).coerceAtLeast(0), onSelect = { i ->
                        vm.updatePrefs { it.copy(searchResults = steps[i]) }
                    })
                }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Online suggestions", icon = AceIcons.Search, iconColor = Brand.sky) {
                PrismSwitch(prefs.onlineSuggestions) { on -> vm.updatePrefs { it.copy(onlineSuggestions = on) } }
            }
            RowDivider(inset = 59.dp)
            val ctx = androidx.compose.ui.platform.LocalContext.current
            GroupRow("Clear search history", icon = AceIcons.History, iconColor = Brand.gray, onClick = {
                dev.prism.android.data.RecentSearches.clear(ctx)
                vm.show("Search history cleared")
            })
            RowDivider(inset = 59.dp)
            GroupRow("Clear pages visited", icon = AceIcons.History, iconColor = Brand.gray, onClick = {
                dev.prism.android.data.VisitedPages.clear(ctx)
                vm.show("Pages visited cleared")
            })
        }
        SectionFooter("Type words instead of a link to find videos or songs. Tap a result to pick its quality. Search history and pages visited stay on this phone. With online suggestions on, the letters you type go to the search service (DuckDuckGo in Browse, YouTube in the link bar, YouTube Music in Get music); Library and My Music suggestions never leave the phone.")

        SectionHeader("WhatsApp Status")
        GroupCard {
            GroupRow("Show Status saver in Library", icon = AceIcons.PhotoLibrary, iconColor = Brand.deepTeal) {
                PrismSwitch(prefs.statusSaver) { on -> vm.updatePrefs { it.copy(statusSaver = on) } }
            }
            if (prefs.statusTreeUri.isNotEmpty()) {
                RowDivider(inset = 59.dp)
                GroupRow("Forget the status folder", icon = AceIcons.Refresh, iconColor = Brand.gray, titleColor = Prism.colors.accent, onClick = {
                    runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(prefs.statusTreeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    vm.updatePrefs { it.copy(statusTreeUri = "") }
                })
            }
        }
        SectionFooter("Statuses stay on your phone. Ace only reads the folder you open and copies what you pick.")

        SectionHeader("Files")
        GroupCard {
            GroupRow("Add title and artist", icon = AceIcons.Label, iconColor = Brand.gray) {
                PrismSwitch(prefs.embedMetadata) { on -> vm.updatePrefs { it.copy(embedMetadata = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow(
                "Save to", icon = AceIcons.Folder, iconColor = Brand.amber, chevron = true,
                subtitle = if (prefs.saveTreeUri.isNotEmpty()) Publisher.folderLabel(prefs.saveTreeUri)
                else listOf(Kind.VIDEO, Kind.AUDIO, Kind.FILE).joinToString(" · ") { folderOf(it) },
                onClick = { runCatching { pickFolder.launch(null) } },
            )
            if (prefs.saveTreeUri.isNotEmpty()) {
                RowDivider(inset = 59.dp)
                GroupRow("Use the usual folders", icon = AceIcons.Refresh, iconColor = Brand.gray, titleColor = Prism.colors.accent, onClick = {
                    runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(prefs.saveTreeUri), FLAGS) }
                    vm.updatePrefs { it.copy(saveTreeUri = "") }
                })
            }
        }
        SectionFooter("Pick any folder, also on an SD card. The usual folders show up in your gallery and music apps by themselves.")

        SectionHeader("Get music")
        GroupCard {
            GroupRow("Cover inside each song", icon = AceIcons.PhotoLibrary, iconColor = Brand.pink) {
                PrismSwitch(prefs.embedCover) { on -> vm.updatePrefs { it.copy(embedCover = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Name files “Artist - Title”", icon = AceIcons.Label, iconColor = Brand.gray) {
                PrismSwitch(prefs.musicNames) { on -> vm.updatePrefs { it.copy(musicNames = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow(
                "Songs save to", icon = AceIcons.Folder, iconColor = Brand.amber, chevron = true,
                subtitle = when {
                    prefs.musicTreeUri.isNotEmpty() -> Publisher.folderLabel(prefs.musicTreeUri)
                    prefs.saveTreeUri.isNotEmpty() -> Publisher.folderLabel(prefs.saveTreeUri)
                    else -> folderOf(Kind.AUDIO)
                },
                onClick = { runCatching { pickMusicFolder.launch(null) } },
            )
            if (prefs.musicTreeUri.isNotEmpty()) {
                RowDivider(inset = 59.dp)
                GroupRow("Save songs with other files", icon = AceIcons.Refresh, iconColor = Brand.gray, titleColor = Prism.colors.accent, onClick = {
                    runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(prefs.musicTreeUri), FLAGS) }
                    vm.updatePrefs { it.copy(musicTreeUri = "") }
                })
            }
        }
        SectionFooter("Music tab › Get music finds songs, albums, artists and playlists on YouTube Music. Title, artist, album, track number and cover are written into every file.")

        SectionHeader("Skip talking and sponsors")
        Column(Modifier.spot(Spot.SPONSOR)) {
            val modes = listOf("off", "music", "all")
            SegmentedControl(
                listOf("Off", "Music", "Music and videos"), modes.indexOf(prefs.sponsorBlock).coerceAtLeast(0),
                onSelect = { i -> vm.updatePrefs { it.copy(sponsorBlock = modes[i]) } }, modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        SectionFooter("For what you save from YouTube. Talking, sponsors and other parts that aren't the song are cut out, as marked by the SponsorBlock community (sponsor.ajay.app). Ace never sends it the full video ID.")

        SectionHeader("Playback")
        GroupCard {
            GroupRow("Keep playing in the background", icon = AceIcons.MusicNote, iconColor = Brand.pink) {
                PrismSwitch(prefs.backgroundAudio) { on -> vm.updatePrefs { it.copy(backgroundAudio = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Floating video window", icon = AceIcons.Movie, iconColor = Brand.orange) {
                PrismSwitch(prefs.pipVideo) { on -> vm.updatePrefs { it.copy(pipVideo = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Mini-player above the tabs", icon = AceIcons.Bolt, iconColor = Brand.violet) {
                PrismSwitch(prefs.miniPlayer) { on -> vm.updatePrefs { it.copy(miniPlayer = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Continue where I stopped", icon = AceIcons.Refresh, iconColor = Brand.sky) {
                PrismSwitch(prefs.resumePlayback) { on -> vm.updatePrefs { it.copy(resumePlayback = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Skip silence", icon = AceIcons.Label, iconColor = Brand.gray) {
                PrismSwitch(prefs.skipSilence) { on -> vm.updatePrefs { it.copy(skipSilence = on) } }
            }
            val ctxEq = androidx.compose.ui.platform.LocalContext.current
            val eqNames = remember { dev.prism.android.playback.Sound.presets(ctxEq) }
            if (eqNames.isNotEmpty()) {
                RowDivider(inset = 59.dp)
                Box {
                    var eqMenu by remember { mutableStateOf(false) }
                    GroupRow(
                        "Equalizer", icon = AceIcons.MusicNote, iconColor = Brand.violet,
                        value = eqNames.getOrNull(prefs.eqPreset) ?: "Off", chevron = true, onClick = { eqMenu = true },
                    )
                    DropdownMenu(eqMenu, onDismissRequest = { eqMenu = false }) {
                        DropdownMenuItem(text = { Text("Off") }, onClick = { eqMenu = false; vm.updatePrefs { it.copy(eqPreset = -1) } })
                        eqNames.forEachIndexed { i, name ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { eqMenu = false; vm.updatePrefs { it.copy(eqPreset = i) } })
                        }
                    }
                }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Bass boost", icon = AceIcons.Bolt, iconColor = Brand.pink) {
                Box(Modifier.size(width = 186.dp, height = 34.dp)) {
                    val steps = listOf(0, 400, 800)
                    SegmentedControl(listOf("Off", "Some", "More"), steps.indexOf(prefs.bassBoost).coerceAtLeast(0), onSelect = { i ->
                        vm.updatePrefs { it.copy(bassBoost = steps[i]) }
                    })
                }
            }
        }
        SectionFooter("Music keeps playing with the screen off or in other apps; control it from the notification. A playing video shrinks into a small window when you leave Ace. The equalizer and bass boost use the phone's own sound effects and change only Ace's sound.")

        SectionHeader("Subtitles")
        GroupCard {
            GroupRow("Add subtitles to videos", icon = AceIcons.Label, iconColor = Brand.deepTeal) {
                PrismSwitch(prefs.subtitles) { on -> vm.updatePrefs { it.copy(subtitles = on) } }
            }
            if (prefs.subtitles) {
                RowDivider(inset = 59.dp)
                var lang by remember(prefs.subLang) { mutableStateOf(prefs.subLang) }
                OutlinedTextField(
                    value = lang, onValueChange = { lang = it.take(40) }, singleLine = true,
                    label = { Text("Languages, e.g. en or en,he") },
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    trailingIcon = { if (lang != prefs.subLang) TextButton(onClick = { vm.updatePrefs { it.copy(subLang = lang) } }) { Text("Save") } },
                )
            }
        }
        SectionFooter("Subtitles are saved inside the video, so they play offline. If the site has none written by people, automatic ones are used.")

        SectionHeader("Privacy & look")
        GroupCard {
            GroupRow("Offer copied links", icon = AceIcons.ContentPaste, iconColor = Brand.deepTeal) {
                PrismSwitch(prefs.clipboardDetect) { on -> vm.updatePrefs { it.copy(clipboardDetect = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Block ads and pop-ups", icon = AceIcons.Lock, iconColor = Brand.deepTeal) {
                PrismSwitch(prefs.blockAds) { on -> vm.updatePrefs { it.copy(blockAds = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Reduce motion", icon = AceIcons.Bolt, iconColor = Brand.gray) {
                PrismSwitch(prefs.reduceMotion) { on -> vm.updatePrefs { it.copy(reduceMotion = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Clear browsing data", icon = AceIcons.DeleteSweep, iconColor = Brand.pink, onClick = onClearBrowsing)
            RowDivider(inset = 59.dp)
            GroupRow("Appearance", icon = AceIcons.DarkMode, iconColor = Brand.purple) {
                Box(Modifier.size(width = 186.dp, height = 34.dp)) {
                    val idx = when (prefs.theme) { "light" -> 1; "dark" -> 2; else -> 0 }
                    SegmentedControl(listOf("Auto", "Light", "Dark"), idx, onSelect = { i ->
                        vm.updatePrefs { it.copy(theme = listOf("system", "light", "dark")[i]) }
                    })
                }
            }
        }
        SectionFooter("Ace looks at the clipboard only while it is open, and only offers the link: nothing downloads until you tap. Clearing browsing data signs you out of sites in the Browse tab.")

        SectionHeader("App icon")
        GroupCard { AppIconPicker(onMessage = vm::show) }
        SectionFooter("Pick any icon; it stays until you pick another. Some home screens take a moment to change, or remove the Ace shortcut you placed: add it again from the app list.")

        SectionHeader("App")
        GroupCard {
            Column(Modifier.spot(Spot.SETTINGS_TOUR)) {
                GroupRow("Take the tour", icon = AceIcons.Star, iconColor = Brand.violet, chevron = true, onClick = { vm.welcome.value = Welcome.Guide(Spot.full) })
                RowDivider(inset = 59.dp)
                GroupRow("What's new", icon = AceIcons.Info, iconColor = Brand.sky, chevron = true, onClick = { vm.welcome.value = Welcome.News })
            }
            RowDivider(inset = 59.dp)
            GroupRow("Ace", icon = AceIcons.Info, iconColor = Brand.gray, value = dev.prism.android.update.Updater.current())
            RowDivider(inset = 59.dp)
            GroupRow("Check for updates", icon = AceIcons.SystemUpdate, iconColor = Prism.colors.accent,
                titleColor = Prism.colors.accent, onClick = { vm.checkForUpdate() })
            RowDivider(inset = 59.dp)
            GroupRow("Playful update button", icon = AceIcons.Star, iconColor = Brand.amber) {
                PrismSwitch(prefs.funnyUpdate) { on -> vm.updatePrefs { it.copy(funnyUpdate = on) } }
            }
            RowDivider(inset = 59.dp)
            GroupRow("Start screen", icon = AceIcons.PhotoLibrary, iconColor = Brand.sky) {
                PrismSwitch(prefs.startScreen) { on -> vm.updatePrefs { it.copy(startScreen = on) } }
            }
        }
        SectionFooter("Ace looks for a new version when you open it, and you choose when to install it. Updating keeps your downloads and settings.")

        SectionHeader("Video engine")
        GroupCard {
            GroupRow("yt-dlp", icon = AceIcons.Info, iconColor = Brand.gray, value = version ?: "…")
            RowDivider(inset = 59.dp)
            GroupRow(
                if (busy) "Updating…" else "Update video engine", icon = AceIcons.SystemUpdate, iconColor = Prism.colors.accent,
                titleColor = if (busy) Prism.colors.secondaryLabel else Prism.colors.accent,
                onClick = if (busy) null else vm::updateEngine,
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Prism.colors.accent)
            }
        }
        SectionFooter("Sites change often. If a link stops working, update the engine. It downloads the newest yt-dlp from its official GitHub releases. Ace also updates it by itself when a download is blocked, and retries as other YouTube apps.")

        SectionHeader("YouTube token (advanced)")
        GroupCard {
            var token by remember(prefs.youtubePoToken) { mutableStateOf(prefs.youtubePoToken) }
            OutlinedTextField(
                value = token,
                onValueChange = { token = it.trim().take(500) },
                placeholder = { Text("PO token (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                trailingIcon = {
                    if (token != prefs.youtubePoToken) TextButton(onClick = { vm.updatePrefs { it.copy(youtubePoToken = token) } }) { Text("Save") }
                },
            )
        }
        SectionFooter("Only if YouTube keeps asking to confirm you're not a bot. Paste a PO token (\"web.gvs+TOKEN\" or just the token). It stays on this phone.")

        SectionHeader("Background")
        GroupCard {
            GroupRow(
                "Battery optimisation", icon = AceIcons.BatteryChargingFull, iconColor = Brand.deepTeal, chevron = true,
                onClick = { runCatching { context.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } },
            )
        }
        SectionFooter("Some phones stop apps in the background. If long downloads pause by themselves, let Ace run without battery limits.")

        SectionHeader("About")
        GroupCard {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                AceLogo(Modifier.size(58.dp))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Ace", style = PrismType.title3, color = Prism.colors.label)
                    Text("Download at lightning speed", style = PrismType.subhead, color = Prism.colors.secondaryLabel)
                    Text("Made with Claude Code", style = PrismType.footnote, color = Prism.colors.tertiaryLabel)
                }
            }
            RowDivider()
            GroupRow("Version", value = BuildConfig.VERSION_NAME)
            RowDivider()
            GroupRow(
                "Report a bug / Suggest improvement", icon = AceIcons.ErrorOutline, iconColor = Brand.amber,
                subtitle = "Opens your email app with the details filled in", chevron = true,
                onClick = { if (!Feedback.open(context)) noEmailApp = true },
            )
            RowDivider()
            val older by vm.older.collectAsStateWithLifecycle()
            older.forEach { p ->
                GroupRow("Go back to ${p.version}", chevron = true, onClick = { goBackTo = p })
                RowDivider()
            }
            GroupRow("Open-source licences", chevron = true, onClick = { licenses = true })
            RowDivider()
            GroupRow("Fair use", icon = null, subtitle = "Download only what you have the right to. Respect each site's terms.", onClick = null)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Ace was inspired by Prism for desktop by FortoGraphy (MIT). It shares no code with it.",
            style = PrismType.footnote, color = Prism.colors.tertiaryLabel, modifier = Modifier.padding(horizontal = 36.dp),
        )
    }

    goBackTo?.let { p ->
        var saved by remember { mutableStateOf<String?>(null) }
        var saving by remember { mutableStateOf(false) }
        val context = androidx.compose.ui.platform.LocalContext.current
        AlertDialog(
            onDismissRequest = { goBackTo = null },
            title = { Text("Go back to ${p.version}") },
            text = {
                Column {
                    Text(
                        "Android doesn't let an older version install over a newer one, so going back takes three steps:\n\n" +
                            "1. Save the older version to Downloads.\n" +
                            "2. Uninstall Ace.\n" +
                            "3. Open Downloads, tap the saved file and install it.\n\n" +
                            "Downloads and music you saved stay on the phone. Ace's settings and its app data are removed when Ace is uninstalled.",
                    )
                    saved?.let { Text("Saved as $it. Now uninstall Ace.", modifier = Modifier.padding(top = 10.dp)) }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    saving = true
                    vm.savePrevious(p) { name -> saving = false; saved = name }
                }) { Text(if (saving) "Saving…" else "Save to Downloads") }
            },
            dismissButton = {
                TextButton(enabled = saved != null, onClick = {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_DELETE, android.net.Uri.parse("package:${context.packageName}")))
                }) { Text("Uninstall Ace") }
            },
        )
    }

    if (noEmailApp) {
        AlertDialog(
            onDismissRequest = { noEmailApp = false },
            confirmButton = { TextButton(onClick = { noEmailApp = false }) { Text("OK") } },
            title = { Text("No email app found") },
            text = { Text("Install or set up an email app, then try again. Nothing was sent.") },
        )
    }

    if (licenses) {
        AlertDialog(
            onDismissRequest = { licenses = false },
            confirmButton = { TextButton(onClick = { licenses = false }) { Text("Done") } },
            title = { Text("Open-source licences") },
            text = {
                Text(
                    "Ace for Android is free software under the GNU GPL v3.\n\n" +
                        "• youtubedl-android: GPL-3.0\n• yt-dlp: Unlicense\n• Python: PSF License\n• FFmpeg (with x264, x265): GPL\n" +
                        "• LAME, GnuTLS: LGPL\n• OpenSSL: Apache-2.0\n• mutagen: GPL-2.0+\n• pycryptodomex: BSD\n" +
                        "• QuickJS: MIT\n• AndroidX, Jetpack Compose, Media3: Apache-2.0\n• Coil, OkHttp: Apache-2.0\n" +
                        "• Kotlin, kotlinx: Apache-2.0\n• Jackson, Apache Commons: Apache-2.0\n• librqbit (torrents): Apache-2.0; its Rust libraries: MIT, Apache-2.0, BSD, ISC, Zlib, MPL-2.0\n• SponsorBlock data: CC BY-NC-SA 4.0 (sponsor.ajay.app)",
                    style = PrismType.subhead,
                )
            },
        )
    }
}

@Composable
private fun AppIconPicker(onMessage: (String) -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableStateOf(0) }
    val chosen = remember(tick) { AppIcons.chosen(context) }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for (icon in AppIcon.entries) {
            IconTile(icon, selected = icon == chosen) {
                if (icon != chosen) { AppIcons.choose(context, icon); tick++; onMessage("Icon changed") }
            }
        }
    }
}

@Composable
private fun IconTile(icon: AppIcon, selected: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap = remember(icon) {
        runCatching {
            // An adaptive icon draws its full 108 dp layers; the launcher shows the middle 72.
            val full = androidx.core.content.ContextCompat.getDrawable(context, icon.res)!!.toBitmap(216, 216)
            android.graphics.Bitmap.createBitmap(full, 36, 36, 144, 144).asImageBitmap()
        }.getOrNull()
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(62.dp).clip(RoundedCornerShape(16.dp))
                .border(if (selected) 3.dp else 0.dp, if (selected) Prism.colors.accent else Color.Transparent, RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
        ) {
            bitmap?.let { androidx.compose.foundation.Image(it, icon.label, modifier = Modifier.fillMaxSize().padding(if (selected) 3.dp else 0.dp).clip(RoundedCornerShape(13.dp))) }
        }
        Text(icon.label, style = PrismType.caption, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(top = 4.dp))
    }
}
