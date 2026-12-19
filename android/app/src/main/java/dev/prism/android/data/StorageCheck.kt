package dev.prism.android.data

/** The smart storage assistant: finds files worth a look. It only points; it never deletes. */
object StorageCheck {
    const val LARGE = 200L * 1024 * 1024

    data class Report(
        val large: List<DownloadTask>,
        /** Groups of the same download saved more than once (same name and size); the newest is listed first. */
        val duplicates: List<List<DownloadTask>>,
        /** Finished entries whose file is gone or unreadable. */
        val missing: List<DownloadTask>,
        /** Downloads that never finished (failed, canceled, paused). */
        val incomplete: List<DownloadTask>,
        /** Finished more than 90 days ago. */
        val old: List<DownloadTask>,
    ) {
        val empty get() = large.isEmpty() && duplicates.isEmpty() && missing.isEmpty() && incomplete.isEmpty() && old.isEmpty()
    }

    fun check(tasks: List<DownloadTask>, missingIds: Set<String>, nowMs: Long): Report {
        val done = tasks.filter { it.status == Status.COMPLETED && it.contentUri != null }
        val present = done.filterNot { it.id in missingIds }
        return Report(
            large = present.filter { it.savedSize >= LARGE }.sortedByDescending { it.savedSize },
            duplicates = present.filter { it.savedSize > 0 }
                .groupBy { (it.savedName ?: it.title).lowercase() to it.savedSize }.values
                .filter { it.size > 1 }.map { g -> g.sortedByDescending { it.finishedAt } },
            missing = done.filter { it.id in missingIds },
            incomplete = tasks.filter { it.status == Status.FAILED || it.status == Status.CANCELED || it.status == Status.PAUSED },
            old = present.filter { it.finishedAt in 1 until nowMs - 90L * 24 * 3600 * 1000 },
        )
    }
}
