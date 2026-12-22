package dev.prism.android.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.core.content.edit
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.data.Prefs
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantReadWriteLock

data class MediaInfo(
    val url: String,
    val title: String,
    val uploader: String?,
    val site: String?,
    val durationSec: Int,
    val thumbnail: String?,
    val options: List<QualityOption>,
)

/** Progress of a media download, across its streams (video, then audio) and post-processing. */
data class MediaProgress(
    val fraction: Float,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBps: Long,
    val etaSec: Long,
    val phase: String,
)

/**
 * yt-dlp (with Python, QuickJS and ffmpeg) through youtubedl-android. Every call starts a
 * separate process and blocks until it ends, so call it from a background thread.
 */
object MediaEngine {
    @Volatile private var ready = false
    private val lock = Any()
    private val runs = ConcurrentHashMap<String, String>()
    private val counter = AtomicLong()
    /** Tasks asked to stop. Checked before the process starts and on every line, so no stop is missed. */
    private val stopRequested = ConcurrentHashMap.newKeySet<String>()
    /** Running yt-dlp holds this shared; replacing the yt-dlp file (an update) needs it alone. */
    private val engineLock = ReentrantReadWriteLock()
    private const val DAY_MS = 24L * 60 * 60 * 1000

    private inline fun <T> usingEngine(block: () -> T): T {
        val read = engineLock.readLock()
        read.lock()
        try {
            return block()
        } finally {
            read.unlock()
        }
    }

    /** Unpacks Python and ffmpeg on first use (a few seconds), then returns at once. */
    fun ensureReady(context: Context) {
        if (ready) return
        synchronized(lock) {
            if (ready) return
            YoutubeDL.getInstance().init(context.applicationContext)
            FFmpeg.getInstance().init(context.applicationContext)
            ready = true
        }
    }

    /** The bundled yt-dlp's version, asked once per run of the app (see [version]). */
    @Volatile private var askedVersion: String? = null
    private val VERSION = Regex("""\d{4}\.\d{1,2}\.\d{1,2}(\.\d+)?""")

    /**
     * yt-dlp's version. The updater records the version it installs, but the copy that ships
     * inside the app has no record until the first update, so then the file itself is asked.
     */
    fun version(context: Context): String? = runCatching {
        usingEngine {
            YoutubeDL.getInstance().version(context.applicationContext)?.takeIf { it.isNotBlank() }
                ?: askedVersion
                ?: askVersion(context).also { askedVersion = it }
        }
    }.getOrNull()

    private fun askVersion(context: Context): String? {
        ensureReady(context)
        val request = YoutubeDLRequest(emptyList<String>()).apply {
            addOption("--ignore-config")
            addOption("--version")
        }
        return YoutubeDL.getInstance().execute(request).out.lineSequence().map { it.trim() }.firstOrNull { VERSION.matches(it) }
    }

    /**
     * Gets the newest stable yt-dlp from its GitHub releases. Returns a short status for the UI.
     * Never replaces yt-dlp under a running download: then it says so and changes nothing.
     */
    fun update(context: Context): String {
        ensureReady(context)
        val write = engineLock.writeLock()
        if (!write.tryLock()) return "The engine is busy. Try again when video downloads finish."
        try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, YoutubeDL.UpdateChannel.STABLE)
            engineState(context).edit { putLong(LAST_CHECK, System.currentTimeMillis()) }
            if (status == YoutubeDL.UpdateStatus.DONE) { askedVersion = null; clearCache(context) }
            return when (status) {
                YoutubeDL.UpdateStatus.DONE -> "Updated to ${version(context) ?: "the latest version"}"
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "Already up to date"
                null -> "Update finished"
            }
        } finally {
            write.unlock()
        }
    }

    /**
     * Keeps yt-dlp current without anyone having to think of it, because sites change often and
     * old versions stop working: at most once a day, only on Wi-Fi or another unmetered network,
     * and only while nothing is using the engine. Failures are silent; the next start tries again.
     */
    fun autoUpdate(context: Context) {
        val state = engineState(context)
        val now = System.currentTimeMillis()
        if (now - state.getLong(LAST_CHECK, 0L) in 0 until DAY_MS) return
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return
        // On mobile data only when the engine is old enough to fail on YouTube (it is about 3 MB).
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && !isStale(version(context), now)) return
        val write = engineLock.writeLock()
        if (!write.tryLock()) return
        try {
            ensureReady(context)
            val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, YoutubeDL.UpdateChannel.STABLE)
            if (status == YoutubeDL.UpdateStatus.DONE) { askedVersion = null; clearCache(context) }
            state.edit { putLong(LAST_CHECK, now) }
        } catch (_: Exception) {
            // Offline or GitHub unreachable: keep the current version.
        } finally {
            write.unlock()
        }
    }

    /** True when yt-dlp [version] (yyyy.mm.dd) is over 10 days old, or unknown. */
    internal fun isStale(version: String?, now: Long): Boolean {
        val m = Regex("""^(\d{4})\.(\d{1,2})\.(\d{1,2})""").find(version.orEmpty()) ?: return true
        val (y, mo, d) = m.destructured
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { clear(); set(y.toInt(), mo.toInt() - 1, d.toInt()) }
        return now - cal.timeInMillis > 10 * DAY_MS
    }

    private fun engineState(context: Context) =
        context.applicationContext.getSharedPreferences("prism_engine", Context.MODE_PRIVATE)
    private const val LAST_CHECK = "lastUpdateCheck"

    /** Options every call gets: our settings only, nothing from config files, one video at a time. */
    private fun base(url: String, attempt: Int = 0, poToken: String = ""): YoutubeDLRequest {
        require(isWebLink(url)) { "Not a web link" }
        return YoutubeDLRequest(url).apply {
            addOption("--ignore-config")
            addOption("--no-playlist")
            addOption("--playlist-items", "1")
            addOption("--socket-timeout", 20)
            youtubeArgs(attempt, poToken)?.let { addOption("--extractor-args", it) }
        }
    }

    /**
     * YouTube client to pose as on each attempt. Attempt 0 is yt-dlp's own choice; when YouTube
     * blocks it (403, bot check), later attempts ask as other YouTube apps, as other downloaders do.
     */
    private val CLIENTS = listOf(null, "tv,web_safari", "android_vr,ios,mweb")
    const val ATTEMPTS = 3

    /** "youtube:player_client=...;po_token=..." or null when there is nothing to add. */
    internal fun youtubeArgs(attempt: Int, poToken: String): String? {
        val parts = mutableListOf<String>()
        CLIENTS.getOrNull(attempt)?.let { parts += "player_client=$it" }
        val token = poToken.trim()
        if (token.isNotEmpty() && PO_TOKEN.matches(token)) {
            parts += "po_token=" + if ('+' in token) token else "web.gvs+$token"
        }
        return if (parts.isEmpty()) null else "youtube:" + parts.joinToString(";")
    }
    private val PO_TOKEN = Regex("""^([a-z_]+\.[a-z]+\+)?[A-Za-z0-9_=-]{20,400}$""")

    /** "en,he" -> "en.*,he.*" (also takes en-US, en-orig). Letters, commas and dashes only. */
    internal fun subLangs(raw: String): String =
        raw.lowercase().split(',').map { it.trim().filter { c -> c.isLetter() || c == '-' } }.filter { it.isNotEmpty() }
            .ifEmpty { listOf("en") }.take(5).joinToString(",") { "$it.*" }

    /** True when another client, or a newer yt-dlp, may get past the error. */
    fun isRetryable(t: Throwable): Boolean {
        val low = (t.message ?: "").lowercase()
        return listOf("http error 403", "confirm you", "not a bot", "unable to extract", "failed to extract",
            "requested format is not available", "po token", "sign in to confirm", "player response",
            "nsig", "signature").any { it in low }
    }

    /** The original yt-dlp error line, for "Details" under the friendly message. */
    fun rawError(t: Throwable): String? {
        val lines = (t.message ?: return null).lines().map { it.trim() }.filter { it.isNotEmpty() }
        val line = lines.firstOrNull { it.contains("ERROR:") }?.substringAfter("ERROR:")?.trim() ?: lines.lastOrNull() ?: return null
        return line.take(240)
    }

    /**
     * Runs [block] with a different YouTube client on each attempt. After the first retryable
     * failure, also updates yt-dlp once (at most every 6 hours, any network): sites change and an
     * old engine is the most common cause.
     */
    fun <T> withRetries(context: Context, url: String? = null, block: (attempt: Int) -> T): T {
        val attempts = attemptPlan(url).toMutableList()
        var last: Throwable? = null
        var updated = false
        var i = 0
        while (i < attempts.size) {
            try {
                return block(attempts[i])
            } catch (t: Throwable) {
                if (isCanceled(t) || !isRetryable(t)) throw t
                last = t
                if (!updated) {
                    updated = true
                    // A new engine gets its own client choice first, before the fallback clients.
                    if (updateAfterFailure(context)) attempts.add(i + 1, 0)
                }
            }
            i++
        }
        throw last!!
    }

    /** YouTube gets the other-client attempts; other sites only yt-dlp's own way (other clients mean nothing there). */
    internal fun attemptPlan(url: String?): List<Int> = if (url == null || isYouTube(url)) (0 until ATTEMPTS).toList() else listOf(0)

    fun isYouTube(url: String): Boolean = Sites.of(url)?.clientRetries == true

    /** Updates yt-dlp after a failure (at most every 6 hours, any network). True when a newer version was installed. */
    private fun updateAfterFailure(context: Context): Boolean {
        val state = engineState(context)
        val now = System.currentTimeMillis()
        if (now - state.getLong(LAST_FAIL_UPDATE, 0L) in 0 until 6 * 60 * 60 * 1000L) return false
        val write = engineLock.writeLock()
        if (!write.tryLock()) return false
        try {
            val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext, YoutubeDL.UpdateChannel.STABLE)
            state.edit { putLong(LAST_FAIL_UPDATE, now); putLong(LAST_CHECK, now) }
            if (status == YoutubeDL.UpdateStatus.DONE) {
                askedVersion = null
                clearCache(context)
                return true
            }
        } catch (_: Exception) {
        } finally {
            write.unlock()
        }
        return false
    }

    /** Drops yt-dlp's saved site data (YouTube's player code), which an old engine may have left stale. */
    private fun clearCache(context: Context) {
        runCatching {
            val req = YoutubeDLRequest(emptyList<String>()).apply { addOption("--ignore-config"); addOption("--rm-cache-dir") }
            YoutubeDL.getInstance().execute(req)
        }
    }
    private const val LAST_FAIL_UPDATE = "lastFailUpdate"

    /** http(s) only, no spaces, a sane length: it can never be read as an option. */
    fun isWebLink(url: String) = url.length in 10..4096 && Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(url)

    /** An address the player can stream [url]'s sound from (expires after some hours). */
    fun streamUrl(context: Context, url: String, poToken: String = ""): String {
        ensureReady(context)
        val info = withRetries(context, url) { attempt -> usingEngine { YoutubeDL.getInstance().getInfo(base(url, attempt, poToken)) } }
        val all = info.formats.orEmpty().filter { !it.url.isNullOrBlank() && it.acodec != null && it.acodec != "none" }
        val audio = all.filter { it.vcodec == "none" && it.url!!.startsWith("https://") && "m3u8" !in it.url!! }
        val pick = audio.filter { it.ext == "m4a" }.maxByOrNull { it.tbr } ?: audio.maxByOrNull { it.tbr } ?: all.lastOrNull()
        return pick?.url ?: info.url?.takeIf { it.startsWith("https://") } ?: throw java.io.IOException("No playable sound was found.")
    }

    /** What to stream so a video can be watched while it downloads at [maxHeight] lines (0 = best). */
    fun watchLinks(context: Context, url: String, maxHeight: Int, poToken: String = ""): WatchLinks {
        ensureReady(context)
        val info = withRetries(context, url) { attempt -> usingEngine { YoutubeDL.getInstance().getInfo(base(url, attempt, poToken)) } }
        val formats = info.formats.orEmpty().mapNotNull { f ->
            f.url?.takeIf { it.isNotBlank() }?.let { WatchFmt(it, f.ext, f.vcodec, f.acodec, f.height, f.tbr) }
        }
        return WatchLinks.pick(formats, maxHeight)
            ?: info.url?.takeIf { it.startsWith("https://") }?.let { WatchLinks(it) }
            ?: throw java.io.IOException("No stream to watch was found.")
    }

    fun analyze(context: Context, url: String, preferH264: Boolean, poToken: String = ""): MediaInfo {
        ensureReady(context)
        val info = withRetries(context, url) { attempt -> usingEngine { YoutubeDL.getInstance().getInfo(base(url, attempt, poToken)) } }
        val duration = info.duration
        val formats = info.formats.orEmpty().map {
            Fmt(
                id = it.formatId ?: "",
                ext = it.ext,
                vcodec = it.vcodec,
                acodec = it.acodec,
                height = it.height,
                fps = it.fps,
                size = if (it.fileSize > 0) it.fileSize else it.fileSizeApproximate,
                tbr = it.tbr,
                width = it.width,
            )
        }
        return MediaInfo(
            url = info.webpageUrl?.takeIf(::isWebLink) ?: url,
            title = info.title ?: info.fulltitle ?: url,
            uploader = info.uploader,
            site = info.extractorKey,
            durationSec = duration,
            thumbnail = info.thumbnail?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
            options = MediaOptions.build(formats, duration, preferH264),
        )
    }

    /**
     * Downloads [task] into [dir] and returns the finished file. Interrupted downloads keep their
     * .part files, so running the same task again continues where it stopped.
     */
    fun download(context: Context, task: DownloadTask, prefs: Prefs, dir: File, onProgress: (MediaProgress) -> Unit): File {
        ensureReady(context)
        dir.mkdirs()
        if (task.kind == Kind.AUDIO) {
            unfinishedConversions(dir.list()?.toList().orEmpty(), task.audioFormat ?: "mp3").forEach { File(dir, it).delete() }
        }
        val result = File(dir, RESULT)
        result.delete()
        val tracker = Tracker(task.streams.coerceAtLeast(1), task.totalBytes)
        val cut = sponsorParts(task, prefs)
        try {
            withRetries(context, task.url) { attempt -> runOnce(context, task, prefs, dir, result, tracker, attempt, cut, onProgress) }
        } catch (t: Throwable) {
            // SponsorBlock being down must never cost the person their download.
            if (cut == null || isCanceled(t) || !t.message.orEmpty().contains("sponsorblock", ignoreCase = true)) throw t
            withRetries(context, task.url) { attempt -> runOnce(context, task, prefs, dir, result, tracker, attempt, null, onProgress) }
        }
        return finalFile(dir, result)
    }

    /** The parts SponsorBlock cuts out of this download, or null. YouTube only: the service knows no other site. */
    internal fun sponsorParts(task: DownloadTask, prefs: Prefs): String? = when {
        !isYouTube(task.url) -> null
        prefs.sponsorBlock == "all" -> if (task.kind == Kind.AUDIO) "music_offtopic,sponsor,selfpromo,interaction" else "sponsor,selfpromo,interaction"
        prefs.sponsorBlock == "music" && task.kind == Kind.AUDIO -> "music_offtopic,sponsor,selfpromo,interaction"
        else -> null
    }

    private fun runOnce(
        context: Context, task: DownloadTask, prefs: Prefs, dir: File, result: File, tracker: Tracker, attempt: Int, cut: String?,
        onProgress: (MediaProgress) -> Unit,
    ) {
        val req = base(task.url, attempt, prefs.youtubePoToken).apply {
            addOption("-o", File(dir, "%(title).120B [%(id)s].%(ext)s").absolutePath)
            addCommands(listOf("--print-to-file", "after_move:filepath", result.absolutePath))
            addOption("--newline")
            addOption("--no-mtime")
            addOption("--windows-filenames")
            addOption("--retries", 10)
            addOption("--fragment-retries", 10)
            addOption("-N", prefs.streamFragments.coerceIn(1, 16))
            addOption("-f", task.formatSelector ?: "bv*+ba/b")
            if (cut != null) addOption("--sponsorblock-remove", cut)
            if (task.kind == Kind.AUDIO) {
                addOption("-x")
                addOption("--audio-format", task.audioFormat ?: "mp3")
                if ((task.audioFormat ?: "mp3") == "mp3") addOption("--audio-quality", "0")
                if (prefs.embedCover) {
                    // The cover inside the file, cut to a square (YouTube's pictures are 16:9).
                    addOption("--embed-thumbnail")
                    addOption("--convert-thumbnails", "jpg")
                    addOption("--ppa", COVER_CROP)
                }
                for ((field, value) in songTags(task)) addOption("--parse-metadata", metaArg(field, value))
            } else {
                addOption("-S", if (prefs.preferH264) "res,fps,vcodec:h264,acodec:m4a" else "res,fps")
                addOption("--merge-output-format", "mp4")
                if (prefs.subtitles) {
                    // Captions go inside the mp4, so they play offline in any player. Auto captions
                    // are the fallback when the site has none written by people.
                    addOption("--write-subs")
                    addOption("--write-auto-subs")
                    addOption("--sub-langs", subLangs(prefs.subLang))
                    addOption("--convert-subs", "srt")
                    addOption("--embed-subs")
                }
            }
            if (prefs.embedMetadata || songTags(task).isNotEmpty()) addOption("--embed-metadata")
        }

        val pid = "${task.id}#${counter.incrementAndGet()}"
        runs[task.id] = pid
        try {
            if (task.id in stopRequested) throw DownloadCanceledException()
            usingEngine {
                YoutubeDL.getInstance().execute(req, pid) { _, _, line ->
                    if (task.id in stopRequested) runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
                    else if (tracker.feed(line)) onProgress(tracker.snapshot())
                }
            }
        } finally {
            runs.remove(task.id, pid)
        }
    }

    internal const val COVER_CROP =
        "ThumbnailsConvertor+FFmpeg_o:-c:v mjpeg -qmin 1 -qscale:v 1 -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\""

    /** The tags Ace knows better than the site (from YouTube Music), as yt-dlp "meta_" fields. */
    internal fun songTags(t: DownloadTask): List<Pair<String, String>> = listOfNotNull(
        t.tagTitle.takeIf { it.isNotBlank() }?.let { "meta_title" to it },
        t.tagArtist.takeIf { it.isNotBlank() }?.let { "meta_artist" to it },
        t.tagArtist.takeIf { it.isNotBlank() && t.tagAlbum.isNotBlank() }?.let { "meta_album_artist" to it },
        t.tagAlbum.takeIf { it.isNotBlank() }?.let { "meta_album" to it },
        t.tagYear.takeIf { it.isNotBlank() }?.let { "meta_date" to it },
        t.tagTrack.takeIf { it > 0 }?.let { "meta_track" to it.toString() },
    )

    /**
     * A --parse-metadata value that sets [field] to the fixed text [value]: the text is the "from"
     * template (after a marker, so a single word isn't read as a field name), with % and : escaped.
     */
    internal fun metaArg(field: String, value: String): String {
        val clean = value.replace('\n', ' ').replace('\r', ' ').trim().take(200)
        val from = "ace " + clean.replace("%", "%%").replace(":", "\\:")
        return "before_dl:$from:ace (?P<$field>.+)"
    }

    private fun finalFile(dir: File, result: File): File {
        val printed = runCatching { result.readLines().lastOrNull { it.isNotBlank() }?.trim() }.getOrNull()?.let(::File)
        result.delete()
        if (printed != null && printed.isFile && printed.canonicalPath.startsWith(dir.canonicalPath + File.separator)) return printed
        // Older yt-dlp or an already finished file: the newest "<title> [id].ext" in the folder.
        return dir.listFiles()
            ?.filter { it.isFile && FINAL.matches(it.name) && it.extension.lowercase() !in SKIP }
            ?.maxByOrNull { it.lastModified() }
            ?: throw YoutubeDLException("yt-dlp finished without a file")
    }

    /**
     * The files to delete before an audio run. yt-dlp converts audio straight into the final
     * "<title> [id].mp3", so a conversion that was cut off (the app was closed or updated) leaves a
     * short file that the next run would take as finished. While the downloaded original is still
     * there, the conversion never completed (yt-dlp deletes the original only after it succeeds):
     * drop the converted file, and yt-dlp converts again from the original without downloading it.
     */
    internal fun unfinishedConversions(names: List<String>, format: String): List<String> {
        val target = format.lowercase()
        val finals = names.filter { FINAL.matches(it) }
        val converted = finals.filter { it.substringAfterLast('.').lowercase() == target }
        val originals = finals.filter { it.substringAfterLast('.').lowercase().let { ext -> ext != target && ext !in SKIP } }
        return if (originals.isEmpty()) emptyList() else converted
    }

    /** Stops the task's yt-dlp run, now or as soon as it starts. Call [clearStop] once the task's job has ended. */
    fun cancel(taskId: String) {
        stopRequested += taskId
        val pid = runs[taskId] ?: return
        runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
    }

    fun clearStop(taskId: String) {
        stopRequested -= taskId
    }

    /** True for the exceptions a stopped run ends with. */
    fun isCanceled(t: Throwable) = t is YoutubeDL.CanceledException || t is DownloadCanceledException

    /** The first "ERROR:" line of yt-dlp, worded for people. */
    fun friendlyError(t: Throwable): String = friendlyError(t.message ?: t.javaClass.simpleName)

    fun friendlyError(raw: String): String {
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val error = lines.firstOrNull { it.contains("ERROR:") }?.substringAfter("ERROR:")?.trim()
        if (error == null && lines.any { it.startsWith("Traceback (most recent call last)") }) {
            // Python stopped before yt-dlp could report an error: name the exception, not the traceback header.
            val type = lines.last().substringBefore(':').substringAfterLast('.').take(40)
            return "The video engine stopped with an internal error ($type). Update it in Settings and try again."
        }
        val line = error ?: lines.firstOrNull() ?: raw
        val low = line.lowercase()
        return when {
            "unsupported url" in low -> "This site isn't supported."
            "confirm you" in low && "bot" in low -> "The site asked to confirm you're not a bot. Try again later or on another network."
            "private video" in low || "login" in low || "sign in" in low || "cookies" in low -> NEEDS_ACCOUNT
            "http error 404" in low -> "Nothing was found at this link (HTTP 404)."
            "requested format is not available" in low -> "That quality isn't available any more. Analyze the link again."
            "no video formats found" in low -> "No video was found on this page."
            "unable to download" in low && ("errno" in low || "timed out" in low || "resolve" in low || "network" in low) ->
                "Couldn't reach the site. Check your connection."
            "http error 403" in low || "unable to extract" in low || "failed to extract" in low ||
                "signature" in low || "nsig" in low || "player response" in low ->
                "The site changed or blocked the request. Ace already tried a newer video engine and other ways in. Tap Retry in a few minutes, or pick another quality."
            else -> line.replace(Regex("^\\[[^]]+]\\s*[\\w-]+:\\s*"), "").take(200).ifBlank { "Something went wrong." }
        }
    }

    const val NEEDS_ACCOUNT = "This video needs an account to watch."

    private const val RESULT = ".prism-result"
    private val FINAL = Regex(""".*\[[^\]]+]\.[A-Za-z0-9]+""")
    private val SKIP = setOf("part", "ytdl", "temp", "tmp", "jpg", "jpeg", "png", "webp", "json", "description", "vtt", "srt")

    /** Turns yt-dlp's output lines into overall progress. Streams are counted as they start or are found complete. */
    internal class Tracker(private val streams: Int, private val estimate: Long) {
        private var stream = -1
        private var pct = 0f
        private var phase = "Starting"
        private var total = -1L
        private var speed = 0L
        private var eta = -1L

        /** Returns true when something the person can see changed. */
        fun feed(line: String): Boolean {
            val info = MediaOptions.parseProgress(line)
            if (info != null) {
                if (stream < 0) stream = 0
                pct = info.percent
                phase = "Downloading"
                if (info.totalBytes > 0) total = info.totalBytes
                speed = info.speedBps.coerceAtLeast(0)
                eta = info.etaSec
                return true
            }
            if (line.startsWith("[download]") && line.trimEnd().endsWith("has already been downloaded")) {
                stream = (stream + 1).coerceAtMost(streams - 1)
                pct = 100f
                phase = "Downloading"
                return true
            }
            val p = MediaOptions.phaseOf(line) ?: return false
            if (p == "Downloading") {
                stream = (stream + 1).coerceAtMost(streams - 1)
                pct = 0f
            }
            phase = p
            if (p != "Downloading") { speed = 0; eta = -1 }
            return true
        }

        fun snapshot(): MediaProgress {
            val done = when {
                stream < 0 -> 0f
                phase == "Downloading" -> (stream + pct / 100f) / streams
                else -> 1f
            }.coerceIn(0f, 1f)
            val size = if (estimate > 0) estimate else if (streams == 1) total else -1
            return MediaProgress(
                fraction = done,
                downloadedBytes = if (size > 0) (size * done).toLong() else 0,
                totalBytes = size,
                speedBps = speed,
                etaSec = eta,
                phase = phase,
            )
        }
    }
}
