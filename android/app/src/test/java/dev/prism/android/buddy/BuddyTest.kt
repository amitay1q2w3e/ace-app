package dev.prism.android.buddy

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.data.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** Ace the monkey: what it does when, and that it flows from one thing to the next without a jump. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class BuddyTest {
    private fun task(id: String, s: Status, p: Float = 0f) = DownloadTask(id, "https://a.b/$id", Kind.AUDIO, id, s, progress = p)
    private fun phase(moment: BuddyPhase? = null, searching: Boolean = false, downloading: Boolean = false, playing: Boolean = false, song: Boolean = playing, music: Boolean = false) =
        buddyPhase(moment, searching, downloading, playing, song, music)
    private fun BuddyMotion.run(seconds: Float) = repeat((seconds * 60).toInt()) { step(1 / 60f) }
    private fun BuddyMotion.body() = floatArrayOf(leftX, leftY, rightX, rightY, tilt, smile * 5, lift, stretch * 20, yaw * 10, pitch * 10, phones * 10, box * 10, lens * 10)

    @Test fun theAppsStateDecides() {
        assertEquals(BuddyPhase.IDLE, phase())
        assertEquals(BuddyPhase.SEARCHING, phase(searching = true, downloading = true, playing = true))
        assertEquals("on Home a download matters more", BuddyPhase.DOWNLOADING, phase(downloading = true, playing = true))
        assertEquals("in Music the song does", BuddyPhase.PLAYING, phase(downloading = true, playing = true, music = true))
        assertEquals(BuddyPhase.PAUSED, phase(song = true, music = true))
        assertEquals(BuddyPhase.DONE, phase(moment = BuddyPhase.DONE, searching = true))
    }

    @Test fun onlyWhatJustHappenedIsAMoment() {
        val done = listOf(task("a", Status.COMPLETED))
        assertNull("finished before Ace opened", buddyMoment(emptyMap(), done))
        assertNull(buddyMoment(mapOf("a" to Status.COMPLETED), done))
        assertEquals(BuddyPhase.DONE, buddyMoment(mapOf("a" to Status.RUNNING), done))
        assertEquals(BuddyPhase.OOPS, buddyMoment(mapOf("a" to Status.RUNNING), listOf(task("a", Status.FAILED))))
        assertNull("canceled on purpose", buddyMoment(mapOf("a" to Status.RUNNING), listOf(task("a", Status.CANCELED))))
        assertEquals(0.5f, buddyProgress(listOf(task("a", Status.RUNNING, 0.8f), task("b", Status.QUEUED, 0.2f), task("c", Status.COMPLETED, 1f))), 0.001f)
    }

    @Test fun everyStateFlowsIntoEveryOther() {
        for (a in BuddyPhase.entries) for (b in BuddyPhase.entries) {
            val m = BuddyMotion().apply { phase = a; run(1.3f) }
            var last = m.body()
            m.phase = b
            repeat(120) {
                m.step(1 / 60f)
                val now = m.body()
                for (i in now.indices) assertTrue("$a to $b, part $i moved ${abs(now[i] - last[i])} in one frame", abs(now[i] - last[i]) < 5.5f)
                last = now
            }
        }
    }

    @Test fun itRestsWhenNothingHappensAndWakesUp() {
        val m = BuddyMotion()
        m.run(10f); assertFalse(m.asleep)
        m.run(15f); assertTrue(m.asleep)
        assertTrue("eyes closed", m.eyes < 0.05f)
        m.phase = BuddyPhase.DOWNLOADING
        assertFalse(m.asleep)
        m.run(60f); assertFalse("never while it works", m.asleep)
        assertTrue(m.eyes > 0.9f || m.time % 3.7f < 0.2f)
        m.phase = BuddyPhase.IDLE; m.run(25f); m.hop(); assertFalse(m.asleep)
    }

    /** With ACE_SHOTS set: a sheet of every state, and of the way from one to the next. */
    @Test fun draws() {
        val px = 260
        val sheets = listOf(
            "ace-states" to BuddyPhase.entries.map { p -> BuddyMotion().apply { phase = p; progress = 0.6f; run(2.45f) } } + BuddyMotion().apply { run(25f) },
            "ace-flow" to BuddyMotion().run { phase = BuddyPhase.SEARCHING; run(2f); listOf(BuddyPhase.DOWNLOADING to 0.0f, null to 0.1f, null to 0.12f, null to 0.3f, BuddyPhase.DONE to 0.1f, null to 0.12f, null to 0.2f, null to 0.3f) }
                .let { steps -> steps.indices.map { n -> BuddyMotion().apply { phase = BuddyPhase.SEARCHING; progress = 0.7f; run(2f); steps.take(n + 1).forEach { (p, t) -> p?.let { phase = it }; run(t) } } } },
        )
        for ((name, all) in sheets) {
            val b = Bitmap.createBitmap(px * 4, px * 2, Bitmap.Config.ARGB_8888)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b.asImageBitmap()), Size(px * 4f, px * 2f)) {
                drawRect(Color(0xFFFCFAFF), size = Size(px * 4f, px.toFloat())); drawRect(Color(0xFF130A26), androidx.compose.ui.geometry.Offset(0f, px.toFloat()))
            }
            val art = BuddyArt()
            all.forEachIndexed { i, m ->
                CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b.asImageBitmap()), Size(px * 4f, px * 2f)) {
                    translate(i % 4 * px + 30f, i / 4 * px + 40f) {
                        val s = this
                        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, s.drawContext.canvas, Size(200f, 200f)) { with(art) { ace(m) } }
                    }
                }
            }
            assertTrue("something is drawn", b.getPixel(px / 2, px / 2 + 20) != b.getPixel(3, 3))
            System.getenv("ACE_SHOTS")?.let { File(it, "$name.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 90, o) } }
        }
    }
}
