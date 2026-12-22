package dev.prism.android.update

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviousVersionTest {
    private val sha = "a".repeat(64)
    private fun manifest(url: String = "https://raw.githubusercontent.com/amitay1q2w3e/ace-app/9c1184f/updates/Ace-arm64.apk", hash: String = sha) = """
        {"version":"3.0.7","notes":"","apks":{"arm64":{"path":"updates/Ace-arm64.apk","sha256":"$sha"}},
         "previous":{"version":"3.0.5","apks":{"arm64":{"url":"$url","sha256":"$hash","size":60776267}}}}
    """.trimIndent()

    @Test fun readsThePreviousVersion() {
        val p = Updater.parseOlder(manifest(), is64 = true).single()
        assertEquals("3.0.5", p.version)
        assertEquals(60776267L, p.size)
        assertEquals(sha, p.sha256)
    }

    @Test fun noPreviousEntryGivesNull() {
        assertEquals(emptyList<Updater.Previous>(), Updater.parseOlder("""{"version":"3.0.7","apks":{}}""", is64 = true))
    }

    @Test fun otherHostsAreRefused() {
        assertEquals(emptyList<Updater.Previous>(), Updater.parseOlder(manifest(url = "https://example.com/Ace.apk"), is64 = true))
    }

    @Test fun badHashIsRefused() {
        assertEquals(emptyList<Updater.Previous>(), Updater.parseOlder(manifest(hash = "xyz"), is64 = true))
    }

    @Test fun offersTheThreeNewestWithoutTheBrokenOne() {
        val url = "https://raw.githubusercontent.com/amitay1q2w3e/ace-app/9c1184f/updates/Ace-arm64.apk"
        val list = listOf("3.0.5", "3.0.11", "3.0.6", "3.0.12", "3.0.7", "3.1.0").joinToString(",") {
            """{"version":"$it","apks":{"arm64":{"url":"$url","sha256":"$sha","size":1}}}"""
        }
        val older = Updater.parseOlder("""{"version":"3.1.0","apks":{},"older":[$list]}""", is64 = true)
        assertEquals(listOf("3.0.12", "3.0.11", "3.0.7"), Updater.offer(older, "3.1.0").map { it.version })
        assertEquals(listOf("3.0.5"), Updater.offer(older, "3.0.7").map { it.version })
    }
}
