package dev.prism.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Show
import dev.prism.android.data.VideoMemory
import dev.prism.android.lang.tr
import dev.prism.android.lang.trn
import dev.prism.android.ui.Format
import dev.prism.android.ui.components.CircleIconButton
import dev.prism.android.ui.components.SectionHeader
import dev.prism.android.ui.components.Thumb
import dev.prism.android.ui.components.WatchBar
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType

/** One show's saved episodes, by season. The next episode plays by itself. */
@Composable
fun ShowScreen(show: Show, memory: VideoMemory, bottomPadding: Dp, onPlay: (DownloadTask) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    LazyColumn(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), contentPadding = PaddingValues(bottom = bottomPadding + 28.dp)) {
        item(key = "head") {
            Row(Modifier.padding(start = 12.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(AceIcons.ArrowBackIosNew, tr("Back to My files"), onClick = onClose, background = Color.Transparent, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(show.name, style = PrismType.title2.copy(fontWeight = FontWeight.Bold), color = Prism.colors.label)
                    Text(trn(show.episodes.size, "{0} episode", "{0} episodes", show.episodes.size), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                }
            }
        }
        show.episodes.groupBy { it.season }.forEach { (season, list) ->
            item(key = "s$season") { SectionHeader(tr("Season {0}", season)) }
            items(list, key = { it.task.id }) { e ->
                val t = e.task
                val place = memory.places.firstOrNull { it.id == t.id }
                Row(Modifier.fillMaxWidth().clickable { onPlay(t) }.padding(horizontal = 16.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(116.dp).clip(RoundedCornerShape(8.dp))) {
                        Thumb(t.thumbnail, t.contentUri, t.kind, Modifier.fillMaxWidth().height(65.dp), corner = 8.dp)
                        place?.let { WatchBar(it.progress, Modifier.align(Alignment.BottomCenter)) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tr("Episode {0}", e.number), style = PrismType.body.copy(fontWeight = FontWeight.Medium), color = Prism.colors.label)
                        Text(
                            when {
                                place != null -> tr("{0} left", Format.clock((place.durationMs - place.positionMs) / 1000))
                                t.durationSec > 0 -> Format.clock(t.durationSec.toLong())
                                else -> Format.bytes(t.savedSize)
                            },
                            style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (t.id in memory.watched) Icon(AceIcons.Check, tr("Watched"), tint = Prism.colors.green, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
