package dev.prism.android.music

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import dev.prism.android.playback.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A song on the phone. [id] is its MediaStore address, stable across launches. */
data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val addedSec: Long,
    val art: String?,
    val fromAce: Boolean,
) {
    fun track() = Track(id, id, title, artist, album, art, isVideo = false, durationMs = durationMs)
}

@Serializable
data class UserPlaylist(val id: String, val name: String, val songs: List<String> = emptyList())

/**
 * The music the player shows: Ace's own downloads (Music/Ace) always, and every song on the
 * phone once the person allows it. Playlists, liked songs and recently played are kept on the phone.
 */
class MusicLibrary(private val context: Context) {
    private val sp = context.getSharedPreferences("ace_music", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs.asStateFlow()
    private val _playlists = MutableStateFlow(readPlaylists())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()
    private val _recent = MutableStateFlow(sp.getString(RECENT, "").orEmpty().split('\n').filter { it.isNotBlank() })
    val recent: StateFlow<List<String>> = _recent.asStateFlow()

    fun hasAllMusicPermission(): Boolean = ContextCompat.checkSelfPermission(context, permission()) == PackageManager.PERMISSION_GRANTED

    fun permission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    /** Reads the songs again from MediaStore. Blocks: call it off the main thread. */
    fun refresh() {
        val all = hasAllMusicPermission()
        val out = mutableListOf<Song>()
        val cols = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.OWNER_PACKAGE_NAME,
        )
        // Without the permission MediaStore returns only the files Ace saved itself.
        val where = "${MediaStore.Audio.Media.DURATION} >= 20000" + if (all) " AND (${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.OWNER_PACKAGE_NAME} = ?)" else ""
        val args = if (all) arrayOf(context.packageName) else null
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), cols, where, args, "${MediaStore.Audio.Media.DATE_ADDED} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val albumId = c.getLong(4)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    out += Song(
                        id = uri.toString(),
                        title = c.getString(1)?.takeIf { it.isNotBlank() } ?: "Unknown",
                        artist = c.getString(2)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: "Unknown artist",
                        album = c.getString(3)?.takeIf { it.isNotBlank() } ?: "Unknown album",
                        albumId = albumId,
                        durationMs = c.getLong(5),
                        addedSec = c.getLong(6),
                        art = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId).toString(),
                        fromAce = c.getString(8) == context.packageName || c.getString(7)?.contains("/Ace") == true,
                    )
                }
            }
        }
        _songs.value = out.distinctBy { it.id }
    }

    fun byId(id: String) = _songs.value.firstOrNull { it.id == id }

    // ---- Playlists ------------------------------------------------------------------------

    private fun readPlaylists(): List<UserPlaylist> {
        val list = runCatching { json.decodeFromString<List<UserPlaylist>>(sp.getString(PLAYLISTS, "[]")!!) }.getOrDefault(emptyList())
        return if (list.none { it.id == LIKED }) listOf(UserPlaylist(LIKED, "Liked songs")) + list else list
    }

    private fun savePlaylists(list: List<UserPlaylist>) {
        sp.edit { putString(PLAYLISTS, json.encodeToString(list)) }
        _playlists.value = list
    }

    fun create(name: String): UserPlaylist {
        val p = UserPlaylist("p" + System.currentTimeMillis(), name.trim().ifBlank { "My playlist" }.take(60))
        savePlaylists(_playlists.value + p)
        return p
    }

    fun rename(id: String, name: String) = savePlaylists(_playlists.value.map { if (it.id == id && id != LIKED) it.copy(name = name.trim().take(60).ifBlank { it.name }) else it })
    fun delete(id: String) { if (id != LIKED) savePlaylists(_playlists.value.filterNot { it.id == id }) }
    fun add(id: String, songId: String) = savePlaylists(_playlists.value.map { if (it.id == id && songId !in it.songs) it.copy(songs = it.songs + songId) else it })
    fun remove(id: String, songId: String) = savePlaylists(_playlists.value.map { if (it.id == id) it.copy(songs = it.songs - songId) else it })
    fun isLiked(songId: String) = _playlists.value.firstOrNull { it.id == LIKED }?.songs?.contains(songId) == true
    fun toggleLike(songId: String) = if (isLiked(songId)) remove(LIKED, songId) else add(LIKED, songId)

    /** Songs of a playlist that are still on the phone, in the playlist's order. */
    fun songsOf(p: UserPlaylist): List<Song> = p.songs.mapNotNull(::byId)

    // ---- Recently played ------------------------------------------------------------------

    fun played(id: String) {
        if (byId(id) == null) return
        val list = (listOf(id) + _recent.value.filterNot { it == id }).take(50)
        sp.edit { putString(RECENT, list.joinToString("\n")) }
        _recent.value = list
    }

    companion object {
        const val LIKED = "liked"
        private const val PLAYLISTS = "playlists"
        private const val RECENT = "recent"
    }
}
