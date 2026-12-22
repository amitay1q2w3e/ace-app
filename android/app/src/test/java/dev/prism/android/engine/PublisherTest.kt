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
        assertTrue(error!!.message!!.contains("Pick it again"))
        assertFalse(fallbackUsed)
    }

    @Test
    fun aFullCardIsNotBlamedOnTheFolder() {
        val error = runCatching {
            Publisher.withChosenFolder("content://chosen/tree", { throw IOException("write failed: ENOSPC (No space left on device)") }, { "default" })
        }.exceptionOrNull()
        assertTrue(error is NoSpaceException)
    }

    @Test
    fun defaultFolderIsUsedOnlyWhenNoFolderWasSelected() {
        val result = Publisher.withChosenFolder("", { "chosen" }, { "default" })

        assertEquals("default", result)
    }
}
