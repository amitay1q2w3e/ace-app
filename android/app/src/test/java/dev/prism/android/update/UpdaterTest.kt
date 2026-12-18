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

    @Test fun assetChoice() {
        val names = listOf("Ace-1.3.0-arm64.apk", "Ace-1.3.0-32bit-older-phones.apk", "Ace-1.3.0-x86_64.apk", "notes.txt")
        assertEquals("Ace-1.3.0-arm64.apk", Updater.pickAsset(names, true))
        assertEquals("Ace-1.3.0-32bit-older-phones.apk", Updater.pickAsset(names, false))
    }

    @Test fun parseRelease() {
        val json = """{"tag_name":"v1.3.0","body":"Fixes","assets":[
            {"name":"Ace-1.3.0-arm64.apk","size":100,"browser_download_url":"https://github.com/${Updater.REPO}/releases/download/v1.3.0/Ace-1.3.0-arm64.apk"}]}"""
        val r = Updater.parse(json, true)!!
        assertEquals("1.3.0", r.version); assertEquals(100L, r.apkSize); assertEquals("Fixes", r.notes)
        val evil = json.replace("https://github.com/${Updater.REPO}", "https://evil.example")
        assertNull(Updater.parse(evil, true))
    }

    @Test fun subtitleLangs() {
        assertEquals("en.*,he.*", MediaEngine.subLangs("EN, he"))
        assertEquals("en.*", MediaEngine.subLangs(";;"))
    }
}
