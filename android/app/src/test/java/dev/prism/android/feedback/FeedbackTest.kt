package dev.prism.android.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackTest {

    @Test fun feedbackGoesToYallaLabsInbox() {
        assertEquals("ace-reviews@muse.ai", Feedback.FEEDBACK_EMAIL)
    }

    @Test fun bodyCarriesPromptsAndFacts() {
        val body = Feedback.body(appVersion = "3.0.9", androidVersion = "14", deviceModel = "Pixel 8")
        assertTrue(body.contains("What happened"))
        assertTrue(body.contains("Steps to reproduce"))
        assertTrue(body.contains("Ace version: 3.0.9"))
        assertTrue(body.contains("Android version: 14"))
        assertTrue(body.contains("Device: Pixel 8"))
    }

    @Test fun crashBodyCarriesDetailsAndFacts() {
        val body = Feedback.crashBody(
            crashDetails = "IllegalStateException: boom\nat MainActivity.onCreate:42",
            appVersion = "3.0.9",
            androidVersion = "14",
            deviceModel = "Pixel 8",
        )
        assertTrue(body.contains("Ace closed while starting"))
        assertTrue(body.contains("Crash details:"))
        assertTrue(body.contains("IllegalStateException: boom"))
        assertTrue(body.contains("Ace version: 3.0.9"))
        assertTrue(body.contains("Android version: 14"))
        assertTrue(body.contains("Device: Pixel 8"))
    }

    @Test fun crashBodyWithoutDetailsOmitsDetailsSection() {
        val body = Feedback.crashBody(appVersion = "3.0.9", androidVersion = "14", deviceModel = "Pixel 8")
        assertTrue(!body.contains("Crash details:"))
    }

    @Test fun subjectsAreStable() {
        assertTrue(Feedback.SUBJECT == "Ace feedback")
        assertTrue(Feedback.CRASH_SUBJECT == "Ace crash report")
    }
}
