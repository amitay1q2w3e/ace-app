package dev.prism.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.prism.android.data.Kind
import dev.prism.android.data.VideoPlace
import dev.prism.android.lang.tr
import dev.prism.android.ui.Format
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType

/** How far a video was watched: a thin bar for the bottom of its picture. */
@Composable
fun WatchBar(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.45f))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(Prism.colors.accent))
    }
}

/** "Continue watching": one tap goes on where the video stopped. */
@Composable
fun ContinueRow(places: List<VideoPlace>, onPlay: (VideoPlace) -> Unit, onHide: (VideoPlace) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(places, key = { it.id }) { p ->
            Column(Modifier.width(190.dp).clip(RoundedCornerShape(12.dp)).clickable { onPlay(p) }.padding(bottom = 6.dp)) {
                Box(Modifier.clip(RoundedCornerShape(12.dp))) {
                    Thumb(p.artwork, p.uri, Kind.VIDEO, Modifier.fillMaxWidth().aspectRatio(16f / 9f), corner = 12.dp)
                    CircleIconButton(
                        AceIcons.Close, tr("Remove from Continue watching"), onClick = { onHide(p) },
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp), size = 36.dp,
                        tint = Color.White, background = Color.Black.copy(alpha = 0.55f),
                    )
                    WatchBar(p.progress, Modifier.align(Alignment.BottomCenter))
                }
                Spacer(Modifier.height(6.dp))
                Text(p.title, style = PrismType.subhead.copy(fontWeight = FontWeight.Medium), color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(tr("{0} left", Format.clock((p.durationMs - p.positionMs) / 1000)), style = PrismType.caption, color = Prism.colors.secondaryLabel)
            }
        }
    }
}
