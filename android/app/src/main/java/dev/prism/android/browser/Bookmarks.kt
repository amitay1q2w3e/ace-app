package dev.prism.android.browser

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Bookmark(val title: String, val url: String, val tile: Boolean = false)

/**
 * Saved pages for the Browse tab. Tiles are the quick-access squares on the start page; the rest
 * are bookmarks. Starts with a few video sites as tiles, which the person can remove.
 * Kept on this phone only.
 */
class Bookmarks(context: Context) {
    private val sp = context.getSharedPreferences("ace_bookmarks", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _all = MutableStateFlow(read())
    val all: StateFlow<List<Bookmark>> = _all.asStateFlow()

    private fun read(): List<Bookmark> {
        val raw = sp.getString(KEY, null) ?: return DEFAULT_TILES
        return runCatching { json.decodeFromString<List<Bookmark>>(raw) }.getOrDefault(DEFAULT_TILES)
    }

    private fun save(list: List<Bookmark>) {
        val clean = list.filter { MediaSniffer.isHttp(it.url) }.distinctBy { it.url to it.tile }.take(MAX)
        sp.edit { putString(KEY, json.encodeToString(clean)) }
        _all.value = clean
    }

    fun isBookmarked(url: String) = _all.value.any { !it.tile && same(it.url, url) }

    /** Adds the page, or removes it when it is already saved. Returns true when it is saved now. */
    fun toggle(title: String, url: String): Boolean {
        if (!MediaSniffer.isHttp(url)) return false
        return if (isBookmarked(url)) {
            save(_all.value.filterNot { !it.tile && same(it.url, url) }); false
        } else {
            save(_all.value + Bookmark(title.ifBlank { MediaSniffer.displayHost(url) }.take(120), url)); true
        }
    }

    fun addTile(title: String, url: String) {
        if (!MediaSniffer.isHttp(url) || _all.value.any { it.tile && same(it.url, url) }) return
        save(_all.value + Bookmark(title.ifBlank { MediaSniffer.displayHost(url) }.take(40), url, tile = true))
    }

    fun remove(b: Bookmark) = save(_all.value - b)

    /**
     * Changes a saved site's name and address ([input] may be "site.com"). Returns false, changing
     * nothing, when the address isn't a web address.
     */
    fun update(old: Bookmark, title: String, input: String): Boolean {
        val url = MediaSniffer.toUrl(input.trim())?.takeIf { MediaSniffer.isHttp(it) && !it.startsWith("https://duckduckgo.com/?q=") } ?: return false
        val fresh = old.copy(title = title.trim().ifBlank { MediaSniffer.displayHost(url) }.take(if (old.tile) 40 else 120), url = url)
        save(_all.value.map { if (it == old) fresh else it })
        return true
    }

    /** Adds a quick-access site from what the person typed. Returns false when it isn't a web address. */
    fun addSite(title: String, input: String): Boolean {
        val url = MediaSniffer.toUrl(input.trim())?.takeIf { MediaSniffer.isHttp(it) && !it.startsWith("https://duckduckgo.com/?q=") } ?: return false
        if (_all.value.any { it.tile && same(it.url, url) }) return true
        save(_all.value + Bookmark(title.trim().ifBlank { MediaSniffer.displayHost(url) }.take(40), url, tile = true))
        return true
    }

    /** Moves a quick-access site one place earlier ([delta] -1) or later (+1). */
    fun move(b: Bookmark, delta: Int) {
        val tiles = _all.value.filter { it.tile }.toMutableList()
        val i = tiles.indexOf(b)
        val j = i + delta
        if (i < 0 || j !in tiles.indices) return
        tiles[i] = tiles[j].also { tiles[j] = tiles[i] }
        save(tiles + _all.value.filterNot { it.tile })
    }

    fun restoreDefaults() = save(DEFAULT_TILES + _all.value.filterNot { it.tile })

    private fun same(a: String, b: String) = MediaSniffer.pageKey(a).trimEnd('/') == MediaSniffer.pageKey(b).trimEnd('/')

    companion object {
        private const val KEY = "list"
        private const val MAX = 300
        val DEFAULT_TILES = listOf(
            Bookmark("YouTube", "https://m.youtube.com", true),
            Bookmark("Instagram", "https://www.instagram.com", true),
            Bookmark("TikTok", "https://www.tiktok.com", true),
            Bookmark("Facebook", "https://m.facebook.com/watch", true),
            Bookmark("X", "https://x.com", true),
            Bookmark("Vimeo", "https://vimeo.com/watch", true),
            Bookmark("SoundCloud", "https://soundcloud.com/discover", true),
            Bookmark("Archive", "https://archive.org/details/movies", true),
        )
    }
}
