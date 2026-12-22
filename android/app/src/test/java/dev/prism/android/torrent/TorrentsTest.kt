package dev.prism.android.torrent

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.DownloadManager
import dev.prism.android.PrismApp
import dev.prism.android.data.Kind
import dev.prism.android.data.Status
import dev.prism.android.engine.Analysis
import dev.prism.android.engine.Analyzer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowStatFs
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TorrentsTest {
    private val app get() = ApplicationProvider.getApplicationContext<PrismApp>()
    private val hash = "0123456789abcdef0123456789abcdef01234567"

    @Test fun findsMagnetLinks() {
        assertEquals("magnet:?xt=urn:btih:$hash&dn=x", Torrents.magnetIn("look: magnet:?xt=urn:btih:$hash&dn=x now"))
        assertEquals("magnet:?xt=urn:btih:$hash", Torrents.magnetIn("MAGNET:?xt=urn:btih:$hash"))
        assertNull(Torrents.magnetIn("magnet:?dn=nothing"))
        assertNull(Torrents.magnetIn("https://example.com/a.mp4"))
        assertEquals(hash, DownloadManager.hashOf("magnet:?xt=urn:btih:${hash.uppercase()}&dn=x"))
    }

    @Test fun knowsTorrentFiles() {
        assertTrue(Torrents.isTorrentFile("a.torrent", ""))
        assertTrue(Torrents.isTorrentFile("a", "application/x-bittorrent"))
        assertFalse(Torrents.isTorrentFile("torrent.mp4", "video/mp4"))
    }

    @Test fun readsTheEnginesAnswers() {
        val r = Json.parseToJsonElement("""{"hash":"$hash","name":"Film","trackers":["http://t.example/a?b=1"],"files":[{"index":0,"path":"a/b.mp4","size":10},{"index":1,"path":"empty","size":0}]}""").jsonObject
        val info = Torrents.parseInfo(r, null, File("x"))
        assertEquals(listOf(TorrentFile(0, "a/b.mp4", 10)), info.files)
        assertEquals("b.mp4", info.files[0].name)
        assertEquals("magnet:?xt=urn:btih:$hash&tr=http%3A%2F%2Ft.example%2Fa%3Fb%3D1", info.magnet)
        val s = Torrents.parseStats(Json.parseToJsonElement("""{"checking":false,"failed":null,"done":5,"total":10,"finished":false,"speed":7,"peers":2}""").jsonObject)
        assertEquals(TorrentStats(false, null, 5, 10, false, 7, 2), s)
        assertThrows(IOException::class.java) { Torrents.answer("""{"error":"timeout"}""") }
        assertThrows(IOException::class.java) { Torrents.answer(null) }
    }

    @Test fun filesStayInTheirFolder() {
        val out = File(app.cacheDir, "o").apply { mkdirs() }
        assertEquals(File(out, "a/b").canonicalFile, Torrents.resolve(out, "a/b"))
        assertThrows(IOException::class.java) { Torrents.resolve(out, "../b") }
        assertThrows(IOException::class.java) { Torrents.resolve(out, "a/../../b") }
    }

    @Test fun magnetLinksOpenAce() {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("magnet:?xt=urn:btih:$hash")).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(app.packageName)
        assertEquals("dev.prism.android.MainActivity", app.packageManager.resolveActivity(i, 0)?.activityInfo?.name)
    }

    private fun goOnline() {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val caps = ShadowNetworkCapabilities.newInstance()
        listOf(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_NOT_METERED).forEach { shadowOf(caps).addCapability(it) }
        shadowOf(cm).networkCallbacks.forEach { it.onCapabilitiesChanged(cm.activeNetwork!!, caps) }
    }

    /**
     * The app's own code with the real engine and a real peer. Runs when tools/test-torrent.sh has
     * built the engine for this computer and started the peer; skipped otherwise.
     */
    @Test fun downloadsFromARealPeer() {
        val seed = System.getenv("ACE_TORRENT_SEED")?.let(::File)
        assumeTrue("needs tools/test-torrent.sh", seed != null)
        val a = Analyzer.torrent("x") { Torrents.inspectFile(app, File(seed!!, "test.torrent").readBytes()) }
        assertTrue(a.toString(), a is Analysis.Torrent)
        val info = (a as Analysis.Torrent).info
        assertEquals(setOf("film.mp4", "extras/notes.txt", "extras/skip.bin"), info.files.map { it.path }.toSet())

        // Engine through JNI: only the picked file, byte for byte.
        val out = File(app.cacheDir, "direct").apply { mkdirs() }
        val film = info.files.first { it.name == "film.mp4" }
        val n = Torrents.start(app, info.file, out, listOf(film.index))
        val until = System.currentTimeMillis() + 40_000
        while (!Torrents.stats(n).finished && System.currentTimeMillis() < until) Thread.sleep(100)
        assertTrue(Torrents.stats(n).finished)
        Torrents.stop(n)
        assertThrows(IOException::class.java) { Torrents.stats(n) }
        assertArrayEquals(File(seed!!, "src/film.mp4").readBytes(), Torrents.resolve(out, film.path).readBytes())

        // The whole download list: two of three files, each saved and listed on its own.
        ShadowStatFs.registerStats(File("/"), 1_000_000, 900_000, 900_000)
        Robolectric.setupContentProvider(FakeMediaStore::class.java, "media")
        val dm = app.downloads
        goOnline()
        val task = dm.addTorrent(info, info.files.filter { it.name != "skip.bin" })
        assertEquals(task.id, dm.addTorrent(info, info.files).id) // tapping twice starts it once
        while (dm.tasks.value.first { it.id == task.id }.status.isActive && System.currentTimeMillis() < until + 40_000) Thread.sleep(100)
        val done = dm.tasks.value
        val main = done.first { it.id == task.id }
        assertEquals(main.error, Status.COMPLETED, main.status)
        assertEquals("film.mp4", main.savedName)
        assertEquals(Kind.VIDEO, main.kind)
        assertEquals(setOf("film.mp4", "notes.txt"), done.filter { it.torrent || it.site == "Torrent" }.map { it.savedName }.toSet())
        assertTrue(done.none { it.savedName == "skip.bin" })
        for (f in listOf("film.mp4", "extras/notes.txt"))
            assertArrayEquals(File(seed, "src/$f").readBytes(), File(app.cacheDir, "media-" + f.substringAfterLast('/')).readBytes())
        assertFalse("parts are cleaned up", File(app.noBackupFilesDir, "work/${task.id}").exists())
    }

    /** Keeps saved files in the cache folder; the test phone has no media storage. */
    class FakeMediaStore : ContentProvider() {
        private val names = HashMap<Uri, String>()
        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri =
            Uri.withAppendedPath(uri, "${names.size + 1}").also { names[it] = values!!.getAsString("_display_name") }
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(File(context!!.cacheDir, "media-${names[uri]}"), ParcelFileDescriptor.parseMode("rwt"))
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 1
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 1
        override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
        override fun getType(uri: Uri) = null
    }
}
