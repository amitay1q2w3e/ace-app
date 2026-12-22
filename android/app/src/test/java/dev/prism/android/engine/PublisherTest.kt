package dev.prism.android.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PublisherTest {
    @Test
    fun selectedFolderFailureDoesNotSilentlySaveToDefault() {
        var fallbackUsed = false
        val error = runCatching {
            Publisher.withChosenFolder(
                "content://chosen/tree",
                { throw IOException("permission was revoked") },
                { fallbackUsed = true; "default" },
            )
        }.exceptionOrNull()

        assertTrue(error is ChosenFolderException)
        assertTrue(error!!.message!!.contains("Choose a new folder"))
        assertFalse(fallbackUsed)
    }

    @Test
    fun defaultFolderIsUsedOnlyWhenNoFolderWasSelected() {
        val result = Publisher.withChosenFolder("", { "chosen" }, { "default" })

        assertEquals("default", result)
    }
}
