package dev.prism.android.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.serialization.json.Json
import java.io.File

/** Download history and resume state: one JSON file in private app storage, replaced atomically. */
class TaskStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "tasks.json"))
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): List<DownloadTask> = runCatching {
        json.decodeFromString<List<DownloadTask>>(file.readFully().decodeToString())
    }.getOrDefault(emptyList())

    @Synchronized
    fun save(tasks: List<DownloadTask>) {
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(tasks).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
        }
    }
}
