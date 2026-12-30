package dev.prism.android.ui

import dev.prism.android.search.Ask
import dev.prism.android.lang.Lang
import dev.prism.android.lang.tr
import dev.prism.android.lang.trn
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.prism.android.DownloadManager
import dev.prism.android.NetworkState
import dev.prism.android.PrismApp
import dev.prism.android.data.DownloadTask
import dev.prism.android.data.Status
import dev.prism.android.data.Kind
import dev.prism.android.playback.Track
import dev.prism.android.playback.NowPlaying
import dev.prism.android.playback.Playback
import dev.prism.android.data.Prefs
import dev.prism.android.data.Episodes
import dev.prism.android.data.VideoLimit
import dev.prism.android.data.VideoMemory
import dev.prism.android.data.VideoPlace
import dev.prism.android.data.VideoPlaces
import dev.prism.android.engine.Publisher
import dev.prism.android.engine.Analysis
import dev.prism.android.engine.Analyzer
import dev.prism.android.engine.PageMedia
import dev.prism.android.engine.PageVideo
import dev.prism.android.engine.MediaEngine
import dev.prism.android.engine.MediaInfo
import dev.prism.android.engine.MediaOptions
import dev.prism.android.engine.PlaylistInfo
import dev.prism.android.engine.Playlists
import dev.prism.android.update.Release
import dev.prism.android.tour.Welcome
import dev.prism.android.update.Updater
import dev.prism.android.engine.QualityOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import dev.prism.android.torrent.TorrentFile
import dev.prism.android.torrent.TorrentInfo
import dev.prism.android.torrent.Torrents

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prism = app as PrismApp
    private val downloads: DownloadManager = prism.downloads

    val tasks: StateFlow<List<DownloadTask>> = downloads.tasks
    val prefs: StateFlow<Prefs> = prism.settings.prefs
    val playback: Playback = prism.playback
    val music = prism.music
    val nowPlaying: StateFlow<NowPlaying?> = playback.now

    /** Set by the player screen: a video is on screen, so leaving Ace may shrink it into a floating window. */
    val videoOnScreen = MutableStateFlow(false)

    /**
     * Plays a finished download. A song plays with the other songs in the library after it
     * (newest first, like the list); an episode with the ones after it; any other video on its own.
     */
    fun play(task: DownloadTask) {
        val uri = task.contentUri ?: return
        if (task.kind == Kind.VIDEO) {
            // An episode goes on with the ones after it, in order.
            val list = Episodes.from(task, tasks.value)
            if (list.size > 1) playback.setShuffle(false)
            return playback.play(list.map { trackOf(it, it.contentUri!!) })
        }
        val songs = tasks.value.filter { it.status == Status.COMPLETED && it.kind == Kind.AUDIO && it.contentUri != null }
        val start = songs.indexOfFirst { it.id == task.id }.coerceAtLeast(0)
        playback.play(songs.ifEmpty { listOf(task) }.map { trackOf(it, it.contentUri!!) }, start)
    }

    /** Where videos stopped, which were watched to the end, and which are kept. */
    val videos: StateFlow<VideoMemory> = VideoPlaces.flow(app)

    /** Goes on with a video from "Continue watching". */
    fun continueVideo(p: VideoPlace) {
        val task = tasks.value.firstOrNull { it.id == p.id }
        if (task != null) play(task) else playback.play(listOf(p.track()))
    }
    fun hidePlace(id: String) = VideoPlaces.hide(app, id)
    fun keepVideo(id: String, on: Boolean) = VideoPlaces.keep(app, id, on)

    /** The limit in Settings: deletes watched videos, the longest ago first, while saved videos take more than it. */
    private suspend fun applyVideoLimit() {
        val gb = prefs.value.videoLimitGb
        if (gb <= 0) return
        val inPlayer = nowPlaying.value?.queue.orEmpty().map { it.id }.toSet()
        val old = videos.value.let { VideoLimit.toDelete(tasks.value, gb * 1_000_000_000L, it.watched, it.kept, inPlayer) }
        var done = 0
        for (t in old) {
            // Android asks the person about files Ace no longer owns (after a reinstall): those are left alone.
            val gone = withContext(Dispatchers.IO) { runCatching { Publisher.delete(app, android.net.Uri.parse(t.contentUri)) == null }.getOrDefault(false) }
            if (gone) { remove(t.id); done++ }
        }
        if (done > 0) show(trn(done, "Deleted {0} watched video (your size limit)", "Deleted {0} watched videos (your size limit)", done))
    }

    /** Plays the chosen downloads in order (songs and videos alike). */
    fun playMany(list: List<DownloadTask>) {
        val playable = list.filter { it.kind != Kind.FILE && it.contentUri != null }
        if (playable.isNotEmpty()) playback.play(playable.map { trackOf(it, it.contentUri!!) })
    }

    fun enqueue(t: DownloadTask) { t.contentUri?.let { playback.enqueue(trackOf(t, it)); show(tr("Added to the queue")) } }
    fun playNext(t: DownloadTask) { t.contentUri?.let { playback.playNext(trackOf(t, it)); show(tr("Plays next")) } }

    fun trackOf(t: DownloadTask, uri: String) = Track(
        id = t.id, uri = uri, title = (t.savedName ?: t.title).substringBeforeLast('.').ifBlank { t.title },
        artist = t.uploader ?: t.site, artwork = t.thumbnail, isVideo = t.kind == Kind.VIDEO, durationMs = t.durationSec * 1000L,
    )
    val network: StateFlow<NetworkState> = downloads.network

    private val _analysis = MutableStateFlow<Analysis?>(null)
    val analysis: StateFlow<Analysis?> = _analysis.asStateFlow()
    private var analyzeJob: Job? = null
    /** The links analyzeAny last tried, so Try again tries them all. */
    private var lastLinks: List<String> = emptyList()

    /** A link found on the clipboard, offered (never downloaded) until it is used or dismissed. */
    private val _clip = MutableStateFlow<String?>(null)
    val clip: StateFlow<String?> = _clip.asStateFlow()

    private val _banner = MutableStateFlow<String?>(null)
    val banner: StateFlow<String?> = _banner.asStateFlow()
    private var bannerJob: Job? = null

    private val _engineVersion = MutableStateFlow<String?>(null)
    val engineVersion: StateFlow<String?> = _engineVersion.asStateFlow()
    private val _engineBusy = MutableStateFlow(false)
    val engineBusy: StateFlow<Boolean> = _engineBusy.asStateFlow()

    // ---- App updates (GitHub releases) ----
    private val _update = MutableStateFlow<Release?>(null)
    val update: StateFlow<Release?> = _update.asStateFlow()
    /** Lives in [Updater], not here: leaving the app must not cancel or reset the download. */
    val updateProgress: StateFlow<Float?> = Updater.progress
    /** What to show over the app: the first-time question, What's new, or the guided tour. */
    val welcome = MutableStateFlow<Welcome?>(null)

    /** Asks the screen to open the full player (a video started from the download sheet). */
    val openPlayer = MutableStateFlow(false)
    /**
     * Downloads being watched from the stream; each switches to its saved file when it finishes.
     * Declared before every init block: an init that touches it first would see null (3.0.6's crash).
     */
    private val watching: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    init {
        viewModelScope.launch {
            Updater.error.collect { why ->
                if (why != null) { show(tr("Update failed: {0}", Lang.any(why))); Updater.clearError() }
            }
        }
        playback.onError = { why -> show(tr("Couldn't play it: {0}", Lang.any(why.take(100)))) }
        welcome.value = runCatching { Welcome.onStart(app) }.getOrNull()
        viewModelScope.launch {
            // Again when a download finishes, a video ends, the player closes or the limit changes.
            combine(
                tasks.map { l -> l.filter { it.status == Status.COMPLETED }.map { it.id } }.distinctUntilChanged(),
                videos.map { it.watched.keys to it.kept }.distinctUntilChanged(),
                nowPlaying.map { n -> n?.queue.orEmpty().map { it.id } }.distinctUntilChanged(),
                prefs.map { it.videoLimitGb }.distinctUntilChanged(),
            ) { _, _, _, _ -> }.conflate().collect { applyVideoLimit() }
        }
    }

    /**
     * Ace looks for a newer version when it comes to the front, at most every 10 minutes. The
     * window can be closed with Later.
     */
    fun checkOnResume() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (updateProgress.value != null || (lastQuietCheck != 0L && now - lastQuietCheck < 10 * 60_000)) return
        lastQuietCheck = now
        checkForUpdate(quiet = true)
    }
    private var lastQuietCheck = 0L

    /** The version the person chose "Later" for this session: not offered again until the app restarts. */
    private var laterVersion: String? = null
    /** Up to 3 versions before this one, for Settings → Go back to an older version. */
    val older = MutableStateFlow<List<Updater.Previous>>(emptyList())

    /** Closes the update window without installing; the update stays available in Settings. */
    fun dismissUpdate() {
        laterVersion = _update.value?.version
        _update.value = null
    }

    fun checkForUpdate(quiet: Boolean = false) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Updater.check(getApplication()) } }
            r.onSuccess { checked ->
                // A manual check always reports a newer version, even one closed with Later.
                val found = checked?.takeIf { !quiet || it.version != laterVersion }
                if (found != null) Updater.firstMention(getApplication(), found.version) // the window tells them
                older.value = Updater.older()
                if (updateProgress.value == null) _update.value = found
                if (checked != null) Updater.prefetch(getApplication(), checked)
                if (found == null && !quiet) show(tr("Ace {0} is the newest version", Updater.current()))
            }.onFailure { if (!quiet) show(tr("Couldn't check for updates. Check your connection.")) }
        }
    }

    /**
     * Saves the previous version's APK to Downloads (checked against its published hash). Android won't
     * install an older version over a newer one, so the person uninstalls Ace first, then opens the file.
     */
    fun savePrevious(p: Updater.Previous, done: (String?) -> Unit) {
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    val file = Updater.download(getApplication(), dev.prism.android.update.Release(p.version, "", p.apkUrl, p.size, p.sha256), {})
                    Updater.saveToDownloads(getApplication(), file, "Ace-${p.version}.apk")
                }
            }
            name.onSuccess { show(tr("Saved to Downloads as {0}", it)); done(it) }
            name.onFailure { show(tr("Couldn't save {0}. Check your connection and try again.", p.version)); done(null) }
        }
    }

    fun installUpdate() {
        val r = _update.value ?: return
        // Runs in Updater's application scope: leaving Ace does not cancel it, and an interrupted
        // download resumes from the partial file instead of starting over. On success the dialog
        // stays: Android installs and restarts Ace, and if the person cancels the installer they
        // are asked again (the finished APK is reused, not downloaded again).
        Updater.installInBackground(getApplication(), r)
    }

    /** The update notification was tapped: that is the one tap, so it installs without asking again. */
    fun updateNow() {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Updater.check(getApplication()) } }
            r.onSuccess { found -> if (found != null) { _update.value = found; installUpdate() } }
                .onFailure { show(tr("Couldn't check for updates. Check your connection.")) }
        }
    }

    /** A Spotify link waiting for Get music to open it. */
    val musicLink = MutableStateFlow<String?>(null)

    /** An address for the Browse tab to open, a search for Get music, or a part of Music to show (0 mine, 1 get, 2 audiobooks). */
    val openWeb = MutableStateFlow<String?>(null)
    val musicSearch = MutableStateFlow<String?>(null)
    val musicPart = MutableStateFlow<Int?>(null)

    /** Whatever was put in the bar on Home, or shared to Ace: Ace works out what it is. */
    fun ask(text: String) {
        when (Ask.what(text)) {
            Ask.What.NOTHING -> Unit
            Ask.What.MANY_LINKS -> batchDraft.value = text
            Ask.What.SITE -> openWeb.value = Ask.address(text)
            Ask.What.QUESTION -> openWeb.value = Ask.web(text)
            Ask.What.WORDS -> if (prefs.value.search) analyze(text) else openWeb.value = Ask.web(text)
            else -> analyze(text)
        }
    }

    fun askSongs(text: String) { musicSearch.value = text.trim(); musicPart.value = 1 }
    fun askWeb(text: String) { closeAnalysis(); openWeb.value = if (Ask.what(text).let { it == Ask.What.WORDS || it == Ask.What.QUESTION }) Ask.web(text) else Ask.address(text) }

    fun analyze(text: String) {
        if (dev.prism.android.music.SpotifyImport.hasShort(text)) {
            viewModelScope.launch {
                val full = withContext(Dispatchers.IO) { dev.prism.android.music.SpotifyImport.expand(text) }
                if (dev.prism.android.music.SpotifyImport.hasShort(full)) show(tr("This Spotify link couldn't be opened. Check the internet and try again.")) else analyze(full)
            }
            return
        }
        if (dev.prism.android.music.SpotifyImport.idsOf(text).size > 1) return importLinks(text)
        dev.prism.android.music.SpotifyImport.idOf(text)?.let { if (_clip.value == text) _clip.value = null; musicLink.value = it; return }
        if (prefs.value.search && Torrents.magnetIn(text) == null && Playlists.isSearchText(text)) return search(text, prefs.value.searchSite)
        val url = Torrents.magnetIn(text) ?: MediaOptions.extractUrl(text.trim()) ?: text.trim()
        if (url.isBlank()) return
        if (_clip.value == url) _clip.value = null
        lastLinks = emptyList()
        analyzeJob?.cancel()
        _analysis.value = Analysis.Loading(url)
        analyzeJob = viewModelScope.launch {
            // Never "Looking at the link…" for ever: after the limit, say so (the work is left to end on its own).
            val p = prefs.value
            val work = viewModelScope.async(Dispatchers.IO) { Analyzer.analyze(getApplication(), url, p) }
            val result = withTimeoutOrNull(analyzeLimitMs(p)) { work.await() } ?: run {
                work.cancel()
                Analysis.Failed(url, tr("The site took too long to answer. Check your connection and try again."), tr("Timed out after {0} s", analyzeLimitMs(p) / 1000))
            }
            settle(url, result)
        }
    }

    /**
     * For the browser: tries each link in turn (the player, its page, the file it played) and shows
     * the first that works. If none does, the first link's error is shown.
     */
    fun analyzeAny(links: List<String>) {
        val urls = links.map { it.trim() }.filter(MediaEngine::isWebLink).distinct()
        val first = urls.firstOrNull() ?: return
        if (urls.size == 1) return analyze(first)
        lastLinks = urls
        analyzeJob?.cancel()
        _analysis.value = Analysis.Loading(first)
        analyzeJob = viewModelScope.launch {
            var failure: Analysis.Failed? = null
            for (url in urls) {
                val result = withContext(Dispatchers.IO) { Analyzer.analyze(getApplication(), url, prefs.value) }
                if (result !is Analysis.Failed) return@launch settle(first, result)
                if (failure == null) failure = result.copy(url = first)
                if (_analysis.value != Analysis.Loading(first)) return@launch
            }
            failure?.let { settle(first, it) }
        }
    }

    fun retry(url: String) = if (lastLinks.firstOrNull() == url) analyzeAny(lastLinks) else analyze(url)

    /** Opens one search result to pick its quality; Back in the sheet returns to the results. */
    fun openResult(url: String) {
        val now = _analysis.value
        if (now is Analysis.Search) lastSearch = now
        analyze(url)
    }

    /** The results the person came from, if any. */
    fun backToResults(): Boolean {
        val s = lastSearch ?: return false
        analyzeJob?.cancel()
        _analysis.value = s
        lastSearch = null
        return true
    }
    private var lastSearch: Analysis.Search? = null
    val canGoBackToResults: Boolean get() = lastSearch != null

    /** Shows a result only if the sheet is still waiting for it. */
    private fun settle(url: String, result: Analysis) {
        val now = _analysis.value
        if (now is Analysis.Loading && now.url == url) _analysis.value = result
    }

    @androidx.annotation.VisibleForTesting internal fun showForTest(a: Analysis) { _analysis.value = a }

    fun closeAnalysis() {
        lastSearch = null
        analyzeJob?.cancel()
        Torrents.cancelReading()
        _analysis.value = null
    }

    fun download(info: MediaInfo, option: QualityOption) {
        val before = tasks.value.size
        val task = downloads.addMedia(info, option)
        closeAnalysis()
        show(if (tasks.value.size > before) tr("Download started") else tr("You already have this one"))
        if (option.kind == Kind.VIDEO) watchWhileSaving(task) {
            MediaEngine.watchLinks(getApplication(), info.url, option.height, prefs.value.youtubePoToken).uri()
        }
    }


    /**
     * Starts playing a video as soon as its download starts, from the stream [link] gives (looked up
     * off the main thread). When the download finishes, the player moves to the saved file at the
     * same spot, so the rest plays without the network. Off in Settings → Video.
     */
    private fun watchWhileSaving(task: DownloadTask, link: () -> String) {
        // On mobile data the video would be fetched twice (to watch and to save), so it is only saved.
        if (!prefs.value.watchWhileSaving || !network.value.unmetered) return
        val stops = playback.stops
        if (task.status == Status.COMPLETED && task.contentUri != null) { play(task); openPlayer.value = true; return }
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) { runCatching(link) }.getOrElse {
                show(tr("Couldn't play it yet. It keeps downloading."))
                return@launch
            }
            if (playback.stops != stops) return@launch // the person closed the player meanwhile
            val now = tasks.value.firstOrNull { it.id == task.id } ?: return@launch
            if (now.status == Status.COMPLETED && now.contentUri != null) play(now)
            else if (now.status != Status.CANCELED) {
                watching += task.id
                playback.play(listOf(Track(WATCH + task.id, uri, task.title, task.uploader ?: task.site, artwork = task.thumbnail, isVideo = true, durationMs = task.durationSec * 1000L)))
            } else return@launch
            openPlayer.value = true
        }
    }

    /** Moves watched streams onto their saved files once they finish. */
    private fun swapFinishedWatches(list: List<DownloadTask>) {
        if (watching.isEmpty()) return
        for (id in watching.toList()) {
            val t = list.firstOrNull { it.id == id }
            when {
                t == null || t.status == Status.CANCELED -> watching -= id
                t.status == Status.COMPLETED && t.contentUri != null -> { watching -= id; playback.swap(WATCH + id, trackOf(t, t.contentUri)) }
            }
        }
    }

    fun downloadPlaylist(info: PlaylistInfo, audio: Boolean) {
        val n = downloads.addPlaylist(info, audio, prefs.value)
        closeAnalysis()
        show(if (n > 0) tr("Downloading {0} items", n) else tr("You already have this one"))
    }

    /** Saves a video found on a post's page; [audio] keeps only its sound. */
    fun downloadPage(m: PageMedia, choice: PageVideo, audio: Boolean) {
        val before = tasks.value.size
        val task = downloads.addPage(m, choice, audio)
        closeAnalysis()
        show(if (tasks.value.size > before) tr("Download started") else tr("You already have this one"))
        if (!audio) watchWhileSaving(task) { choice.url }
    }

    /** The longest a link may take to analyze: the page reader's time plus yt-dlp's attempts. */
    private fun analyzeLimitMs(p: dev.prism.android.data.Prefs): Long = (p.pageTimeoutSec + 90) * 1000L

    /** Words typed in the link bar: lists matching videos (YouTube) or tracks (SoundCloud). */
    fun search(query: String, site: String) {
        val q = query.trim().take(200)
        if (q.isEmpty()) return
        dev.prism.android.data.RecentSearches.add(getApplication(), dev.prism.android.data.RecentSearches.LINK, q)
        lastLinks = emptyList()
        analyzeJob?.cancel()
        lastSearch = null
        _analysis.value = Analysis.Loading(q)
        analyzeJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Analysis.Search(q, site, Playlists.search(getApplication(), q, site, prefs.value.searchResults))
                } catch (t: Throwable) {
                    Analysis.Failed(q, tr("Search didn't work. {0}", Lang.any(MediaEngine.friendlyError(t))), MediaEngine.rawError(t))
                }
            }
            settle(q, result)
        }
    }

    /** Analyzes a link with yt-dlp only, skipping the page reader (more formats, slower). */
    fun analyzeClassic(url: String) {
        lastLinks = emptyList()
        analyzeJob?.cancel()
        _analysis.value = Analysis.Loading(url)
        analyzeJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { Analyzer.analyze(getApplication(), url, prefs.value.copy(pageFirst = false)) }
            settle(url, result)
        }
    }

    fun downloadFile(a: Analysis.File) {
        val before = tasks.value.size
        val task = downloads.addFile(a.url, a.probe, a.kind)
        closeAnalysis()
        show(if (tasks.value.size > before) tr("Download started") else tr("You already have this one"))
        if (a.kind == Kind.VIDEO) watchWhileSaving(task) { a.url }
    }

    /** The files picked from a torrent. */
    fun downloadTorrent(info: TorrentInfo, files: List<TorrentFile>) {
        if (files.isEmpty()) return
        val before = tasks.value.size
        downloads.addTorrent(info, files)
        closeAnalysis()
        show(if (tasks.value.size > before) tr("Download started") else tr("You already have this one"))
    }

    /** A .torrent file opened from another app. */
    fun openTorrentFile(uri: android.net.Uri) {
        lastLinks = emptyList()
        analyzeJob?.cancel()
        val key = uri.toString()
        _analysis.value = Analysis.Loading(key)
        analyzeJob = viewModelScope.launch {
            val app = getApplication<Application>()
            settle(key, withContext(Dispatchers.IO) {
                Analyzer.torrent(key) {
                    val bytes = app.contentResolver.openInputStream(uri)?.use(Torrents::readCapped) ?: throw java.io.IOException(tr("The file can't be opened."))
                    Torrents.inspectFile(app, bytes)
                }
            })
        }
    }

    /** Every part of an audiobook, saved as its MP3. */
    fun downloadBook(b: dev.prism.android.online.Audiobook, parts: List<dev.prism.android.online.Chapter>) {
        val n = downloads.addBook(b, parts)
        show(if (n == 0) tr("You already have this one") else trn(n, "Saving {0}: {1} part", "Saving {0}: {1} parts", b.title.take(60), n))
    }

    /** Songs from Get music: queued as audio with their tags and cover. */
    fun downloadMusic(items: List<dev.prism.android.music.MusicItem>, collection: String? = null) {
        val n = downloads.addMusic(items, prefs.value, collection)
        show(
            when {
                n == 0 -> tr("You already have this one")
                n == 1 -> tr("Downloading “{0}”", items.first().title)
                else -> tr("Downloading {0} songs", n)
            }
        )
    }

    /**
     * Plays [item] without saving it, then the songs after it in [list] (streamed while online).
     * The player starts at once: the link is looked up as it opens (often already prefetched),
     * and the next songs are looked up ahead of time.
     */
    fun stream(item: dev.prism.android.music.MusicItem, list: List<dev.prism.android.music.MusicItem> = listOf(item)) {
        val songs = list.filter { it.kind == dev.prism.android.music.MusicKind.SONG }.ifEmpty { listOf(item) }
        val start = songs.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
        val queue = songs.drop(start).take(50)
        dev.prism.android.playback.StreamLinks.prefetch(getApplication(), queue.take(2).map { it.url })
        playback.play(queue.map { s ->
            dev.prism.android.playback.Track(
                "stream:${s.id}", dev.prism.android.playback.StreamLinks.uriFor(s.url), s.title, s.artist.ifBlank { null }, s.album.ifBlank { null },
                s.cover.ifBlank { null }, isVideo = false, durationMs = s.durationSec * 1000L,
            )
        }, 0)
    }

    /** The Movies tab's list, search and place. */
    val movies = dev.prism.android.ui.screens.MoviesState()

    /** Finds the MP4 of a free film; [done] gets null (after a message) when it has none. */
    fun filmFile(film: dev.prism.android.online.Film, done: (dev.prism.android.online.FilmFile?) -> Unit) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { dev.prism.android.online.ArchiveFilms.video(film.id) } }
            file.onFailure { show(tr("Couldn't reach the Internet Archive. Check your connection.")) }
            file.onSuccess { if (it == null) show(tr("This film has no playable copy. Try another one.")) }
            done(file.getOrNull())
        }
    }

    /** Looks up stream links for songs the person is likely to tap (top results). */
    fun prefetchStreams(items: List<dev.prism.android.music.MusicItem>) {
        if (network.value.unmetered) dev.prism.android.playback.StreamLinks.prefetch(getApplication(), items.filter { it.kind == dev.prism.android.music.MusicKind.SONG }.take(2).map { it.url })
    }

    /** Get music was left: links nobody asked for yet aren't looked up. */
    fun leaveMusicSearch() = dev.prism.android.playback.StreamLinks.cancelAhead()

    /** The text in the "Add many links" box while it is open, or null. */
    val batchDraft = MutableStateFlow<String?>(null)
    private val _batchWork = MutableStateFlow<String?>(null)
    /** What a batch of pasted links is doing right now, or null. */
    val batchWork: StateFlow<String?> = _batchWork.asStateFlow()

    /**
     * Adds many links at once: each is analyzed in turn and queued with the saved preset
     * ("ask" = the usual default: your video quality). Links already in Downloads are skipped.
     */
    fun downloadBatch(text: String) {
        val lists = dev.prism.android.music.SpotifyImport.idsOf(text)
        val links = MediaOptions.links(text).filter { dev.prism.android.music.SpotifyImport.idOf(it) == null }
        if (links.isEmpty() && lists.isEmpty()) return show(tr("No links found"))
        if (_batchWork.value != null) return show(tr("Still adding the last links"))
        if (links.isEmpty()) return importLinks(text)
        viewModelScope.launch {
            var added = 0; var failed = 0; var skipped = 0
            val p = prefs.value
            val audio = p.preset == "music"
            for ((i, url) in links.withIndex()) {
                _batchWork.value = tr("Adding links · {0} of {1}", i + 1, links.size)
                if (tasks.value.any { it.url == url }) { skipped++; continue }
                val result = withContext(Dispatchers.IO) {
                    withTimeoutOrNull(analyzeLimitMs(p)) { Analyzer.analyze(getApplication(), url, p) }
                }
                val before = tasks.value.size
                when (result) {
                    is Analysis.Media -> MediaOptions.forPreset(result.info.options, p.preset, p.videoQuality, p.audioFormat)?.let { downloads.addMedia(result.info, it) }
                    is Analysis.Page -> result.media.videos.firstOrNull()?.let { downloads.addPage(result.media, it, audio) }
                    is Analysis.Playlist -> downloads.addPlaylist(result.info, audio, p)
                    is Analysis.File -> downloads.addFile(result.url, result.probe, result.kind)
                    else -> Unit
                }
                when {
                    tasks.value.size > before -> added++
                    result is Analysis.Media || result is Analysis.Page || result is Analysis.File || result is Analysis.Playlist -> skipped++
                    else -> failed++
                }
            }
            _batchWork.value = null
            show(listOfNotNull(tr("Added {0}", added), tr("{0} already there", skipped).takeIf { skipped > 0 }, tr("{0} couldn't be read", failed).takeIf { failed > 0 }).joinToString(" · "))
            if (lists.isNotEmpty()) importLinks(text)
        }
    }

    /** What the last import did, shown until closed, or null. */
    val importReport = MutableStateFlow<String?>(null)

    /**
     * The big Spotify button: whatever was copied is pasted, and every Spotify list in it downloads at once,
     * each as a playlist in My music. Short share links are opened first.
     */
    fun pasteSpotify(copied: String?) {
        val text = copied?.trim().orEmpty()
        if (text.isEmpty()) return show(tr("Nothing copied yet. First copy the playlist link in Spotify."))
        val sp = dev.prism.android.music.SpotifyImport
        if (sp.idsOf(text).isEmpty() && !sp.hasShort(text)) return show(tr("That isn't a Spotify link. In Spotify tap Share, then Copy link."))
        if (_clip.value == text) _clip.value = null
        viewModelScope.launch {
            val full = if (sp.hasShort(text)) {
                show(tr("Opening the Spotify link…"))
                withContext(Dispatchers.IO) { sp.expand(text) }
            } else text
            if (sp.idsOf(full).isEmpty()) show(tr("This Spotify link couldn't be opened. Check the internet and try again.")) else importLinks(full)
        }
    }

    /** Downloads every Spotify list in [text], in one go. */
    fun importLinks(text: String) {
        val ids = dev.prism.android.music.SpotifyImport.idsOf(text)
        importLists { ids.map { id -> { dev.prism.android.music.SpotifyImport.read(id) } } }
    }

    /** Downloads every playlist in a song list file (CSV), in one go. */
    fun importFile(uri: android.net.Uri) = importLists {
        val app = getApplication<Application>()
        val name = runCatching {
            app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: tr("Song list")
        val limit = dev.prism.android.music.SongList.MAX_BYTES
        val bytes = app.contentResolver.openInputStream(uri)?.use { i ->
            val out = java.io.ByteArrayOutputStream(); val b = ByteArray(16 * 1024)
            while (true) { val n = i.read(b); if (n < 0) break; out.write(b, 0, n); if (out.size() > limit) throw java.io.IOException(tr("The file is too big for a song list")) }
            out.toByteArray()
        } ?: throw java.io.IOException(tr("The file can't be opened"))
        dev.prism.android.music.SongList.parse(String(bytes, Charsets.UTF_8), name).map { s -> { s } }
    }

    /**
     * Finds the songs of each list and queues them, a list at a time, so what was found is already
     * downloading if Ace is closed. Every list becomes a playlist in My music. Songs saved before
     * aren't downloaded again.
     */
    private fun importLists(open: () -> List<() -> dev.prism.android.music.SpotifyImport.Source>) {
        if (_batchWork.value != null) return show(tr("Still adding the last ones"))
        _batchWork.value = tr("Reading the playlists…")
        viewModelScope.launch {
            val lines = mutableListOf<String>()
            val missing = mutableListOf<String>()
            var songs = 0
            var left = dev.prism.android.music.SongList.MAX_SONGS
            try {
                val sources = kotlinx.coroutines.runInterruptible(Dispatchers.IO) { open() }
                for ((i, read) in sources.withIndex()) {
                    val at = if (sources.size > 1) tr("Playlist {0} of {1}", i + 1, sources.size) else tr("Playlist")
                    try {
                        val src = kotlinx.coroutines.runInterruptible(Dispatchers.IO) { read() }
                        val take = src.songs.take(left)
                        left -= take.size
                        if (take.isEmpty()) { lines += tr("{0}: skipped, {1} songs at a time is the most", src.name, dev.prism.android.music.SongList.MAX_SONGS); continue }
                        val m = kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
                            dev.prism.android.music.SpotifyImport.match(take) { d, n -> _batchWork.value = tr("{0} · finding song {1} of {2}", at, d, n) }
                        }
                        val n = addList(src.name, m.found)
                        songs += n
                        lines += tr("{0}: {1} of {2} songs", src.name, m.found.size, src.songs.size) + (if (n < m.found.size) tr(", {0} already there", m.found.size - n) else "") + if (m.offline) tr(" (the connection dropped for some)") else ""
                        missing += m.missing.map { listOf(it.artist, it.title).filter { t -> t.isNotBlank() }.joinToString(" - ") }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lines += tr("{0} couldn't be read: {1}", at, e.message?.take(100)?.let(Lang::any) ?: tr("no connection"))
                    }
                }
                importReport.value = trn(songs, "Downloading {0} song.\n\n", "Downloading {0} songs.\n\n", songs) + lines.joinToString("\n") +
                    if (missing.isEmpty()) "" else tr("\n\nNot found:\n") + missing.take(100).joinToString("\n") + if (missing.size > 100) tr("\nand {0} more", missing.size - 100) else ""
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                importReport.value = e.message?.let(Lang::any) ?: tr("The list couldn't be read")
            } finally {
                _batchWork.value = null
            }
        }
    }

    /** Queues [items] and makes a playlist of them in My music. Returns how many are new. */
    private suspend fun addList(name: String, items: List<dev.prism.android.music.MusicItem>): Int {
        val done = tasks.value.filter { it.kind == Kind.AUDIO && it.status == Status.COMPLETED }.associateBy { it.url }
        val fresh = withContext(Dispatchers.IO) {
            val new = items.filterNot { m -> done[m.url]?.contentUri?.let { dev.prism.android.engine.Publisher.exists(getApplication(), android.net.Uri.parse(it)) } == true }
            music.expect(name, items)
            new
        }
        return downloads.addMusic(fresh, prefs.value, name)
    }

    /** One opened Spotify list: downloads it and makes it a playlist. */
    fun downloadList(name: String, items: List<dev.prism.android.music.MusicItem>) {
        viewModelScope.launch {
            val n = addList(name, items)
            show(if (n == 0) tr("You already have this one") else trn(n, "Downloading {0} song to the playlist “{1}”", "Downloading {0} songs to the playlist “{1}”", n, name.take(40)))
        }
    }

    private val _artistWork = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** What "download all albums" is doing right now, or null. */
    val artistWork: kotlinx.coroutines.flow.StateFlow<String?> = _artistWork

    /** Downloads every album of an artist (and their singles and EPs if [singles]), each with its own tags. */
    fun downloadArtist(page: dev.prism.android.music.MusicPage, singles: Boolean) {
        if (_artistWork.value != null) return show(tr("Still adding the last albums"))
        viewModelScope.launch {
            _artistWork.value = tr("Finding {0}'s albums…", page.title)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val yt = dev.prism.android.music.YtMusic
                    val list = (yt.allOf(page.allAlbums, page.albums, page.title) +
                        if (singles) yt.allOf(page.allSingles, page.singles, page.title) else emptyList()).distinctBy { it.id }
                    if (list.isEmpty()) throw java.io.IOException(tr("No albums found"))
                    yt.albums(list) { done -> _artistWork.value = tr("Reading albums · {0} of {1}", done, list.size) }
                }
            }
            _artistWork.value = null
            result.onSuccess { albums ->
                var n = 0
                for (a in albums) n += downloads.addMusic(a.tracks, prefs.value, a.title)
                show(if (n == 0) tr("You already have this one") else tr("Downloading {0} albums · {1} songs", albums.size, n))
            }.onFailure { show(tr("Couldn't read the albums. {0}", it.message?.take(80)?.let(Lang::any) ?: "")) }
        }
    }

    /** Copies the picked WhatsApp statuses to storage and lists them in Library. */
    fun saveStatuses(items: List<dev.prism.android.status.StatusItem>) {
        viewModelScope.launch {
            var ok = 0
            var error: String? = null
            for (item in items) {
                val saved = withContext(Dispatchers.IO) {
                    runCatching { dev.prism.android.status.StatusSaver.save(getApplication(), item, prefs.value.saveTreeUri) }
                }
                saved.onFailure { error = it.message }
                saved.getOrNull()?.let { s ->
                    ok++
                    downloads.addFinished(
                        dev.prism.android.data.DownloadTask(
                            id = java.util.UUID.randomUUID().toString(),
                            url = item.uri.toString(),
                            kind = if (item.isVideo) dev.prism.android.data.Kind.VIDEO else dev.prism.android.data.Kind.FILE,
                            title = s.name.substringBeforeLast('.'),
                            status = dev.prism.android.data.Status.COMPLETED,
                            site = "WhatsApp Status",
                            direct = true,
                            mimeType = s.mime,
                            totalBytes = s.size,
                            downloadedBytes = s.size,
                            progress = 1f,
                            contentUri = s.uri.toString(),
                            savedName = s.name,
                            savedSize = s.size,
                            finishedAt = System.currentTimeMillis(),
                        )
                    )
                }
            }
            show(if (ok == items.size) tr("Saved {0} to your library", ok) else tr("Saved {0} of {1}{2}", ok, items.size, error?.let { ": ${Lang.any(it.take(100))}" }.orEmpty()))
        }
    }

    fun pause(id: String) = downloads.pause(id)
    fun resume(id: String) = downloads.resume(id)
    fun cancel(id: String) = downloads.cancel(id)
    fun remove(id: String) { downloads.remove(id); VideoPlaces.forget(app, id) }
    fun pauseAll() = downloads.pauseAll()
    fun resumeAll() = downloads.resumeAll()
    fun clearUnfinished() = downloads.clearUnfinished()

    fun updatePrefs(change: (Prefs) -> Prefs) = prism.settings.update(change)

    fun offerClip(url: String) {
        if (_analysis.value == null && tasks.value.none { it.url == url }) _clip.value = url
    }

    fun dismissClip() {
        _clip.value = null
    }

    fun show(message: String) {
        bannerJob?.cancel()
        _banner.value = Lang.any(message)
        bannerJob = viewModelScope.launch {
            delay(2_600)
            _banner.value = null
        }
    }

    fun loadEngineVersion() {
        viewModelScope.launch {
            _engineVersion.value = withContext(Dispatchers.IO) {
                runCatching { MediaEngine.ensureReady(getApplication()) }
                MediaEngine.version(getApplication())
            }
        }
    }

    fun updateEngine() {
        if (_engineBusy.value) return
        _engineBusy.value = true
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                runCatching { MediaEngine.update(getApplication()) }
                    .getOrElse { tr("Couldn't update: {0}", it.message?.lineSequence()?.firstOrNull()?.take(120) ?: tr("no connection")) }
            }
            _engineVersion.value = withContext(Dispatchers.IO) { MediaEngine.version(getApplication()) }
            _engineBusy.value = false
            show(message)
        }
    }

    // Last of all, so every property above exists before the first list of tasks arrives.
    init {
        viewModelScope.launch { tasks.collect(::swapFinishedWatches) }
    }

    private companion object { const val WATCH = Playback.WATCH }
}
