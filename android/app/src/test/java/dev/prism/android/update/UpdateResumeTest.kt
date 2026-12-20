package dev.prism.android.update

import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateResumeTest {
    @Test fun resumeFromPartial() {
        assertEquals(40L, Updater.resumeOffset(40, 100))
        assertEquals(0L, Updater.resumeOffset(0, 100))
        assertEquals(0L, Updater.resumeOffset(100, 100))
        assertEquals(0L, Updater.resumeOffset(120, 100))
        assertEquals(40L, Updater.resumeOffset(40, -1))
    }
}
