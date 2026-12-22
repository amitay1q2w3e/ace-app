package dev.prism.android.engine

import android.media.MediaExtractor
import android.media.MediaFormat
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

/** What Android's own media reader found in a file. */
    data class Probe(val video: Boolean, val audio: Boolean, val durationUs: Long, val width: Int, val height: Int)

    /** Opens [file] with Android's media reader. Null when its container cannot be parsed. */
    fun probe(file: File): Probe? {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(file.absolutePath)
            var video = false; var audio = false; var dur = 0L; var w = 0; var h = 0
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (f.containsKey(MediaFormat.KEY_DURATION)) dur = maxOf(dur, f.getLong(MediaFormat.KEY_DURATION))
                when {
                    mime.startsWith("video/") -> {
                        video = true
                        if (f.containsKey(MediaFormat.KEY_WIDTH)) w = maxOf(w, f.getInteger(MediaFormat.KEY_WIDTH))
                        if (f.containsKey(MediaFormat.KEY_HEIGHT)) h = maxOf(h, f.getInteger(MediaFormat.KEY_HEIGHT))
                    }
                    mime.startsWith("audio/") -> audio = true
                }
            }
            Probe(video, audio, dur, w, h)
        } catch (_: Exception) {
            null
        } finally {
            ex.release()
        }
    }

    /**
     * Throws [NotMediaException] unless [file] is real media of the wanted kind: not a text reply, not
     * a few bytes, and with a parser-confirmed video stream for video or sound stream for audio.
     * Parser uncertainty fails closed; the returned probe is used to show the actual resolution.
     */
    fun requireMedia(file: File, wantVideo: Boolean, wantAudio: Boolean): Probe =
        requireVerifiedMedia(file, wantVideo, wantAudio) { probe(file) }

    internal fun requireVerifiedMedia(
        file: File,
        wantVideo: Boolean,
        wantAudio: Boolean,
        readProbe: () -> Probe?,
    ): Probe {
        requireMedia(file)
        val p = readProbe() ?: throw NotMediaException(
            "Ace couldn't verify this media file on this phone. Nothing was saved. Try another quality or link.",
        )
        val size = file.length()
        if (!p.video && !p.audio) throw NotMediaException("The file has no picture or sound ($size bytes). Nothing was saved. Analyze the link again.")
        if (wantVideo && !p.video) throw NotMediaException("The file has no picture, only sound. Nothing was saved. Try another quality.")
        if (wantAudio && !p.audio) throw NotMediaException("The file has no sound. Nothing was saved. Try another quality.")
        return p
    }

    /**
     * The quality label after the download, telling the truth: it stays when the file is about what
     * was asked (wide films are shorter than their label); when the site gave clearly less, e.g.
     * "360p (1080p not offered)". [shortSide] is the file's smaller picture side in pixels.
     */
    fun actualLabel(label: String, shortSide: Int): String {
        val m = Regex("""\b(\d{3,4})p\b""").find(label) ?: return label
        val asked = m.groupValues[1].toInt()
        if (shortSide <= 0 || shortSide >= asked * 0.7) return label
        val real = STEPS.lastOrNull { it <= shortSide } ?: shortSide
        return label.replace(m.value, "${real}p") + " (${asked}p not offered)"
    }
    private val STEPS = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)

    /** Throws [NotMediaException] when [file], expected to be video or audio, is clearly not. */
    fun requireMedia(file: File) {
        val size = file.length()
        val head = file.inputStream().use { s -> ByteArray(512).let { b -> val n = s.read(b).coerceAtLeast(0); b.copyOf(n) } }
        val mediaSignature = looksLikeMedia(head)
        if (!mediaSignature && looksLikeText(head)) {
            throw NotMediaException("The server sent a text reply ($size bytes) instead of the video. Nothing was saved. Analyze the link again.")
        }
        if (size < MIN_MEDIA_BYTES) {
            throw NotMediaException("The download was only $size bytes, too small to be a video. Nothing was saved. Analyze the link again.")
        }
        if (!mediaSignature) {
            throw NotMediaException("The file doesn't have a recognizable media format. Nothing was saved. Analyze the link again.")
        }
    }
}
