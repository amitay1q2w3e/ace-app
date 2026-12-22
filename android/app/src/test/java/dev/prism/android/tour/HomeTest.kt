package dev.prism.android.tour

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import dev.prism.android.playback.NowPlaying
import dev.prism.android.ui.screens.MiniPlayer
import dev.prism.android.ui.screens.NowPlayingScreen
import dev.prism.android.ui.theme.PrismTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.MainActivity
import dev.prism.android.data.Kind
import dev.prism.android.engine.Analysis
import dev.prism.android.engine.MediaInfo
import dev.prism.android.engine.QualityOption
import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import dev.prism.android.playback.Track
import dev.prism.android.ui.MainViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

/** Home as a new person meets it: one bar, one button, big enough, also with the largest text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class HomeTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var vm: MainViewModel

    @Before fun english() { Lang.init(context); Lang.choose(Lang.EN) }
    @After fun back() { Lang.choose(Lang.EN) }

    private fun settle(n: Int = 6) = repeat(n) { ui.mainClock.advanceTimeBy(300); ui.waitForIdle() }

    private fun open(use: (ActivityScenario<MainActivity>) -> Unit) {
        ui.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity { vm = ViewModelProvider(it)[MainViewModel::class.java]; vm.welcome.value = null; vm.closeAnalysis(); vm.batchDraft.value = null }
            settle()
            use(s)
            vm.closeAnalysis(); vm.batchDraft.value = null
        }
    }

    private fun shot(s: ActivityScenario<MainActivity>, name: String, dialog: Boolean = false) {
        val dir = System.getenv("ACE_SHOTS") ?: return
        s.onActivity { a ->
            val v = if (dialog) ShadowDialog.getLatestDialog().window!!.decorView else a.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(Canvas(b))
            File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    private fun type(text: String) { ui.onNodeWithContentDescription("Link, song, video…").performTextReplacement(text); settle() }

    @Test fun itSaysWhatItUnderstood() = open { s ->
        shot(s, "home")
        type("https://youtu.be/dQw4w9WgXcQ")
        ui.onNodeWithText("YouTube video").assertIsDisplayed()
        ui.onNodeWithText("Go").assertIsDisplayed()
        shot(s, "home-link")
        type("bohemian rhapsody")
        for (t in listOf("Videos", "Songs", "Web")) ui.onNodeWithText(t).assertIsDisplayed()
        ui.onNodeWithText("Songs").assertHeightIsAtLeast(48.dp)
        shot(s, "home-words")
    }

    @Test fun questionsAndSitesOpenTheBrowser() = open {
        type("how to tie a tie")
        ui.onNodeWithText("Web").performClick()
        settle()
        ui.onNodeWithContentDescription("Link, song, video…").assertDoesNotExist() // Browse is open
    }

    @Test fun severalLinksGoTogether() = open {
        type("https://youtu.be/dQw4w9WgXcQ https://vimeo.com/76979871")
        ui.onNodeWithText("Go").performClick()
        assertTrue(vm.batchDraft.value!!.contains("vimeo"))
        vm.batchDraft.value = null
    }

    @Test fun pasteWithNothingCopiedExplains() = open {
        ui.onNodeWithText("Paste").performClick(); settle()
        ui.onNodeWithText("Nothing is copied yet. In another app, tap Share or Copy link first.").assertIsDisplayed()
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", "some song name"))
        ui.onNodeWithText("Paste").performClick(); settle()
        ui.onNodeWithText("Songs").assertIsDisplayed() // copied words are shown, not sent
    }

    @Test fun doorsOpenTheirRooms() = open {
        ui.onNodeWithText("Audiobooks").performClick(); settle()
        shot(it, "door-books")
        ui.onNodeWithText("Search books or writers").assertExists()
    }

    private val video = MediaInfo(
        url = "https://example.com/v", title = "A sunny day at the sea", uploader = "Someone", site = "YouTube", durationSec = 95, thumbnail = null,
        options = listOf(1080, 720, 360).map { QualityOption("v$it", Kind.VIDEO, "${it}p", "MP4", it * 50_000L, "f", height = it) } +
            QualityOption("a", Kind.AUDIO, "MP3", "Audio only · best quality", 3_000_000, "f", audioFormat = "mp3"),
    )

    @Test fun savingIsOneTap() = open { s ->
        vm.showForTest(Analysis.Media(video.url, video)); settle()
        ui.onNodeWithText("Save the video").assertIsDisplayed()
        ui.onNodeWithText("Only the sound").assertIsDisplayed()
        ui.onNodeWithText("720p").assertDoesNotExist()
        shot(s, "sheet", dialog = true)
        ui.onNodeWithText("More choices").performClick(); settle()
        ui.onNodeWithText("720p").assertExists()
    }

    @Test fun aFailedLinkOffersThePage() = open { s ->
        vm.showForTest(Analysis.Failed("https://example.com/x", "No video was found on this page.", null)); settle()
        ui.onNodeWithText("Open the page").assertIsDisplayed()
        shot(s, "sheet-failed", dialog = true)
    }

    @Test fun theLargestTextStillFits() {
        RuntimeEnvironment.setFontScale(2f)
        try {
            open { s ->
                ui.onNodeWithText("Paste").assertIsDisplayed()
                shot(s, "home-large")
                vm.showForTest(Analysis.Media(video.url, video)); settle()
                ui.onNodeWithText("Save the video").assertIsDisplayed()
                shot(s, "sheet-large", dialog = true)
            }
        } finally { RuntimeEnvironment.setFontScale(1f) }
    }

    @Test fun homeInHebrewAndDark() {
        Lang.choose(Lang.HE)
        open { s ->
            ui.onNodeWithText(tr("What would you like?")).assertIsDisplayed()
            shot(s, "he-home")
        }
        Lang.choose(Lang.EN)
        RuntimeEnvironment.setQualifiers("+night")
        open { s -> shot(s, "home-dark") }
    }

    /** The player itself: a real queue needs Android's media service, which these tests don't have. */
    @Test fun thePlayerShowsAndCloses() {
        ui.mainClock.autoAdvance = false
        var closed = false
        val queue = listOf(Track("t1", "file:///1.mp3", "Golden Hour", "The Band"), Track("t2", "file:///2.mp3", "Next One", "The Band"))
        var now by mutableStateOf(NowPlaying(queue[0], true, 60_000, 200_000, 0, queue, false, 0, 0, 0))
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity { a ->
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                a.setContent { PrismTheme(false) { NowPlayingScreen(now, vm.playback, onClose = { closed = true }) } }
            }
            settle()
            ui.onNodeWithText("Golden Hour").assertIsDisplayed()
            shot(s, "player")
            ui.onNodeWithText("Sleep").performClick(); settle()
            ui.onNodeWithText("At the end of this song").assertIsDisplayed()
            shot(s, "sleep", dialog = true)
            ui.onNodeWithText("30 minutes").performClick(); settle()
            ui.onNodeWithText("Stops in 30 min").assertIsDisplayed()
            dev.prism.android.playback.SleepTimer.off(); settle()
            now = now.copy(track = queue[1], index = 1, isPlaying = false); settle()
            ui.onNodeWithText("Next One").assertIsDisplayed()
            ui.onNodeWithContentDescription("Play").assertIsDisplayed()
            shot(s, "player-paused")
            ui.onNodeWithText("Next One").performTouchInput { swipeDown(startY = 0f, endY = 900f, durationMillis = 200) }; settle()
            assertTrue("pulling down closes it", closed)
        }
    }

    @Test fun theMiniPlayerFits() {
        ui.mainClock.autoAdvance = false
        val queue = listOf(Track("t1", "file:///1.mp3", "Golden Hour", "The Band"), Track("t2", "file:///2.mp3", "Next One", "The Band"))
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            var opened = false
            s.onActivity { a ->
                vm = ViewModelProvider(a)[MainViewModel::class.java]
                a.setContent { PrismTheme(false) { MiniPlayer(NowPlaying(queue[0], true, 60_000, 200_000, 0, queue, false, 0, 0, 0), vm.playback, onOpen = { opened = true }, onClose = {}) } }
            }
            settle()
            ui.onNodeWithContentDescription("Pause").assertHeightIsAtLeast(26.dp)
            ui.onNodeWithText("Golden Hour").performClick(); settle(1)
            assertTrue(opened)
        }
    }

    /** The whole way: mini-player, the player growing out of it, and back; and with Reduce motion on. */
    @Test fun thePlayerGrowsOutOfTheMiniPlayer() = open { s ->
        val queue = listOf(Track("t1", "file:///1.mp3", "Golden Hour", "The Band"))
        val f = vm.playback.javaClass.declaredFields.first { it.name == "_now" }.apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") val flow = f.get(vm.playback) as kotlinx.coroutines.flow.MutableStateFlow<NowPlaying?>
        try {
            for (still in listOf(false, true)) {
                s.onActivity { vm.updatePrefs { it.copy(reduceMotion = still) } }
                flow.value = NowPlaying(queue[0], false, 60_000, 200_000, 0, queue, false, 0, 0, 0); settle()
                ui.onNodeWithText("Golden Hour").assertIsDisplayed()
                shot(s, "mini-$still")
                ui.onNodeWithText("Golden Hour").performClick()
                repeat(4) { ui.mainClock.advanceTimeBy(48); ui.waitForIdle(); shot(s, "grow$it-$still") }
                settle()
                ui.onNodeWithContentDescription("Close player").assertIsDisplayed().performClick(); settle()
                ui.onNodeWithContentDescription("Close player").assertDoesNotExist()
                ui.onNodeWithText("Golden Hour").assertIsDisplayed()
            }
            ui.onNodeWithText("Music").performClick(); settle()
            shot(s, "music-now")
        } finally { flow.value = null; vm.updatePrefs { it.copy(reduceMotion = false) }; settle(1) }
    }
}
