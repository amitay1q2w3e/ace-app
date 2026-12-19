package dev.prism.android.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.prism.android.data.Kind
import dev.prism.android.ui.theme.Brand
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Set once the intro has played: it plays on the first visit to Music after Ace starts, not on every return. */
private var introPlayed = false

/** True when the phone's animations are off or the person turned on Reduce motion in Ace. */
@Composable
fun reducedMotion(appSetting: Boolean): Boolean {
    val context = LocalContext.current
    return appSetting || remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

/**
 * The Music entrance: a dark purple wash, a sound wave, the cover of what is playing (or the
 * Ace note), then the screen rises in. About 0.9 s, never blocks touches or playback, and with
 * reduced motion the screen simply appears.
 */
@Composable
fun MusicIntro(artwork: String?, reduced: Boolean, content: @Composable () -> Unit) {
    var active by remember { mutableStateOf(!introPlayed && !reduced) }
    val wash = remember { Animatable(if (active) 1f else 0f) }
    val wave = remember { Animatable(0f) }
    val art = remember { Animatable(if (active) 0f else 1f) }
    val rise = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!active) return@LaunchedEffect
        introPlayed = true
        launch { wave.animateTo(1f, tween(900, easing = LinearEasing)) }
        art.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        launch { rise.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        wash.animateTo(0f, tween(480, delayMillis = 120))
        active = false
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.35f + 0.65f * rise.value; translationY = (1f - rise.value) * 40.dp.toPx() }) { content() }
        if (active || wash.value > 0f) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = wash.value }
                    .background(Brush.verticalGradient(listOf(Color(0xFF12061F), Brand.night, Color(0xFF2A0B3D)))),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(150.dp).graphicsLayer { val s = 0.7f + 0.3f * art.value; scaleX = s; scaleY = s; alpha = art.value }) {
                    Thumb(artwork, null, Kind.AUDIO, Modifier.fillMaxSize(), corner = 24.dp)
                }
                SoundWave(wave.value, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(120.dp))
            }
        }
    }
}

@Composable
private fun SoundWave(t: Float, modifier: Modifier) {
    Canvas(modifier) {
        val bars = 32
        val gap = size.width / bars
        val w = gap * 0.55f
        for (i in 0 until bars) {
            val x = i / (bars - 1f)
            val h = (0.15f + 0.85f * abs(sin((x * 3f + t * 2f) * PI.toFloat()))) * size.height * 0.8f * sin(t * PI.toFloat()).coerceAtLeast(0.05f)
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Brand.pink, Brand.violet)),
                topLeft = Offset(i * gap + (gap - w) / 2, (size.height - h) / 2),
                size = Size(w, h), cornerRadius = CornerRadius(w / 2, w / 2),
            )
        }
    }
}
