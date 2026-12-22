package dev.prism.android.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.prism.android.lang.tr
import dev.prism.android.ui.icons.AceIcons
import kotlinx.coroutines.delay

/** True when the phone's animations are off or the person turned on Reduce motion in Ace. */
@Composable
fun reducedMotion(appSetting: Boolean): Boolean {
    val context = LocalContext.current
    return appSetting || remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

/** When the list on screen was opened; rows made shortly after rise in, rows scrolled to later are just there. */
private class Entrance(val still: Boolean) { var next = 0; val at = System.nanoTime(); val open get() = !still && System.nanoTime() - at < 450_000_000L }
private val LocalEntrance = compositionLocalOf { Entrance(true) }
private val LocalStill = compositionLocalOf { false }

/** A new [key] (another part of Music) lets its rows rise in once, one after the other. */
@Composable
fun Entering(key: Any?, still: Boolean, content: @Composable () -> Unit) {
    val e = remember(key, still) { Entrance(still) }
    CompositionLocalProvider(LocalEntrance provides e, LocalStill provides still, content = content)
}

/** Rises and fades in after the rows above it; see [Entering]. */
fun Modifier.enter(): Modifier = composed {
    val e = LocalEntrance.current
    val index = remember(e) { if (e.open) e.next++ else 99 }
    val a = remember(e) { Animatable(if (index < 14) 0f else 1f) }
    LaunchedEffect(e) {
        if (a.value < 1f) { delay(index * 32L); a.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 320f)) }
    }
    graphicsLayer { alpha = a.value.coerceIn(0f, 1f); translationY = (1f - a.value) * 26.dp.toPx() }
}

/** A tap target that gives a little under the finger. */
fun Modifier.pressable(label: String? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val still = LocalStill.current
    val s by animateFloatAsState(if (down && !still) 0.965f else 1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }.clickable(source, LocalIndication.current, onClickLabel = label, role = Role.Button, onClick = onClick)
}

/** Play turns into pause (and back) instead of jumping. */
@Composable
fun PlayPauseIcon(playing: Boolean, tint: Color, modifier: Modifier = Modifier) {
    AnimatedContent(
        playing, modifier, label = "play",
        transitionSpec = { (scaleIn(spring(dampingRatio = 0.55f, stiffness = 500f), initialScale = 0.5f) + fadeIn(tween(120))) togetherWith (scaleOut(tween(120), targetScale = 0.6f) + fadeOut(tween(90))) },
    ) { p -> Icon(if (p) AceIcons.Pause else AceIcons.PlayArrow, if (p) tr("Pause") else tr("Play"), tint = tint, modifier = Modifier.fillMaxSize()) }
}

/** Three bars that dance on the song that plays, and rest when it is paused. */
@Composable
fun PlayingBars(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val move = playing && !LocalStill.current
    val heights = if (move) {
        val t = rememberInfiniteTransition(label = "bars")
        listOf(420 to 0.25f, 560 to 0.45f, 360 to 0.3f).map { (ms, low) ->
            t.animateFloat(low, 1f, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bar")
        }
    } else null
    Canvas(modifier) {
        val w = size.width / 5
        for (i in 0..2) {
            val h = size.height * (heights?.get(i)?.value ?: 0.3f)
            drawRoundRect(color, Offset(i * 2 * w, size.height - h), Size(w, h), CornerRadius(w / 2, w / 2))
        }
    }
}
