package dev.prism.android.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PlaybackConnectionTest {
    @Test
    fun failedControllerConnectionUsesFailurePath() {
        var ready = false
        var failed = false

        deliverControllerResult(
            Result.failure<Unit>(IOException("service unavailable")),
            onReady = { ready = true },
            onFailure = { failed = true },
        )

        assertTrue(failed)
        assertFalse(ready)
    }
}
