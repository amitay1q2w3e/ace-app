package dev.prism.android.tour

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.BuildConfig
import dev.prism.android.MainActivity
import dev.prism.android.ui.MainViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The first-time question, What's new and the whole tour, on the app's real screens at phone size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class TourTest {
    @get:Rule val ui = createEmptyComposeRule()
    private lateinit var ace: ActivityScenario<MainActivity>
    private lateinit var activity: MainActivity
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun openAce() {
        ui.mainClock.autoAdvance = false
        ace = ActivityScenario.launch(MainActivity::class.java).onActivity {
            activity = it
            // AndroidX keeps one view model factory per process, so here it still holds the first test's app
            // (and its saved answer). A phone has only one app: ask this test's one.
            ViewModelProvider(it)[MainViewModel::class.java].welcome.value = Welcome.onStart(context)
        }
        settle()
        tap("English")
        tap("Continue")
    }

    @After fun closeAce() { ace.close() }

    /** Lets time pass in small steps: a dialog is its own window and appears a frame after it is asked for. */
    private fun settle() = repeat(6) { ui.mainClock.advanceTimeBy(300); ui.waitForIdle() }

    /** A picture of the screen, only when asked for (ACE_SHOTS=folder). */
    private fun shot(name: String) {
        val dir = System.getenv("ACE_SHOTS") ?: return
        val v = activity.window.decorView
        val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(b))
        java.io.File(dir, "$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
    }

    private fun tap(text: String) { ui.onNodeWithText(text).performClick(); settle() }

    @Test fun yesLightsUpEveryRealButton() {
        tap("Yes, show me around")
        Spot.full.forEachIndexed { i, s ->
            ui.onNodeWithText(s.text).assertIsDisplayed()
            shot("%02d-$s".format(i))
            val r = TourSpots.bounds[s]
            assertTrue("$s was not found on the screen", r != null)
            val tall = activity.resources.displayMetrics.heightPixels
            assertTrue("$s is off the screen: $r", r!!.top >= 0 && r.bottom <= tall && r.height > 20)
            // The tab bar must not cover it.
            if (!s.name.startsWith("TAB_")) assertTrue("$s is under the tab bar: $r", r.bottom <= TourSpots.bounds[Spot.TAB_MUSIC]!!.top)
            tap(if (i < Spot.full.lastIndex) "Next" else "Done")
        }
        assertNull(Welcome.onStart(context)) // and it doesn't come back until the next update
    }

    @Test fun noShowsTheLastThreeVersions() {
        tap("No")
        Changelog.latest.forEach { ui.onNodeWithText("Version ${it.version}").assertExists() }
        assertEquals(3, Changelog.latest.size)
        // The next update goes straight to What's new, without the question.
        tap("OK")
        assertNull(Welcome.onStart(context))
        context.getSharedPreferences("ace_welcome", 0).edit().putInt("doneVersionCode", BuildConfig.VERSION_CODE - 1).commit()
        assertEquals(Welcome.News, Welcome.onStart(context))
        // A real update also asks for the language again, before What's new.
        context.getSharedPreferences("ace_lang", 0).edit().putInt("askedVersionCode", BuildConfig.VERSION_CODE - 1).commit()
        assertEquals(Welcome.Language(Welcome.News), Welcome.onStart(context))
    }

    @Test fun thisVersionHasItsOwnNews() {
        assertEquals("Add ${BuildConfig.VERSION_NAME} to tour/Changelog.kt", BuildConfig.VERSION_NAME, Changelog.all.first().version)
        assertTrue(Changelog.all.all { it.changes.isNotEmpty() })
    }
}
