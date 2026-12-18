package dev.prism.android.engine

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class PlaylistEntry(val url: String, val title: String, val durationSec: Int, val uploader: String = "", val thumbnail: String = "")
data class PlaylistInfo(val title: String, val site: String?, val entries: List<PlaylistEntry>)

/** Playlists, channels' video lists and Instagram profiles' reels: list the items, then queue each one. */
object Playlists {
    const val MAX_ITEMS = 200

    /** Links that point at a list rather than one video. A YouTube watch link inside a list stays one video. */
    fun isPlaylistLink(url: String): Boolean {
        val u = url.lowercase()
        return when {
            "youtube.com/playlist" in u -> true
            ("youtube.com/@" in u || "youtube.com/channel/" in u || "youtube.com/c/" in u) &&
                ("/videos" in u || "/shorts" in u || "/streams" in u) -> true
            "instagram.com/" in u && (u.trimEnd('/').endsWith("/reels") || "/stories/highlights/" in u) -> true
            "soundcloud.com/" in u && "/sets/" in u -> true
            "vimeo.com/showcase/" in u || "vimeo.com/album/" in u -> true
            else -> false
        }
    }

    fun analyze(context: Context, url: String): PlaylistInfo {
        require(MediaEngine.isWebLink(url))
        MediaEngine.ensureReady(context)
        val req = YoutubeDLRequest(url).apply {
            addOption("--ignore-config")
            addOption("--flat-playlist")
            addOption("--playlist-end", MAX_ITEMS)
            addOption("--socket-timeout", 20)
            addOption("-J")
        }
        val out = MediaEngine.withRetries(context) { YoutubeDL.getInstance().execute(req).out }
        return parse(out, url)
    }

    /** Searches YouTube or SoundCloud for [query]; the results come back as a list, like a playlist. */
    fun search(context: Context, query: String, site: String, count: Int): PlaylistInfo {
        MediaEngine.ensureReady(context)
        val n = count.coerceIn(10, 50)
        val prefix = if (site == "soundcloud") "scsearch$n:" else "ytsearch$n:"
        val req = YoutubeDLRequest(prefix + query.trim().take(200)).apply {
            addOption("--ignore-config")
            addOption("--flat-playlist")
            addOption("--socket-timeout", 20)
            addOption("-J")
        }
        val out = MediaEngine.withRetries(context) { YoutubeDL.getInstance().execute(req).out }
        return parse(out, query).copy(title = query.trim(), site = if (site == "soundcloud") "SoundCloud" else "YouTube")
    }

    /** Typed words, not a link: these go to search. */
    fun isSearchText(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || MediaOptions.extractUrl(t) != null) return false
        // "example.com/video" without http is a link, not words.
        return !Regex("""^[\w-]+(\.[\w-]+)+(/\S*)?$""").matches(t)
    }

    internal fun parse(json: String, fallbackTitle: String): PlaylistInfo {
        val root = Json.parseToJsonElement(json.substring(json.indexOf('{'))).jsonObject
        fun JsonObject.str(k: String) = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty()
        val list = runCatching { root["entries"]?.jsonArray }.getOrNull().orEmpty()
        val entries = buildList {
            for ((i, el) in list.take(MAX_ITEMS).withIndex()) {
                val e = runCatching { el.jsonObject }.getOrNull() ?: continue
                var link = e.str("url").ifBlank { e.str("webpage_url") }
                if (link.isNotBlank() && !link.startsWith("http") && e.str("ie_key") == "Youtube") link = "https://www.youtube.com/watch?v=$link"
                if (!MediaEngine.isWebLink(link)) continue
                val dur = runCatching { e["duration"]?.jsonPrimitive?.doubleOrNull }.getOrNull() ?: 0.0
                val id = e.str("id")
                val thumb = runCatching { e["thumbnails"]?.jsonArray?.lastOrNull()?.jsonObject?.str("url") }.getOrNull().orEmpty()
                    .ifBlank { e.str("thumbnail") }
                    .ifBlank { if (e.str("ie_key") == "Youtube" && id.isNotBlank()) "https://i.ytimg.com/vi/$id/mqdefault.jpg" else "" }
                add(
                    PlaylistEntry(
                        link, e.str("title").ifBlank { "Item ${i + 1}" }, dur.toInt(),
                        uploader = e.str("channel").ifBlank { e.str("uploader") },
                        thumbnail = thumb.takeIf { it.startsWith("https://") }.orEmpty(),
                    )
                )
            }
        }
        return PlaylistInfo(root.str("title").ifBlank { fallbackTitle }, root.str("extractor_key").ifBlank { null }, entries)
    }
}
