package dev.prism.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.StatFs
import android.os.SystemClock
import com.yausername.youtubedl_android.YoutubeDLException
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Kind
import dev.prism.android.data.Prefs
import dev.prism.android.data.Settings
import dev.prism.android.data.Status
import dev.prism.android.data.TaskStore
import android.webkit.CookieManager
import dev.prism.android.engine.Analyzer
import dev.prism.android.engine.AudioExtractor
import dev.prism.android.engine.ChosenFolderException
import dev.prism.android.engine.DownloadCanceledException
import dev.prism.android.engine.PageExtractor
import dev.prism.android.engine.PageMedia
import dev.prism.android.engine.PageVideo
import dev.prism.android.engine.FileChangedException
import dev.prism.android.engine.FileProgress
import dev.prism.android.engine.MediaCheck
import dev.prism.android.engine.MediaEngine
import dev.prism.android.engine.MediaOptions
import dev.prism.android.engine.NotMediaException
import dev.prism.android.engine.PlaylistInfo
import dev.prism.android.engine.MediaInfo
import dev.prism.android.engine.MediaProgress
import dev.prism.android.engine.NoSpaceException
import dev.prism.android.engine.ProbeResult
import dev.prism.android.engine.Publisher
import dev.prism.android.engine.QualityOption
import dev.prism.android.engine.Saved
import dev.prism.android.engine.SegmentedDownloader
import dev.prism.android.engine.ServerBusyException
import dev.prism.android.service.Notifications
import dev.prism.android.torrent.TorrentFile
import dev.prism.android.torrent.TorrentInfo
import dev.prism.android.torrent.Torrents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException

data class NetworkState(val online: Boolean, val unmetered: Boolean)

/**
 * The download queue: starts tasks as the settings and the network allow, keeps their state in
 * [tasks] and on disk, and publishes finished files. Every change of a task's status happens
 * under [lock], so a pause, resume or cancel is never lost while a download is stopping.
 */
class DownloadManager(private val app: Context, private val settings: Settings) {
    private val store = TaskStore(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private val cm = app.getSystemService(ConnectivityManager::class.java)

    private val _tasks = MutableStateFlow(restore(store.load()))
    /** Newest first. */
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private val _network = MutableStateFlow(stateOf(cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }))
    val network: StateFlow<NetworkState> = _network.asStateFlow()

    private val jobs = HashMap<String, Job>()                    // guarded by lock
    private val after = HashMap<String, Status>()                // guarded by lock: the status a stopping job ends in
    private val files = HashMap<String, SegmentedDownloader>()   // guarded by lock
    private val lastUi = ConcurrentHashMap<String, Long>()
    private val dirty = AtomicBoolean(false)
    private val saves = Channel<Unit>(Channel.CONFLATED)

    init {
        cleanWorkDirs()
        // One writer, so an older list can never overwrite a newer one.
        scope.launch(Dispatchers.IO) {
            for (request in saves) {
                store.save(_tasks.value)
                delay(250)
            }
        }
        // Progress is saved every 1.5 s at most (it includes the resume points of direct downloads).
        scope.launch {
            while (isActive) {
                delay(1_500)
                if (dirty.getAndSet(false)) saves.trySend(Unit)
            }
        }
        scope.launch { settings.prefs.map { it.wifiOnly to it.maxParallel }.distinctUntilChanged().collect { schedule() } }
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = setNetwork(stateOf(caps))
            override fun onLost(network: Network) = setNetwork(NetworkState(online = false, unmetered = false))
        })
    }

    // ---- Adding ---------------------------------------------------------------------------

    fun addMedia(info: MediaInfo, option: QualityOption): DownloadTask {
        existing(info.url) { !it.direct && it.formatSelector == option.formatSelector && it.audioFormat == option.audioFormat }?.let { return it }
        return add(
            DownloadTask(
                id = UUID.randomUUID().toString(),
                url = info.url,
                kind = option.kind,
                title = info.title,
                formatSelector = option.formatSelector,
                audioFormat = option.audioFormat,
                qualityLabel = option.label,
                streams = option.streams,
                thumbnail = info.thumbnail,
                uploader = info.uploader,
                site = info.site,
                durationSec = info.durationSec,
                totalBytes = option.sizeBytes,
            )
        )
    }

    fun addFile(url: String, probe: ProbeResult, kind: Kind): DownloadTask {
        existing(url) { it.direct }?.let { return it }
        return add(
            DownloadTask(
                id = UUID.randomUUID().toString(),
                url = url,
                kind = kind,
                title = probe.fileName,
                direct = true,
                fileName = probe.fileName,
                mimeType = probe.mimeType,
                etag = probe.etag,
                lastModified = probe.lastModified,
                totalBytes = probe.totalBytes,
                qualityLabel = "Original file",
                site = runCatching { URL(probe.finalUrl).host.removePrefix("www.") }.getOrNull(),
            )
        )
    }

    /** The parts of a LibriVox book: plain MP3 files, numbered so they stay in order. */
    fun addBook(book: dev.prism.android.online.Audiobook, parts: List<dev.prism.android.online.Chapter>): Int {
        val known = _tasks.value.filter { it.status != Status.FAILED && it.status != Status.CANCELED }.map { it.url }.toSet()
        val fresh = parts.filter { it.saveUrl !in known }
        // Newest is listed and started last, so the first part is added last.
        fresh.asReversed().forEach { c ->
            val name = "%s - %03d - %s.mp3".format(java.util.Locale.ROOT, book.title.take(60).trim(), c.number + 1, c.title.take(60).trim())
            add(
                DownloadTask(
                    id = UUID.randomUUID().toString(), url = c.saveUrl, kind = Kind.AUDIO, title = name, direct = true,
                    fileName = dev.prism.android.engine.SegmentedDownloader.sanitize(name), mimeType = "audio/mpeg", thumbnail = book.cover,
                    totalBytes = c.sizeBytes, durationSec = c.durationSec, qualityLabel = "MP3", site = "LibriVox",
                )
            )
        }
        return fresh.size
    }

    /** The chosen [files] of a torrent, as one download; each file is saved on its own when all are in. */
    fun addTorrent(info: TorrentInfo, files: List<TorrentFile>): DownloadTask {
        val url = info.magnet
        val picked = files.map { it.index }.sorted()
        _tasks.value.firstOrNull { it.torrent && hashOf(it.url) == info.hash && (it.status.isActive || it.status == Status.PAUSED) }?.let { return it }
        val main = files.maxBy { it.size }
        val id = UUID.randomUUID().toString()
        // Kept with the download, so continuing never has to look the torrent up again.
        runCatching { info.file.copyTo(File(workDir(id).apply { mkdirs() }, TORRENT_META), overwrite = true) }
        return add(
            DownloadTask(
                id = id,
                url = url,
                kind = Analyzer.kindOf("", main.name),
                title = if (files.size == 1) main.name else info.name,
                qualityLabel = if (files.size == 1) "Torrent" else "Torrent · ${files.size} files",
                site = "Torrent",
                torrent = true,
                torrentFiles = picked,
                totalBytes = files.sumOf { it.size },
            )
        )
    }

    /** A video read from a post's page; downloaded in parts like a direct file. */
    fun addPage(m: PageMedia, choice: PageVideo, audio: Boolean): DownloadTask {
        existing(m.pageUrl) { it.pageUrl == m.pageUrl && it.audioOnly == audio }?.let { return it }
        val name = PageExtractor.fileName(m.title, m.site)
        return add(
            DownloadTask(
                id = UUID.randomUUID().toString(),
                url = choice.url,
                kind = if (audio) Kind.AUDIO else Kind.VIDEO,
                title = m.title.lineSequence().firstOrNull { it.isNotBlank() }?.take(120) ?: "${m.site} video",
                direct = true,
                fileName = if (audio) name.removeSuffix(".mp4") + ".m4a" else name,
                mimeType = if (audio) "audio/mp4" else "video/mp4",
                thumbnail = m.thumbnail,
                site = m.site,
                qualityLabel = if (audio) "M4A" else if (choice.height > 0) "${choice.height}p" else "Best",
                pageUrl = m.pageUrl,
                userAgent = m.userAgent,
                pageHeight = choice.height,
                audioOnly = audio,
            )
        )
    }

    /**
     * Queues every item of a playlist with one choice: video up to the preferred height, or audio
     * in the preferred format. Each item is analyzed by yt-dlp when its turn comes.
     */
    fun addPlaylist(info: PlaylistInfo, audio: Boolean, prefs: Prefs): Int {
        var added = 0
        for (e in info.entries) {
            val selector = if (audio) "ba/b" else MediaOptions.playlistVideoSelector(prefs.videoQuality)
            if (existing(e.url) { !it.direct && it.formatSelector == selector } != null) continue
            add(
                DownloadTask(
                    id = UUID.randomUUID().toString(),
                    url = e.url,
                    kind = if (audio) Kind.AUDIO else Kind.VIDEO,
                    title = e.title,
                    formatSelector = selector,
                    audioFormat = if (audio) prefs.audioFormat else null,
                    qualityLabel = if (audio) prefs.audioFormat.uppercase() else if (prefs.videoQuality > 0) "Up to ${prefs.videoQuality}p" else "Best",
                    streams = if (audio) 1 else 2,
                    site = info.site,
                    durationSec = e.durationSec,
                )
            )
            added++
        }
        return added
    }

    /** The same download, if it is already in the queue: tapping Download twice starts it once. */
    private fun existing(url: String, same: (DownloadTask) -> Boolean) =
        _tasks.value.firstOrNull { (it.url == url || it.pageUrl == url) && (it.status.isActive || it.status == Status.PAUSED) && same(it) }

    /**
     * Songs from YouTube Music: each saved as audio with its tags (title, artist, album, track number)
     * and cover written into the file. [collection] names the album or playlist they came from.
     */
    fun addMusic(items: List<dev.prism.android.music.MusicItem>, prefs: Prefs, collection: String? = null): Int {
        var added = 0
        for (m in items) {
            if (m.kind != dev.prism.android.music.MusicKind.SONG) continue
            if (existing(m.url) { !it.direct && it.kind == Kind.AUDIO } != null) continue
            add(
                DownloadTask(
                    id = UUID.randomUUID().toString(),
                    url = m.url,
                    kind = Kind.AUDIO,
                    title = if (m.artist.isNotBlank()) "${m.artist} - ${m.title}" else m.title,
                    formatSelector = "ba/b",
                    audioFormat = prefs.audioFormat,
                    qualityLabel = prefs.audioFormat.uppercase(),
                    streams = 1,
                    thumbnail = m.cover.ifBlank { null },
                    uploader = m.artist.ifBlank { null },
                    site = collection?.let { "YouTube Music · $it" } ?: "YouTube Music",
                    durationSec = m.durationSec,
                    tagTitle = m.title,
                    tagArtist = m.artist,
                    tagAlbum = m.album,
                    tagYear = m.year,
                    tagTrack = m.trackNo,
                )
            )
            added++
        }
        return added
    }

    /** A file saved some other way (a WhatsApp status): listed in Library as finished. */
    fun addFinished(task: DownloadTask) {
        _tasks.update { listOf(task) + it }
        saves.trySend(Unit)
    }

    private fun add(task: DownloadTask): DownloadTask {
        _tasks.update { listOf(task) + it }
        saves.trySend(Unit)
        schedule()
        return task
    }

    // ---- Controls -------------------------------------------------------------------------

    fun pause(id: String) = synchronized(lock) {
        val t = find(id) ?: return
        if (jobs.containsKey(id)) {
            if (t.status == Status.PROCESSING) return // saving the file: a moment, and not worth undoing
            after[id] = Status.PAUSED
            stopJob(id)
        } else if (t.status.isActive) {
            set(id, persist = true) { it.copy(status = Status.PAUSED, speedBps = 0, etaSec = -1) }
        }
    }

    /** Resume a paused or failed download; a canceled one starts over. */
    fun resume(id: String) {
        synchronized(lock) {
            val t = find(id) ?: return
            if (jobs.containsKey(id)) {
                if (after.containsKey(id)) after[id] = Status.QUEUED // stopping: start again right after
                return
            }
            if (t.status == Status.COMPLETED || t.status.isActive) return
            set(id, persist = true) {
                val base = if (it.status == Status.CANCELED) it.copy(segments = emptyList(), downloadedBytes = 0, progress = 0f) else it
                base.copy(status = Status.QUEUED, error = null, phase = "", speedBps = 0, etaSec = -1)
            }
        }
        schedule()
    }

    fun cancel(id: String) {
        synchronized(lock) {
            val t = find(id) ?: return
            if (jobs.containsKey(id)) {
                after[id] = Status.CANCELED
                stopJob(id)
                return
            }
            if (t.status == Status.COMPLETED || t.status == Status.CANCELED) return
            set(id, persist = true) { it.copy(status = Status.CANCELED, speedBps = 0, etaSec = -1, segments = emptyList()) }
        }
        deleteWork(id)
    }

    /** Takes the task off the list. The saved file stays (Library offers deleting it). */
    fun remove(id: String) {
        val running = synchronized(lock) {
            val running = jobs.containsKey(id)
            if (running) {
                after[id] = Status.CANCELED
                stopJob(id)
            }
            _tasks.update { list -> list.filterNot { it.id == id } }
            running
        }
        saves.trySend(Unit)
        if (!running) deleteWork(id) // else the job cleans up when it ends
    }

    fun pauseAll() = _tasks.value.filter { it.status.isActive }.forEach { pause(it.id) }

    fun resumeAll() = _tasks.value.filter { it.status == Status.PAUSED || it.status == Status.FAILED }.forEach { resume(it.id) }

    /** Removes failed and canceled downloads from the list. */
    fun clearUnfinished() {
        val gone = _tasks.value.filter { it.status == Status.FAILED || it.status == Status.CANCELED }.map { it.id }.toSet()
        _tasks.update { list -> list.filterNot { it.id in gone } }
        saves.trySend(Unit)
        gone.forEach(::deleteWork)
    }

    // ---- Scheduling -----------------------------------------------------------------------

    fun schedule() {
        synchronized(lock) {
            val p = settings.prefs.value
            val net = _network.value
            val allowed = net.online && (!p.wifiOnly || net.unmetered)
            // "Wi-Fi only" and now on mobile data: stop, and continue on Wi-Fi.
            if (net.online && p.wifiOnly && !net.unmetered) {
                for (id in jobs.keys) {
                    if (!after.containsKey(id) && find(id)?.status == Status.RUNNING) {
                        after[id] = Status.WAITING_NETWORK
                        stopJob(id)
                    }
                }
            }
            var slots = p.maxParallel - jobs.size
            for (t in _tasks.value.sortedBy { it.createdAt }) {
                if (t.status != Status.QUEUED && t.status != Status.WAITING_NETWORK) continue
                if (jobs.containsKey(t.id)) continue
                when {
                    !allowed -> if (t.status != Status.WAITING_NETWORK) set(t.id, persist = true) { it.copy(status = Status.WAITING_NETWORK) }
                    slots <= 0 -> if (t.status != Status.QUEUED) set(t.id, persist = true) { it.copy(status = Status.QUEUED) }
                    else -> {
                        start(t.id)
                        slots--
                    }
                }
            }
        }
    }

    /** Under [lock]. */
    private fun start(id: String) {
        set(id, persist = true) { it.copy(status = Status.RUNNING, error = null, phase = "Starting", speedBps = 0, etaSec = -1) }
        val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) { runJob(id) }
        jobs[id] = job
        job.start()
    }

    /** Under [lock]: ask a running job to stop. It ends in the status set in [after]. */
    private fun stopJob(id: String) {
        files[id]?.cancel()
        MediaEngine.cancel(id)
    }

    private fun setNetwork(s: NetworkState) {
        if (_network.value == s) return
        _network.value = s
        schedule()
    }

    private fun stateOf(caps: NetworkCapabilities?) = NetworkState(
        online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
        unmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true,
    )

    // ---- Running --------------------------------------------------------------------------

    private fun runJob(id: String) {
        var saved: Saved? = null
        var error: Throwable? = null
        try {
            val task = find(id) ?: return
            val prefs = settings.prefs.value
            val dir = workDir(id).apply { mkdirs() }
            if (task.torrent) {
                saved = runTorrent(task, prefs, dir)
                return
            }
            var file = when {
                task.direct && task.pageUrl != null -> runPage(task, prefs, dir)
                task.direct -> runFile(task, prefs, dir)
                else -> runMedia(task, prefs, dir)
            }
            val now = find(id) ?: return
            if (now.direct && now.audioOnly) {
                set(id) { it.copy(status = Status.PROCESSING, phase = "Keeping the sound") }
                file = AudioExtractor.toM4a(file, File(dir, "audio.m4a"))
            }
            if (task.kind != Kind.FILE) {
                // A finished request is not a finished download: the file must really be media.
                val probe = MediaCheck.requireMedia(file, wantVideo = task.kind == Kind.VIDEO && !now.audioOnly, wantAudio = task.kind == Kind.AUDIO || now.audioOnly)
                val short = probe?.let { minOf(it.width, it.height) } ?: 0
                if (task.kind == Kind.VIDEO && !now.audioOnly && short > 0) {
                    set(id, persist = true) { it.copy(qualityLabel = MediaCheck.actualLabel(it.qualityLabel, short)) }
                }
            }
            synchronized(lock) {
                if (after[id] == Status.CANCELED) throw DownloadCanceledException()
                set(id, persist = true) { it.copy(status = Status.PROCESSING, phase = "Saving", progress = 1f, speedBps = 0, etaSec = -1) }
            }
            val last = find(id) ?: task
            val name = when {
                last.direct -> last.fileName ?: file.name
                prefs.musicNames && last.tagTitle.isNotBlank() -> songFileName(last, file.extension)
                else -> displayName(file.name)
            }
            val folder = if (last.kind == Kind.AUDIO && prefs.musicTreeUri.isNotEmpty()) prefs.musicTreeUri else prefs.saveTreeUri
            saved = Publisher.publish(app, file, last.kind, name, if (last.direct) last.mimeType else null, folder)
        } catch (t: Throwable) {
            error = t
        } finally {
            finish(id, saved, error)
        }
    }

    private fun runFile(first: DownloadTask, prefs: Prefs, dir: File): File {
        var task = first
        val target = File(dir, "file.bin")
        for (attempt in 0..1) {
            val ua = task.userAgent ?: SegmentedDownloader.USER_AGENT
            val headers = headersFor(task)
            val probe = SegmentedDownloader.probe(task.url, ua, headers)
            if (probe.isWebPage) throw IOException("The link opens a web page now, not a file.")
            // Same file as before? Then continue where we stopped; else start over.
            val same = probe.totalBytes == task.totalBytes && probe.etag == task.etag && probe.lastModified == task.lastModified
            if (!same) {
                target.delete()
                task = set(task.id, persist = true) {
                    it.copy(
                        totalBytes = probe.totalBytes, etag = probe.etag, lastModified = probe.lastModified,
                        mimeType = probe.mimeType, segments = emptyList(), downloadedBytes = 0, progress = 0f,
                    )
                } ?: throw DownloadCanceledException()
            }
            val resume = task.segments
            if (probe.totalBytes > 0) ensureLocalSpace(dir, probe.totalBytes - resume.sumOf { it.done - it.start })
            // If-Range always carries the validator of the version we started with.
            val d = SegmentedDownloader(probe, task.etag ?: task.lastModified, target, prefs.fileConnections, resume, ua, headersFor(task, probe.finalUrl)) {
                onFileProgress(first.id, it)
            }
            synchronized(lock) {
                if (after.containsKey(first.id)) throw DownloadCanceledException()
                files[first.id] = d
            }
            try {
                d.run()
                return target
            } catch (e: FileChangedException) {
                if (attempt == 1) throw e
                // The server has a new version now: download that one, once.
                target.delete()
                task = set(first.id, persist = true) {
                    it.copy(segments = emptyList(), downloadedBytes = 0, progress = 0f, etag = null, lastModified = null, totalBytes = -1)
                } ?: throw e
            } finally {
                synchronized(lock) { files.remove(first.id) }
            }
        }
        throw FileChangedException()
    }

    /** Page tasks send the page as Referer, and the cookies the site gave the hidden browser (no sign-in). */
    private fun headersFor(task: DownloadTask, url: String = task.url): Map<String, String> {
        val page = task.pageUrl ?: return emptyMap()
        val h = mutableMapOf("Referer" to page)
        runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { h["Cookie"] = it }
        return h
    }

    /**
     * A video found on a page. Its link is signed and expires, so when it no longer works the page
     * is read again for a fresh one. If that fails too, yt-dlp gets the page (when allowed).
     */
    private fun runPage(first: DownloadTask, prefs: Prefs, dir: File): File {
        var refreshed = false
        while (true) {
            val task = find(first.id) ?: throw DownloadCanceledException()
            try {
                return runFile(task, prefs, dir)
            } catch (e: Throwable) {
                if (e is DownloadCanceledException || e is NoSpaceException || isCanceled(first.id)) throw e
                if (!_network.value.online) throw e
                if (!refreshed) {
                    refreshed = true
                    val fresh = runCatching {
                        set(first.id) { it.copy(phase = "Reading the page again") }
                        PageExtractor.extract(app, task.pageUrl!!, prefs.pageTimeoutSec * 1000L)
                    }.getOrNull()
                    val pick = fresh?.let { PageExtractor.closest(it.videos, task.pageHeight) }
                    if (pick != null) {
                        File(dir, "file.bin").delete()
                        set(first.id, persist = true) {
                            it.copy(url = pick.url, segments = emptyList(), downloadedBytes = 0, progress = 0f, etag = null, lastModified = null, totalBytes = -1, phase = "")
                        }
                        continue
                    }
                }
                if (!prefs.ytdlpFallback) throw e
                // Last way: yt-dlp reads the page itself.
                File(dir, "file.bin").delete()
                val audio = task.audioOnly
                val t = set(first.id, persist = true) {
                    it.copy(
                        direct = false, url = task.pageUrl!!, audioOnly = false, segments = emptyList(), downloadedBytes = 0, progress = 0f,
                        formatSelector = if (audio) "ba/b" else MediaOptions.playlistVideoSelector(if (task.pageHeight > 0) task.pageHeight else prefs.videoQuality),
                        audioFormat = if (audio) prefs.audioFormat else null, streams = if (audio) 1 else 2, fileName = null, mimeType = null,
                        qualityLabel = if (audio) prefs.audioFormat.uppercase() else it.qualityLabel, phase = "Trying yt-dlp",
                    )
                } ?: throw e
                return runMedia(t, prefs, dir)
            }
        }
    }

    /**
     * Downloads the chosen files, then saves them one by one, the largest last (it becomes this
     * download; the others are listed in Library on their own). Pausing stops the engine and keeps
     * the parts; continuing checks them and goes on.
     */
    private fun runTorrent(first: DownloadTask, prefs: Prefs, dir: File): Saved {
        val meta = File(dir, TORRENT_META)
        val out = File(dir, "files").apply { mkdirs() }
        set(first.id) { it.copy(phase = "Reading the torrent") }
        val info = if (meta.isFile) Torrents.inspectFile(app, meta.readBytes())
            else Torrents.inspectMagnet(app, first.url).also { it.file.copyTo(meta, overwrite = true) }
        val files = info.files.filter { it.index in first.torrentFiles }.sortedBy { it.size }
        if (files.isEmpty()) throw IOException("The chosen files aren't in this torrent any more.")
        val total = files.sumOf { it.size }
        // What is on disk already counts; the largest file is there twice for a moment while it is saved.
        val have = out.walkTopDown().filter { it.isFile }.sumOf { onDisk(it) }
        ensureLocalSpace(dir, (total - have).coerceAtLeast(0) + files.last().size)
        if (isCanceled(first.id)) throw DownloadCanceledException()
        val number = Torrents.start(app, meta, out, files.map { it.index })
        try {
            while (true) {
                if (isCanceled(first.id)) throw DownloadCanceledException()
                val s = Torrents.stats(number)
                s.failed?.let { throw IOException(Torrents.friendly(it)) }
                if (s.finished) break
                val size = if (s.total > 0) s.total else total
                set(first.id) {
                    it.copy(
                        totalBytes = size, downloadedBytes = s.done, progress = (s.done.toFloat() / size).coerceIn(0f, 1f),
                        speedBps = s.speedBps, etaSec = if (s.speedBps > 0) (size - s.done).coerceAtLeast(0) / s.speedBps else -1,
                        connections = s.peers,
                        phase = when { s.checking -> "Checking the parts"; s.peers == 0 -> "Looking for people who share it"; else -> "Downloading" },
                    )
                }
                Thread.sleep(500)
            }
        } finally {
            Torrents.stop(number)
        }
        synchronized(lock) {
            if (after[first.id] == Status.CANCELED) throw DownloadCanceledException()
            set(first.id, persist = true) { it.copy(status = Status.PROCESSING, phase = "Saving", progress = 1f, speedBps = 0, etaSec = -1) }
        }
        lateinit var last: Saved
        for ((i, f) in files.withIndex()) {
            if (files.size > 1) set(first.id) { it.copy(phase = "Saving ${i + 1} of ${files.size}") }
            val file = Torrents.resolve(out, f.path)
            val kind = Analyzer.kindOf("", f.name)
            val folder = if (kind == Kind.AUDIO && prefs.musicTreeUri.isNotEmpty()) prefs.musicTreeUri else prefs.saveTreeUri
            last = Publisher.publish(app, file, kind, f.name, null, folder)
            file.delete()
            if (i < files.lastIndex) {
                // If saving stops here, Retry only takes the files that are left.
                set(first.id, persist = true) { it.copy(torrentFiles = it.torrentFiles - f.index) }
                addFinished(
                    DownloadTask(
                        id = UUID.randomUUID().toString(), url = first.url, kind = kind, title = f.name, status = Status.COMPLETED,
                        qualityLabel = "Torrent", site = "Torrent", mimeType = last.mime, contentUri = last.uri.toString(), savedName = last.name,
                        savedSize = last.size, totalBytes = last.size, downloadedBytes = last.size, progress = 1f, finishedAt = System.currentTimeMillis(),
                    )
                )
            }
        }
        return last
    }

    /** Space a file really takes: a torrent's unfinished files are full length but mostly empty. */
    private fun onDisk(f: File): Long = runCatching { android.system.Os.stat(f.path).st_blocks * 512 }.getOrDefault(0L)

    private fun isCanceled(id: String) = synchronized(lock) { after.containsKey(id) }

    private fun runMedia(task: DownloadTask, prefs: Prefs, dir: File): File {
        if (task.totalBytes > 0) ensureLocalSpace(dir, task.totalBytes)
        synchronized(lock) { if (after.containsKey(task.id)) throw DownloadCanceledException() }
        return MediaEngine.download(app, task, prefs, dir) { onMediaProgress(task.id, it) }
    }

    private fun onFileProgress(id: String, p: FileProgress) {
        set(id) { t ->
            val total = if (p.total > 0) p.total else t.totalBytes
            t.copy(
                downloadedBytes = p.downloaded,
                totalBytes = total,
                speedBps = p.speedBps,
                etaSec = if (p.speedBps > 0 && total > 0) (total - p.downloaded) / p.speedBps else -1,
                progress = if (total > 0) (p.downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f,
                segments = p.segments,
                connections = p.activeConnections,
                phase = "Downloading",
            )
        }
    }

    private fun onMediaProgress(id: String, p: MediaProgress) {
        val now = SystemClock.elapsedRealtime()
        val current = find(id) ?: return
        if (p.phase == current.phase && now - (lastUi[id] ?: 0L) < 250) return
        lastUi[id] = now
        set(id) {
            it.copy(
                progress = p.fraction,
                downloadedBytes = p.downloadedBytes,
                totalBytes = if (p.totalBytes > 0) p.totalBytes else it.totalBytes,
                speedBps = p.speedBps,
                etaSec = p.etaSec,
                phase = p.phase,
            )
        }
    }

    private fun finish(id: String, saved: Saved?, error: Throwable?) {
        var cleanup = false
        var done: DownloadTask? = null
        var failed: DownloadTask? = null
        synchronized(lock) {
            jobs.remove(id)
            files.remove(id)
            MediaEngine.clearStop(id)
            lastUi.remove(id)
            val reason = after.remove(id)
            val task = find(id)
            when {
                task == null -> cleanup = true // removed while running
                saved != null -> {
                    done = set(id, persist = true) {
                        it.copy(
                            status = Status.COMPLETED, contentUri = saved.uri.toString(), savedName = saved.name,
                            savedSize = saved.size, mimeType = saved.mime, finishedAt = System.currentTimeMillis(),
                            progress = 1f, downloadedBytes = saved.size, totalBytes = saved.size, segments = emptyList(),
                            speedBps = 0, etaSec = -1, phase = "", error = null,
                        )
                    }
                    cleanup = true
                }
                reason != null -> {
                    set(id, persist = true) { it.copy(status = reason, speedBps = 0, etaSec = -1, phase = "") }
                    cleanup = reason == Status.CANCELED
                }
                error != null && error !is NoSpaceException && !_network.value.online ->
                    set(id, persist = true) { it.copy(status = Status.WAITING_NETWORK, speedBps = 0, etaSec = -1, phase = "") }
                else -> failed = set(id, persist = true) {
                    it.copy(status = Status.FAILED, error = messageOf(error, it), speedBps = 0, etaSec = -1, phase = "")
                }
            }
        }
        // A file that failed the media check must not be picked up again by Retry.
        if (error is dev.prism.android.engine.NotMediaException) cleanup = true
        if (cleanup) deleteWork(id)
        saves.trySend(Unit)
        done?.let { Notifications.completed(app, it) }
        failed?.let { Notifications.failed(app, it) }
        schedule()
    }

    private fun messageOf(t: Throwable?, task: DownloadTask): String = when {
        t == null -> "The download stopped."
        t is NoSpaceException -> "Not enough storage space. Free some space, then tap Retry."
        t is FileChangedException -> "The file changed on the server. Tap Retry to download the new version."
        t is ServerBusyException -> "The server is busy. Try again in a few minutes."
        t is UnknownHostException -> "Couldn't find the server. Check the link and your connection."
        t is SocketTimeoutException -> "The server stopped responding. Tap Retry to continue."
        t is SSLException -> "Couldn't make a secure connection to the server."
        t is ChosenFolderException -> t.message!!
        t is NotMediaException -> t.message!!
        task.torrent -> t.message?.takeIf { it.isNotBlank() } ?: "The download stopped. Tap Retry to continue."
        t is YoutubeDLException || !task.direct -> MediaEngine.friendlyError(t).let { friendly ->
            val raw = MediaEngine.rawError(t)
            if (raw == null || raw == friendly) friendly else "$friendly\nDetails: $raw"
        }
        else -> t.message?.takeIf { it.isNotBlank() } ?: "The download stopped. Tap Retry to continue."
    }

    // ---- State helpers --------------------------------------------------------------------

    private fun find(id: String) = _tasks.value.firstOrNull { it.id == id }

    /** Changes one task and returns its new value, or null when it is gone. */
    private fun set(id: String, persist: Boolean = false, change: (DownloadTask) -> DownloadTask): DownloadTask? {
        var out: DownloadTask? = null
        _tasks.update { list -> list.map { if (it.id == id) change(it).also { n -> out = n } else it } }
        if (persist) saves.trySend(Unit) else dirty.set(true)
        return out
    }

    /** Downloads that were running when the app last stopped wait for a tap on Resume. */
    private fun restore(list: List<DownloadTask>) = list.map {
        if (it.status.isActive) it.copy(status = Status.PAUSED, speedBps = 0, etaSec = -1, phase = "Interrupted") else it
    }

    private fun workDir(id: String) = File(File(app.noBackupFilesDir, "work"), id)

    private fun deleteWork(id: String) {
        runCatching { workDir(id).deleteRecursively() }
    }

    /** Partial files of downloads that can no longer be resumed. */
    private fun cleanWorkDirs() {
        val keep = _tasks.value.filter { it.status != Status.COMPLETED && it.status != Status.CANCELED }.map { it.id }.toSet()
        File(app.noBackupFilesDir, "work").listFiles()?.forEach { if (it.name !in keep) runCatching { it.deleteRecursively() } }
    }

    private fun ensureLocalSpace(dir: File, bytes: Long) {
        val free = runCatching { StatFs(dir.path).availableBytes }.getOrNull() ?: return
        if (free < bytes + 64L * 1024 * 1024) throw NoSpaceException()
    }

    companion object {
        private const val TORRENT_META = "meta.torrent"
        /** The torrent's fingerprint in a magnet link, lowercase. */
        internal fun hashOf(magnet: String) = Regex("btih:([0-9a-zA-Z]+)").find(magnet)?.groupValues?.get(1)?.lowercase()

        /** "Big Buck Bunny [BigBuckBunny_124].mp4" -> "Big Buck Bunny.mp4" (the id only kept names unique while downloading). */
        /** "Artist - Title.mp3", with characters that file systems refuse taken out. */
        internal fun songFileName(t: DownloadTask, ext: String): String {
            val base = listOf(t.tagArtist, t.tagTitle).filter { it.isNotBlank() }.joinToString(" - ")
            val safe = base.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim().trimEnd('.').take(150).ifBlank { "Song" }
            return "$safe.${ext.ifBlank { "mp3" }}"
        }

        fun displayName(name: String) = name.replace(Regex(""" \[[^\[\]]+](\.[A-Za-z0-9]+)$"""), "$1")
    }
}
