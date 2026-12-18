package dev.prism.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchesTest {
    @Test fun newestFirstNoRepeatsCapped() {
        var list = emptyList<String>()
        for (q in listOf("daft punk", "adele", "Daft Punk")) list = RecentSearches.push(list, q)
        assertEquals(listOf("Daft Punk", "adele"), list)
        for (i in 1..20) list = RecentSearches.push(list, "q$i")
        assertEquals(12, list.size)
        assertEquals("q20", list.first())
    }
}
