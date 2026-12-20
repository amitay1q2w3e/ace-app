package dev.prism.android.feedback

import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackTest {

    @Test fun bodyCarriesPromptsAndFacts() {
        val body = Feedback.body(appVersion = "3.0.9", androidVersion = "14", deviceModel = "Pixel 8")
        assertTrue(body.contains("What happened"))
        assertTrue(body.contains("Steps to reproduce"))
        assertTrue(body.contains("Ace version: 3.0.9"))
        assertTrue(body.contains("Android version: 14"))
        assertTrue(body.contains("Device: Pixel 8"))
    }

    @Test fun subjectIsStable() {
        assertTrue(Feedback.SUBJECT == "Ace feedback")
    }
}
