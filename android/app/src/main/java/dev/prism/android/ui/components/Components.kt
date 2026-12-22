package dev.prism.android.ui.components

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import dev.prism.android.lang.tr
import dev.prism.android.tour.Spot
import dev.prism.android.tour.spot
import dev.prism.android.ui.icons.AceIcons
import android.util.Size
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import dev.prism.android.R
import dev.prism.android.data.Kind
import dev.prism.android.data.SegmentState
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import dev.prism.android.ui.theme.Brand
import dev.prism.android.ui.theme.Spectrum
import dev.prism.android.ui.theme.spectrumBrush
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// ---- Layout -----------------------------------------------------------------------------

/** The current time, refreshed every [periodMs] while on screen, so "5 min ago" labels keep up. */
@Composable
fun rememberNow(periodMs: Long = 30_000): Long {
    val now by produceState(System.currentTimeMillis(), periodMs) {
        while (true) {
            delay(periodMs)
            value = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
fun LargeTitleHeader(title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(title, style = PrismType.largeTitle, color = Prism.colors.label, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = PrismType.headline, color = Prism.colors.label, modifier = Modifier.weight(1f).semantics { heading() })
        trailing()
    }
}

@Composable
fun SectionFooter(text: String) {
    Text(text, style = PrismType.footnote, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(start = 36.dp, end = 32.dp, top = 7.dp))
}

@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Prism.colors.card)) { content() }
}

@Composable
fun RowDivider(inset: Dp = 16.dp) {
    HorizontalDivider(Modifier.padding(start = inset), thickness = 1.dp, color = Prism.colors.separator)
}

/** One row of a grouped list: an optional coloured icon square, a title, a value, a chevron. */
@Composable
fun GroupRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconColor: Color = Prism.colors.accent,
    value: String? = null,
    subtitle: String? = null,
    titleColor: Color = Prism.colors.label,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = if (subtitle != null) 9.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(29.dp).clip(RoundedCornerShape(7.dp)).background(iconColor), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = PrismType.body, color = titleColor)
            if (subtitle != null) Text(subtitle, style = PrismType.footnote, color = Prism.colors.secondaryLabel)
        }
        if (value != null) Text(value, style = PrismType.body, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
        if (chevron) Icon(AceIcons.KeyboardArrowRight, null, tint = Prism.colors.tertiaryLabel, modifier = Modifier.padding(start = 4.dp).size(22.dp))
    }
}

// ---- Controls ---------------------------------------------------------------------------

@Composable
fun PrismSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = Prism.colors.green,
            checkedThumbColor = Color.White,
            checkedBorderColor = Color.Transparent,
            uncheckedTrackColor = Prism.colors.fill,
            uncheckedThumbColor = Color.White,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = true,
    color: Color = Prism.colors.accent,
    enabled: Boolean = true,
    large: Boolean = false,
) {
    val bg = when {
        !enabled -> Prism.colors.fill
        filled -> color
        else -> color.copy(alpha = 0.12f)
    }
    val fg = when {
        !enabled -> Prism.colors.tertiaryLabel
        filled -> Color.White
        else -> color
    }
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val shrink by animateFloatAsState(if (pressed) 0.97f else 1f, label = "press")
    Row(
        modifier
            .graphicsLayer { scaleX = shrink; scaleY = shrink }
            .clip(RoundedCornerShape(50))
            .background(bg)
            .background(Color.Black.copy(alpha = if (pressed) 0.12f else 0f))
            .clickable(touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (large) 20.dp else 14.dp, vertical = if (large) 12.dp else 8.dp).heightIn(min = if (large) 32.dp else 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(if (large) 20.dp else 16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = if (large) PrismType.headline else PrismType.subhead.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = fg, maxLines = if (large) 2 else 1)
    }
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Prism.colors.accent,
    background: Color = Prism.colors.fill,
    size: Dp = 40.dp,
) {
    Box(
        modifier.size(size).clip(CircleShape).background(background).clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(size * 0.56f))
    }
}

/** iOS-style segmented control: a sliding white thumb on a grey track. */
@Composable
fun SegmentedControl(
    options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
    spots: Map<Int, dev.prism.android.tour.Spot> = emptyMap(),
) {
    val thumb = if (Prism.colors.isDark) Color(0xFF636366) else Color.White
    val grow = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(modifier.fillMaxWidth().height(44.dp * grow.coerceAtMost(1.5f)).clip(RoundedCornerShape(50)).background(Prism.colors.fill).padding(2.dp)) {
        val w = maxWidth / options.size
        val x by animateFloatAsState(selected.toFloat(), spring(dampingRatio = 0.75f, stiffness = 480f), label = "segment")
        Box(Modifier.offset { IntOffset((w * x).roundToPx(), 0) }.width(w).fillMaxSize().clip(RoundedCornerShape(50)).background(thumb))
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).fillMaxSize().selectable(
                        i == selected, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab,
                    ) { onSelect(i) }.then(spots[i]?.let { Modifier.spot(it) } ?: Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = PrismType.footnote.copy(fontWeight = if (i == selected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium),
                        color = Prism.colors.label,
                    )
                }
            }
        }
    }
}

@Composable
fun Stepper(value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(8.dp)).background(Prism.colors.fill), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 46.dp, height = 32.dp).clickable(enabled = value > range.first, role = Role.Button) { onChange(value - 1) }, contentAlignment = Alignment.Center) {
            Text("−", style = PrismType.title3, color = if (value > range.first) Prism.colors.label else Prism.colors.tertiaryLabel)
        }
        Box(Modifier.width(0.5.dp).height(18.dp).background(Prism.colors.separator))
        Box(Modifier.size(width = 46.dp, height = 32.dp).clickable(enabled = value < range.last, role = Role.Button) { onChange(value + 1) }, contentAlignment = Alignment.Center) {
            Text("+", style = PrismType.title3, color = if (value < range.last) Prism.colors.label else Prism.colors.tertiaryLabel)
        }
    }
}

// ---- Progress ---------------------------------------------------------------------------

enum class BarState { RUNNING, PAUSED, DONE, FAILED }

/**
 * A progress bar in the colours of the Ace logo. For direct downloads it shows the file map:
 * which parts of the file are on disk, as the connections fill it in.
 */
@Composable
fun SpectrumProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    state: BarState = BarState.RUNNING,
    indeterminate: Boolean = false,
    segments: List<SegmentState> = emptyList(),
    total: Long = -1,
    height: Dp = 6.dp,
) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(400), label = "progress")
    val track = Prism.colors.fill
    val solid = when (state) {
        BarState.PAUSED -> Prism.colors.secondaryLabel.copy(alpha = 0.45f)
        BarState.DONE -> Prism.colors.green
        BarState.FAILED -> Prism.colors.red
        BarState.RUNNING -> null
    }
    val shimmer = rememberInfiniteTransition(label = "shimmer")
    val sweep by shimmer.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "sweep")
    val mirror = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) -1f else 1f
    Canvas(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).graphicsLayer { scaleX = mirror }) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val brush: Brush = solid?.let { Brush.linearGradient(listOf(it, it)) } ?: spectrumBrush(size.width)
        when {
            indeterminate && state == BarState.RUNNING -> {
                val w = size.width * 0.3f
                val x = -w + (size.width + w) * sweep
                clipRect(left = x, right = x + w) { drawRoundRect(brush, cornerRadius = r) }
            }
            segments.isNotEmpty() && total > 0 && state != BarState.DONE -> {
                for (s in segments) {
                    if (s.done <= s.start) continue
                    val l = size.width * s.start / total
                    val rr = size.width * s.done / total
                    clipRect(left = l, right = rr.coerceAtLeast(l + 1f)) { drawRect(brush) }
                }
            }
            else -> clipRect(right = size.width * animated) { drawRoundRect(brush, cornerRadius = r) }
        }
    }
}

// ---- Media ------------------------------------------------------------------------------

@Composable
fun KindTile(kind: Kind, modifier: Modifier = Modifier) {
    val (icon, colors) = when (kind) {
        Kind.VIDEO -> AceIcons.Movie to listOf(Spectrum[5], Spectrum[4])
        Kind.AUDIO -> AceIcons.MusicNote to listOf(Spectrum[0], Spectrum[1])
        Kind.FILE -> AceIcons.Description to listOf(Brand.gray, Color(0xFF615C73))
    }
    Box(modifier.background(Brush.linearGradient(colors)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.fillMaxSize(0.42f))
    }
}

/** The site's thumbnail, else a frame of the saved file, else an icon in the colour of its kind. */
@Composable
fun Thumb(remote: String?, localUri: String?, kind: Kind, modifier: Modifier = Modifier, corner: Dp = 16.dp) {
    val context = LocalContext.current
    val local by produceState<ImageBitmap?>(null, localUri, remote) {
        value = if (remote != null || localUri == null || kind == Kind.FILE) null else withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(localUri.toUri(), Size(480, 270), null).asImageBitmap() }.getOrNull()
        }
    }
    Box(modifier.clip(RoundedCornerShape(corner))) {
        KindTile(kind, Modifier.fillMaxSize())
        when {
            remote != null -> AsyncImage(model = remote, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            local != null -> Image(local!!, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** The Ace logo (the launcher artwork) as a rounded tile. */
@Composable
fun AceLogo(modifier: Modifier = Modifier) {
    Image(
        painterResource(R.drawable.ace_logo), contentDescription = "Ace",
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(22)),
    )
}

@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AceLogo(Modifier.size(112.dp))
        Spacer(Modifier.height(18.dp))
        Text(title, style = PrismType.title3, color = Prism.colors.label)
        Spacer(Modifier.height(6.dp))
        Text(message, style = PrismType.subhead, color = Prism.colors.secondaryLabel, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

// ---- Navigation -------------------------------------------------------------------------

enum class Tab(val label: String, val icon: ImageVector) {
    DOWNLOADS("Home", AceIcons.Home),
    BROWSE("Browse", AceIcons.Explore),
    MOVIES("Movies", AceIcons.Movie),
    LIBRARY("My files", AceIcons.VideoLibrary),
    MUSIC("Music", AceIcons.LibraryMusic),
    SETTINGS("Settings", AceIcons.Settings),
}

val TabBarHeight = 64.dp

private val Tab.spot get() = when (this) {
    Tab.DOWNLOADS -> Spot.TAB_DOWNLOADS
    Tab.BROWSE -> Spot.TAB_BROWSE
    Tab.MOVIES -> null
    Tab.LIBRARY -> Spot.TAB_LIBRARY
    Tab.MUSIC -> Spot.TAB_MUSIC
    Tab.SETTINGS -> Spot.TAB_SETTINGS
}

/** Room the floating tab bar takes above the navigation bar: itself and its margin. */
val TabBarSpace = TabBarHeight + 8.dp
/** The side rail's room on tablets. */
val RailSpace = 104.dp

/** The tab bar: a floating glass capsule; the chosen tab sits on its own pill. */
@Composable
fun TabBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier, badge: Int = 0) {
    // Six names must fit side by side: they grow with the phone's text size up to a point.
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val small = if (scale > 1.2f) 1.2f / scale else 1f
    Box(modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(TabBarHeight).floatingGlass(RoundedCornerShape(28.dp)).padding(4.dp)) {
            Tab.entries.forEach { tab -> TabItem(tab, tab == selected, onSelect, small, badge, Modifier.weight(1f).fillMaxSize()) }
        }
    }
}

/** The same tabs down the side, for wide screens. */
@Composable
fun TabRail(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier, badge: Int = 0) {
    Column(
        modifier.padding(start = 16.dp).width(RailSpace - 24.dp).floatingGlass(RoundedCornerShape(28.dp)).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Tab.entries.forEach { tab -> TabItem(tab, tab == selected, onSelect, 1f, badge, Modifier.fillMaxWidth().height(60.dp)) }
    }
}

@Composable
private fun TabItem(tab: Tab, on: Boolean, onSelect: (Tab) -> Unit, small: Float, badge: Int, modifier: Modifier) {
    val color = if (on) Prism.colors.accent else Prism.colors.secondaryLabel
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(if (on) Prism.colors.fill else Color.Transparent).selectable(
            on, interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab,
        ) { onSelect(tab) }.then(tab.spot?.let { Modifier.spot(it) } ?: Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            Icon(tab.icon, tr(tab.label), tint = color, modifier = Modifier.size(24.dp))
            if (tab == Tab.DOWNLOADS && badge > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 8.dp, y = (-4).dp).size(17.dp).clip(CircleShape).background(Prism.colors.red),
                    contentAlignment = Alignment.Center,
                ) { Text(if (badge > 9) "9+" else badge.toString(), style = PrismType.caption2, color = Color.White) }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(tr(tab.label), style = PrismType.caption2.copy(fontSize = PrismType.caption2.fontSize * small), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A short message that slides in at the top and goes away by itself. */
@Composable
fun Banner(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(horizontal = 24.dp).floatingGlass(RoundedCornerShape(50)).padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = PrismType.subhead, color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
