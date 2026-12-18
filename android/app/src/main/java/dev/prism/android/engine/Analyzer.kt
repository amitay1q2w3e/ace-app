package dev.prism.android.engine

import android.content.Context
import dev.prism.android.data.Kind

/** What a link turned out to be. */
sealed interface Analysis {
    val url: String

    data class Loading(override val url: String) : Analysis
    data class Media(override val url: String, val info: MediaInfo) : Analysis
    data class File(override val url: String, val probe: ProbeResult, val kind: Kind) : Analysis
    data class Failed(override val url: String, val message: String) : Analysis
}

object Analyzer {
    /**
     * A link to a file (anything but a web page or a stream playlist) is downloaded as it is, with
     * several connections. Everything else goes to yt-dlp, which knows how to find the video on a page.
     * Blocks: call it from a background thread.
     */
    fun analyze(context: Context, url: String, preferH264: Boolean): Analysis {
        if (!MediaEngine.isWebLink(url)) return Analysis.Failed(url, "That isn't a web link. Links start with http:// or https://.")
        val probe = runCatching { SegmentedDownloader.probe(url) }.getOrNull()
        if (probe != null && !probe.isWebPage && !probe.isStreamManifest) return Analysis.File(url, probe, kindOf(probe.mimeType, probe.fileName))
        return try {
            Analysis.Media(url, MediaEngine.analyze(context, url, preferH264))
        } catch (t: Throwable) {
            Analysis.Failed(url, MediaEngine.friendlyError(t))
        }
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
