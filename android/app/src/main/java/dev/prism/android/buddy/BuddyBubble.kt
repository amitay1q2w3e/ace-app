package dev.prism.android.buddy

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.prism.android.data.DownloadTask
import dev.prism.android.lang.tr
import dev.prism.android.lang.trn
import dev.prism.android.ui.components.themedGlass
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlin.math.roundToInt

/** What Ace says on Home: hello, or what is going on. */
@Composable
fun BuddyBubble(tasks: List<DownloadTask>, modifier: Modifier = Modifier) {
    val phase = LocalBuddy.current?.phase ?: BuddyPhase.IDLE
    Text(
        buddyLine(phase, tasks.count { it.status.isActive }, buddyProgress(tasks)),
        style = PrismType.footnote, color = Prism.colors.label, maxLines = 2, overflow = TextOverflow.Ellipsis,
        modifier = modifier.themedGlass(RoundedCornerShape(topStart = 6.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)).padding(horizontal = 12.dp, vertical = 9.dp),
    )
}

internal fun buddyLine(phase: BuddyPhase, active: Int, progress: Float): String = when (phase) {
    BuddyPhase.SEARCHING -> tr("Looking it up…")
    BuddyPhase.DONE -> tr("Done! It's in My files.")
    BuddyPhase.OOPS -> tr("That one didn't work. Try it again below.")
    BuddyPhase.DOWNLOADING -> trn(active, "Saving {0} file · {1}%", "Saving {0} files · {1}%", active, (progress * 100).roundToInt())
    BuddyPhase.PLAYING -> tr("I like this song!")
    BuddyPhase.IDLE, BuddyPhase.PAUSED -> tr("Hi, I'm Ace!")
}
