package dev.prism.android.engine

import java.net.URLDecoder
import java.net.URLEncoder

/** A stream format as the watch picker sees it. */
data class WatchFmt(val url: String, val ext: String?, val vcodec: String?, val acodec: String?, val height: Int, val tbr: Int)

/** What the player opens to watch a video while it downloads: one link, or picture and sound apart (HD on YouTube). */
data class WatchLinks(val video: String, val audio: String? = null) {
    /** The address the player is given: the link itself, or an `ace-pair:` address the player splits in two. */
    fun uri(): String = if (audio == null) video else PAIR + URLEncoder.encode(video, "UTF-8") + " " + URLEncoder.encode(audio, "UTF-8")

    companion object {
        private const val PAIR = "ace-pair:"
        fun isPair(uri: String) = uri.startsWith(PAIR)
        /** Splits an `ace-pair:` address back into its picture and sound links. */
        fun parsePair(uri: String): WatchLinks? {
            val parts = uri.removePrefix(PAIR).split(' ')
            if (!isPair(uri) || parts.size != 2) return null
            return WatchLinks(URLDecoder.decode(parts[0], "UTF-8"), URLDecoder.decode(parts[1], "UTF-8"))
        }

        /**
         * Picks what to stream for a download of [maxHeight] lines (0 = no limit). One file with picture and
         * sound wins when it is sharp enough (720 lines, or the chosen height if lower); otherwise the best
         * picture-only stream up to [maxHeight] is paired with the best sound. H.264 first (every phone plays
         * it in hardware), then VP9, then AV1. Live and manifest-only (HLS/DASH) links are skipped.
         */
        fun pick(formats: List<WatchFmt>, maxHeight: Int): WatchLinks? {
            val ok = formats.filter { it.url.startsWith("https://") || it.url.startsWith("http://") }
                .filterNot { f -> listOf("m3u8", ".mpd", "manifest").any { it in f.url } }
            val limit = if (maxHeight > 0) maxHeight else Int.MAX_VALUE
            fun has(c: String?) = c != null && c != "none"
            val both = ok.filter { has(it.vcodec) && has(it.acodec) && it.height <= limit }
            val pictures = ok.filter { has(it.vcodec) && it.acodec == "none" && it.height in 1..limit }
            val sounds = ok.filter { it.vcodec == "none" && has(it.acodec) }
            val codec = { f: WatchFmt -> val v = f.vcodec.orEmpty(); when { v.startsWith("avc") || v.startsWith("h264") -> 0; v.startsWith("vp9") || v.startsWith("vp09") -> 1; v.startsWith("av01") -> 2; else -> 3 } }
            val bestBoth = both.sortedWith(compareByDescending<WatchFmt> { it.height }.thenBy(codec).thenByDescending { it.tbr }).firstOrNull()
            val sharp = minOf(720, limit)
            if (bestBoth != null && (bestBoth.height >= sharp || pictures.isEmpty() || sounds.isEmpty())) return WatchLinks(bestBoth.url)
            val picture = pictures.sortedWith(compareByDescending<WatchFmt> { it.height }.thenBy(codec).thenByDescending { it.tbr }).firstOrNull()
            val sound = sounds.sortedWith(compareBy<WatchFmt> { if (it.ext == "m4a") 0 else 1 }.thenByDescending { it.tbr }).firstOrNull()
            if (picture != null && sound != null && (bestBoth == null || picture.height > bestBoth.height)) return WatchLinks(picture.url, sound.url)
            return bestBoth?.let { WatchLinks(it.url) } ?: picture?.let { WatchLinks(it.url) }
        }
    }
}
