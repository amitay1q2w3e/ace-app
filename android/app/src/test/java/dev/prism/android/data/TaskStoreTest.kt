package dev.prism.android.data

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class TaskStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun storeIn(directory: File): TaskStore {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val context = object : ContextWrapper(app) {
            override fun getFilesDir(): File = directory
        }
        return TaskStore(context)
    }

    @Test
    fun missingHistoryIsAnEmptyQueue() {
        assertTrue(storeIn(tmp.newFolder()).load().isEmpty())
    }

    @Test
    fun unreadableHistoryIsNotConvertedToAnEmptyQueue() {
        val directory = tmp.newFolder()
        File(directory, "tasks.json").writeText("{broken")

        val error = runCatching { storeIn(directory).load() }.exceptionOrNull()

        assertTrue(error != null)
    }

    @Test
    fun savesAndRestoresTheDownloadQueue() {
        val store = storeIn(tmp.newFolder())
        val tasks = listOf(DownloadTask(id = "task", url = "https://example.test/video", kind = Kind.VIDEO, title = "Video"))

        store.save(tasks)

        assertEquals(tasks, store.load())
    }
}
