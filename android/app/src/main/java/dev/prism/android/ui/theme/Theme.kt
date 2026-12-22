package dev.prism.android.ui.theme

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import dev.prism.android.lang.Lang
import dev.prism.android.R
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp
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

/** Liquid Glass colours (DESIGN.md). Small text keeps 4.5:1, so the light theme's are a shade deeper. */
val LightColors = PrismColors(
    background = Color(0xFFF2F2F7),
    card = Color(0xFFFFFFFF),
    elevated = Color(0xFFFFFFFF),
    label = Color(0xE61C1C1E),
    secondaryLabel = Color(0xB31C1C1E),
    tertiaryLabel = Color(0x9E1C1C1E),
    separator = Color(0x1A000000),
    fill = Color(0x1F767680),
    accent = Color(0xFF0066CC),
    green = Color(0xFF137A3A),
    orange = Color(0xFFB84300),
    red = Color(0xFFC4281F),
    yellow = Color(0xFFF2B705),
    isDark = false,
)

val DarkColors = PrismColors(
    background = Color(0xFF0E0E10),
    card = Color(0xFF1C1C1E),
    elevated = Color(0xFF2C2C2E),
    label = Color(0xE6FFFFFF),
    secondaryLabel = Color(0x99FFFFFF),
    tertiaryLabel = Color(0x80FFFFFF),
    separator = Color(0x1AFFFFFF),
    fill = Color(0x5C767680),
    accent = Color(0xFF0A84FF),
    green = Color(0xFF30D158),
    orange = Color(0xFFFF9F0A),
    red = Color(0xFFFF453A),
    yellow = Color(0xFFFFD60A),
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

/** Inter (OFL); letters it lacks, such as Hebrew, come from the phone's own font. */
private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold), Font(R.font.inter_bold, FontWeight.Bold),
)

private fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, fontFeatureSettings = "tnum")

object PrismType {
    val largeTitle by Style(type(34, 41, FontWeight.Bold))
    val title2 by Style(type(22, 28, FontWeight.SemiBold))
    val title3 by Style(type(20, 25, FontWeight.SemiBold))
    val headline by Style(type(17, 22, FontWeight.SemiBold))
    val body by Style(type(17, 22))
    val callout by Style(type(16, 21))
    val subhead by Style(type(15, 20))
    val footnote by Style(type(14, 19))
    val caption by Style(type(13, 17))
    val caption2 by Style(type(11, 14, FontWeight.Medium))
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
        // Menus, dialogs and sheets: r20, with smaller parts concentric inside.
        val shapes = Shapes(
            extraSmall = RoundedCornerShape(16.dp), small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(20.dp), extraLarge = RoundedCornerShape(20.dp),
        )
        MaterialTheme(colorScheme = scheme, shapes = shapes, content = content)
    }
}
