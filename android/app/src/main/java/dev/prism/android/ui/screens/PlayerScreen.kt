package dev.prism.android.ui.screens

import dev.prism.android.ui.components.PlayPauseIcon
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import dev.prism.android.lang.tr
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.ui.draw.shadow
import dev.prism.android.ui.components.themedGlass
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import dev.prism.android.data.Kind
import dev.prism.android.playback.NowPlaying
import dev.prism.android.playback.Playback
import dev.prism.android.ui.components.CircleIconButton
import dev.prism.android.ui.components.Thumb
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType

/**
 * Full-screen video, played by the app's [Playback] service. In the floating window ([pip]) only
 * the picture shows. Songs open [NowPlayingScreen] instead.
 */
@OptIn(UnstableApi::class) // PlayerView's buffering/controller settings are marked unstable by Media3
@Composable
fun VideoPlayerScreen(now: NowPlaying, playback: Playback, pip: Boolean, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PlaybackDirection { AndroidView(
            factory = {
                PlayerView(it).apply {
                    player = playback.player
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setShowNextButton(now.queue.size > 1)
                    setShowPreviousButton(now.queue.size > 1)
                }
            },
            update = { v ->
                if (v.player !== playback.player) v.player = playback.player
                v.useController = !pip
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        ) }
        if (!pip) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(AceIcons.Close, tr("Close"), onClick = onClose, tint = Color.White, background = Color.White.copy(alpha = 0.18f))
                Spacer(Modifier.width(12.dp))
                Text(
                    now.track.title, style = PrismType.headline, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.25f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** The bar above the tabs while something plays. Tap it for the full player. */
@Composable
fun MiniPlayer(now: NowPlaying, playback: Playback, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier, cover: Modifier = Modifier) {
    // Moves on evenly between the twice-a-second updates.
    val progress by animateFloatAsState(if (now.durationMs > 0) (now.positionMs.toFloat() / now.durationMs).coerceIn(0f, 1f) else 0f, tween(500, easing = LinearEasing), label = "position")
    Column(
        modifier.padding(horizontal = 8.dp).fillMaxWidth().shadow(10.dp, RoundedCornerShape(18.dp))
            .themedGlass(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(now.track.artwork, null, if (now.track.isVideo) Kind.VIDEO else Kind.AUDIO, cover.size(44.dp), corner = 10.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(now.track.title, style = PrismType.subhead, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                now.track.artist?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            PlayPauseIcon(
                now.isPlaying, Prism.colors.label, Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable { playback.toggle() }.padding(9.dp),
            )
            if (now.queue.size > 1) {
                Icon(
                    AceIcons.SkipNext, tr("Next"), tint = Prism.colors.label,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable { playback.next() }.padding(9.dp),
                )
            }
            // Only hides the bar: the music, the queue and the notification controls stay.
            Icon(
                AceIcons.Close, tr("Close mini-player"), tint = Prism.colors.secondaryLabel,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onClose).padding(10.dp),
            )
        }
        Box(Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(2.dp).clip(RoundedCornerShape(1.dp)).background(Prism.colors.separator)) {
            Box(Modifier.fillMaxWidth(progress).height(2.dp).background(Prism.colors.accent))
        }
    }
}
