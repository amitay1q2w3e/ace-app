package dev.prism.android.engine

import dev.prism.android.data.Kind
import kotlin.math.roundToLong

/** One format as yt-dlp reports it. Any field may be unknown (null / 0): archive.org, for one, gives no codecs. */
data class Fmt(
    val id: String,
    val ext: String?,
    val vcodec: String?,
    val acodec: String?,
    val height: Int,
    val fps: Int,
    val size: Long,
    val tbr: Int,
    val width: Int = 0,
) {
    /** What sites call "1080p": the short side, so a 1080x1920 phone video is 1080p too. */
    val res get() = if (width > 0 && height > 0) minOf(width, height) else height
}

/** A choice offered to the person. [formatSelector] and [audioFormat] go to yt-dlp unchanged. */
data class QualityOption(
    val id: String,
    val kind: Kind,
    val label: String,
    val detail: String,
    val sizeBytes: Long,
    val formatSelector: String,
    val audioFormat: String? = null,
    val streams: Int = 1,
    val height: Int = 0,
)

/** What a progress line of yt-dlp says. */
data class LineInfo(
    val percent: Float,
    val totalBytes: Long,
    val speedBps: Long,
    val etaSec: Long,
)

object MediaOptions {
    /** Video for a playlist item: the best up to [height] (0 = no limit), one file. */
    fun playlistVideoSelector(height: Int): String =
        if (height <= 0) "bv*+ba/b" else "bv*[height<=$height]+ba/b[height<=$height]/b"

    private const val NONE = "none"

    /** Audio only when the site offers it; else a small file with audio rather than the 4K one. */
    const val AUDIO_SELECTOR = "ba/b[height<=480]/b"

    fun isVideoOnly(f: Fmt) = f.vcodec != null && f.vcodec != NONE && f.acodec == NONE
    fun isAudioOnly(f: Fmt) = f.vcodec == NONE && f.acodec != NONE
    fun hasVideo(f: Fmt) = f.vcodec != NONE && (f.height > 0 || (f.vcodec != null))

    /**
     * The selector for "this resolution or the best below it", with fallbacks that always pick
     * something. Upright videos are limited by width, as their short side is the width.
     */
    fun videoSelector(res: Int, upright: Boolean = false): String {
        val side = if (upright) "width" else "height"
        return "bv*[$side<=$res]+ba/b[$side<=$res]/bv*+ba/b"
    }

    /** yt-dlp's default codec order (best first); with [preferH264], H.264 comes first, as with -S vcodec:h264. */
    fun codecRank(vcodec: String?, preferH264: Boolean): Int {
        val name = codecName(vcodec)
        if (preferH264 && name == "H.264") return 10
        return when (name) {
            "AV1" -> 7
            "VP9" -> 5
            "HEVC" -> 4
            "H.264" -> 3
            "VP8" -> 2
            else -> 0
        }
    }

    private fun hasAudio(f: Fmt) = f.acodec != null && f.acodec != NONE

    fun codecName(vcodec: String?): String? {
        val c = vcodec?.lowercase() ?: return null
        return when {
            c.startsWith("avc") || c.startsWith("h264") -> "H.264"
            c.startsWith("hev") || c.startsWith("hvc") || c.startsWith("h265") -> "HEVC"
            c.startsWith("vp9") || c.startsWith("vp09") -> "VP9"
            c.startsWith("av01") || c.startsWith("av1") -> "AV1"
            c.startsWith("vp8") -> "VP8"
            c == NONE -> null
            else -> null
        }
    }

    private fun sizeOf(f: Fmt, durationSec: Int): Long = when {
        f.size > 0 -> f.size
        f.tbr > 0 && durationSec > 0 -> (f.tbr * 1000L / 8) * durationSec
        else -> -1
    }

    /**
     * The options to show: one per available height (tallest first, at most 8), then audio.
     * The size of a video option adds the best audio when video and audio come separately.
     */
    fun build(formats: List<Fmt>, durationSec: Int, preferH264: Boolean): List<QualityOption> {
        val out = ArrayList<QualityOption>()
        val audios = formats.filter(::isAudioOnly)
        // The audio yt-dlp adds to a video-only stream: AAC first when we ask for it (-S acodec:m4a).
        val bestAudio = audios.sortedWith(
            compareByDescending<Fmt> { if (preferH264 && it.ext == "m4a") 1 else 0 }.thenByDescending { sizeOf(it, durationSec) }
        ).firstOrNull()
        val visual = formats.filter { hasVideo(it) && it.height > 0 }
        val upright = visual.count { it.width in 1 until it.height } > visual.size / 2
        val heights = visual.map { it.res }.distinct().sortedDescending().filter { it >= 144 }.take(8)

        for (h in heights) {
            val atH = visual.filter { it.res == h }
            // The format yt-dlp will pick at this resolution: same order as its -S sorting.
            val pick = atH.sortedWith(
                compareByDescending<Fmt> { it.fps }
                    .thenByDescending { codecRank(it.vcodec, preferH264) }
                    .thenByDescending { if (hasAudio(it)) 1 else 0 }
                    .thenByDescending { sizeOf(it, durationSec) }
            ).first()
            val separate = isVideoOnly(pick)
            val vSize = sizeOf(pick, durationSec)
            val aSize = if (separate) bestAudio?.let { sizeOf(it, durationSec) } ?: -1 else 0
            val size = if (vSize > 0 && aSize >= 0) vSize + aSize else -1
            val label = "${h}p" + if (pick.fps > 30) pick.fps.toString() else ""
            val codec = codecName(pick.vcodec)
            val container = if (separate) "MP4" else (pick.ext ?: "video").uppercase()
            out += QualityOption(
                id = "v$h",
                kind = Kind.VIDEO,
                label = label,
                detail = listOfNotNull(tag(h), codec, container).joinToString(" · "),
                sizeBytes = size,
                formatSelector = videoSelector(h, upright),
                streams = if (separate) 2 else 1,
                height = h,
            )
        }
        if (heights.isEmpty() && formats.isNotEmpty()) {
            // Nothing says how tall the video is: offer the best there is.
            val best = formats.maxByOrNull { sizeOf(it, durationSec) }!!
            out += QualityOption("vbest", Kind.VIDEO, "Best", (best.ext ?: "").uppercase(), sizeOf(best, durationSec), "bv*+ba/b")
        }

        val anyAudio = audios.isNotEmpty() || formats.any { it.acodec != NONE }
        if (anyAudio) {
            val m4a = audios.filter { it.ext == "m4a" }.maxByOrNull { sizeOf(it, durationSec) }
            out += QualityOption(
                id = "mp3", kind = Kind.AUDIO, label = "MP3", detail = "Audio only · best quality",
                sizeBytes = if (durationSec > 0) durationSec * 32_000L else -1, // about 256 kbit/s
                formatSelector = AUDIO_SELECTOR, audioFormat = "mp3",
            )
            out += QualityOption(
                id = "m4a", kind = Kind.AUDIO, label = "M4A", detail = if (m4a != null) "Audio only · original AAC" else "Audio only · AAC",
                sizeBytes = m4a?.let { sizeOf(it, durationSec) } ?: if (durationSec > 0) durationSec * 16_000L else -1,
                formatSelector = "ba[ext=m4a]/$AUDIO_SELECTOR", audioFormat = "m4a",
            )
        }
        if (out.isEmpty()) {
            out += QualityOption("best", Kind.VIDEO, "Best", "Original file", -1, "b/bv*+ba")
        }
        return out
    }

    private fun tag(h: Int) = when {
        h >= 4320 -> "8K"
        h >= 2160 -> "4K"
        h >= 1440 -> "QHD"
        h >= 720 -> "HD"
        else -> null
    }

    /** The default choice: the tallest video at or below [maxHeight] (0 = no limit), or the first option. */
    fun defaultOption(options: List<QualityOption>, maxHeight: Int, audioFirst: Boolean = false): QualityOption? {
        if (audioFirst) options.firstOrNull { it.kind == Kind.AUDIO }?.let { return it }
        val videos = options.filter { it.kind == Kind.VIDEO }
        return (if (maxHeight <= 0) videos.firstOrNull() else videos.firstOrNull { it.height in 1..maxHeight })
            ?: videos.lastOrNull() ?: options.firstOrNull()
    }

    /** Saved download presets: "ask" shows the usual choice with the normal default. */
    val PRESETS = listOf("ask", "music", "video", "lowdata", "original")

    /**
     * The option a preset picks among those the site really offers. music: MP3. video: the
     * tallest at or below [maxHeight]. lowdata: the smallest video of at least 360p (else the
     * smallest). original: the best video, or the original AAC sound. ask: the normal default.
     */
    fun forPreset(options: List<QualityOption>, preset: String, maxHeight: Int, audioFormat: String = "mp3"): QualityOption? {
        val videos = options.filter { it.kind == Kind.VIDEO }
        val audios = options.filter { it.kind == Kind.AUDIO }
        return when (preset) {
            "music" -> audios.firstOrNull { it.audioFormat == "mp3" } ?: audios.firstOrNull()
            "lowdata" -> videos.filter { it.height >= 360 }.minByOrNull { it.height } ?: videos.minByOrNull { it.height } ?: audios.firstOrNull()
            "original" -> videos.firstOrNull() ?: audios.firstOrNull { it.audioFormat == "m4a" } ?: audios.firstOrNull()
            "video" -> defaultOption(options, maxHeight)
            else -> defaultOption(videos, maxHeight) ?: audios.firstOrNull { it.audioFormat == audioFormat } ?: audios.firstOrNull()
        }
    }

    /**
     * The three plain choices shown first in the download sheet, in order, using only options
     * the site really offers: best quality, a smaller file, and audio only. A choice is left
     * out when it would pick the same option as an earlier one (a single video quality, say).
     */
    fun quickChoices(options: List<QualityOption>, audioFormat: String = "mp3"): List<Pair<String, QualityOption>> {
        val videos = options.filter { it.kind == Kind.VIDEO }
        val audios = options.filter { it.kind == Kind.AUDIO }
        val best = videos.firstOrNull()
        val alternatives = videos.filter { it.id != best?.id }
        val smaller = alternatives.filter { it.height >= 360 }.minByOrNull { it.height }
            ?: alternatives.minByOrNull { it.height }
        val audio = audios.firstOrNull { it.audioFormat == audioFormat } ?: audios.firstOrNull()
        val out = ArrayList<Pair<String, QualityOption>>()
        if (best != null) out += "Best quality" to best
        if (smaller != null && smaller.id != best?.id) out += "Smaller file" to smaller
        if (audio != null && out.none { it.second.id == audio.id }) out += "Audio only" to audio
        return out
    }

    fun presetName(preset: String) = when (preset) {
        "music" -> "Music: MP3"
        "video" -> "Video: your resolution"
        "lowdata" -> "Low data"
        "original" -> "Original: best there is"
        else -> "Ask each time"
    }

    private val PROGRESS = Regex(
        """\[download]\s+([\d.]+)%(?:\s+of\s+~?\s*([\d.]+)\s*([KMGT]?i?B))?(?:\s+at\s+([\d.]+)\s*([KMGT]?i?B)/s)?(?:\s+ETA\s+(\d+(?::\d+)+))?"""
    )

    fun parseProgress(line: String): LineInfo? {
        val m = PROGRESS.find(line) ?: return null
        val pct = m.groupValues[1].toFloatOrNull() ?: return null
        val total = bytes(m.groupValues[2], m.groupValues[3])
        val speed = bytes(m.groupValues[4], m.groupValues[5])
        val eta = m.groupValues[6].takeIf { it.isNotEmpty() }?.split(':')?.fold(0L) { acc, p -> acc * 60 + (p.toLongOrNull() ?: 0) } ?: -1
        return LineInfo(pct.coerceIn(0f, 100f), total, speed, eta)
    }

    private fun bytes(num: String, unit: String): Long {
        val v = num.toDoubleOrNull() ?: return -1
        val mult = when (unit) {
            "B" -> 1.0
            "KiB" -> 1024.0; "MiB" -> 1024.0 * 1024; "GiB" -> 1024.0 * 1024 * 1024; "TiB" -> 1024.0 * 1024 * 1024 * 1024
            "KB" -> 1e3; "MB" -> 1e6; "GB" -> 1e9; "TB" -> 1e12
            else -> return -1
        }
        return (v * mult).roundToLong()
    }

    /** A stage name for the lines that are not download progress. */
    fun phaseOf(line: String): String? = when {
        line.startsWith("[download] Destination:") -> "Downloading"
        line.startsWith("[Merger]") -> "Merging video and audio"
        line.startsWith("[ExtractAudio]") -> "Converting audio"
        line.startsWith("[VideoConvertor]") || line.startsWith("[VideoRemuxer]") -> "Converting video"
        line.startsWith("[Metadata]") || line.startsWith("[EmbedThumbnail]") || line.startsWith("[Fixup") -> "Finishing"
        else -> null
    }

    /** "Check this out https://youtu.be/x!" -> "https://youtu.be/x" */
    private val LINK = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

    /** Every web link in [text], in order, once each, trailing punctuation removed (50 at most). */
    fun links(text: String): List<String> =
        LINK.findAll(text).map { it.value.trimEnd('.', ',', ')', ']', ';', '!', '?') }.filter { it.length > 10 }.distinct().take(50).toList()

    fun extractUrl(text: String): String? {
        val m = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE).find(text) ?: return null
        return m.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '\'', '"').takeIf { it.length in 10..4096 }
    }
}
