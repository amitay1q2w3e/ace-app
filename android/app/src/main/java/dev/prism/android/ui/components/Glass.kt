package dev.prism.android.ui.components

import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import android.os.Build
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.shadow
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.prism.android.ui.theme.Prism

/**
 * Liquid Glass: a see-through panel with a soft top light and a thin bright rim, for the music screens.
 * [onDark] is for panels over artwork or a dark backdrop; otherwise it follows the app's theme.
 */
fun Modifier.glass(shape: Shape, onDark: Boolean, strength: Float = 1f): Modifier {
    val fill = if (onDark) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f * strength), Color.White.copy(alpha = 0.07f * strength)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0.60f)))
    }
    val rim = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = if (onDark) 0.50f else 0.95f), Color.White.copy(alpha = if (onDark) 0.06f else 0.30f)),
    )
    return this.clip(shape).background(fill).border(1.dp, rim, shape)
}

/** What the floating glass blurs: the screen behind the bars. Null where there is nothing safe to blur. */
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }

/**
 * The floating surfaces (tab bar, mini player, banner): blurred content, a tint, a thin rim that
 * fades and a soft shadow. Below Android 12, or with nothing to blur, a nearly solid tint.
 */
@Composable
fun Modifier.floatingGlass(shape: Shape): Modifier {
    val dark = Prism.colors.isDark
    val haze = LocalHaze.current?.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
    val base = if (dark) Color(0xFF1C1C1E) else Color.White
    val tint = base.copy(alpha = if (haze == null) 0.92f else if (dark) 0.62f else 0.68f)
    val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.40f else 0.60f), Color.White.copy(alpha = 0.08f)))
    val shadow = Color.Black.copy(alpha = 0.12f)
    return this.shadow(12.dp, shape, ambientColor = shadow, spotColor = Color.Black.copy(alpha = 0.35f)).clip(shape)
        .then(
            if (haze == null) Modifier.background(tint)
            else Modifier.hazeEffect(haze, HazeStyle(backgroundColor = Prism.colors.background, tint = HazeTint(tint), blurRadius = 24.dp, noiseFactor = 0f)),
        )
        .border(1.dp, rim, shape)
}

/** The same glass, tinted for the app's current theme (dark or light). */
@Composable
fun Modifier.themedGlass(shape: Shape, strength: Float = 1f): Modifier =
    if (Prism.colors.isDark) this.clip(shape).background(Color(0xFF1C1A24).copy(alpha = 0.82f)).glass(shape, onDark = true, strength)
    else this.glass(shape, onDark = false, strength)

/**
 * The artwork, blurred and dimmed, filling the space behind glass panels. Blur needs Android 12;
 * older phones get the artwork dimmed more instead.
 */
@Composable
fun GlassBackdrop(artwork: String?, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val bare = artwork.isNullOrBlank()
    Box(modifier.background(Color(0xFF0B0B0E)).then(if (bare) Modifier.background(Brush.verticalGradient(listOf(Color(0xFF0A4A8F), Color(0xFF2A2A5E), Color(0xFF0E0E10)))) else Modifier)) {
        if (!artwork.isNullOrBlank()) {
            AsyncImage(
                model = artwork, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().scale(1.35f).blur(if (canBlur) 70.dp else 0.dp),
            )
        }
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = if (canBlur) 0.25f else 0.55f),
                        Color.Black.copy(alpha = if (canBlur) 0.45f else 0.70f),
                        Color.Black.copy(alpha = 0.80f),
                    ),
                ),
            ),
        )
        content()
    }
}

/** The playing song's cover as a soft light behind the top of the Music tab. Needs Android 12 for the blur. */
@Composable
fun CoverGlow(artwork: String?, still: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val floor = Prism.colors.background
    Crossfade(artwork?.takeIf { it.isNotBlank() }, animationSpec = tween(if (still) 0 else 700), label = "glow") { art ->
        if (art != null) Box(Modifier.fillMaxWidth().height(320.dp).clipToBounds()) {
            AsyncImage(art, null, contentScale = ContentScale.Crop, alpha = 0.55f, modifier = Modifier.matchParentSize().scale(1.4f).blur(60.dp))
            // Kept light (or dark) enough for the title and the buttons on it.
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(floor.copy(alpha = 0.62f), floor.copy(alpha = 0.8f), floor))))
        }
    }
}
