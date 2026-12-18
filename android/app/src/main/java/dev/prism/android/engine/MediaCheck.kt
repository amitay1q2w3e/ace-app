package dev.prism.android.engine

import java.io.File
import java.io.IOException

/** Thrown instead of saving a "video" that is really an error page or a few bytes of something else. */
class NotMediaException(message: String) : IOException(message)

/**
 * Catches downloads that are not media: a server that answers 200 with a short JSON or HTML error,
 * or a captured link that covered only a few bytes of the real video.
 */
object MediaCheck {
    const val MIN_MEDIA_BYTES = 16 * 1024L

    /** True when [head] (the first bytes of a file) starts like a video or audio container. */
    fun looksLikeMedia(head: ByteArray): Boolean {
        fun at(i: Int, vararg b: Int) = head.size >= i + b.size && b.indices.all { head[i + it].toInt() and 0xFF == b[it] }
        return at(4, 'f'.code, 't'.code, 'y'.code, 'p'.code) ||            // MP4, M4A, MOV, 3GP
            at(4, 'm'.code, 'o'.code, 'o'.code, 'v'.code) ||
            at(0, 0x1A, 0x45, 0xDF, 0xA3) ||                                // WebM, MKV
            at(0, 'I'.code, 'D'.code, '3'.code) ||                          // MP3 with tags
            (head.size >= 2 && head[0].toInt() and 0xFF == 0xFF && head[1].toInt() and 0xE0 == 0xE0) || // MP3/AAC frame
            at(0, 'O'.code, 'g'.code, 'g'.code, 'S'.code) ||                // Ogg, Opus
            at(0, 'f'.code, 'L'.code, 'a'.code, 'C'.code) ||                // FLAC
            at(0, 'R'.code, 'I'.code, 'F'.code, 'F'.code) ||                // WAV, AVI
            at(0, 'F'.code, 'L'.code, 'V'.code) ||                          // FLV
            at(0, 0x47) && head.size >= 189 && head[188].toInt() == 0x47 ||   // MPEG-TS
            at(0, 0x00, 0x00, 0x01, 0xBA)                                   // MPEG-PS
    }

    /** True when [head] reads as text: an error page, JSON or a playlist rather than media. */
    fun looksLikeText(head: ByteArray): Boolean {
        if (head.isEmpty()) return true
        val printable = head.count { val c = it.toInt() and 0xFF; c == 9 || c == 10 || c == 13 || c in 32..126 || c >= 0xC2 }
        return printable >= head.size * 0.95
    }

    /** Throws [NotMediaException] when [file], expected to be video or audio, is clearly not. */
    fun requireMedia(file: File) {
        val size = file.length()
        val head = file.inputStream().use { s -> ByteArray(512).let { b -> val n = s.read(b).coerceAtLeast(0); b.copyOf(n) } }
        if (looksLikeMedia(head) && size >= 1024) return
        if (looksLikeText(head)) {
            throw NotMediaException("The server sent a text reply ($size bytes) instead of the video. Nothing was saved. Analyze the link again.")
        }
        if (size < MIN_MEDIA_BYTES) {
            throw NotMediaException("The download was only $size bytes, too small to be a video. Nothing was saved. Analyze the link again.")
        }
    }
}
