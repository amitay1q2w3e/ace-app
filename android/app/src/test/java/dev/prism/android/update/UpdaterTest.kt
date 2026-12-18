package dev.prism.android.update

import dev.prism.android.engine.MediaEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun versions() {
        assertTrue(Updater.isNewer("1.3.0", "1.2.0"))
        assertTrue(Updater.isNewer("v1.10.0", "1.9.9"))
        assertFalse(Updater.isNewer("1.2.0", "1.2.0"))
        assertFalse(Updater.isNewer("1.1.9", "1.2"))
    }

    @Test fun parseManifest() {
        val json = """{"version":"1.3.1","notes":"Fixes","apks":{
            "arm64":{"path":"updates/Ace-arm64.apk","size":100,"sha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
            "32bit":{"path":"updates/Ace-32bit.apk","size":90,"sha256":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}}}"""
        val r = Updater.parse(json, true)!!
        assertEquals("1.3.1", r.version); assertEquals(100L, r.apkSize); assertEquals("Fixes", r.notes)
        assertTrue(r.apkUrl.endsWith("/main/updates/Ace-arm64.apk"))
        assertEquals(90L, Updater.parse(json, false)!!.apkSize)
        assertNull(Updater.parse(json.replace("updates/Ace-arm64.apk", "../evil.apk"), true))
        assertNull(Updater.parse(json.replace("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "xyz"), true))
    }

    @Test fun subtitleLangs() {
        assertEquals("en.*,he.*", MediaEngine.subLangs("EN, he"))
        assertEquals("en.*", MediaEngine.subLangs(";;"))
    }
}
