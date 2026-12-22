package dev.prism.android.ui.components

import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.prism.android.search.SearchContext
import dev.prism.android.search.Suggestion
import dev.prism.android.search.SuggestionKind
import dev.prism.android.search.Suggestions
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Immutable
data class SuggestState(val items: List<Suggestion> = emptyList(), val loading: Boolean = false, val offline: Boolean = false)

/**
 * Suggestions for [query] in [where]. On-phone ones come at once; online ones ([online], only
 * when not null) after a short pause in typing. A newer query cancels the older one, so a slow
 * answer never replaces a newer list.
 */
@Composable
fun rememberSuggestions(
    query: String,
    where: SearchContext,
    recent: List<String>,
    online: ((String) -> List<String>)?,
    local: () -> List<Suggestion> = { emptyList() },
): State<SuggestState> {
    val localNow by rememberUpdatedState(local)
    val hasOnline = online != null
    val onlineNow by rememberUpdatedState(online)
    return produceState(SuggestState(), query, recent, where, hasOnline) {
        val q = query.trim()
        val near = withContext(Dispatchers.Default) { Suggestions.merge(q, recent, localNow()) }
        val wantsOnline = hasOnline && q.length >= 2 && !Suggestions.looksLikeUrl(q)
        value = SuggestState(near.items, loading = wantsOnline)
        if (!wantsOnline) return@produceState
        delay(250)
        val fetch = onlineNow ?: return@produceState
        val all = withContext(Dispatchers.IO) { Suggestions.merge(q, recent, localNow(), fetch) }
        value = SuggestState(all.items, loading = false, offline = all.offline)
    }
}

/**
 * The suggestions under a search field. Labelled as suggestions, not results: picking one
 * searches (or opens) it, the arrow puts it in the field to keep typing, × forgets a recent one.
 */
@Composable
fun SuggestionList(
    state: SuggestState,
    where: SearchContext,
    query: String,
    onPick: (Suggestion) -> Unit,
    onFill: (Suggestion) -> Unit,
    onRemove: (Suggestion) -> Unit,
    modifier: Modifier = Modifier,
    onClearHistory: (() -> Unit)? = null,
) {
    if (state.items.isEmpty() && !state.loading && !state.offline) return
    Column(modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Prism.colors.card)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            val title = if (query.isBlank()) tr("Recent searches") else tr("Suggestions")
            Text(title.uppercase(), style = PrismType.caption, color = Prism.colors.secondaryLabel, modifier = Modifier.weight(1f))
            if (state.loading) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Prism.colors.secondaryLabel)
            if (query.isBlank() && onClearHistory != null && state.items.isNotEmpty()) {
                Text(
                    tr("Clear"), style = PrismType.subhead, color = Prism.colors.accent,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClearHistory).padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        if (state.offline) {
            Text(
                tr("Offline: showing only what's on this phone."), style = PrismType.footnote, color = Prism.colors.secondaryLabel,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
            )
        }
        state.items.forEach { s -> SuggestionRow(s, where, query, onPick, onFill, onRemove) }
        Spacer(Modifier.size(4.dp))
    }
}

@Composable
private fun SuggestionRow(
    s: Suggestion,
    where: SearchContext,
    query: String,
    onPick: (Suggestion) -> Unit,
    onFill: (Suggestion) -> Unit,
    onRemove: (Suggestion) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onPick(s) }.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(iconFor(s.kind, where), null, tint = Prism.colors.secondaryLabel, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(bold(s.text, query), style = PrismType.body, color = Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = when (s.kind) {
                SuggestionKind.URL -> tr("Open this address")
                else -> Lang.any(s.detail)
            }
            if (sub.isNotBlank()) Text(sub, style = PrismType.footnote, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (s.kind == SuggestionKind.RECENT || s.kind == SuggestionKind.RECENT_URL || s.kind == SuggestionKind.VISITED) {
            CircleIconButton(AceIcons.Close, tr("Forget {0}", s.text), onClick = { onRemove(s) }, tint = Prism.colors.tertiaryLabel, background = androidx.compose.ui.graphics.Color.Transparent, size = 36.dp)
        }
        if (s.kind != SuggestionKind.URL) {
            Icon(
                AceIcons.ArrowUpward, tr("Put in the search field"), tint = Prism.colors.tertiaryLabel,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).clickable { onFill(s) }.padding(9.dp).rotate(-45f),
            )
        }
    }
}

private fun iconFor(kind: SuggestionKind, where: SearchContext): ImageVector = when (kind) {
    SuggestionKind.RECENT -> AceIcons.History
    SuggestionKind.RECENT_URL, SuggestionKind.URL -> AceIcons.Link
    SuggestionKind.VISITED -> AceIcons.Explore
    SuggestionKind.BOOKMARK -> AceIcons.Bookmark
    SuggestionKind.LOCAL -> when (where) {
        SearchContext.LIBRARY, SearchContext.DOWNLOADS -> AceIcons.Folder
        else -> AceIcons.LibraryMusic
    }
    SuggestionKind.ONLINE -> AceIcons.Search
}

/** The part of [text] that matches [query] in bold. */
private fun bold(text: String, query: String): AnnotatedString = buildAnnotatedString {
    append(text)
    val q = query.trim()
    if (q.isEmpty()) return@buildAnnotatedString
    val at = text.indexOf(q, ignoreCase = true)
    if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), at, at + q.length)
}
