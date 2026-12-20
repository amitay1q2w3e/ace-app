package dev.prism.android.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Brand
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType

/** When the first-run guide may show. Pure logic, covered by FirstRunGuideTest. */
object FirstRunGuideLogic {
    const val PAGE_COUNT = 3

    /**
     * Shown once, on a normal first launch. A share (or other outside) launch is never blocked:
     * the guide is deferred, not marked seen, so it still shows on the next normal launch.
     */
    fun shouldShow(seen: Boolean, launchedFromOutside: Boolean): Boolean = !seen && !launchedFromOutside

    fun isLastPage(page: Int): Boolean = page >= PAGE_COUNT - 1

    /** The page after [page], never past the last one. */
    fun nextPage(page: Int): Int = (page + 1).coerceAtMost(PAGE_COUNT - 1)
}

private data class GuidePage(val icon: ImageVector, val color: Color, val title: String, val body: String)

private val guidePages = listOf(
    GuidePage(
        AceIcons.Share, Brand.pink,
        "Share to Ace",
        "In any app, tap Share and choose Ace. The link opens here, ready to save.",
    ),
    GuidePage(
        AceIcons.ContentPaste, Brand.deepTeal,
        "Paste a link",
        "Copy a video or file link, then paste it on the Downloads tab. Ace finds the best way to save it.",
    ),
    GuidePage(
        AceIcons.PlayArrow, Brand.violet,
        "Browse, play it, then save it",
        "Open the Browse tab and play a video. When Ace spots it, tap the card that pops up to save it.",
    ),
)

/**
 * The first-run guide: three short cards, shown once. [onDone] runs on Skip and on Get started;
 * the caller persists the seen flag there.
 */
@Composable
fun FirstRunGuide(onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val current = guidePages[page]
    val last = FirstRunGuideLogic.isLastPage(page)
    BackHandler { if (page > 0) page-- else onDone() }
    Column(
        Modifier.fillMaxSize().background(Prism.colors.background)
            .statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Skip", style = PrismType.headline, color = Prism.colors.secondaryLabel)
            }
        }
        Spacer(Modifier.weight(1f))
        Column(
            Modifier.fillMaxWidth().semantics { contentDescription = "Step ${page + 1} of ${guidePages.size}: ${current.title}" },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(104.dp).background(current.color, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(current.icon, contentDescription = current.title, tint = Color.White, modifier = Modifier.size(52.dp))
            }
            Spacer(Modifier.height(28.dp))
            Text(current.title, style = PrismType.largeTitle, color = Prism.colors.label, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                current.body, style = PrismType.body, color = Prism.colors.secondaryLabel,
                textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().semantics { contentDescription = "Step ${page + 1} of ${guidePages.size}" },
            horizontalArrangement = Arrangement.Center,
        ) {
            guidePages.indices.forEach { i ->
                Box(
                    Modifier.padding(horizontal = 4.dp).size(if (i == page) 10.dp else 8.dp)
                        .background(if (i == page) Prism.colors.accent else Prism.colors.separator, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (page > 0) {
                TextButton(onClick = { page-- }, modifier = Modifier.heightIn(min = 56.dp)) {
                    Text("Back", style = PrismType.headline)
                }
                Spacer(Modifier.size(12.dp))
            }
            Button(
                onClick = { if (last) onDone() else page = FirstRunGuideLogic.nextPage(page) },
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            ) {
                Text(if (last) "Get started" else "Next", style = PrismType.headline)
            }
        }
    }
}
