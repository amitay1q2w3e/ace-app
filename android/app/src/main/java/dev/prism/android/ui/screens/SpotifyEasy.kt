package dev.prism.android.ui.screens

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import dev.prism.android.R
import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import java.util.Locale

/** The green of the big Spotify button (dark enough for white text, 4.5:1). */
private val Go = Color(0xFF13843F)
private val GoLight = Color(0xFFE3F6EA)

/**
 * Home's big Spotify card, for a person who only wants the songs of a Spotify playlist: one green button
 * pastes what was copied and downloads the whole list; the other two open the picture guide and My music.
 */
@Composable
internal fun SpotifyEasyCard(onPaste: () -> Unit, onHelp: () -> Unit, onMine: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Prism.colors.card)
            .border(2.dp, Go.copy(alpha = 0.55f), RoundedCornerShape(26.dp)).padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GreenApp(52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("Songs from Spotify"), style = PrismType.title2, color = Prism.colors.label, modifier = Modifier.semantics { heading() })
                Text(tr("Copy a playlist link in Spotify, then tap the green button."), style = PrismType.body, color = Prism.colors.secondaryLabel)
            }
        }
        Spacer(Modifier.height(14.dp))
        BigGreenButton(onPaste)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("❓", tr("How do I do it?"), Modifier.weight(1f), onHelp)
            SoftButton("🎶", tr("My songs"), Modifier.weight(1f), onMine)
        }
    }
}

@Composable
private fun BigGreenButton(onClick: (() -> Unit)?, finger: Boolean = false) {
    val label = tr("Paste and download")
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).shadow(8.dp, RoundedCornerShape(36.dp), ambientColor = Go, spotColor = Go)
                .clip(RoundedCornerShape(36.dp)).background(Go)
                .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
                .padding(horizontal = 20.dp, vertical = 12.dp).semantics { contentDescription = label },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Icon(AceIcons.ContentPaste, null, tint = Color.White, modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Text(label, style = PrismType.title2.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold), color = Color.White)
        }
        if (finger) Finger(Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 26.dp))
    }
}

@Composable
private fun SoftButton(emoji: String, text: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(18.dp)).background(Prism.colors.fill)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Text(emoji, fontSize = 22.sp)
        Spacer(Modifier.width(8.dp))
        Text(text, style = PrismType.headline, color = Prism.colors.label, textAlign = TextAlign.Center)
    }
}

/** One step of the guide: a picture first, then a few words that can be read aloud. */
private class Step(val text: String, val picture: @Composable () -> Unit)

/** Was the guide opened once already? Ace for Mom opens it by itself the first time. */
internal object SpotifyGuideSeen {
    private const val FILE = "ace_spotify_guide"
    fun seen(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("seen", false)
    fun mark(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putBoolean("seen", true) }
}

/**
 * How to bring a Spotify playlist into Ace, in big pictures and very few words, for someone who
 * can't read yet: every step has a speaker that reads it aloud (when the phone has a voice for the language).
 */
@Composable
internal fun SpotifyGuide(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        SpotifyGuidePage(onClose)
    }
}

@Composable
internal fun SpotifyGuidePage(onClose: () -> Unit, scroll: Boolean = true) {
    val context = LocalContext.current
    val voice = rememberVoice(context)
    val steps = listOf(
        Step(tr("Open Spotify. It's the green app.")) { GreenApp(84.dp) },
        Step(tr("Tap the playlist you want.")) { PlaylistPicture() },
        Step(tr("Tap the three dots, or the share arrow.")) { DotsPicture() },
        Step(tr("Tap Share, then Copy link. It's the button with the chain.")) { MenuPicture() },
        Step(tr("Come back to Ace.")) { AcePicture() },
        Step(tr("Tap the big green button: Paste and download.")) { Box(Modifier.padding(horizontal = 6.dp)) { BigGreenButton(null, finger = true) } },
        Step(tr("Wait a little. The songs are on their way.")) { WaitPicture() },
        Step(tr("Tap My songs, pick the playlist and tap Play.")) { PlayPicture() },
    )
    run {
        Column(Modifier.fillMaxSize().background(Prism.colors.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Column((if (scroll) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(12.dp))
                Text(tr("How to bring songs from Spotify"), style = PrismType.largeTitle.copy(fontSize = 30.sp, lineHeight = 36.sp), color = Prism.colors.label, modifier = Modifier.semantics { heading() })
                if (voice.ready) Text(tr("Tap 🔊 and I'll read it to you."), style = PrismType.title3, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(16.dp))
                steps.forEachIndexed { i, s -> StepCard(i + 1, s, if (voice.ready) ({ voice.say(s.text) }) else null) }
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(22.dp)).background(Prism.colors.orange.copy(alpha = 0.13f)).padding(16.dp),
                ) {
                    Text("🤔 " + tr("Didn't work?"), style = PrismType.title3, color = Prism.colors.label)
                    Text(
                        tr("In Spotify tap the three dots and make the playlist public, then try again. Up to 100 songs come from each playlist."),
                        style = PrismType.body.copy(fontSize = 19.sp, lineHeight = 26.sp), color = Prism.colors.label, modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            Box(Modifier.padding(16.dp)) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(32.dp)).background(Prism.colors.accent)
                        .clickable(role = Role.Button) { voice.stop(); onClose() },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                ) {
                    Text("👍 " + tr("Got it!"), style = PrismType.title2, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun StepCard(n: Int, step: Step, onSay: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(24.dp)).background(Prism.colors.card)
            .border(1.dp, Prism.colors.separator, RoundedCornerShape(24.dp)).padding(16.dp),
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 130.dp).clip(RoundedCornerShape(18.dp)).background(GoLight).padding(12.dp), contentAlignment = Alignment.Center) {
            step.picture()
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(Go), contentAlignment = Alignment.Center) {
                Text("$n", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Text(step.text, style = PrismType.title3.copy(fontSize = 22.sp, lineHeight = 29.sp), color = Prism.colors.label, modifier = Modifier.weight(1f))
            if (onSay != null) {
                val read = tr("Read aloud")
                Box(
                    Modifier.padding(start = 8.dp).size(56.dp).clip(CircleShape).background(Prism.colors.fill)
                        .clickable(role = Role.Button, onClick = onSay).semantics { contentDescription = read },
                    contentAlignment = Alignment.Center,
                ) { Text("🔊", fontSize = 26.sp) }
            }
        }
    }
}

// ---- Pictures, drawn here (no Spotify artwork) ----

@Composable
private fun GreenApp(size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Color(0xFF1ED760)), contentAlignment = Alignment.Center) {
        Icon(AceIcons.MusicNote, null, tint = Color.Black, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
private fun Finger(modifier: Modifier = Modifier) = Text("👆", fontSize = 34.sp, modifier = modifier)

@Composable
private fun PlaylistPicture() {
    Column(Modifier.width(250.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Color(0xFFFF9A3C), Color(0xFF8B5CF6), Color(0xFF38A3E0)).forEachIndexed { i, c ->
            val picked = i == 1
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)
                    .border(if (picked) 3.dp else 0.dp, if (picked) Go else Color.Transparent, RoundedCornerShape(12.dp)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(34.dp).clip(RoundedCornerShape(6.dp)).background(c), contentAlignment = Alignment.Center) { Text("🎵", fontSize = 16.sp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth(0.8f).height(9.dp).clip(CircleShape).background(Color(0xFF9A9AA5)))
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.fillMaxWidth(0.5f).height(7.dp).clip(CircleShape).background(Color(0xFFD0D0D8)))
                }
                if (picked) Text("👆", fontSize = 26.sp)
            }
        }
    }
}

@Composable
private fun Circle(content: @Composable () -> Unit) =
    Box(Modifier.size(78.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { content() }

@Composable
private fun DotsPicture() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box {
            Circle { Text("⋮", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = Color.Black) }
            Finger(Modifier.align(Alignment.BottomEnd))
        }
        Text(tr("or"), style = PrismType.title2, color = Color(0xFF333340), modifier = Modifier.padding(horizontal = 18.dp))
        Circle { Icon(AceIcons.Share, null, tint = Color.Black, modifier = Modifier.size(40.dp)) }
    }
}

@Composable
private fun MenuPicture() {
    Column(Modifier.width(260.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MenuRow(AceIcons.Share, tr("Share"), false)
        Text("⬇", fontSize = 22.sp, color = Go, modifier = Modifier.align(Alignment.CenterHorizontally))
        Box {
            MenuRow(AceIcons.Link, tr("Copy link"), true)
            Finger(Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, text: String, picked: Boolean) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (picked) GoLight else Color(0xFFF1F1F4))
            .border(if (picked) 3.dp else 0.dp, if (picked) Go else Color.Transparent, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(text, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = Color.Black)
    }
}

@Composable
private fun AcePicture() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GreenApp(56.dp)
        Arrow()
        Image(painterResource(R.drawable.ace_logo), contentDescription = "Ace", modifier = Modifier.size(84.dp).clip(RoundedCornerShape(22.dp)))
    }
}

/** "Then": points the way the screen reads (left in Hebrew). */
@Composable
private fun Arrow() = Icon(
    AceIcons.ArrowBackIosNew, null, tint = Go,
    modifier = Modifier.padding(horizontal = 10.dp).size(34.dp).graphicsLayer { rotationZ = 180f }, // the icon mirrors itself in Hebrew
)

@Composable
private fun WaitPicture() {
    Column(Modifier.width(240.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("⏳ 🎵 🎵 🎵", fontSize = 34.sp)
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(16.dp).clip(CircleShape).background(Color.White)) {
            Box(Modifier.fillMaxWidth(0.6f).height(16.dp).clip(CircleShape).background(Go))
        }
    }
}

@Composable
private fun PlayPicture() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f, fill = false).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("🎶", fontSize = 22.sp)
            Spacer(Modifier.width(6.dp))
            Text(tr("My songs"), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.Black, maxLines = 1)
        }
        Arrow()
        Box {
            Box(Modifier.requiredSize(74.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(Go), contentAlignment = Alignment.Center) {
                Icon(AceIcons.PlayArrow, null, tint = Color.White, modifier = Modifier.size(48.dp))
            }
            Finger(Modifier.align(Alignment.BottomEnd))
        }
    }
}

// ---- Reading aloud ----

private const val GOOGLE_TTS = "com.google.android.tts"

private class Voice {
    var tts: TextToSpeech? = null
    var ready by mutableStateOf(false)
    fun say(text: String) {
        // Emoji and the gershayim aren't read well; the words are enough.
        val clean = text.filter { it.isLetterOrDigit() || it.isWhitespace() || it in ",.:?!'-" }
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "ace-guide")
    }
    fun stop() { runCatching { tts?.stop() } }
}

/** A voice in Ace's language, if the phone has one; [Voice.ready] stays false otherwise. */
@Composable
private fun rememberVoice(context: Context): Voice {
    val voice = remember { Voice() }
    DisposableEffect(Unit) {
        val locale = if (Lang.id == Lang.HE) Locale.forLanguageTag("he-IL") else Locale.getDefault()
        var closed = false
        // The phone's own voice first; if it has no voice for this language, Google's (most phones have it).
        fun start(engine: String?) {
            runCatching {
                var made: TextToSpeech? = null
                val listener = TextToSpeech.OnInitListener { status ->
                    val t = made ?: return@OnInitListener
                    val ok = if (status == TextToSpeech.SUCCESS) runCatching { t.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED) else TextToSpeech.LANG_NOT_SUPPORTED
                    when {
                        closed -> runCatching { t.shutdown() }
                        ok >= TextToSpeech.LANG_AVAILABLE -> { voice.tts = t; voice.ready = true }
                        engine == null -> { runCatching { t.shutdown() }; start(GOOGLE_TTS) }
                        else -> runCatching { t.shutdown() }
                    }
                }
                made = if (engine == null) TextToSpeech(context.applicationContext, listener) else TextToSpeech(context.applicationContext, listener, engine)
            }
        }
        start(null)
        onDispose { closed = true; runCatching { voice.tts?.stop(); voice.tts?.shutdown() }; voice.tts = null }
    }
    return voice
}
