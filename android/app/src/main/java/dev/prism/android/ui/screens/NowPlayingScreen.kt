package dev.prism.android.ui.screens

import dev.prism.android.online.Audiobooks
import dev.prism.android.playback.SleepTimer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.FlowRow
import dev.prism.android.ui.components.pressable
import dev.prism.android.ui.components.PlayPauseIcon
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedContent
import dev.prism.android.lang.tr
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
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
fun NowPlayingScreen(now: NowPlaying, playback: Playback, onClose: () -> Unit, still: Boolean = false, cover: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    val closeAt = with(LocalDensity.current) { 110.dp.toPx() }
    val size by animateFloatAsState(if (now.isPlaying || still) 1f else 0.86f, spring(dampingRatio = 0.62f, stiffness = 260f), label = "cover")
    var dragging by remember { mutableStateOf(false) }
    val buddy = dev.prism.android.buddy.LocalBuddy.current
    androidx.compose.runtime.LaunchedEffect(buddy) { androidx.compose.runtime.snapshotFlow { drag.value }.collect { buddy?.redraw() } }
    var dragPos by remember { mutableFloatStateOf(0f) }
    var queueOpen by remember { mutableStateOf(false) }
    val sleep by SleepTimer.state.collectAsStateWithLifecycle()
    var sleepOpen by remember { mutableStateOf(false) }
    var lyricsOpen by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    val duration = now.durationMs.coerceAtLeast(1)
    val shown = if (dragging) dragPos else now.positionMs.toFloat() / duration

    // Pulling the player down closes it, as on other players.
    val pull = Modifier.draggable(
        rememberDraggableState { d -> scope.launch { drag.snapTo((drag.value + d).coerceAtLeast(0f)) } }, Orientation.Vertical,
        onDragStopped = { v -> if (drag.value > closeAt || v > 1800f) onClose() else drag.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 380f)) },
    )
    GlassBackdrop(now.track.artwork, Modifier.graphicsLayer { translationY = drag.value }.fillMaxSize().pointerInput(Unit) { detectTapGestures {} }.then(pull)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(AceIcons.KeyboardArrowDown, tr("Close player"), onClose)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr("PLAYING"), style = PrismType.caption.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.7f))
                    Text(tr("{0} of {1}", now.index + 1, now.queue.size), style = PrismType.footnote, color = Color.White)
                }
                RoundIcon(AceIcons.QueueMusic, tr("Queue"), { queueOpen = true })
            }
            Spacer(Modifier.weight(0.6f))
            // The cover rests smaller while paused, and the next song's cover slides in from its side.
            Box(cover.fillMaxWidth().aspectRatio(1f).graphicsLayer { scaleX = size; scaleY = size }) {
                AnimatedContent(
                    now.index to now.track, label = "song", contentKey = { it.second.id },
                    transitionSpec = {
                        if (still) EnterTransition.None togetherWith ExitTransition.None else {
                            val side = if (targetState.first >= initialState.first) 1 else -1
                            (slideInHorizontally(spring(0.85f, 320f)) { it / 3 * side } + fadeIn(tween(220)) + scaleIn(tween(260), 0.92f)) togetherWith
                                (slideOutHorizontally(tween(220)) { -it / 3 * side } + fadeOut(tween(160)))
                        }
                    },
                ) { (_, t) ->
                    Thumb(t.artwork, null, Kind.AUDIO, Modifier.fillMaxSize().shadow(24.dp, RoundedCornerShape(24.dp)).glass(RoundedCornerShape(24.dp), onDark = true).padding(5.dp), corner = 20.dp)
                }
            }
            Spacer(Modifier.weight(0.5f))
            // Ace sits on the edge of the panel and dances to the song.
            Box(Modifier.fillMaxWidth().height(0.dp).wrapContentHeight(Alignment.Bottom, unbounded = true), contentAlignment = Alignment.BottomEnd) {
                dev.prism.android.buddy.BuddySeat(dev.prism.android.buddy.Seat.PLAYER, 96.dp, Modifier.padding(end = 8.dp).offset(y = 9.dp))
            }
            // The controls sit on one glass panel over the blurred cover.
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), onDark = true).padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text(now.track.title, style = PrismType.title2.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(now.track.artist.orEmpty().ifBlank { tr("Unknown artist") }, style = PrismType.body, color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(14.dp))
            PlaybackDirection { Slider(
                value = shown.coerceIn(0f, 1f),
                onValueChange = { dragging = true; dragPos = it },
                onValueChangeFinished = { playback.seekTo((dragPos * duration).toLong()); dragging = false },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
            ) }
            PlaybackDirection { Row(Modifier.fillMaxWidth()) {
                Text(Format.clock((shown * duration / 1000).toLong()), style = PrismType.caption, color = Color.White.copy(alpha = 0.7f))
                Spacer(Modifier.weight(1f))
                Text(Format.clock(duration / 1000), style = PrismType.caption, color = Color.White.copy(alpha = 0.7f))
            } }
            Spacer(Modifier.height(10.dp))
            PlaybackDirection { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(AceIcons.Shuffle, if (now.shuffle) tr("Shuffle on") else tr("Shuffle off"), { playback.setShuffle(!now.shuffle) }, on = now.shuffle)
                RoundIcon(AceIcons.SkipPrevious, tr("Previous"), playback::previous, size = 52)
                Box(
                    Modifier.size(72.dp).shadow(12.dp, CircleShape).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0.82f)))).pressable { playback.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    PlayPauseIcon(now.isPlaying, Color.Black, Modifier.size(38.dp))
                }
                RoundIcon(AceIcons.SkipNext, tr("Next"), playback::next, size = 52)
                RoundIcon(
                    if (now.repeat == Player.REPEAT_MODE_ONE) AceIcons.RepeatOne else AceIcons.Repeat,
                    when (now.repeat) { Player.REPEAT_MODE_ALL -> tr("Repeat all"); Player.REPEAT_MODE_ONE -> tr("Repeat one"); else -> tr("Repeat off") },
                    playback::cycleRepeat, on = now.repeat != Player.REPEAT_MODE_OFF,
                )
            } }
            Spacer(Modifier.height(12.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!now.track.isVideo) Text(
                    tr("Lyrics"), style = PrismType.subhead, color = Color.White,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp), onDark = true, strength = 0.8f).clickable { lyricsOpen = true }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                )
                Text(
                    tr("Speed {0}×", if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()),
                    style = PrismType.subhead, color = Color.White,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp), onDark = true, strength = 0.8f).clickable {
                        speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]
                        playback.setSpeed(speed)
                    }.padding(horizontal = 14.dp, vertical = 11.dp),
                )
                Text(
                    sleepLabel(sleep), style = PrismType.subhead, color = Color.White,
                    modifier = Modifier.glass(RoundedCornerShape(14.dp), onDark = true, strength = 0.8f).clickable { sleepOpen = true }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                )
            }
            }
            Spacer(Modifier.weight(0.4f))
        }
    }

    if (sleepOpen) SleepSheet(sleep, Audiobooks.isBook(now.track.id), onDismiss = { sleepOpen = false })

    if (lyricsOpen) LyricsSheet(now, playback, onDismiss = { lyricsOpen = false })

    if (queueOpen) {
        ModalBottomSheet(onDismissRequest = { queueOpen = false }, containerColor = Color(0xF0141419)) {
            Text(tr("Up next"), style = PrismType.title3, color = Color.White, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding()) {
                itemsIndexed(now.queue, key = { i, t -> "${i}-${t.id}" }) { i, t ->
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
                        if (i > 0) RoundIcon(AceIcons.ArrowUpward, tr("Move up"), { playback.move(i, i - 1) }, size = 40)
                        if (!current) RoundIcon(AceIcons.Close, tr("Remove from queue"), { playback.removeAt(i) }, size = 40)
                    }
                }
            }
        }
    }
}

/** "Sleep", or how long until it stops. */
@Composable
private fun sleepLabel(s: SleepTimer.State?): String {
    if (s == null) return tr("Sleep")
    if (s.atEnd) return tr("Stops at the end")
    val left by androidx.compose.runtime.produceState(SleepTimer.minutesLeft(s.until), s) {
        while (true) { value = SleepTimer.minutesLeft(s.until); kotlinx.coroutines.delay(5_000) }
    }
    return tr("Stops in {0} min", left)
}

/** When should it stop by itself? One tap answers and closes. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SleepSheet(current: SleepTimer.State?, book: Boolean, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xF0141419)) {
        Text(tr("Stop playing in"), style = PrismType.title3, color = Color.White, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() })
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            @Composable fun choice(text: String, set: () -> Unit) = Text(
                text, style = PrismType.headline, color = Color.White,
                modifier = Modifier.fillMaxWidth().clickable { set(); onDismiss() }.padding(horizontal = 20.dp, vertical = 16.dp),
            )
            for (m in listOf(15, 30, 45, 60)) choice(tr("{0} minutes", m)) { SleepTimer.inMinutes(m) }
            choice(if (book) tr("At the end of this chapter") else tr("At the end of this song")) { SleepTimer.atEnd() }
            if (current != null) choice(tr("Don't stop")) { SleepTimer.off() }
        }
    }
}

/** The song's words; with times, the line playing is lit and followed. Tap a line to jump there. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun LyricsSheet(now: NowPlaying, playback: Playback, onDismiss: () -> Unit) {
    val t = now.track
    val result by androidx.compose.runtime.produceState<Result<dev.prism.android.music.Lyrics?>?>(null, t.id) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { dev.prism.android.music.LyricsSource.find(t.title, t.artist, t.album, (now.durationMs / 1000).toInt()) }
        }
    }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xF0141419)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Text(t.title, style = PrismType.title3, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            val r = result
            val lyrics = r?.getOrNull()
            when {
                r == null -> Text(tr("Looking for the lyrics…"), style = PrismType.body, color = Color.White.copy(alpha = 0.7f))
                r.isFailure -> Text(tr("Couldn't reach the lyrics service. Check your connection."), style = PrismType.body, color = Color.White.copy(alpha = 0.7f))
                lyrics == null -> Text(tr("No lyrics found for this song."), style = PrismType.body, color = Color.White.copy(alpha = 0.7f))
                lyrics.instrumental && !lyrics.synced && lyrics.plain.isBlank() -> Text(tr("Instrumental"), style = PrismType.body, color = Color.White.copy(alpha = 0.7f))
                lyrics.synced -> {
                    val at = lyrics.lineAt(now.positionMs)
                    androidx.compose.runtime.LaunchedEffect(at) { if (at >= 0) list.animateScrollToItem((at - 2).coerceAtLeast(0)) }
                    LazyColumn(Modifier.fillMaxWidth().height(420.dp), state = list) {
                        itemsIndexed(lyrics.lines) { i, line ->
                            Text(
                                line.text.ifBlank { "♪" },
                                style = PrismType.title3.copy(fontWeight = if (i == at) FontWeight.Bold else FontWeight.Normal),
                                color = if (i == at) Color.White else Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth().clickable { playback.seekTo(line.timeMs) }.padding(vertical = 6.dp),
                            )
                        }
                    }
                }
                else -> LazyColumn(Modifier.fillMaxWidth().height(420.dp)) {
                    item { Text(lyrics.plain, style = PrismType.body, color = Color.White) }
                }
            }
            Text(tr("Lyrics from LRCLIB. Only the song's name, artist and length are sent."), style = PrismType.caption, color = Color.White.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 12.dp))
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit, on: Boolean = false, size: Int = 48) {
    Icon(
        icon, label, tint = if (on) Brand.teal else Color.White,
        modifier = Modifier.size(size.dp).then(if (on) Modifier.glass(CircleShape, onDark = true, strength = 0.9f) else Modifier.clip(CircleShape))
            .pressable(onClick = onClick).padding((size / 5).dp),
    )
}


/** Previous, play, next and the time run left to right in every language, as on other players. */
@Composable
internal fun PlaybackDirection(content: @Composable () -> Unit) = androidx.compose.runtime.CompositionLocalProvider(
    androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr, content = content,
)
