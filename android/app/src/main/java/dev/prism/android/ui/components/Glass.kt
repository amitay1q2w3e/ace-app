package dev.prism.android.ui.components

import android.os.Build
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
    Box(modifier.background(Color(0xFF0B0B0E))) {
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
