package dev.prism.android.tour

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.MainActivity
import dev.prism.android.PrismApp
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.data.Status
import dev.prism.android.data.VideoPlaces
import dev.prism.android.lang.Lang
import dev.prism.android.playback.Track
import dev.prism.android.ui.MainViewModel
import org.junit.After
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

/** Continue watching on Home, a show's episodes, and the question before the size limit deletes anything. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class VideoScreensTest {
    @get:Rule val ui = createEmptyComposeRule()
    /** The app the screen uses. AndroidX keeps the first one it saw, so in a full run it can be an earlier test's. */
    private val app get() = vm.getApplication<PrismApp>()
    private val ids = listOf("e1", "e2", "e3")
    private lateinit var vm: MainViewModel

    @Before fun english() { Lang.init(ApplicationProvider.getApplicationContext<Context>()); Lang.choose(Lang.EN) }

    private fun fill() {
        listOf("Garden Days S01E01.mp4", "Garden Days S01E02.mp4", "Garden Days S02E01.mp4").forEachIndexed { i, name ->
            app.downloads.addFinished(DownloadTask(ids[i], "https://x/$i", Kind.VIDEO, name, status = Status.COMPLETED, contentUri = "content://none/$i", savedName = name, savedSize = 5_000_000, durationSec = 1500, finishedAt = 10L + i))
        }
        VideoPlaces.remember(app, Track("e1", "content://none/0", "Garden Days S01E01", isVideo = true), 600_000, 1_500_000)
    }

    @After fun clean() { ids.forEach { app.downloads.remove(it); VideoPlaces.forget(app, it) } }

    private fun settle() = repeat(6) { ui.mainClock.advanceTimeBy(300); ui.waitForIdle() }

    private fun open(use: (ActivityScenario<MainActivity>) -> Unit) {
        ui.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity { vm = ViewModelProvider(it)[MainViewModel::class.java]; vm.welcome.value = null; fill() }
            settle(); use(s)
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

    @Test fun continueWatchingOnHome() = open { s ->
        ui.onNodeWithText("Continue watching").assertIsDisplayed()
        ui.onNodeWithText("15:00 left").assertIsDisplayed()
        shot(s, "continue")
        ui.onNodeWithContentDescription("Remove from Continue watching").performClick(); settle()
        ui.onNodeWithText("Continue watching").assertDoesNotExist()
        assertTrue(app.downloads.tasks.value.any { it.id == "e1" }) // only the reminder goes, never the file
    }

    @Test fun aShowListsItsEpisodes() = open { s ->
        ui.onAllNodesWithText("My files").onLast().performClick(); settle()
        shot(s, "library")
        ui.onNodeWithText("Garden Days").performClick(); settle()
        ui.onNodeWithText("Season 1").assertIsDisplayed()
        ui.onNodeWithText("Season 2").assertIsDisplayed()
        ui.onNodeWithText("Episode 2").assertIsDisplayed()
        shot(s, "show")
    }

    @Test fun theLimitAsksFirst() = open { s ->
        ui.onNodeWithText("Settings").performClick(); settle()
        // performScrollTo waits for the scroll to move, so it needs a running clock.
        ui.mainClock.autoAdvance = true; ui.onNodeWithText("Floating video window").performScrollTo(); ui.mainClock.autoAdvance = false; settle()
        shot(s, "limit")
        ui.onNodeWithText("20 GB").performClick(); settle()
        assertEquals(0, vm.prefs.value.videoLimitGb)
        ui.onNodeWithText("Cancel").performClick(); settle()
        assertEquals(0, vm.prefs.value.videoLimitGb)
        ui.onNodeWithText("20 GB").performClick(); settle()
        ui.onNodeWithText("Turn on").performClick(); settle()
        assertEquals(20, vm.prefs.value.videoLimitGb)
        vm.updatePrefs { it.copy(videoLimitGb = 0) }
    }
}
