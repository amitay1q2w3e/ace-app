package dev.prism.android.music

import java.io.IOException

/**
 * A song list in a file: CSV with a column for the song and the artist, and maybe the playlist and the
 * length. "Playlist,Song,Artist" works, and so do the files playlist exporters make. The separator can be
 * a comma, a semicolon or a tab.
 */
object SongList {
    const val MAX_SONGS = 1000
    const val MAX_BYTES = 5 * 1024 * 1024

    /** The songs of each playlist, in the file's order. Rows without a playlist go under [fileName]. */
    fun parse(text: String, fileName: String): List<SpotifyImport.Source> {
        val body = text.removePrefix("\uFEFF")
        val first = body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val sep = listOf(',', ';', '\t').maxByOrNull { c -> first.count { it == c } }!!
        val rows = rows(body, sep).filter { r -> r.any { it.isNotBlank() } }
        val head = rows.firstOrNull()?.map { it.trim().lowercase() } ?: throw IOException("The file is empty")
        fun col(vararg names: String) = names.firstNotNullOfOrNull { n -> head.indexOf(n).takeIf { it >= 0 } }
        var song = col("song", "song name", "track name", "track", "title", "name")
        var artist = col("artist", "artists", "artist name(s)", "artist name", "artist names")
        var list = col("playlist", "playlist name", "list")
        val ms = col("track duration (ms)", "duration (ms)", "duration_ms")
        val data = if (song != null) rows.drop(1) else {
            // No titles on the columns: Playlist, Song, Artist, or Song, Artist.
            val three = rows.first().size >= 3
            list = if (three) 0 else null; song = if (three) 1 else 0; artist = if (three) 2 else 1
            rows
        }
        val name = fileName.substringBeforeLast('.').ifBlank { "Song list" }
        val out = LinkedHashMap<String, MutableList<SpotifyImport.Wanted>>()
        for (r in data) {
            fun at(i: Int?) = i?.let(r::getOrNull)?.trim().orEmpty()
            val title = at(song)
            if (title.isBlank()) continue
            out.getOrPut(at(list).ifBlank { name }) { mutableListOf() } += SpotifyImport.Wanted(title, at(artist), ((at(ms).toLongOrNull() ?: 0) / 1000).toInt())
        }
        if (out.values.none { l -> l.any { it.artist.isNotBlank() } }) throw IOException("No songs found. The file needs a Song and an Artist column.")
        return out.map { (n, songs) -> SpotifyImport.Source(n, "", "", songs.distinct()) }
    }

    /** CSV with quotes: "a, b" is one value, "" inside quotes is a quote, and a quoted value may hold line breaks. */
    private fun rows(text: String, sep: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isBlank()) -> { quoted = !quoted; if (quoted) cell.clear() }
                quoted -> cell.append(c)
                c == sep -> { row += cell.toString(); cell.clear() }
                c == '\n' || c == '\r' -> { row += cell.toString(); cell.clear(); rows += row; row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }
}
