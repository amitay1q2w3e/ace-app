package dev.prism.android.ui

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AnalysisDeadlineTest {
    @Test
    fun returnsOperationResultBeforeDeadline() = runBlocking {
        val result = AnalysisDeadline.run(500, { "timed out" }) {
            delay(10)
            "done"
        }

        assertEquals("done", result)
    }

    @Test
    fun appliesOneDeadlineToTheWholeSequentialOperation() = runBlocking {
        val result = AnalysisDeadline.run(50, { "timed out" }) {
            repeat(3) { delay(25) }
            "done"
        }

        assertEquals("timed out", result)
    }
}
