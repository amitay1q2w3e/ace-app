package dev.prism.android.buddy

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.MainActivity
import dev.prism.android.playback.NowPlaying
import dev.prism.android.playback.Playback
import dev.prism.android.playback.Track
import dev.prism.android.data.Prefs
import dev.prism.android.ui.screens.NowPlayingScreen
import dev.prism.android.ui.theme.PrismTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** One Ace that flies from place to place: found on the screen by the mint of its fur. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class BuddyLayerTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun ActivityScenario<MainActivity>.picture(name: String): Bitmap {
        lateinit var b: Bitmap
        onActivity { a -> val v = a.window.decorView; b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)) }
        System.getenv("ACE_SHOTS")?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 90, o) } }
        return b
    }

    /** The middle of everything mint, in dp, or null. */
    private fun Bitmap.ace(): Pair<Int, Int>? {
        var x = 0L; var y = 0L; var n = 0
        for (j in 0 until height step 3) for (i in 0 until width step 3) {
            val p = getPixel(i, j); val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
            if (g > 160 && b > 150 && g - r in 35..110) { x += i; y += j; n++ }
        }
        return if (n < 60) null else (x / n / 2).toInt() to (y / n / 2).toInt()
    }

    private fun run(rtl: Boolean, still: Boolean) {
        ui.mainClock.autoAdvance = false
        val buddy = Buddy()
        var seat by mutableStateOf<Seat?>(Seat.HOME)
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity { it.setContent {
                CompositionLocalProvider(LocalBuddy provides buddy, LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        BuddySeat(Seat.HOME, 80.dp, Modifier.align(Alignment.TopStart).padding(0.dp))
                        BuddySeat(Seat.MUSIC, 80.dp, Modifier.align(Alignment.BottomEnd))
                    }
                    BuddyLayer(buddy, seat, still)
                }
            } }
            fun wait(ms: Long) { ui.mainClock.advanceTimeBy(ms); ui.waitForIdle() }
            repeat(4) { wait(400) }
            val a = s.picture("fly-0-$rtl-$still").ace()!!
            assertEquals("starts on its seat", if (rtl) 320f else 40f, a.first.toFloat(), 14f)
            ui.runOnUiThread { seat = Seat.MUSIC }
            // Two steps: the window draws a change in the pass after it.
            wait(100); wait(80)
            val b = s.picture("fly-1-$rtl-$still").ace()!!
            if (still) assertTrue("no flight with reduced motion: $b", b.second > 600) else assertTrue("on its way: $b", b.second in 60..640)
            repeat(5) { wait(400) }
            val c = s.picture("fly-2-$rtl-$still").ace()!!
            assertEquals(if (rtl) 40f else 320f, c.first.toFloat(), 14f)
            assertTrue("arrived: $c", c.second > 660)
            ui.runOnUiThread { seat = null }
            repeat(3) { wait(300) }
            assertEquals("no seat, no Ace", null, s.picture("fly-3-$rtl-$still").ace())
        }
    }

    @Test fun fliesToTheNextSeat() = run(rtl = false, still = false)
    @Test fun fliesInHebrew() = run(rtl = true, still = false)
    @Test fun jumpsThereWithReducedMotion() = run(rtl = false, still = true)

    @Test fun sitsOnThePlayer() {
        ui.mainClock.autoAdvance = false
        val context = ApplicationProvider.getApplicationContext<Context>()
        val t = Track("1", "file:///a.mp3", "Golden Hour", "The Band")
        val now = NowPlaying(t, true, 60_000, 200_000, 0, listOf(t), false, 0, 0, 0)
        val buddy = Buddy().apply { phase = BuddyPhase.PLAYING; motion.phase = BuddyPhase.PLAYING; repeat(150) { motion.step(1 / 60f) } }
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity { it.setContent { PrismTheme(false) { CompositionLocalProvider(LocalBuddy provides buddy) {
                NowPlayingScreen(now, Playback(context) { Prefs() }, onClose = {}, still = true)
                BuddyLayer(buddy, Seat.PLAYER, still = false)
            } } } }
            repeat(5) { ui.mainClock.advanceTimeBy(400); ui.waitForIdle() }
            val at = s.picture("player-ace").ace()
            assertTrue("on the edge of the panel: $at", at != null && at.first > 230 && at.second in 280..460)
        }
    }
}
