package dev.prism.android.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Prefs(
    val videoQuality: Int = 1080,        // max height; 0 = best available
    val preferH264: Boolean = true,      // plays everywhere; only matters when several codecs exist
    val audioFormat: String = "mp3",     // mp3 or m4a
    val fileConnections: Int = 8,        // parallel connections for direct files
    val streamFragments: Int = 8,        // parallel fragments for HLS/DASH streams
    val maxParallel: Int = 2,            // downloads at the same time
    val wifiOnly: Boolean = false,
    val embedMetadata: Boolean = true,
    val clipboardDetect: Boolean = true,
    val theme: String = "system",        // system, light, dark
    val subtitles: Boolean = false,      // add captions inside the video file
    val subLang: String = "en",          // caption language code(s), e.g. "en" or "en,he"
    val youtubePoToken: String = "",     // optional YouTube PO token, for the bot check
    val pageFirst: Boolean = true,       // Instagram, TikTok, Facebook, X: read the video from the page first
    val ytdlpFallback: Boolean = true,   // when the page way finds nothing, try yt-dlp
    val pageTimeoutSec: Int = 25,        // how long to wait for a page
    val saveTreeUri: String = "",        // a folder the person picked; "" = Movies/Music/Download → Ace
    val backgroundAudio: Boolean = true, // music keeps playing with the screen off or in other apps
    val pipVideo: Boolean = true,        // a video pops out into a small floating window when you leave Ace
    val resumePlayback: Boolean = true,  // reopen a song or video where you stopped
    val skipSilence: Boolean = false,
    val miniPlayer: Boolean = true,      // the bar above the tabs while something plays
    val search: Boolean = true,          // words typed in the link bar search for videos
    val searchSite: String = "youtube",  // youtube or soundcloud
    val searchResults: Int = 20,         // 10..50
    val statusSaver: Boolean = true,     // show the WhatsApp Status saver in Library
    val statusTreeUri: String = "",      // the .Statuses folder the person opened
    val startScreen: Boolean = true,     // the Ace picture for a moment when the app opens
    val embedCover: Boolean = true,      // put the cover picture inside every song file
    val musicTreeUri: String = "",       // a folder for songs; "" = the same place as other files
    val musicNames: Boolean = true,      // name song files "Artist - Title"
    val onlineSuggestions: Boolean = true, // ask the search service for suggestions while typing
    val preset: String = "ask",          // ask, music, video, lowdata, original (MediaOptions.PRESETS)
    val eqPreset: Int = -1,              // the phone's equalizer preset; -1 = off
    val bassBoost: Int = 0,              // 0 = off .. 1000
    val reduceMotion: Boolean = false,   // no entrance animations
    val blockAds: Boolean = true,        // the browser's ad and pop-up blocker
    val sponsorBlock: String = "music",  // cut non-music and sponsor parts from YouTube: off, music, all
    val watchWhileSaving: Boolean = true, // a single video starts playing as soon as its download starts
    val videoLimitGb: Int = 0,           // delete watched videos above this size; 0 = never (VideoLimit.CHOICES)
)

class Settings(context: Context) {
    private val sp = context.getSharedPreferences("prism_settings", Context.MODE_PRIVATE)
    private val _prefs = MutableStateFlow(read())
    val prefs: StateFlow<Prefs> = _prefs

    private fun read() = Prefs(
        videoQuality = sp.getInt("videoQuality", 1080),
        preferH264 = sp.getBoolean("preferH264", true),
        audioFormat = sp.getString("audioFormat", "mp3") ?: "mp3",
        fileConnections = sp.getInt("fileConnections", 8),
        streamFragments = sp.getInt("streamFragments", 8),
        maxParallel = sp.getInt("maxParallel", 2),
        wifiOnly = sp.getBoolean("wifiOnly", false),
        embedMetadata = sp.getBoolean("embedMetadata", true),
        clipboardDetect = sp.getBoolean("clipboardDetect", true),
        theme = sp.getString("theme", "system") ?: "system",
        subtitles = sp.getBoolean("subtitles", false),
        subLang = sp.getString("subLang", "en") ?: "en",
        youtubePoToken = sp.getString("youtubePoToken", "") ?: "",
        pageFirst = sp.getBoolean("pageFirst", true),
        ytdlpFallback = sp.getBoolean("ytdlpFallback", true),
        pageTimeoutSec = sp.getInt("pageTimeoutSec", 25),
        saveTreeUri = sp.getString("saveTreeUri", "") ?: "",
        backgroundAudio = sp.getBoolean("backgroundAudio", true),
        pipVideo = sp.getBoolean("pipVideo", true),
        resumePlayback = sp.getBoolean("resumePlayback", true),
        skipSilence = sp.getBoolean("skipSilence", false),
        miniPlayer = sp.getBoolean("miniPlayer", true),
        search = sp.getBoolean("search", true),
        searchSite = sp.getString("searchSite", "youtube") ?: "youtube",
        searchResults = sp.getInt("searchResults", 20),
        statusSaver = sp.getBoolean("statusSaver", true),
        statusTreeUri = sp.getString("statusTreeUri", "") ?: "",
        startScreen = sp.getBoolean("startScreen", true),
        embedCover = sp.getBoolean("embedCover", true),
        musicTreeUri = sp.getString("musicTreeUri", "") ?: "",
        musicNames = sp.getBoolean("musicNames", true),
        onlineSuggestions = sp.getBoolean("onlineSuggestions", true),
        preset = sp.getString("preset", "ask") ?: "ask",
        eqPreset = sp.getInt("eqPreset", -1),
        bassBoost = sp.getInt("bassBoost", 0),
        reduceMotion = sp.getBoolean("reduceMotion", false),
        blockAds = sp.getBoolean("blockAds", true),
        sponsorBlock = sp.getString("sponsorBlock", "music") ?: "music",
        watchWhileSaving = sp.getBoolean("watchWhileSaving", true),
        videoLimitGb = sp.getInt("videoLimitGb", 0),
    )

    fun update(change: (Prefs) -> Prefs) {
        val p = change(_prefs.value)
        sp.edit {
            putInt("videoQuality", p.videoQuality)
            putBoolean("preferH264", p.preferH264)
            putString("audioFormat", p.audioFormat)
            putInt("fileConnections", p.fileConnections.coerceIn(1, 16))
            putInt("streamFragments", p.streamFragments.coerceIn(1, 16))
            putInt("maxParallel", p.maxParallel.coerceIn(1, 4))
            putBoolean("wifiOnly", p.wifiOnly)
            putBoolean("embedMetadata", p.embedMetadata)
            putBoolean("clipboardDetect", p.clipboardDetect)
            putString("theme", p.theme)
            putBoolean("subtitles", p.subtitles)
            putString("subLang", p.subLang.lowercase().filter { it.isLetter() || it == ',' || it == '-' }.take(40).ifBlank { "en" })
            putString("youtubePoToken", p.youtubePoToken.trim().take(500))
            putBoolean("pageFirst", p.pageFirst)
            putBoolean("ytdlpFallback", p.ytdlpFallback)
            putInt("pageTimeoutSec", p.pageTimeoutSec.coerceIn(10, 60))
            putString("saveTreeUri", p.saveTreeUri.takeIf { it.startsWith("content://") }.orEmpty())
            putBoolean("backgroundAudio", p.backgroundAudio)
            putBoolean("pipVideo", p.pipVideo)
            putBoolean("resumePlayback", p.resumePlayback)
            putBoolean("skipSilence", p.skipSilence)
            putBoolean("miniPlayer", p.miniPlayer)
            putBoolean("search", p.search)
            putString("searchSite", p.searchSite.takeIf { it in setOf("youtube", "soundcloud") } ?: "youtube")
            putInt("searchResults", p.searchResults.coerceIn(10, 50))
            putBoolean("statusSaver", p.statusSaver)
            putString("statusTreeUri", p.statusTreeUri.takeIf { it.startsWith("content://") }.orEmpty())
            putBoolean("startScreen", p.startScreen)
            putBoolean("embedCover", p.embedCover)
            putString("musicTreeUri", p.musicTreeUri.takeIf { it.startsWith("content://") }.orEmpty())
            putBoolean("musicNames", p.musicNames)
            putBoolean("onlineSuggestions", p.onlineSuggestions)
            putString("preset", p.preset.takeIf { it in dev.prism.android.engine.MediaOptions.PRESETS } ?: "ask")
            putInt("eqPreset", p.eqPreset.coerceIn(-1, 30))
            putInt("bassBoost", p.bassBoost.coerceIn(0, 1000))
            putBoolean("reduceMotion", p.reduceMotion)
            putBoolean("blockAds", p.blockAds)
            putString("sponsorBlock", p.sponsorBlock.takeIf { it in setOf("off", "music", "all") } ?: "music")
            putBoolean("watchWhileSaving", p.watchWhileSaving)
            putInt("videoLimitGb", p.videoLimitGb.takeIf { it in VideoLimit.CHOICES } ?: 0)
        }
        _prefs.value = read()
    }
}
