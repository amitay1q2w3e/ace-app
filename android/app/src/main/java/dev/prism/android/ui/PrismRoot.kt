package dev.prism.android.ui

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import dev.prism.android.ui.theme.PrismType
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.browser.BrowserController
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.data.Status
import dev.prism.android.engine.Publisher
import dev.prism.android.service.Notifications
import dev.prism.android.tour.Spot
import dev.prism.android.tour.Welcome
import dev.prism.android.ui.components.Banner
import dev.prism.android.ui.components.FirstTimeDialog
import dev.prism.android.ui.components.TourOverlay
import dev.prism.android.ui.components.WhatsNewDialog
import dev.prism.android.ui.components.reducedMotion
import dev.prism.android.ui.components.Tab
import dev.prism.android.ui.components.TabBar
import dev.prism.android.ui.components.TabBarHeight
import dev.prism.android.ui.screens.AnalyzeSheet
import dev.prism.android.ui.screens.BrowserScreen
import dev.prism.android.ui.screens.FullscreenVideo
import dev.prism.android.ui.screens.DownloadsScreen
import dev.prism.android.ui.screens.LibraryActions
import dev.prism.android.ui.screens.LibraryScreen
import dev.prism.android.ui.screens.MiniPlayer
import dev.prism.android.ui.screens.MusicScreen
import dev.prism.android.ui.screens.NowPlayingScreen
import dev.prism.android.ui.screens.VideoPlayerScreen
import dev.prism.android.ui.screens.SettingsScreen
import dev.prism.android.ui.theme.Prism
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val MiniPlayerHeight = 66.dp

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun PrismRoot(
    vm: MainViewModel, browser: BrowserController, tabRequests: StateFlow<Tab?>, onTabHandled: () -> Unit,
    pip: StateFlow<Boolean>, playerRequests: StateFlow<Boolean>, onPlayerHandled: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(Tab.DOWNLOADS) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<DownloadTask?>(null) }
    var confirmDeleteMany by remember { mutableStateOf<List<DownloadTask>>(emptyList()) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val analysis by vm.analysis.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val banner by vm.banner.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val request by tabRequests.collectAsStateWithLifecycle()
    val fullscreen by browser.fullscreen.collectAsStateWithLifecycle()
    val now by vm.nowPlaying.collectAsStateWithLifecycle()
    val inPip by pip.collectAsStateWithLifecycle()
    val openPlayer by playerRequests.collectAsStateWithLifecycle()
    LaunchedEffect(openPlayer) { if (openPlayer) { showPlayer = true; onPlayerHandled() } }
    val watchNow by vm.openPlayer.collectAsStateWithLifecycle()
    LaunchedEffect(watchNow) { if (watchNow) { showPlayer = true; vm.openPlayer.value = false } }
    // The position moves on its own while playing; refresh it for the progress bars.
    LaunchedEffect(now?.isPlaying) {
        while (now?.isPlaying == true) { vm.playback.publish(); kotlinx.coroutines.delay(500) }
    }
    val playerOpen = showPlayer && now != null
    // The mini-player's × fully stops playback (queue cleared, player released), so it stays
    // hidden until the person starts something new or opens the player.
    var miniClosed by rememberSaveable { mutableStateOf(false) }
    val plays by vm.playback.plays.collectAsStateWithLifecycle()
    var seenPlays by rememberSaveable { mutableIntStateOf(plays) }
    LaunchedEffect(plays) { if (plays != seenPlays) { seenPlays = plays; miniClosed = false } }
    LaunchedEffect(showPlayer) { if (showPlayer) miniClosed = false }
    LaunchedEffect(playerOpen, now?.track?.isVideo) { vm.videoOnScreen.value = playerOpen && now?.track?.isVideo == true }

    // Registered first, so screens' own back handlers (the browser's history, its address bar,
    // a full-screen video) take precedence over these.
    BackHandler(enabled = !playerOpen && tab != Tab.DOWNLOADS) { tab = Tab.DOWNLOADS }
    // Leaving a video stops it and its loading at once. Songs, and videos saved on the phone, go on in the mini-player.
    val closeVideo: () -> Unit = { showPlayer = false; vm.playback.stop() }
    BackHandler(enabled = playerOpen) {
        val t = now?.track
        if (t?.isVideo == true && t.uri.startsWith("http")) closeVideo() else showPlayer = false
    }
    val musicLink by vm.musicLink.collectAsStateWithLifecycle()
    LaunchedEffect(musicLink) { if (musicLink != null) { tab = Tab.MUSIC; showPlayer = false } }

    LaunchedEffect(request) {
        request?.let {
            tab = it
            showPlayer = false
            onTabHandled()
        }
    }

    // Ask to show notifications once, when the first download starts (Android 13 and newer).
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var asked by rememberSaveable { mutableStateOf(false) }
    val active = tasks.count { it.status.isActive }
    LaunchedEffect(active > 0) {
        if (active > 0 && !asked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifications.canPost(context)) {
            asked = true
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Closing What's new, the tour or an update window is also a good moment: a notification tells them about the next version.
    val askNotifications: () -> Unit = {
        if (!asked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifications.canPost(context)) {
            asked = true
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val later: () -> Unit = { vm.dismissUpdate(); askNotifications() }

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val id = pendingDeleteId
        pendingDeleteId = null
        if (result.resultCode == Activity.RESULT_OK && id != null) {
            id.split(',').filter { it.isNotEmpty() }.forEach(vm::remove)
            vm.show("Deleted")
        }
    }

    fun deleteFile(t: DownloadTask) {
        val uri = t.contentUri ?: return
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Publisher.delete(context, uri.toUri()) } }
            result.onSuccess { sender ->
                if (sender == null) {
                    vm.remove(t.id)
                    vm.show("Deleted")
                } else {
                    pendingDeleteId = t.id
                    deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                }
            }.onFailure { vm.show("Couldn't delete the file") }
        }
    }

    /** Deletes several files; any Android wants confirmed are confirmed together in one system dialog. */
    fun deleteFiles(list: List<DownloadTask>) {
        scope.launch {
            val ask = mutableListOf<DownloadTask>()
            var done = 0
            withContext(Dispatchers.IO) {
                for (t in list) {
                    val uri = t.contentUri ?: continue
                    runCatching { Publisher.delete(context, uri.toUri()) }
                        .onSuccess { if (it == null) { done++; withContext(Dispatchers.Main) { vm.remove(t.id) } } else ask += t }
                }
            }
            if (ask.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sender = MediaStore.createDeleteRequest(context.contentResolver, ask.mapNotNull { it.contentUri?.toUri() }).intentSender
                pendingDeleteId = ask.joinToString(",") { it.id }
                deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
            if (done > 0) vm.show("Deleted $done")
        }
    }

    val actions = remember(vm, context) { LibraryActions(
        open = { t -> if (t.kind == Kind.FILE) openWith(context, t) else { vm.play(t); showPlayer = true } },
        openWith = { openWith(context, it) },
        share = { share(context, it) },
        delete = { confirmDelete = it },
        forget = { vm.remove(it.id) },
        shareMany = { shareMany(context, it) },
        deleteMany = { confirmDeleteMany = it },
        playMany = { list -> vm.playMany(list); showPlayer = true },
        enqueue = vm::enqueue,
        playNext = vm::playNext,
        playOnline = { t -> vm.playback.play(listOf(t)); showPlayer = true },
    ) }

    var lastBanner by remember { mutableStateOf("") }
    banner?.let { lastBanner = it }

    // In the floating window only the video shows.
    if (inPip && now?.track?.isVideo == true) {
        VideoPlayerScreen(now!!, vm.playback, pip = true, onClose = {})
        return
    }

    Box(Modifier.fillMaxSize().background(Prism.colors.background)) {
        val tabsHeight = TabBarHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // Hidden with its × until the person plays something new or opens the player; also steps aside while typing.
        val keyboard = WindowInsets.isImeVisible
        val mini = now != null && prefs.miniPlayer && !playerOpen && !keyboard && !miniClosed
        val bottom = tabsHeight + if (mini) MiniPlayerHeight else 0.dp
        when (tab) {
            Tab.DOWNLOADS -> DownloadsScreen(
                vm, bottom,
                onOpenLibrary = { tab = Tab.LIBRARY },
                onOpen = { t -> if (t.status == Status.COMPLETED) actions.open(t) },
                onPaste = { readClipboard(context) },
            )
            Tab.BROWSE -> BrowserScreen(browser, vm, bottom)
            Tab.LIBRARY -> LibraryScreen(vm, bottom, actions)
            Tab.MUSIC -> MusicScreen(vm, bottom, onOpenPlayer = { showPlayer = true })
            Tab.SETTINGS -> SettingsScreen(vm, bottom, onClearBrowsing = {
                browser.clearData { vm.show("Browsing data cleared") }
            })
        }
        TabBar(tab, onSelect = { tab = it }, modifier = Modifier.align(Alignment.BottomCenter), badge = active)
        if (mini) MiniPlayer(now!!, vm.playback, onOpen = { showPlayer = true }, onClose = { miniClosed = true; vm.playback.stop() }, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = tabsHeight + 6.dp))
        AnimatedVisibility(
            banner != null,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) { Banner(lastBanner) }
        now?.let { n ->
            if (showPlayer) {
                if (n.track.isVideo) VideoPlayerScreen(n, vm.playback, pip = false, onClose = closeVideo)
                else NowPlayingScreen(n, vm.playback, onClose = { showPlayer = false })
            }
        }
        fullscreen?.let { FullscreenVideo(it, onExit = browser::exitFullscreen) }
    }

    analysis?.let { a ->
        AnalyzeSheet(
            a, prefs,
            onDismiss = vm::closeAnalysis,
            onDownload = vm::download,
            onDownloadFile = vm::downloadFile,
            onRetry = vm::retry,
            onDownloadPlaylist = vm::downloadPlaylist,
            onDownloadPage = vm::downloadPage,
            onDownloadTorrent = vm::downloadTorrent,
            onClassic = vm::analyzeClassic,
            onOpenResult = vm::openResult,
            onSearch = vm::search,
            canGoBack = vm.canGoBackToResults,
            onBack = { vm.backToResults() },
            onUpdateEngine = {
                vm.closeAnalysis()
                tab = Tab.SETTINGS
                vm.updateEngine()
            },
        )
    }


    val update by vm.update.collectAsStateWithLifecycle()
    val updateProgress by vm.updateProgress.collectAsStateWithLifecycle()
    val welcome by vm.welcome.collectAsStateWithLifecycle()
    update?.let { r ->
        AlertDialog(
            onDismissRequest = later,
            title = { Text("Ace ${r.version} is available") },
            text = {
                Text(
                    (if (r.notes.isNotBlank()) r.notes + "\n\n" else "") +
                        (updateProgress?.let { "Downloading… ${(it * 100).toInt()}%" } ?: "Your downloads and settings stay."),
                )
            },
            confirmButton = {
                if (!prefs.funnyUpdate) {
                    TextButton(enabled = updateProgress == null, onClick = vm::installUpdate) { Text("Update") }
                } else {
                    // A joke: the button moves away twice before it gives in.
                    var stage by rememberSaveable(r.version) { mutableIntStateOf(0) }
                    val labels = listOf("✅ I AGREE", "✅ I REALLY AGREE", "✅ FINE, I AGREE 👑")
                    val place = listOf(Alignment.CenterEnd, Alignment.CenterStart, Alignment.Center)[stage]
                    Box(Modifier.fillMaxWidth(), contentAlignment = place) {
                        TextButton(enabled = updateProgress == null, onClick = {
                            if (stage < labels.lastIndex) stage++ else vm.installUpdate()
                        }) { Text(labels[stage]) }
                    }
                }
            },
            dismissButton = {
                if (updateProgress == null) TextButton(onClick = later) { Text("Later") }
            },
        )
    }
    // The start screen: the Ace picture and the credit, for a moment when the app opens.
    var started by rememberSaveable { mutableStateOf(!prefs.startScreen) }
    if (!started) {
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(800); started = true }
        StartScreen(onTap = { started = true })
    }
    // After an install or an update: the first-time question, What's new, or the tour. An update window goes first.
    fun closeWelcome() { Welcome.done(context); vm.welcome.value = null; askNotifications() }
    if (started && update == null && !playerOpen) when (val w = welcome) {
        Welcome.Ask -> FirstTimeDialog(
            onYes = { Welcome.answered(context); vm.welcome.value = Welcome.Guide(Spot.full) },
            onNo = { Welcome.answered(context); vm.welcome.value = Welcome.News },
        )
        Welcome.News -> WhatsNewDialog(
            onShow = { vm.welcome.value = Welcome.Guide(listOf(it), backToNews = true) },
            onTour = { vm.welcome.value = Welcome.Guide(Spot.full) },
            onClose = ::closeWelcome,
        )
        is Welcome.Guide -> TourOverlay(
            w.stops, onTab = { tab = it }, still = reducedMotion(prefs.reduceMotion),
            onEnd = { if (w.backToNews) vm.welcome.value = Welcome.News else closeWelcome() },
        )
        null -> {}
    }

    val report by vm.importReport.collectAsStateWithLifecycle()
    report?.let { r ->
        AlertDialog(
            onDismissRequest = { vm.importReport.value = null },
            title = { Text("Playlists") },
            text = { Text(r, Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { vm.importReport.value = null }) { Text("OK") } },
        )
    }

    if (confirmDeleteMany.isNotEmpty()) {
        val list = confirmDeleteMany
        AlertDialog(
            onDismissRequest = { confirmDeleteMany = emptyList() },
            title = { Text("Delete ${list.size} files?") },
            text = { Text("They are removed from your phone. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = { confirmDeleteMany = emptyList(); deleteFiles(list) }) { Text("Delete", color = Prism.colors.red) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteMany = emptyList() }) { Text("Cancel") } },
        )
    }

    confirmDelete?.let { t ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete “${(t.savedName ?: t.title).substringBeforeLast('.')}”?") },
            text = { Text("The file is removed from your phone. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    deleteFile(t)
                }) { Text("Delete", color = Prism.colors.red) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

private fun shareMany(context: Context, list: List<DownloadTask>) {
    val uris = ArrayList(list.mapNotNull { it.contentUri?.toUri() })
    if (uris.isEmpty()) return
    val type = list.mapNotNull { it.mimeType?.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" } ?: "*/*"
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

private fun readClipboard(context: Context): String? = runCatching {
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}.getOrNull()

private fun openWith(context: Context, t: DownloadTask) {
    val uri = t.contentUri ?: return
    val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri.toUri(), t.mimeType ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(view, "Open with")) }
}

private fun share(context: Context, t: DownloadTask) {
    val uri = t.contentUri ?: return
    val send = Intent(Intent.ACTION_SEND).setType(t.mimeType ?: "*/*").putExtra(Intent.EXTRA_STREAM, uri.toUri()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

@Composable
private fun StartScreen(onTap: () -> Unit) {
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxSize()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color(0xFF3BA6EC), androidx.compose.ui.graphics.Color(0xFF7FD8E6))))
            .clickable(onClick = onTap),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        dev.prism.android.ui.components.AceLogo(Modifier.size(180.dp))
        androidx.compose.foundation.layout.Spacer(Modifier.height(22.dp))
        Text("Ace", style = PrismType.largeTitle, color = androidx.compose.ui.graphics.Color.White)
        Text("Fast file downloader", style = PrismType.subhead, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f))
        androidx.compose.foundation.layout.Spacer(Modifier.height(48.dp))
        Text("Made with Claude Code", style = PrismType.footnote, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
    }
}
