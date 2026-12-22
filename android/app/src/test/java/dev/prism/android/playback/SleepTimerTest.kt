package dev.prism.android.playback

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** The sleep timer pauses the real player at the right moment, softly, and leaves the sound as it was. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SleepTimerTest {
    private lateinit var player: ExoPlayer

    @Before fun make() { player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>()).build(); SleepTimer.attach(player); player.playWhenReady = true }
    @After fun drop() { SleepTimer.detach(); player.release() }

    private fun pass(seconds: Long) = ShadowLooper.idleMainLooper(seconds, TimeUnit.SECONDS)

    @Test fun pausesAfterTheTime() {
        SleepTimer.inMinutes(15)
        pass(14 * 60)
        assertTrue(player.playWhenReady)
        assertEquals(1f, player.volume, 0f)
        pass(55)
        assertTrue("fading", player.volume < 0.7f)
        pass(6)
        assertFalse("paused", player.playWhenReady)
        assertEquals("full sound for next time", 1f, player.volume, 0f)
        assertNull(SleepTimer.state.value)
    }

    @Test fun turningItOffKeepsPlaying() {
        SleepTimer.inMinutes(15); pass(14 * 60 + 55); SleepTimer.off(); pass(3600)
        assertTrue(player.playWhenReady)
        assertEquals(1f, player.volume, 0f)
    }

    @Test fun aNewTimeReplacesTheOld() {
        SleepTimer.inMinutes(15); pass(600); SleepTimer.inMinutes(30); pass(600)
        assertTrue(player.playWhenReady)
    }

    @Test fun theEndOfThisOneIsLeftToThePlayer() {
        SleepTimer.atEnd()
        assertTrue(player.pauseAtEndOfMediaItems)
        SleepTimer.off()
        assertFalse(player.pauseAtEndOfMediaItems)
    }

    @Test fun minutesAreRoundedUp() {
        assertEquals(15, SleepTimer.minutesLeft(900_000, 0))
        assertEquals(1, SleepTimer.minutesLeft(900_000, 899_000))
    }
}
