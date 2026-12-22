package dev.prism.android.ui.theme

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import dev.prism.android.lang.Lang
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Ace's colours, taken from its logo: neon pink, teal, violet and amber on deep purple.
 * The layout and type stay iOS-like; the light theme is tinted lavender, the dark one is the
 * logo's night purple. Label, secondary label, accent, orange and red text meet WCAG AA (4.5:1)
 * on the background and on cards in both themes; so does the tertiary label, which is for hints.
 */
@Immutable
data class PrismColors(
    val background: Color,
    val card: Color,
    val elevated: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val fill: Color,
    val accent: Color,
    val green: Color,
    val orange: Color,
    val red: Color,
    val yellow: Color,
    val isDark: Boolean,
)

/** The logo's colours, for icons and artwork (not for small text). */
object Brand {
    val pink = Color(0xFFFF4F9A)
    val orange = Color(0xFFFF9A3C)
    val amber = Color(0xFFFFB020)
    val yellow = Color(0xFFFFC93C)
    val teal = Color(0xFF46D0C9)
    val deepTeal = Color(0xFF22B1A9)
    val sky = Color(0xFF38A3E0)
    val violet = Color(0xFF8B5CF6)
    val purple = Color(0xFF5B2DA8)
    val night = Color(0xFF1C103B)
    val gray = Color(0xFF8E8A9C)
}

val LightColors = PrismColors(
    background = Color(0xFFFCFAFF),
    card = Color(0xFFFFFFFF),
    elevated = Color(0xFFFFFFFF),
    label = Color(0xFF1A1030),
    secondaryLabel = Color(0xFF575069),
    tertiaryLabel = Color(0xFF756D88),
    separator = Color(0xFFDCD5E8),
    fill = Color(0x2E7B6F99),
    accent = Color(0xFFC03486),
    green = Color(0xFF14A79D),
    orange = Color(0xFFC2410C),
    red = Color(0xFFCF2A36),
    yellow = Color(0xFFF2B705),
    isDark = false,
)

val DarkColors = PrismColors(
    background = Color(0xFF130A26),
    card = Color(0xFF1F1439),
    elevated = Color(0xFF2A1D4B),
    label = Color(0xFFFFFFFF),
    secondaryLabel = Color(0xCCEEE8FF),
    tertiaryLabel = Color(0x99EEE8FF),
    separator = Color(0xFF3A2D5E),
    fill = Color(0x5C8A7AB8),
    accent = Color(0xFFF0449A),
    green = Color(0xFF46D0C9),
    orange = Color(0xFFFF9A3C),
    red = Color(0xFFFF5A5F),
    yellow = Color(0xFFFFC93C),
    isDark = true,
)

/** Six logo colours: tiles use pairs of them (audio pink to orange, video purple to violet). */
val Spectrum = listOf(Brand.pink, Brand.orange, Brand.yellow, Brand.teal, Brand.violet, Brand.purple)

/** The progress bar runs like the letters of the logo: teal, violet, pink, then amber. */
private val ProgressColors = listOf(Brand.teal, Brand.violet, Brand.pink, Brand.orange)

fun spectrumBrush(width: Float) = Brush.horizontalGradient(ProgressColors, startX = 0f, endX = width)

/**
 * In a right-to-left language the text sits on the right, but each text keeps its own direction, so an
 * English song name with brackets still reads correctly.
 */
private class Style(private val ltr: TextStyle) {
    private val rtl = ltr.copy(textDirection = TextDirection.Content, textAlign = TextAlign.Right)
    operator fun getValue(owner: Any?, p: kotlin.reflect.KProperty<*>) = if (Lang.rtl) rtl else ltr
}

object PrismType {
    val largeTitle by Style(TextStyle(fontSize = 32.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.25.sp))
    val title2 by Style(TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold))
    val title3 by Style(TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold))
    val headline by Style(TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold))
    val body by Style(TextStyle(fontSize = 17.sp, lineHeight = 22.sp))
    val callout by Style(TextStyle(fontSize = 16.sp, lineHeight = 21.sp))
    val subhead by Style(TextStyle(fontSize = 16.sp, lineHeight = 21.sp))
    val footnote by Style(TextStyle(fontSize = 14.sp, lineHeight = 19.sp))
    val caption by Style(TextStyle(fontSize = 13.sp, lineHeight = 17.sp))
    val caption2 by Style(TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium))
}

val LocalPrismColors = staticCompositionLocalOf { LightColors }

object Prism {
    val colors: PrismColors
        @Composable get() = LocalPrismColors.current
}

@Composable
fun PrismTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkColors else LightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = Color.White, background = c.background, onBackground = c.label,
            surface = c.card, onSurface = c.label, surfaceVariant = c.elevated, onSurfaceVariant = c.secondaryLabel,
            surfaceContainer = c.card, surfaceContainerHigh = c.elevated, surfaceContainerLow = c.card,
            outline = c.separator, outlineVariant = c.separator, error = c.red,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = Color.White, background = c.background, onBackground = c.label,
            surface = c.card, onSurface = c.label, surfaceVariant = c.background, onSurfaceVariant = c.secondaryLabel,
            surfaceContainer = c.card, surfaceContainerHigh = c.card, surfaceContainerLow = c.background,
            outline = c.separator, outlineVariant = c.separator, error = c.red,
        )
    }
    CompositionLocalProvider(LocalPrismColors provides c, LocalLayoutDirection provides if (Lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
