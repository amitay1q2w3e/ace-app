package dev.prism.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.ui.draw.shadow
import dev.prism.android.ui.components.GlassBackdrop
import dev.prism.android.ui.components.glass
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import dev.prism.android.data.Kind
import dev.prism.android.playback.NowPlaying
import dev.prism.android.playback.Playback
import dev.prism.android.ui.Format
import dev.prism.android.ui.components.Thumb
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Brand
import dev.prism.android.ui.theme.PrismType

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/**
 * The full-screen song player: big cover, title and artist, a seek bar, and shuffle, previous,
 * play, next and repeat. The queue opens from the bottom. Always dark, like a music app at night.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(now: NowPlaying, playback: Playback, onClose: () -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragPos by remember { mutableFloatStateOf(0f) }
    var queueOpen by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    val duration = now.durationMs.coerceAtLeast(1)
    val shown = if (dragging) dragPos else now.positionMs.toFloat() / duration

    GlassBackdrop(now.track.artwork, Modifier.fillMaxSize().clickable(enabled = false) {}) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(AceIcons.KeyboardArrowDown, "Close player", onClose)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PLAYING", style = PrismType.caption.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.7f))
                    Text("${now.index + 1} of ${now.queue.size}", style = PrismType.footnote, color = Color.White)
                }
                RoundIcon(AceIcons.QueueMusic, "Queue", { queueOpen = true })
            }
            Spacer(Modifier.weight(0.6f))
            Thumb(
                now.track.artwork, null, Kind.AUDIO,
                Modifier.fillMaxWidth().aspectRatio(1f).shadow(24.dp, RoundedCornerShape(20.dp)).glass(RoundedCornerShape(20.dp), onDark = true).padding(6.dp), corner = 16.dp,
            )
            Spacer(Modifier.weight(0.5f))
            // The controls sit on one glass panel over the blurred cover.
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), onDark = true).padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(now.track.title, style = PrismType.title2.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(now.track.artist.orEmpty().ifBlank { "Unknown artist" }, style = PrismType.body, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            Slider(
                value = shown.coerceIn(0f, 1f),
                onValueChange = { dragging = true; dragPos = it },
                onValueChangeFinished = { playback.seekTo((dragPos * duration).toLong()); dragging = false },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(Format.clock((shown * duration / 1000).toLong()), style = PrismType.caption, color = Color.White.copy(alpha = 0.7f))
                Spacer(Modifier.weight(1f))
                Text(Format.clock(duration / 1000), style = PrismType.caption, color = Color.White.copy(alpha = 0.7f))
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(AceIcons.Shuffle, if (now.shuffle) "Shuffle on" else "Shuffle off", { playback.setShuffle(!now.shuffle) }, on = now.shuffle)
                RoundIcon(AceIcons.SkipPrevious, "Previous", playback::previous, size = 52)
                Box(
                    Modifier.size(72.dp).shadow(12.dp, CircleShape).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0.82f)))).clickable { playback.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (now.isPlaying) AceIcons.Pause else AceIcons.PlayArrow, if (now.isPlaying) "Pause" else "Play", tint = Color.Black, modifier = Modifier.size(38.dp))
                }
                RoundIcon(AceIcons.SkipNext, "Next", playback::next, size = 52)
                RoundIcon(
                    if (now.repeat == Player.REPEAT_MODE_ONE) AceIcons.RepeatOne else AceIcons.Repeat,
                    when (now.repeat) { Player.REPEAT_MODE_ALL -> "Repeat all"; Player.REPEAT_MODE_ONE -> "Repeat one"; else -> "Repeat off" },
                    playback::cycleRepeat, on = now.repeat != Player.REPEAT_MODE_OFF,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Text(
                    "Speed ${if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()}×",
                    style = PrismType.subhead, color = Color.White,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp), onDark = true, strength = 0.8f).clickable {
                        speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]
                        playback.setSpeed(speed)
                    }.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
            }
            Spacer(Modifier.weight(0.4f))
        }
    }

    if (queueOpen) {
        ModalBottomSheet(onDismissRequest = { queueOpen = false }, containerColor = Color(0xF0141419)) {
            Text("Up next", style = PrismType.title3, color = Color.White, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
                itemsIndexed(now.queue, key = { i, t -> "$i-${t.id}" }) { i, t ->
                    val current = i == now.index
                    Row(
                        Modifier.fillMaxWidth().clickable { playback.skipTo(i) }.padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Thumb(t.artwork, null, Kind.AUDIO, Modifier.size(44.dp), corner = 6.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, style = PrismType.body, color = if (current) Brand.violet else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            t.artist?.let { Text(it, style = PrismType.footnote, color = Color.White.copy(alpha = 0.6f), maxLines = 1) }
                        }
                        if (i > 0) RoundIcon(AceIcons.ArrowUpward, "Move up", { playback.move(i, i - 1) }, size = 40)
                        if (!current) RoundIcon(AceIcons.Close, "Remove from queue", { playback.removeAt(i) }, size = 40)
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit, on: Boolean = false, size: Int = 44) {
    Icon(
        icon, label, tint = if (on) Brand.teal else Color.White,
        modifier = Modifier.size(size.dp).then(if (on) Modifier.glass(CircleShape, onDark = true, strength = 0.9f) else Modifier.clip(CircleShape))
            .clickable(onClick = onClick).padding((size / 5).dp),
    )
}

