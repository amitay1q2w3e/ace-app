package dev.prism.android.engine

import android.content.Context
import dev.prism.android.data.Kind
import dev.prism.android.data.Prefs
import dev.prism.android.torrent.Torrents

/** What a link turned out to be. */
sealed interface Analysis {
    val url: String

    data class Loading(override val url: String) : Analysis
    data class Media(override val url: String, val info: MediaInfo) : Analysis
    data class File(override val url: String, val probe: ProbeResult, val kind: Kind) : Analysis
    data class Playlist(override val url: String, val info: PlaylistInfo) : Analysis
    /** The video was read from the post's page (Instagram, TikTok, Facebook, X). */
    data class Page(override val url: String, val media: PageMedia) : Analysis
    /** A magnet link or .torrent file: which files to take. */
    data class Torrent(override val url: String, val info: dev.prism.android.torrent.TorrentInfo) : Analysis
    /** Results of words typed in the link bar; [url] holds the words. */
    data class Search(override val url: String, val site: String, val info: PlaylistInfo) : Analysis
    data class Failed(override val url: String, val message: String, val details: String? = null) : Analysis
}

object Analyzer {
    /**
     * A link to a file (anything but a web page or a stream playlist) is downloaded as it is, with
     * several connections. Everything else goes to yt-dlp, which knows how to find the video on a page.
     * Blocks: call it from a background thread.
     */
    fun analyze(context: Context, url: String, prefs: Prefs): Analysis {
        Torrents.magnetIn(url)?.let { magnet -> return torrent(url) { Torrents.inspectMagnet(context, magnet) } }
        if (!MediaEngine.isWebLink(url)) return Analysis.Failed(url, "That isn't a web link. Links start with http:// or https://.")
        // Instagram, TikTok, Facebook and X: read the video from the page first, the way a browser shows it.
        var pageError: Throwable? = null
        if (prefs.pageFirst && PageExtractor.supports(url)) {
            try {
                return Analysis.Page(url, PageExtractor.extract(context, url, prefs.pageTimeoutSec * 1000L))
            } catch (t: LoginRequiredException) {
                // yt-dlp has no sign-in either: it would only wait longer and say the same.
                return Analysis.Failed(url, t.message ?: "This post needs a sign-in.", "Page: sign-in page shown")
            } catch (t: Throwable) {
                pageError = t
                if (!prefs.ytdlpFallback) return Analysis.Failed(url, t.message ?: "Couldn't read the page.", t.toString())
            }
        }
        return analyzeOther(context, url, prefs.preferH264, prefs.youtubePoToken, pageError)
    }

    fun torrent(url: String, read: () -> dev.prism.android.torrent.TorrentInfo): Analysis =
        try { Analysis.Torrent(url, read()) } catch (t: Throwable) { Analysis.Failed(url, t.message ?: "This torrent can't be read.") }

    private fun analyzeOther(context: Context, url: String, preferH264: Boolean, poToken: String, pageError: Throwable?): Analysis {
        if (Playlists.isPlaylistLink(url)) {
            runCatching { Playlists.analyze(context, url) }.getOrNull()?.let { if (it.entries.size > 1) return Analysis.Playlist(url, it) }
        }
        val probe = runCatching { SegmentedDownloader.probe(url) }.getOrNull()
        if (probe != null && Torrents.isTorrentFile(probe.fileName, probe.mimeType) && !probe.isWebPage) {
            return torrent(url) { Torrents.inspectFile(context, Torrents.fetch(probe.finalUrl)) }
        }
        if (probe != null && !probe.isWebPage && !probe.isStreamManifest && isRealFile(probe)) {
            return Analysis.File(url, probe, kindOf(probe.mimeType, probe.fileName))
        }
        return try {
            Analysis.Media(url, MediaEngine.analyze(context, url, preferH264, poToken))
        } catch (t: Throwable) {
            if (probe != null && !probe.isWebPage && !probe.isStreamManifest) {
                Analysis.Failed(url, "This link doesn't lead to a video: the server answers with ${probe.mimeType.ifBlank { "unknown data" }}" +
                    (if (probe.totalBytes >= 0) " (${probe.totalBytes} bytes)." else "."))
            } else {
                val friendly = MediaEngine.friendlyError(t)
                val site = PageExtractor.siteOf(url)
                Analysis.Failed(
                    url, if (site != null && friendly == MediaEngine.NEEDS_ACCOUNT) LoginRequiredException(site).message!! else friendly,
                    listOfNotNull(pageError?.let { "Page: ${it.message}" }, MediaEngine.rawError(t)).joinToString("\n").ifBlank { null },
                )
            }
        }
    }

    /**
     * A direct file worth downloading: not a text or JSON reply, and not a few bytes of a video
     * (players fetch media in pieces, so a captured link can cover only a tiny range).
     */
    internal fun isRealFile(probe: ProbeResult): Boolean {
        val mime = probe.mimeType.lowercase()
        if (mime.startsWith("text/") || "json" in mime || mime.endsWith("/xml")) return false
        val media = mime.startsWith("video/") || mime.startsWith("audio/")
        return !(media && probe.totalBytes in 0 until MediaCheck.MIN_MEDIA_BYTES)
    }

    fun kindOf(mime: String, name: String): Kind {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            mime.startsWith("video/") || ext in VIDEO -> Kind.VIDEO
            mime.startsWith("audio/") || ext in AUDIO -> Kind.AUDIO
            else -> Kind.FILE
        }
    }

    private val VIDEO = setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "3gp", "ogv", "ts", "flv")
    private val AUDIO = setOf("mp3", "m4a", "aac", "opus", "ogg", "oga", "flac", "wav", "weba")
}
