package dev.prism.android.ui

import dev.prism.android.ui.components.FirstRunGuideLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstRunGuideTest {
    @Test fun showsOnceOnNormalFirstLaunch() {
        assertTrue(FirstRunGuideLogic.shouldShow(seen = false, launchedFromOutside = false))
        assertFalse(FirstRunGuideLogic.shouldShow(seen = true, launchedFromOutside = false))
    }

    @Test fun shareLaunchDefersInsteadOfBlocking() {
        // Not shown over a shared link; the seen flag stays unset, so the next normal launch shows it.
        assertFalse(FirstRunGuideLogic.shouldShow(seen = false, launchedFromOutside = true))
        assertFalse(FirstRunGuideLogic.shouldShow(seen = true, launchedFromOutside = true))
    }

    @Test fun pagingStopsAtLastCard() {
        assertEquals(3, FirstRunGuideLogic.PAGE_COUNT)
        assertFalse(FirstRunGuideLogic.isLastPage(0))
        assertFalse(FirstRunGuideLogic.isLastPage(1))
        assertTrue(FirstRunGuideLogic.isLastPage(2))
        assertEquals(1, FirstRunGuideLogic.nextPage(0))
        assertEquals(2, FirstRunGuideLogic.nextPage(1))
        assertEquals(2, FirstRunGuideLogic.nextPage(2))
    }
}
