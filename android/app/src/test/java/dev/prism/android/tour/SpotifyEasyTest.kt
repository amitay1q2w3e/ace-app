package dev.prism.android.tour

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.core.app.ActivityScenario
import dev.prism.android.MainActivity
import android.graphics.Canvas
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.lang.Lang
import dev.prism.android.music.SpotifyImport
import dev.prism.android.ui.screens.SpotifyEasyCard
import dev.prism.android.ui.screens.SpotifyGuidePage
import dev.prism.android.ui.theme.PrismTheme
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

/** The big Spotify button and its picture guide, in Hebrew, right to left, big enough to tap. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h2800dp-xhdpi")
class SpotifyEasyTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun hebrew() { Lang.init(context); Lang.choose(Lang.HE) }
    @After fun english() = Lang.choose(Lang.EN)

    private var scenario: ActivityScenario<MainActivity>? = null
    @After fun close() { scenario?.close() }

    /** Shows [content] in Ace's own window, as the app draws it (Hebrew, right to left). */
    private fun show(content: @Composable () -> Unit) {
        ui.mainClock.autoAdvance = false
        scenario = ActivityScenario.launch(MainActivity::class.java).also { s -> s.onActivity { it.setContent { PrismTheme(false) { content() } } } }
        repeat(6) { ui.mainClock.advanceTimeBy(300); ui.waitForIdle() }
    }

    private fun shot(name: String) {
        val dir = System.getenv("ACE_SHOTS") ?: return
        runCatching {
            scenario!!.onActivity { a ->
                val v = a.window.decorView
                val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
                v.draw(Canvas(b))
                File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
            }
        }.onFailure { println("shot $name: $it") }
    }

    @Test fun theCardPastesWithOneBigTap() {
        var pasted = 0; var help = 0
        show { Box(Modifier.padding(vertical = 40.dp, horizontal = 12.dp)) { SpotifyEasyCard(onPaste = { pasted++ }, onHelp = { help++ }, onMine = {}) } }
        ui.onNodeWithText("שירים מספוטיפי").assertIsDisplayed()
        ui.onNodeWithContentDescription("הדבקה והורדה").assertHeightIsAtLeast(64.dp).performClick(); ui.waitForIdle()
        ui.onNodeWithText("איך עושים את זה?").performClick(); ui.waitForIdle()
        assertEquals(1, pasted); assertEquals(1, help)
        shot("mom-card")
    }

    @Test fun theGuideShowsEveryStepInHebrew() {
        var closed = false
        show { SpotifyGuidePage(onClose = { closed = true }, scroll = false) }
        for (t in listOf("איך מביאים שירים מספוטיפי", "פותחים את ספוטיפי. זאת האפליקציה הירוקה.", "מחכים קצת. השירים בדרך.", "לא עבד?"))
            ui.onNodeWithText(t, substring = true).assertIsDisplayed()
        shot("mom-guide")
        ui.onNodeWithText("הבנתי!", substring = true).performClick(); ui.waitForIdle()
        assertTrue(closed)
    }

    @Test fun shortSpotifyLinksAreKnown() {
        assertTrue(SpotifyImport.hasShort("https://spotify.link/AbC12xYz9"))
        assertTrue(SpotifyImport.hasShort("שמעי את זה spotify.link/AbC12xYz9"))
        assertFalse(SpotifyImport.hasShort("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc"))
        assertFalse(SpotifyImport.hasShort("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(dev.prism.android.search.Ask.What.SPOTIFY, dev.prism.android.search.Ask.what("https://spotify.link/AbC12xYz9"))
    }
}
