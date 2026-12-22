package dev.prism.android.data

/** The optional size limit for saved videos: which ones may go. Only picks; the caller deletes. */
object VideoLimit {
    /** The choices in Settings, in GB. 0 = off. */
    val CHOICES = listOf(0, 5, 10, 20, 50)

    /**
     * The videos to delete so all saved videos fit in [limitBytes]: only ones watched to the end,
     * the longest ago first. A kept video, one in the player and one never finished always stay,
     * even when that means going over the limit.
     */
    fun toDelete(tasks: List<DownloadTask>, limitBytes: Long, watched: Map<String, Long>, kept: Set<String>, inPlayer: Set<String>): List<DownloadTask> {
        if (limitBytes <= 0) return emptyList()
        val videos = tasks.filter { it.status == Status.COMPLETED && it.kind == Kind.VIDEO && it.contentUri != null }
        var over = videos.sumOf { it.savedSize } - limitBytes
        val out = mutableListOf<DownloadTask>()
        for (t in videos.filter { it.id in watched && it.id !in kept && it.id !in inPlayer && it.savedSize > 0 }.sortedBy { watched[it.id] }) {
            if (over <= 0) break
            out += t
            over -= t.savedSize
        }
        return out
    }
}
