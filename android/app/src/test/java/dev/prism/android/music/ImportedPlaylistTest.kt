package dev.prism.android.music

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An imported list is a playlist right away, and fills in its own order as the songs are saved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ImportedPlaylistTest {
    /** The phone's music: id, title, artist. */
    class Phone : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, cols: Array<String>?, w: String?, a: Array<String>?, o: String?) = MatrixCursor(cols!!).apply {
            saved.forEach { (id, title, artist) -> addRow(arrayOf<Any?>(id.toLong(), title, artist, "Album", 1L, 200_000L, id.toLong(), "Music/Ace/", "dev.prism.android")) }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, v: ContentValues?): Uri? = null
        override fun delete(uri: Uri, w: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, w: String?, a: Array<String>?) = 0
    }

    private val lib get() = MusicLibrary(ApplicationProvider.getApplicationContext())
    private fun item(title: String, artist: String) = MusicItem(MusicKind.SONG, title, title, artist = artist)

    @Before fun phone() { saved.clear(); Robolectric.buildContentProvider(Phone::class.java).create("media") }

    @Test fun fillsInOrderAsSongsArrive() {
        val m = lib
        val list = listOf(item("One", "A"), item("Two (Live)", "B"), item("Three", "C"))
        m.expect("Gym", list)
        fun gym(l: MusicLibrary = m) = l.playlists.value.single { it.name == "Gym" }
        assertEquals(3, m.waiting(gym()))
        saved += Triple(7, "Three", "C"); m.refresh()
        saved += Triple(8, "A - One", "<unknown>"); m.refresh() // saved without tags
        assertEquals(listOf("A - One", "Three"), m.songsOf(gym()).map { it.title })
        assertEquals(1, m.waiting(gym()))
        // Ace was closed meanwhile, and the same list is imported again: nothing doubles.
        saved += Triple(9, "Two (Live)", "B")
        val later = lib.apply { refresh(); expect("Gym", list) }
        assertEquals(listOf("A - One", "Two (Live)", "Three"), later.songsOf(gym(later)).map { it.title })
        assertEquals(0, later.waiting(gym(later)))
    }

    private companion object { val saved = mutableListOf<Triple<Int, String, String>>() }
}
