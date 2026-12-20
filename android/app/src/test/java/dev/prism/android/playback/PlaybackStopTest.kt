package dev.prism.android.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Swipe-away: the service stops only when nothing is playing or shown. */
class PlaybackStopTest {
    @Test fun stopsWhenNothingQueued() {
        assertTrue(PlaybackService.shouldStopOnTaskRemoved(playWhenReady = true, mediaItemCount = 0, ended = false))
    }

    @Test fun stopsWhenPaused() {
        assertTrue(PlaybackService.shouldStopOnTaskRemoved(playWhenReady = false, mediaItemCount = 3, ended = false))
    }

    @Test fun stopsWhenEnded() {
        assertTrue(PlaybackService.shouldStopOnTaskRemoved(playWhenReady = true, mediaItemCount = 3, ended = true))
    }

    @Test fun keepsPlayingOrBuffering() {
        assertFalse(PlaybackService.shouldStopOnTaskRemoved(playWhenReady = true, mediaItemCount = 3, ended = false))
    }
}
