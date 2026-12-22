package dev.prism.android.ui.components

import dev.prism.android.lang.tr
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.prism.android.tour.Changelog
import dev.prism.android.tour.Spot
import dev.prism.android.tour.TourSpots
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType

/**
 * The guided tour: the app goes dark except for one real button at a time, with a few words about
 * it. Tap anywhere (or Next) to go on. It opens each stop's tab through [onTab].
 */
@Composable
fun TourOverlay(stops: List<Spot>, onTab: (Tab) -> Unit, still: Boolean, onEnd: () -> Unit) {
    var i by rememberSaveable(stops) { mutableIntStateOf(0) }
    val stop = stops.getOrNull(i)
    LaunchedEffect(stop) {
        if (stop == null) return@LaunchedEffect onEnd()
        onTab(stop.tab)
        TourSpots.current = stop
    }
    DisposableEffect(Unit) { onDispose { TourSpots.current = null } }
    BackHandler { if (i > 0) i-- else onEnd() }
    if (stop == null) return

    val hole = TourSpots.bounds[stop]
    val pulse = if (still) 0.5f else rememberInfiniteTransition(label = "tour").animateFloat(
        0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ring",
    ).value
    val ring = Prism.colors.accent
    BoxWithConstraints(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = tr("Next")) { i++ },
    ) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color.Black.copy(alpha = 0.76f))
            if (hole != null) {
                val pad = 6.dp.toPx()
                val at = Offset(hole.left - pad, hole.top - pad)
                val size = Size(hole.width + 2 * pad, hole.height + 2 * pad)
                val round = CornerRadius(16.dp.toPx())
                drawRoundRect(Color.Black, at, size, round, blendMode = BlendMode.Clear)
                drawRoundRect(ring.copy(alpha = 0.55f + 0.45f * pulse), at, size, round, style = Stroke((2f + 2f * pulse).dp.toPx()))
            }
        }
        val density = LocalDensity.current
        val tall = constraints.maxHeight.toFloat()
        val below = hole != null && hole.center.y < tall / 2
        val place = when {
            hole == null -> Modifier.align(Alignment.Center)
            below -> Modifier.align(Alignment.TopCenter).padding(top = with(density) { hole.bottom.toDp() } + 20.dp)
            else -> Modifier.align(Alignment.BottomCenter).padding(bottom = with(density) { (tall - hole.top).coerceAtLeast(0f).toDp() } + 20.dp)
        }
        Column(
            place.then(if (hole == null) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier)
                .padding(horizontal = 20.dp).widthIn(max = 420.dp).fillMaxWidth()
                .clip(RoundedCornerShape(20.dp)).background(Prism.colors.card).padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(stop.title), style = PrismType.title3, color = Prism.colors.label, modifier = Modifier.weight(1f))
                dev.prism.android.buddy.BuddySeat(dev.prism.android.buddy.Seat.TOUR, 72.dp)
            }
            Text(tr(stop.text), style = PrismType.body, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(top = 6.dp, end = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (stops.size > 1) Text(tr("{0} of {1}", i + 1, stops.size), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
                Spacer(Modifier.weight(1f))
                if (i < stops.lastIndex) TextButton(onClick = onEnd) { Text(tr("Skip")) }
                TextButton(onClick = { i++ }) { Text(if (i < stops.lastIndex) tr("Next") else tr("Done")) }
            }
        }
    }
}

/** Asked once, the first time Ace opens with the tour in it. */
@Composable
fun FirstTimeDialog(onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        title = { Text(tr("Is this your first time with Ace?")) },
        text = { Text(tr("Yes shows you around, button by button. No shows only what's new.")) },
        confirmButton = { TextButton(onClick = onYes) { Text(tr("Yes, show me around")) } },
        dismissButton = { TextButton(onClick = onNo) { Text(tr("No")) } },
    )
}

/** What the last 3 versions added. "Show me" lights up the button itself. */
@Composable
fun WhatsNewDialog(onShow: (Spot) -> Unit, onTour: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("What's new in Ace")) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Changelog.latest.forEachIndexed { n, v ->
                    Text(
                        tr("Version {0}", v.version), style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label,
                        modifier = Modifier.padding(top = if (n == 0) 0.dp else 16.dp),
                    )
                    v.changes.forEach { c ->
                        Text("• " + tr(c.text), style = PrismType.subhead, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(top = 6.dp))
                        c.spot?.let { s ->
                            Box(Modifier.clip(RoundedCornerShape(8.dp)).clickable { onShow(s) }.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Text(tr("Show me"), style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.accent)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("OK")) } },
        dismissButton = { TextButton(onClick = onTour) { Text(tr("Full tour")) } },
    )
}
