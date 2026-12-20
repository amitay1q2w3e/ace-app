package dev.prism.android

import android.content.Intent
import dev.prism.android.playback.PlaybackService
import dev.prism.android.service.Notifications
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalLaunchTest {
    @Test
    fun externalIntentIsRecognizedButNormalLaunchClearsTheGate() {
        assertTrue(isExternalLaunchAction(Intent.ACTION_SEND))
        assertTrue(isExternalLaunchAction(PlaybackService.ACTION_SHOW_PLAYER))
        assertTrue(isExternalLaunchAction(Notifications.ACTION_SHOW_LIBRARY))
        assertTrue(isExternalLaunchAction(Notifications.ACTION_SHOW_DOWNLOADS))

        assertFalse(isExternalLaunchAction(Intent.ACTION_MAIN))
        assertFalse(isExternalLaunchAction(null))
    }
}
