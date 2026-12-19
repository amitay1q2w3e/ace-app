package dev.prism.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageCheckTest {
    private val day = 24L * 3600 * 1000
    private val now = 1000 * day
    private fun t(id: String, size: Long, name: String = id, status: Status = Status.COMPLETED, at: Long = now - day) =
        DownloadTask(id, "https://x/$id", Kind.VIDEO, name, status = status, contentUri = "content://m/$id", savedName = name, savedSize = size, finishedAt = at)

    @Test fun findsWhatIsWorthALook() {
        val tasks = listOf(
            t("big", 300L * 1024 * 1024),
            t("a1", 5_000, "Song.mp3", at = now - 3 * day), t("a2", 5_000, "song.mp3", at = now - day),
            t("gone", 10), t("old", 10, at = now - 200 * day),
            t("fail", 0, status = Status.FAILED),
        )
        val r = StorageCheck.check(tasks, setOf("gone"), now)
        assertEquals(listOf("big"), r.large.map { it.id })
        assertEquals(listOf(listOf("a2", "a1")), r.duplicates.map { g -> g.map { it.id } })
        assertEquals(listOf("gone"), r.missing.map { it.id })
        assertEquals(listOf("old"), r.old.map { it.id })
        assertEquals(listOf("fail"), r.incomplete.map { it.id })
        assertTrue(StorageCheck.check(emptyList(), emptySet(), now).empty)
    }
}
