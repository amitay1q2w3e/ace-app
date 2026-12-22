package dev.prism.android.online

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.MainActivity
import dev.prism.android.lang.Lang
import dev.prism.android.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The Movies tab, with a list put in by hand so nothing is asked over the network. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class MoviesTabTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Before fun start() { Lang.init(ApplicationProvider.getApplicationContext()); Lang.choose(Lang.EN) }

    private fun settle() = repeat(8) { ui.mainClock.advanceTimeBy(300); ui.waitForIdle() }

    private fun shot(s: ActivityScenario<MainActivity>, name: String) {
        val dir = System.getenv("ACE_SHOTS") ?: return
        s.onActivity { a ->
            val v = a.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    @Test fun showsFilmsKeepsThemAcrossTabsAndBackLeavesTheSearchFirst() {
        ui.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            lateinit var vm: MainViewModel
            s.onActivity {
                vm = ViewModelProvider(it)[MainViewModel::class.java]
                vm.welcome.value = null
                vm.movies.films = listOf(Film("a", "The First Film", "1920"), Film("b", "The Second Film", "1931"), Film("c", "The Third Film"))
                vm.movies.loading = false
                vm.movies.loaded = listOf("", null, 1, 0)
            }
            settle()
            ui.onNodeWithContentDescription("Movies").performClick(); settle()
            ui.onNodeWithContentDescription("Movies").assertIsSelected()
            ui.onNodeWithText("The First Film").assertIsDisplayed()
            ui.onNodeWithText("The Second Film").assertExists()
            shot(s, "movies")

            ui.onNodeWithContentDescription("Home").performClick(); settle()
            ui.onNodeWithContentDescription("Movies").performClick(); settle()
            ui.onNodeWithText("The First Film").assertIsDisplayed()

            s.onActivity { vm.movies.query = "keaton"; vm.movies.loaded = listOf("keaton", null, 1, 0) }
            settle()
            s.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            settle()
            assertEquals("", vm.movies.query)
            ui.onNodeWithContentDescription("Movies").assertIsSelected()
        }
    }

    @Test fun onlyKnownShelvesReachTheSearch() {
        assertTrue("collection:(silent_films)" in ArchiveFilms.buildQuery("", "silent_films"))
        assertEquals(ArchiveFilms.buildQuery(""), ArchiveFilms.buildQuery("", "x) OR mediatype:(audio"))
    }
}
