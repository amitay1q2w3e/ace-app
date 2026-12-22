package dev.prism.android.data

/** One saved episode of a show. */
data class Episode(val task: DownloadTask, val show: String, val season: Int, val number: Int)

/** A show with at least two saved episodes, in watching order. */
data class Show(val name: String, val episodes: List<Episode>) {
    val key get() = Episodes.key(name)
}

/** Finds the shows among saved videos from their file names. Nothing is looked up online. */
object Episodes {
    private val PATTERNS = listOf(
        Regex("""(?i)(?<![a-z0-9])s(\d{1,2})[ ._-]*e(\d{1,4})(?!\d)"""),
        Regex("""(?i)(?<![a-z0-9])season[ ._-]*(\d{1,2})[ ._,-]*episode[ ._-]*(\d{1,4})(?!\d)"""),
        // "1x02", but not the "20x10" inside "1920x1080".
        Regex("""(?i)(?<![a-z0-9])(\d{1,2})x(\d{2,3})(?![a-z0-9])"""),
        Regex("""עונה[ ._-]*(\d{1,2})[ ._,-]*פרק[ ._-]*(\d{1,4})(?!\d)"""),
    )

    fun parse(t: DownloadTask): Episode? {
        if (t.kind != Kind.VIDEO) return null
        return listOfNotNull(t.savedName?.substringBeforeLast('.'), t.title).firstNotNullOfOrNull { name ->
            val m = PATTERNS.firstNotNullOfOrNull { it.find(name) } ?: return@firstNotNullOfOrNull null
            val show = name.substring(0, m.range.first).replace(Regex("[._]+"), " ").replace(Regex("""\s+"""), " ").trim(' ', '-', '–', '|', ':', ',', '(', '[')
            if (show.isBlank()) null else Episode(t, show, m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
    }

    fun key(show: String) = show.lowercase()

    /** The shows in [tasks], by name. An episode saved twice counts once (the newest copy). */
    fun shows(tasks: List<DownloadTask>): List<Show> =
        saved(tasks).groupBy { key(it.show) }.values
            .map { list -> Show(list.first().show, ordered(list)) }
            .filter { it.episodes.size > 1 }
            .sortedBy { it.key }

    /** [task] and the episodes after it, so the next one starts by itself. Only [task] when it is no episode. */
    fun from(task: DownloadTask, tasks: List<DownloadTask>): List<DownloadTask> {
        val me = parse(task) ?: return listOf(task)
        val later = saved(tasks).filter { key(it.show) == key(me.show) && (it.season > me.season || (it.season == me.season && it.number > me.number)) }
        return listOf(task) + ordered(later).map { it.task }
    }

    private fun saved(tasks: List<DownloadTask>) = tasks.filter { it.status == Status.COMPLETED && it.contentUri != null }.mapNotNull(::parse)

    private fun ordered(list: List<Episode>) = list.sortedByDescending { it.task.finishedAt }
        .distinctBy { it.season to it.number }.sortedWith(compareBy({ it.season }, { it.number }))
}
