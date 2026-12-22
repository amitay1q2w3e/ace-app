package dev.prism.android.data

import kotlinx.serialization.Serializable

enum class Kind { VIDEO, AUDIO, FILE }

enum class Status {
    QUEUED, WAITING_NETWORK, RUNNING, PROCESSING, PAUSED, COMPLETED, FAILED, CANCELED;

    val isActive get() = this == QUEUED || this == WAITING_NETWORK || this == RUNNING || this == PROCESSING
    val isFinished get() = this == COMPLETED || this == FAILED || this == CANCELED
}

/** One byte range of a direct download. [done] bytes from [start] are safely on disk. */
@Serializable
data class SegmentState(val start: Long, val end: Long, val done: Long)

@Serializable
data class DownloadTask(
    val id: String,
    val url: String,
    val kind: Kind,
    val title: String,
    val status: Status = Status.QUEUED,
    // Media (yt-dlp) options
    val formatSelector: String? = null,
    val audioFormat: String? = null,
    val qualityLabel: String = "",
    val streams: Int = 1,
    val thumbnail: String? = null,
    val uploader: String? = null,
    val site: String? = null,
    val durationSec: Int = 0,
    // Direct-file state (direct = true: our own multi-connection engine, else yt-dlp)
    val direct: Boolean = false,
    val fileName: String? = null,
    val mimeType: String? = null,
    val etag: String? = null,
    val lastModified: String? = null,
    val segments: List<SegmentState> = emptyList(),
    val connections: Int = 0,
    // Found on a page (Instagram, TikTok, Facebook, X): read again when the saved link expires
    val pageUrl: String? = null,
    val userAgent: String? = null,
    val pageHeight: Int = 0,
    /** Keep only the sound of the downloaded video (saved as M4A, without re-encoding). */
    val audioOnly: Boolean = false,
    // Song tags from YouTube Music (written into the file; blank = what the site says)
    val tagTitle: String = "",
    val tagArtist: String = "",
    val tagAlbum: String = "",
    val tagYear: String = "",
    val tagTrack: Int = 0,
    // Torrent: the files (by number) still to be saved; [url] is its magnet link
    val torrent: Boolean = false,
    val torrentFiles: List<Int> = emptyList(),
    // Progress
    val totalBytes: Long = -1,
    val downloadedBytes: Long = 0,
    val speedBps: Long = 0,
    val etaSec: Long = -1,
    val progress: Float = 0f,
    val phase: String = "",
    val error: String? = null,
    // Result
    val contentUri: String? = null,
    val savedName: String? = null,
    val savedSize: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long = 0,
)
