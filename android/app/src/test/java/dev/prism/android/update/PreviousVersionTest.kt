package dev.prism.android.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviousVersionTest {
    private val sha = "a".repeat(64)
    private fun manifest(url: String = "https://raw.githubusercontent.com/amitay1q2w3e/ace-app/9c1184f/updates/Ace-arm64.apk", hash: String = sha) = """
        {"version":"3.0.7","notes":"","apks":{"arm64":{"path":"updates/Ace-arm64.apk","sha256":"$sha"}},
         "previous":{"version":"3.0.5","apks":{"arm64":{"url":"$url","sha256":"$hash","size":60776267}}}}
    """.trimIndent()

    @Test fun readsThePreviousVersion() {
        val p = Updater.parsePrevious(manifest(), is64 = true)!!
        assertEquals("3.0.5", p.version)
        assertEquals(60776267L, p.size)
        assertEquals(sha, p.sha256)
    }

    @Test fun noPreviousEntryGivesNull() {
        assertNull(Updater.parsePrevious("""{"version":"3.0.7","apks":{}}""", is64 = true))
    }

    @Test fun otherHostsAreRefused() {
        assertNull(Updater.parsePrevious(manifest(url = "https://example.com/Ace.apk"), is64 = true))
    }

    @Test fun badHashIsRefused() {
        assertNull(Updater.parsePrevious(manifest(hash = "xyz"), is64 = true))
    }
}
