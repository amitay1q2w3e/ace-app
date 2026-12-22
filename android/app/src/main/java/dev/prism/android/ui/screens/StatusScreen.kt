package dev.prism.android.ui.screens

import dev.prism.android.lang.tr
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.prism.android.status.StatusItem
import dev.prism.android.status.StatusSaver
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.CircleIconButton
import dev.prism.android.ui.components.PillButton
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val READ = Intent.FLAG_GRANT_READ_URI_PERMISSION

/** WhatsApp statuses you have watched: pick some and save them before they disappear (about a day). */
@Composable
fun StatusScreen(vm: MainViewModel, bottomPadding: Dp, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf(emptySet<Uri>()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, READ) }
            vm.updatePrefs { it.copy(statusTreeUri = uri.toString()) }
            if (!StatusSaver.looksRight(uri)) vm.show(tr("That isn't WhatsApp's .Statuses folder; showing it anyway"))
            refresh++
        }
    }
    // null while loading; a failure (folder gone, permission taken back) shows the open button again.
    val items by produceState<Result<List<StatusItem>>?>(null, prefs.statusTreeUri, refresh) {
        value = null
        value = if (prefs.statusTreeUri.isEmpty()) Result.success(emptyList())
        else withContext(Dispatchers.IO) { runCatching { StatusSaver.list(context, prefs.statusTreeUri) } }
    }
    val list = items?.getOrNull().orEmpty()
    val needsFolder = prefs.statusTreeUri.isEmpty() || items?.isFailure == true

    Box(Modifier.fillMaxSize().background(Prism.colors.background)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(108.dp),
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomPadding + 96.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircleIconButton(AceIcons.ArrowBackIosNew, tr("Back"), onClick = onClose, background = Color.Transparent, size = 40.dp)
                    Text(tr("WhatsApp Status"), style = PrismType.title2, color = Prism.colors.label, modifier = Modifier.weight(1f))
                    if (!needsFolder) CircleIconButton(AceIcons.Refresh, tr("Refresh"), onClick = { refresh++ }, background = Color.Transparent, size = 40.dp)
                }
            }
            when {
                needsFolder -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(AceIcons.PhotoLibrary, null, tint = Prism.colors.accent, modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(14.dp))
                        Text(
                            tr("Watch the statuses in WhatsApp first. Then open WhatsApp's status folder once, and tap “Use this folder”."),
                            style = PrismType.subhead, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(18.dp))
                        PillButton(tr("Open the status folder"), onClick = { runCatching { pick.launch(StatusSaver.initialUri()) } }, icon = AceIcons.Folder, large = true)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "WhatsApp Business", style = PrismType.subhead, color = Prism.colors.accent,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { runCatching { pick.launch(StatusSaver.initialUri(business = true)) } }.padding(8.dp),
                        )
                    }
                }
                items == null -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Prism.colors.accent) }
                }
                list.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        tr("No statuses right now. Watch some in WhatsApp, then come back and refresh."),
                        style = PrismType.subhead, color = Prism.colors.secondaryLabel, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(28.dp),
                    )
                }
                else -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)) {
                            Text(tr("{0} statuses · {1} picked", list.size, picked.size), style = PrismType.footnote, color = Prism.colors.secondaryLabel, modifier = Modifier.weight(1f))
                            Text(
                                if (picked.size == list.size) tr("Pick none") else tr("Pick all"), style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.accent,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { picked = if (picked.size == list.size) emptySet() else list.map { it.uri }.toSet() }.padding(8.dp),
                            )
                        }
                    }
                    items(list, key = { it.uri.toString() }) { s ->
                        val on = s.uri in picked
                        Box(Modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(10.dp)).clickable { picked = if (on) picked - s.uri else picked + s.uri }) {
                            StatusThumb(s)
                            if (s.isVideo) Icon(AceIcons.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(34.dp))
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(RoundedCornerShape(50))
                                    .background(if (on) Prism.colors.accent else Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center,
                            ) { if (on) Icon(AceIcons.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                        }
                    }
                }
            }
        }
        if (picked.isNotEmpty()) {
            PillButton(
                tr("Save {0}", picked.size), onClick = {
                    vm.saveStatuses(list.filter { it.uri in picked })
                    picked = emptySet()
                }, icon = AceIcons.Download, large = true,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = bottomPadding + 12.dp).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun StatusThumb(s: StatusItem) {
    val context = LocalContext.current
    Box(Modifier.fillMaxSize().background(Prism.colors.card)) {
        if (s.isVideo) {
            val frame by produceState<ImageBitmap?>(null, s.uri) {
                value = withContext(Dispatchers.IO) { StatusSaver.videoFrame(context, s.uri)?.asImageBitmap() }
            }
            frame?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        } else {
            AsyncImage(model = s.uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}
