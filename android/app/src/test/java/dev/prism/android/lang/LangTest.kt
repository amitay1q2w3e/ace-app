package dev.prism.android.lang

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.MainActivity
import dev.prism.android.tour.Changelog
import dev.prism.android.tour.Spot
import dev.prism.android.tour.Welcome
import dev.prism.android.ui.MainViewModel
import dev.prism.android.ui.components.Tab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The languages: every text has Hebrew, a wrong or half-made language can't break Ace, and the screens work. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class LangTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun start() { Lang.init(context); Lang.choose(Lang.EN) }
    @After fun english() = Lang.choose(Lang.EN)

    private fun settle() = repeat(6) { ui.mainClock.advanceTimeBy(300); ui.waitForIdle() }
    private fun tap(text: String) { ui.onNodeWithText(text).performClick(); settle() }

    private fun open(welcome: Welcome?, use: (ActivityScenario<MainActivity>) -> Unit) {
        ui.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity { ViewModelProvider(it)[MainViewModel::class.java].welcome.value = welcome }
            settle()
            use(s)
        }
    }

    private fun shot(s: ActivityScenario<MainActivity>, name: String) {
        val dir = System.getenv("ACE_SHOTS") ?: return
        s.onActivity { a ->
            val v = a.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    @Test fun everyTextInTheCodeHasHebrew() {
        val known = Lang.english().toSet()
        val lit = """"((?:[^"\\]|\\.)*)""""
        val used = mutableSetOf<String>()
        File("src/main/java").walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val s = f.readText()
            Regex("""\btr\(\s*$lit""").findAll(s).forEach { used += it.groupValues[1] }
            Regex("""\btrn\(.*?, $lit, $lit""").findAll(s).forEach { used += it.groupValues[1]; used += it.groupValues[2] }
        }
        assertTrue("only ${used.size} texts found", used.size > 500)
        val texts = used.map { it.replace("\\n", "\n").replace("\\\"", "\"") } + EngineText.all +
            Spot.entries.flatMap { listOf(it.title, it.text) } + Changelog.all.flatMap { v -> v.changes.map { it.text } } + Tab.entries.map { it.label }
        assertEquals("Add these to assets/lang/he.json", emptyList<String>(), texts.filter { it !in known }.distinct())
    }

    @Test fun hebrewKeepsEveryValue() {
        Lang.choose(Lang.HE)
        val slot = Regex("""\{\d\}""")
        // "1 song" may be written as a word; every other value must be in the Hebrew too.
        val lost = Lang.english().filter { en ->
            val he = tr(en)
            val a = slot.findAll(en).map { it.value }.toSet(); val b = slot.findAll(he).map { it.value }.toSet()
            (b - a).isNotEmpty() || (a - b).size > 1 || (a != b && ("אחד" !in he && "אחת" !in he))
        }
        assertEquals(emptyList<String>(), lost)
        assertTrue(Lang.rtl)
        assertEquals("הגדרות", tr("Settings"))
    }

    @Test fun engineErrorsAreTranslatedAndUnknownOnesStay() {
        Lang.choose(Lang.HE)
        assertEquals("ההורדה נכשלה (HTTP 503)", Lang.any("Download failed (HTTP 503)"))
        assertTrue(Lang.any("This post needs a sign-in.\nDetails: x").startsWith("הפוסט הזה דורש כניסה לחשבון.\nפרטים: "))
        assertEquals("yt-dlp said 42", Lang.any("yt-dlp said 42"))
        Lang.choose(Lang.EN)
        assertEquals("Download failed (HTTP 503)", Lang.any("Download failed (HTTP 503)"))
    }

    @Test fun anyWordsAreFineAndWhatIsMissingStaysEnglish() {
        val c = CustomLanguage("c1", "🐒", words = mapOf("Music" to "🎵🔥 \$1 \\ {9}", "Library" to "  ", "Deleted {0}" to "{0}{0} 💥 {7} {"))
        Lang.save(c); Lang.choose("c1")
        assertEquals("🎵🔥 \$1 \\ {9}", tr("Music"))
        assertEquals("Library", tr("Library"))
        assertEquals("33 💥 {7} {", tr("Deleted {0}", 3))
        assertFalse(Lang.rtl)
        // Kept for the next start.
        Lang.init(context)
        assertEquals("c1", Lang.id)
        assertEquals("🐒", Lang.nameOf("c1"))
        Lang.save(c.copy(words = mapOf("Music" to "מוזיקה")))
        assertTrue(Lang.rtl)
        Lang.delete("c1")
        assertEquals(Lang.EN, Lang.id)
        assertEquals("Music", tr("Music"))
    }

    @Test fun brokenSavedLanguageOpensInEnglish() {
        context.getSharedPreferences("ace_lang", 0).edit().putString("customs", "{oops").putString("chosen", "gone").commit()
        Lang.init(context)
        assertEquals("Music", tr("Music"))
        assertEquals(Lang.EN, Lang.id)
    }

    @Test fun aNewInstallAsksForTheLanguageFirst() {
        context.getSharedPreferences("ace_lang", 0).edit().clear().commit()
        context.getSharedPreferences("ace_welcome", 0).edit().clear().commit()
        assertEquals(Welcome.Language(Welcome.Ask), Welcome.onStart(context))
        open(Welcome.onStart(context)) {
            tap("עברית")
            tap(tr("Continue"))
            assertEquals(Lang.HE, Lang.id)
            assertFalse(Lang.shouldAsk(context))
            ui.onNodeWithText(tr("Is this your first time with Ace?")).assertIsDisplayed()
        }
    }

    @Test fun aPersonWritesTheirOwnLanguage() {
        open(Welcome.Language(null)) { s ->
            tap("Create your own")
            tap("I agree")
            ui.onNodeWithText("Name of your language").performTextReplacement("Monkey talk"); settle()
            shot(s, "editor-top")
            ui.onNodeWithText("Search").performTextReplacement("Free classics"); settle()
            ui.onNodeWithTag("w:Free classics read aloud. Ace remembers where you stopped in every book.").assertExists()
            ui.onNodeWithText("Free classics").performTextReplacement("Settings"); settle()
            ui.onNodeWithTag("w:Settings").performTextReplacement("🐒🎶"); settle()
            shot(s, "editor")
            tap("Done")
            // Shown at once, and in the list to change it later.
            ui.onNodeWithContentDescription("🐒🎶").assertExists()
            assertEquals("Monkey talk", Lang.customs.single().name)
            ui.onNodeWithText("Monkey talk").assertExists()
            ui.onNodeWithContentDescription("Edit Monkey talk").performClick(); settle()
            ui.onNodeWithTag("words").assertExists()
            tap("Done")
            ui.onNodeWithContentDescription("Delete Monkey talk").performClick(); settle()
            tap("Delete")
            ui.onAllNodesWithText("Monkey talk").assertCountEquals(0)
            assertEquals(Lang.EN, Lang.id)
        }
    }

    @Test fun everyTabOpensInHebrew() {
        Lang.choose(Lang.HE)
        open(null) { s ->
            for (t in Tab.entries) {
                ui.onNodeWithContentDescription(tr(t.label)).performClick(); settle()
                shot(s, "he-$t")
            }
        }
    }

    @Test fun theTourWorksInHebrew() {
        Lang.choose(Lang.HE)
        open(Welcome.Guide(Spot.full)) { s ->
            Spot.full.forEachIndexed { i, spot ->
                ui.onNodeWithText(tr(spot.text)).assertIsDisplayed()
                shot(s, "he-tour-%02d".format(i))
                tap(tr(if (i < Spot.full.lastIndex) "Next" else "Done"))
            }
        }
    }
}
