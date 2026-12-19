package dev.prism.android.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** Spec Phase 1: honest quality, YouTube-only client switching, a stale engine, sign-in walls, bad files. */
class Phase1FixesTest {
    @Test fun qualityLabelTellsTheTruth() {
        assertEquals("1080p · MP4", MediaCheck.actualLabel("1080p · MP4", 1080))
        assertEquals("1080p · MP4", MediaCheck.actualLabel("1080p · MP4", 800)) // a wide film
        assertEquals("360p · MP4 (1080p not offered)", MediaCheck.actualLabel("1080p · MP4", 360))
        assertEquals("MP3 · 320k", MediaCheck.actualLabel("MP3 · 320k", 0))
        assertEquals("Best", MediaCheck.actualLabel("Best", 480))
    }

    @Test fun otherClientsOnlyForYouTube() {
        assertEquals(listOf(0, 1, 2), MediaEngine.attemptPlan("https://www.youtube.com/watch?v=abc"))
        assertEquals(listOf(0, 1, 2), MediaEngine.attemptPlan("https://youtu.be/abc"))
        assertEquals(listOf(0, 1, 2), MediaEngine.attemptPlan("https://music.youtube.com/watch?v=abc"))
        assertEquals(listOf(0), MediaEngine.attemptPlan("https://www.instagram.com/reel/abc/"))
        assertEquals(listOf(0), MediaEngine.attemptPlan("https://vimeo.com/1"))
        assertFalse(MediaEngine.isYouTube("https://notyoutube.com/x"))
    }

    @Test fun oldEngineIsStale() {
        val now = java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, 11, 19) }.timeInMillis
        assertFalse(MediaEngine.isStale("2026.12.12", now))
        assertTrue(MediaEngine.isStale("2026.11.01", now))
        assertTrue(MediaEngine.isStale("2025.10.22.233122", now))
        assertTrue(MediaEngine.isStale(null, now))
    }

    @Test fun signInPagesAreSeen() {
        assertTrue(PageExtractor.isLoginPage("https://www.instagram.com/accounts/login/?next=%2Freel%2Fabc%2F"))
        assertTrue(PageExtractor.isLoginPage("https://www.instagram.com/challenge/?next=/"))
        assertTrue(PageExtractor.isLoginPage("https://x.com/i/flow/login"))
        assertFalse(PageExtractor.isLoginPage("https://www.instagram.com/reel/abc/"))
        assertFalse(PageExtractor.isLoginPage(null))
        assertTrue(LoginRequiredException("Instagram").message!!.contains("Browse tab"))
    }

    @Test fun errorsSayWhatHappened() {
        assertEquals(MediaEngine.NEEDS_ACCOUNT, MediaEngine.friendlyError("ERROR: [Instagram] abc: login required"))
        assertTrue(MediaEngine.friendlyError("ERROR: [youtube] x: Sign in to confirm you’re not a bot").contains("not a bot"))
        assertTrue(MediaEngine.friendlyError("ERROR: unable to download video data: HTTP Error 403: Forbidden").contains("Tap Retry"))
    }

    @Test fun a68ByteFileIsNeverMedia() {
        val dir = createTempDir()
        try {
            val text = File(dir, "a.mp4").apply { writeText("{\"error\":\"Forbidden\",\"status\":403}".padEnd(68)) }
            assertEquals(68L, text.length())
            expectNotMedia { MediaCheck.requireMedia(text, wantVideo = true, wantAudio = false) }
            val bin = File(dir, "b.mp4").apply { writeBytes(ByteArray(68) { (it * 7 + 1).toByte() }) }
            expectNotMedia { MediaCheck.requireMedia(bin, wantVideo = true, wantAudio = false) }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun expectNotMedia(block: () -> Unit) {
        try { block(); fail("accepted a file that is not media") } catch (_: NotMediaException) {}
    }
}
