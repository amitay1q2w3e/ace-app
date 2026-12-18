package dev.prism.android.engine

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Keeps only the sound of an MP4 video, as an M4A file. The audio is copied, not re-encoded:
 * it is fast and loses nothing. Uses Android's own MediaExtractor and MediaMuxer.
 */
object AudioExtractor {
    fun toM4a(video: File, out: File): File {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(video.path)
            val track = (0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("This video has no sound to keep.")
            val format = ex.getTrackFormat(track)
            if (format.getString(MediaFormat.KEY_MIME) != MediaFormat.MIMETYPE_AUDIO_AAC) {
                throw IOException("This video's sound isn't AAC, so it can't be saved as M4A. Download the video instead.")
            }
            ex.selectTrack(track)
            out.delete()
            val mux = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val dst = mux.addTrack(format)
                mux.start()
                val size = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 1 shl 20
                val buf = ByteBuffer.allocate(maxOf(size, 64 * 1024))
                val info = MediaCodec.BufferInfo()
                while (true) {
                    buf.clear()
                    val n = ex.readSampleData(buf, 0)
                    if (n < 0) break
                    info.set(0, n, ex.sampleTime, if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    mux.writeSampleData(dst, buf, info)
                    ex.advance()
                }
                mux.stop()
            } finally {
                runCatching { mux.release() }
            }
            return out
        } finally {
            ex.release()
        }
    }
}
