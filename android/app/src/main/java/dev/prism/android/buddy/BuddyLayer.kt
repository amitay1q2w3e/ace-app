package dev.prism.android.buddy

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** The places kept free for Ace. There is one Ace: when another place takes over, it flies there. */
enum class Seat { HOME, MUSIC, PLAYER, TOUR }

/** The one Ace of the app: what it does, where it may sit, and its body, which lives as long as the app is open. */
@Stable
class Buddy {
    val motion = BuddyMotion()
    var phase by mutableStateOf(BuddyPhase.IDLE)
    internal val seats = mutableStateMapOf<Seat, LayoutCoordinates>()

    /** Goes up with every change to draw; only the drawing and its place read it, never a composition. */
    internal var frame by mutableIntStateOf(0)

    /** Screens that are looking something up right now. */
    var searching by mutableIntStateOf(0)

    fun redraw() { frame++ }
}

val LocalBuddy = staticCompositionLocalOf<Buddy?> { null }

/** While this is on the screen, Ace is searching. */
@Composable
fun BuddySearching() {
    val b = LocalBuddy.current ?: return
    DisposableEffect(b) { b.searching++; onDispose { b.searching-- } }
}

/** Free space where Ace sits while [seat] is the one in use. */
@Composable
fun BuddySeat(seat: Seat, size: Dp, modifier: Modifier = Modifier) {
    val b = LocalBuddy.current
    if (b != null) DisposableEffect(b, seat) { onDispose { b.seats.remove(seat) } }
    Box(modifier.size(size).onGloballyPositioned { if (b != null) { b.seats[seat] = it; b.redraw() } })
}

/**
 * Draws Ace over the app, on the place kept for [seat], or not at all without one. It is composed once and
 * stays: a new seat or phase only gives it somewhere to go. Frames stop when the app isn't in front, when Ace
 * can't be seen, and when it sleeps.
 */
@Composable
fun BuddyLayer(buddy: Buddy, seat: Seat?, still: Boolean) {
    val art = remember { BuddyArt() }
    val motion = buddy.motion
    val place = remember { Place() }
    val shown = remember { Animatable(0f) }
    val way = remember { Animatable(1f) }
    val here = seat?.takeIf { buddy.seats.containsKey(it) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(buddy.phase, still) {
        motion.phase = buddy.phase
        if (still) motion.settle()
        buddy.redraw()
    }
    LaunchedEffect(here, still) {
        if (here == null) { if (still) shown.snapTo(0f) else shown.animateTo(0f, tween(160)); return@LaunchedEffect }
        val fly = !still && shown.value > 0.05f && place.seat != null && place.seat != here
        way.snapTo(if (fly) 0f else 1f)
        place.leave(here, fly)
        if (still) { shown.snapTo(1f); return@LaunchedEffect }
        launch { shown.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 380f)) }
        way.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 130f))
    }
    LaunchedEffect(here != null, still) {
        if (here == null || still) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) {
                // Asleep: no frames at all until a new phase, a tap or a new place wakes it.
                if (motion.asleep) { val f = buddy.frame; snapshotFlow { buddy.frame }.first { it != f }; last = 0L }
                withInfiniteAnimationFrameNanos { t ->
                    if (last == 0L) last = t
                    val dt = (t - last) / 1e9f
                    if (dt >= if (motion.slow) 0.031f else 0f) {
                        motion.step(dt); last = t; buddy.redraw()
                    }
                }
            }
        }
    }

    if (here == null && shown.value == 0f) return
    val base = 100.dp
    // Places are measured from the left in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Box(Modifier.fillMaxSize()) { Box(
        Modifier
            .offset { buddy.frame; place.update(place.seat?.let { buddy.seats[it] }, way.value); IntOffset(place.x.roundToInt(), place.y.roundToInt()) }
            .size(base)
            .graphicsLayer {
                buddy.frame
                val s = shown.value * place.size / base.toPx()
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = s; scaleY = s
                // Grows from its feet, and leans into the flight.
                translationX = (1f - shown.value) * place.size / 2
                translationY = (1f - shown.value) * place.size
                rotationZ = place.lean
                alpha = (place.visible * 1.6f - 0.3f).coerceIn(0f, 1f)
            }
            .pointerInput(still) { detectTapGestures { if (!still) motion.hop(); buddy.redraw() } }
            .drawBehind { buddy.frame; with(art) { ace(motion) } },
    ) } }
}

/** Where Ace is on the screen, in pixels: on a seat (also while it scrolls) or in the air between two. */
private class Place {
    var x = 0f; var y = 0f

    // Read by the drawing, so it follows even when no frames run (reduced motion).
    var size by mutableFloatStateOf(1f)
    var lean by mutableFloatStateOf(0f)
    var visible by mutableFloatStateOf(1f)
    var flying = false
    private var from = Rect.Zero

    /** The seat it is on or flying to. Changed only by [leave], so a flight starts from where Ace really is. */
    var seat by mutableStateOf<Seat?>(null); private set

    fun leave(to: Seat, fly: Boolean) {
        flying = fly
        from = Rect(Offset(x, y), Size(size, size))
        seat = to
    }

    fun update(c: LayoutCoordinates?, t: Float) {
        if (c == null || !c.isAttached) return
        val p = c.positionInRoot()
        val w = c.size.width.toFloat().coerceAtLeast(1f)
        val on = if (flying) t else 1f
        val up = sin(on.coerceIn(0f, 1f) * PI.toFloat())
        x = from.left + (p.x - from.left) * on
        y = from.top + (p.y - from.top) * on - up * w * 0.6f
        size = from.width + (w - from.width) * on
        if (!flying) { x = p.x; y = p.y; size = w }
        lean = if (flying) up * 14f * if (p.x >= from.left) 1f else -1f else 0f
        // Partly scrolled away: fade, so it never lies over the status bar.
        visible = if (flying && t < 0.9f) 1f else c.boundsInRoot().height / w
    }
}
