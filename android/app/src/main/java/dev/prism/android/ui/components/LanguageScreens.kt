package dev.prism.android.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.prism.android.lang.CustomLanguage
import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import dev.prism.android.ui.icons.AceIcons
import dev.prism.android.ui.theme.Prism
import dev.prism.android.ui.theme.PrismType
import kotlinx.coroutines.delay

/**
 * English, Hebrew, the person's own languages, or a new one. Its title is always in English and Hebrew, so it
 * can be read whatever was chosen before.
 */
@Composable
fun LanguageDialog(onEdit: (String) -> Unit, onClose: () -> Unit) {
    var agree by rememberSaveable { mutableStateOf(false) }
    var delete by remember { mutableStateOf<CustomLanguage?>(null) }
    if (agree) {
        NewLanguageDialog(onCancel = { agree = false }) { name ->
            val c = CustomLanguage("c" + System.currentTimeMillis(), name)
            Lang.save(c)
            Lang.choose(c.id)
            agree = false
            onEdit(c.id)
        }
        return
    }
    delete?.let { c ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text(tr("Delete “{0}”?", c.name)) },
            text = { Text(tr("This language is removed from your phone.")) },
            confirmButton = { TextButton(onClick = { Lang.delete(c.id); delete = null }) { Text(tr("Delete"), color = Prism.colors.red) } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text(tr("Cancel")) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Choose your language\nבחרו שפה", style = PrismType.title3) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                for (id in listOf(Lang.EN, Lang.HE)) LanguageRow(Lang.nameOf(id), Lang.id == id, onClick = { Lang.choose(id) })
                for (c in Lang.customs) LanguageRow(c.name, Lang.id == c.id, onClick = { Lang.choose(c.id) }) {
                    CircleIconButton(AceIcons.Label, tr("Edit") + " " + c.name, onClick = { Lang.choose(c.id); onEdit(c.id) })
                    CircleIconButton(AceIcons.Delete, tr("Delete") + " " + c.name, onClick = { delete = c }, tint = Prism.colors.red, modifier = Modifier.padding(start = 6.dp))
                }
                PillButton(tr("Create your own"), onClick = { agree = true }, icon = AceIcons.Add, filled = false, modifier = Modifier.padding(top = 12.dp))
                Text(tr("You can change this later in Settings."), style = PrismType.footnote, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Continue")) } },
    )
}

@Composable
private fun LanguageRow(name: String, on: Boolean, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp))
            .background(if (on) Prism.colors.accent.copy(alpha = 0.14f) else Prism.colors.fill)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp).heightIn(min = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = PrismType.body, color = Prism.colors.label, modifier = Modifier.weight(1f))
        if (on) Icon(AceIcons.Check, null, tint = Prism.colors.accent, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        trailing()
    }
}

/** The person agrees that the words are theirs. They name the language in the editor. */
@Composable
private fun NewLanguageDialog(onCancel: () -> Unit, onCreate: (String) -> Unit) {
    val name = tr("My language")
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(tr("Create your own")) },
        text = {
            Text(tr("You write this language yourself and Ace doesn't check it. Any words, emoji and characters are fine. It stays on this phone."))
        },
        confirmButton = { TextButton(onClick = { onCreate(name) }) { Text(tr("I agree")) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Cancel")) } },
    )
}

/** Every text of Ace in English, each with a field for the person's own words. Saved while they type. */
@Composable
fun LanguageEditor(id: String, onClose: () -> Unit) {
    val start = remember(id) { Lang.customs.firstOrNull { it.id == id } }
    if (start == null) { LaunchedEffect(id) { onClose() }; return }
    val all = remember { Lang.english() }
    val words = remember(id) { mutableStateMapOf<String, String>().apply { putAll(start.words) } }
    var name by remember(id) { mutableStateOf(start.name) }
    var rtl by remember(id) { mutableStateOf(start.rtl) }
    var query by rememberSaveable { mutableStateOf("") }
    var left by rememberSaveable { mutableStateOf(false) }
    // The list to show is picked when the filter changes, so a text doesn't jump away while it is being written.
    val shown = remember(query, left) {
        val q = query.trim()
        all.filter { (!left || words[it].isNullOrBlank()) && (q.isEmpty() || it.contains(q, true) || words[it]?.contains(q, true) == true) }
    }
    fun save() {
        // Deleted meanwhile, or nothing changed: nothing to write.
        val now = Lang.customs.firstOrNull { it.id == id } ?: return
        val next = CustomLanguage(id, name.trim().ifBlank { start.name }, rtl, words.filterValues { it.isNotBlank() }.toMap())
        if (next != now) Lang.save(next)
    }
    val typed = words.toMap()
    LaunchedEffect(typed, name, rtl) { delay(600); save() }
    DisposableEffect(id) { onDispose { save() } }
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().background(Prism.colors.background).pointerInput(Unit) { detectTapGestures {} }.statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = PrismType.title2, color = Prism.colors.label, maxLines = 1)
                Text(tr("{0} of {1} done", all.count { !typed[it].isNullOrBlank() }, all.size), style = PrismType.footnote, color = Prism.colors.secondaryLabel)
            }
            PillButton(tr("Done"), onClick = onClose)
        }
        LazyColumn(Modifier.weight(1f).testTag("words")) {
            item(key = "\u0000top") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(tr("Name of your language")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Right to left"), style = PrismType.body, color = Prism.colors.label, modifier = Modifier.weight(1f))
                        PrismSwitch(rtl ?: Lang.rtl) { rtl = it }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Show only what's still in English"), style = PrismType.body, color = Prism.colors.label, modifier = Modifier.weight(1f))
                        PrismSwitch(left) { left = it }
                    }
                    Text(tr("Write under each text. What you leave empty stays in English. Where you see {0}, Ace puts a name or a number."), style = PrismType.footnote, color = Prism.colors.secondaryLabel, modifier = Modifier.padding(vertical = 8.dp))
                    OutlinedTextField(query, { query = it }, label = { Text(tr("Search")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
            items(shown, key = { it }) { en ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(Prism.colors.card).padding(12.dp)) {
                    Text(en.trim(), style = PrismType.subhead, color = Prism.colors.label)
                    Spacer(Modifier.size(6.dp))
                    OutlinedTextField(
                        words[en].orEmpty(), { words[en] = it }, placeholder = { Text(tr("Your words")) },
                        modifier = Modifier.fillMaxWidth().testTag("w:$en"),
                    )
                }
            }
        }
    }
}
