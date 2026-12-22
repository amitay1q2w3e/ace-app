package dev.prism.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.prism.android.data.RecentSearches
import dev.prism.android.lang.tr
import dev.prism.android.search.Ask
import dev.prism.android.search.SearchContext
import dev.prism.android.search.Suggestion
import dev.prism.android.search.SuggestionKind
import dev.prism.android.tour.Spot
import dev.prism.android.tour.spot
import dev.prism.android.ui.Format
import dev.prism.android.ui.components.CircleIconButton
import dev.prism.android.ui.components.SuggestionList
import dev.prism.android.ui.components.rememberSuggestions
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Brand
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType

/** What Ace understood, in plain words. */
private fun understood(text: String): String? = when (Ask.what(text)) {
    Ask.What.NOTHING, Ask.What.WORDS -> null
    Ask.What.TORRENT -> tr("Torrent. Ace shows what's inside first.")
    Ask.What.SPOTIFY -> tr("Spotify link. Ace finds its songs.")
    Ask.What.SPOTIFY_LISTS -> tr("Spotify playlists. Ace saves all their songs.")
    Ask.What.MANY_LINKS -> tr("Several links. Ace saves them together.")
    Ask.What.YOUTUBE -> tr("YouTube video")
    Ask.What.YOUTUBE_LIST -> tr("YouTube playlist")
    Ask.What.SOUNDCLOUD -> tr("SoundCloud music")
    Ask.What.LINK -> tr("Link from {0}", Format.host(Ask.address(text)))
    Ask.What.SITE -> tr("Website. Ace opens it.")
    Ask.What.QUESTION -> tr("Question. Ace looks on the web.")
}

/**
 * The one place to start: a question, one big field for anything, and one big button. An empty field
 * pastes; with text in it, it goes. Words also get Videos, Songs and Web, each one tap.
 */
@Composable
internal fun HomeBar(
    onAsk: (String) -> Unit, onVideos: (String) -> Unit, onSongs: (String) -> Unit, onWeb: (String) -> Unit,
    onPaste: () -> String?, searches: Boolean, online: ((String) -> List<String>)?, titles: () -> List<String>,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var nothingCopied by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val recent by remember { RecentSearches.flow(context, RecentSearches.LINK) }.collectAsStateWithLifecycle()
    fun send(to: (String) -> Unit, what: String = text) {
        if (what.isBlank()) return
        focus.clearFocus()
        text = ""
        nothingCopied = false
        to(what)
    }
    val kind = Ask.what(text)
    val words = kind == Ask.What.WORDS || kind == Ask.What.QUESTION
    Column(Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 10.dp)) {
        Text(tr("What would you like?"), style = PrismType.largeTitle, color = Prism.colors.label, modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() })
        Text(
            tr("Paste a link or type what you want. Ace does the rest."), style = PrismType.body, color = Prism.colors.secondaryLabel,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 14.dp),
        )
        Column(
            Modifier.fillMaxWidth().spot(Spot.LINK).shadow(if (Prism.colors.isDark) 0.dp else 14.dp, RoundedCornerShape(24.dp), ambientColor = Brand.violet, spotColor = Brand.violet)
                .clip(RoundedCornerShape(24.dp)).background(Prism.colors.card)
                .border(if (focused) 2.dp else 1.dp, if (focused) Prism.colors.accent else Prism.colors.separator, RoundedCornerShape(24.dp)).padding(12.dp),
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(AceIcons.Search, null, tint = Prism.colors.accent, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                val hint = tr("Link, song, video…")
                BasicTextField(
                    value = text, onValueChange = { text = it; nothingCopied = false }, singleLine = true,
                    textStyle = PrismType.body.copy(fontSize = 19.sp, lineHeight = 26.sp, color = Prism.colors.label),
                    cursorBrush = SolidColor(Prism.colors.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onGo = { send(onAsk) }),
                    modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = hint },
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            if (text.isEmpty()) Text(hint, style = PrismType.body.copy(fontSize = 19.sp, lineHeight = 26.sp), color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            inner()
                        }
                    },
                )
                if (text.isNotEmpty()) CircleIconButton(AceIcons.Close, tr("Clear"), onClick = { text = "" }, tint = Prism.colors.secondaryLabel, size = 40.dp)
            }
            val said = if (nothingCopied) tr("Nothing is copied yet. In another app, tap Share or Copy link first.") else understood(text)
            AnimatedVisibility(said != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Row(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (nothingCopied) AceIcons.Info else AceIcons.Check, null, tint = Prism.colors.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(said.orEmpty(), style = PrismType.subhead.copy(fontWeight = FontWeight.SemiBold), color = Prism.colors.label)
                }
            }
            val empty = text.isBlank()
            if (words && searches) {
                // Which kind? Each answer is the button that goes. The likely one comes in full colour.
                val web = kind == Ask.What.QUESTION
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WordChoice(tr("Videos"), AceIcons.Movie, !web, Modifier.weight(1f)) { send(onVideos) }
                    WordChoice(tr("Songs"), AceIcons.MusicNote, !web, Modifier.weight(1f)) { send(onSongs) }
                    WordChoice(tr("Web"), AceIcons.Explore, web, Modifier.weight(1f)) { send(onWeb) }
                }
            } else BigButton(
                if (empty) tr("Paste") else if (words) tr("Search the web") else tr("Go"),
                if (empty) AceIcons.ContentPaste else if (words) AceIcons.Search else AceIcons.Download,
            ) {
                if (!empty) send(onAsk) else {
                    val copied = onPaste()?.takeIf { it.isNotBlank() }
                    if (copied == null) nothingCopied = true
                    // A link goes at once. Copied words are shown first: they may not be meant for Ace.
                    else if (Ask.what(copied) == Ask.What.WORDS || Ask.what(copied) == Ask.What.QUESTION) text = copied.trim().replace('\n', ' ').take(200)
                    else send(onAsk, copied)
                }
            }
        }
        // Recent searches when the field is empty, suggestions while typing words.
        if (searches && focused && (words || text.isBlank())) {
            val where = SearchContext.DOWNLOADS
            val sugg by rememberSuggestions(text, where, recent, online, local = { titles().map { Suggestion(it, SuggestionKind.LOCAL, tr("Downloaded")) } })
            SuggestionList(
                sugg, where, text,
                onPick = { s -> send(onAsk, s.value) },
                onFill = { s -> text = s.value + " " },
                onRemove = { s -> RecentSearches.remove(context, RecentSearches.LINK, s.text) },
                onClearHistory = { RecentSearches.clear(context, RecentSearches.LINK) },
            )
        }
    }
}

/** The main button of a screen: full width, tall, white on Ace's colours (4.5:1 or better along all of it). */
@Composable
internal fun BigButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, detail: String = "", onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brush.horizontalGradient(listOf(Color(0xFFC02B80), Color(0xFF7C3AED))))
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(text, style = PrismType.title3, color = Color.White)
            if (detail.isNotBlank()) Text(detail, style = PrismType.footnote, color = Color.White)
        }
    }
}

/** The second choice next to a [BigButton]. */
@Composable
internal fun BigSecondButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, detail: String = "", onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Prism.colors.card).border(2.dp, Prism.colors.accent, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = Prism.colors.accent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(text, style = PrismType.title3, color = Prism.colors.label)
            if (detail.isNotBlank()) Text(detail, style = PrismType.footnote, color = Prism.colors.secondaryLabel)
        }
    }
}

@Composable
private fun WordChoice(text: String, icon: ImageVector, strong: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink = if (strong) Color.White else Prism.colors.accent
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(if (strong) Color(0xFFB02A8A) else Prism.colors.accent.copy(alpha = 0.12f)).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 68.dp).padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(26.dp))
        Text(text, style = PrismType.headline, color = if (strong) Color.White else Prism.colors.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A link the person copied before opening Ace: one tap. */
@Composable
internal fun CopiedLink(url: String, onGo: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Prism.colors.accent.copy(alpha = 0.12f))
            .clickable(role = Role.Button, onClick = onGo).padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Prism.colors.accent), contentAlignment = Alignment.Center) {
            Icon(AceIcons.Download, null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tr("Get the link you copied"), style = PrismType.headline, color = Prism.colors.label)
            Text(understood(url) ?: Format.host(url), style = PrismType.subhead, color = Prism.colors.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CircleIconButton(AceIcons.Close, tr("Dismiss"), onClick = onDismiss, tint = Prism.colors.secondaryLabel, background = Color.Transparent, size = 44.dp)
    }
}

/** Four big doors for a person who has no link and no words yet. */
@Composable
internal fun HomeDoors(onMusic: () -> Unit, onWeb: () -> Unit, onFiles: () -> Unit, onBooks: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Door(tr("Find music"), AceIcons.MusicNote, Color(0xFFD6277D), Modifier.weight(1f), onMusic)
            Door(tr("Open a website"), AceIcons.Explore, Color(0xFF1677B8), Modifier.weight(1f), onWeb)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Door(tr("My files"), AceIcons.VideoLibrary, Color(0xFF7C3AED), Modifier.weight(1f), onFiles)
            Door(tr("Audiobooks"), AceIcons.Bookmark, Color(0xFF0B7F78), Modifier.weight(1f), onBooks)
        }
    }
}

@Composable
private fun Door(text: String, icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(Prism.colors.card).border(1.dp, Prism.colors.separator, RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(14.dp),
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(color), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(25.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(text, style = PrismType.headline, color = Prism.colors.label)
    }
}
