package dev.prism.android.ui

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.browser.BrowserController
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.data.Status
import dev.prism.android.engine.Publisher
import dev.prism.android.service.Notifications
import dev.prism.android.ui.components.Banner
import dev.prism.android.ui.components.Tab
import dev.prism.android.ui.components.TabBar
import dev.prism.android.ui.components.TabBarHeight
import dev.prism.android.ui.screens.AnalyzeSheet
import dev.prism.android.ui.screens.BrowserScreen
import dev.prism.android.ui.screens.FullscreenVideo
import dev.prism.android.ui.screens.DownloadsScreen
import dev.prism.android.ui.screens.LibraryActions
import dev.prism.android.ui.screens.LibraryScreen
import dev.prism.android.ui.screens.PlayerScreen
import dev.prism.android.ui.screens.SettingsScreen
import dev.prism.android.ui.theme.Prism
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PrismRoot(vm: MainViewModel, browser: BrowserController, tabRequests: StateFlow<Tab?>, onTabHandled: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(Tab.DOWNLOADS) }
    var playingId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<DownloadTask?>(null) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val analysis by vm.analysis.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val banner by vm.banner.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val request by tabRequests.collectAsStateWithLifecycle()
    val fullscreen by browser.fullscreen.collectAsStateWithLifecycle()
    val playing = playingId?.let { id -> tasks.firstOrNull { it.id == id } }

    // Registered first, so screens' own back handlers (the browser's history, its address bar,
    // a full-screen video) take precedence over these.
    BackHandler(enabled = playingId == null && tab != Tab.DOWNLOADS) { tab = Tab.DOWNLOADS }
    BackHandler(enabled = playingId != null) { playingId = null }

    LaunchedEffect(request) {
        request?.let {
            tab = it
            playingId = null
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

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val id = pendingDeleteId
        pendingDeleteId = null
        if (result.resultCode == Activity.RESULT_OK && id != null) {
            vm.remove(id)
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

    val actions = LibraryActions(
        open = { t -> if (t.kind == Kind.FILE) openWith(context, t) else playingId = t.id },
        openWith = { openWith(context, it) },
        share = { share(context, it) },
        delete = { confirmDelete = it },
        forget = { vm.remove(it.id) },
    )

    var lastBanner by remember { mutableStateOf("") }
    banner?.let { lastBanner = it }

    Box(Modifier.fillMaxSize().background(Prism.colors.background)) {
        val bottom = TabBarHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        when (tab) {
            Tab.DOWNLOADS -> DownloadsScreen(
                vm, bottom,
                onOpenLibrary = { tab = Tab.LIBRARY },
                onOpen = { t -> if (t.status == Status.COMPLETED) actions.open(t) },
                onPaste = { readClipboard(context) },
            )
            Tab.BROWSE -> BrowserScreen(browser, vm, bottom)
            Tab.LIBRARY -> LibraryScreen(vm, bottom, actions)
            Tab.SETTINGS -> SettingsScreen(vm, bottom, onClearBrowsing = {
                browser.clearData { vm.show("Browsing data cleared") }
            })
        }
        TabBar(tab, onSelect = { tab = it }, modifier = Modifier.align(Alignment.BottomCenter), badge = active)
        AnimatedVisibility(
            banner != null,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) { Banner(lastBanner) }
        if (playing != null && playing.contentUri != null) PlayerScreen(playing, onClose = { playingId = null })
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
            onUpdateEngine = {
                vm.closeAnalysis()
                tab = Tab.SETTINGS
                vm.updateEngine()
            },
        )
    }


    val update by vm.update.collectAsStateWithLifecycle()
    val updateProgress by vm.updateProgress.collectAsStateWithLifecycle()
    val whatsNew by vm.whatsNew.collectAsStateWithLifecycle()
    update?.let { r ->
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text("Ace ${r.version} is available") },
            text = {
                Text(
                    (if (r.notes.isNotBlank()) r.notes + "\n\n" else "") +
                        (updateProgress?.let { "Downloading… ${(it * 100).toInt()}%" } ?: "Install this update to keep using Ace. Your downloads and settings stay."),
                )
            },
            confirmButton = { TextButton(enabled = updateProgress == null, onClick = vm::installUpdate) { Text("Update") } },
        )
    }
    whatsNew?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = vm::dismissWhatsNew,
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = { TextButton(onClick = vm::dismissWhatsNew) { Text("OK") } },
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
