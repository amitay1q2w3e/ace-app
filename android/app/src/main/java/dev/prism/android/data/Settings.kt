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
        }
        _prefs.value = read()
    }
}
