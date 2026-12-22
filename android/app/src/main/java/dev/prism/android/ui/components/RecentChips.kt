package dev.prism.android.ui.components

import dev.prism.android.lang.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType

/** Recent searches as a row of chips: tap one to search it again, × to forget it. */
@Composable
fun RecentChips(recent: List<String>, onPick: (String) -> Unit, onRemove: (String) -> Unit, modifier: Modifier = Modifier) {
    if (recent.isEmpty()) return
    LazyRow(
        modifier.padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "icon") { Icon(AceIcons.History, tr("Recent searches"), tint = Prism.colors.secondaryLabel, modifier = Modifier.size(18.dp)) }
        items(recent, key = { it }) { q ->
            Row(
                Modifier.clip(RoundedCornerShape(16.dp)).background(Prism.colors.fill).clickable { onPick(q) }
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(q, style = PrismType.subhead, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
                Spacer(Modifier.width(2.dp))
                Icon(
                    AceIcons.Close, tr("Forget"), tint = Prism.colors.secondaryLabel,
                    modifier = Modifier.size(24.dp).clip(CircleShape).clickable { onRemove(q) }.padding(5.dp),
                )
            }
        }
    }
}
