package dev.prism.android.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException

/** Download history and resume state: one JSON file in private app storage, replaced atomically. */
class TaskStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "tasks.json"))
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): List<DownloadTask> = try {
        json.decodeFromString<List<DownloadTask>>(file.readFully().decodeToString())
    } catch (e: FileNotFoundException) {
        val base = file.baseFile
        if (base.exists() || File("${base.path}.bak").exists()) throw e
        emptyList()
    }

    @Synchronized
    fun save(tasks: List<DownloadTask>) {
        val out = file.startWrite()
        try {
            out.write(json.encodeToString(tasks).encodeToByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            try {
                file.failWrite(out)
            } catch (recovery: Exception) {
                e.addSuppressed(recovery)
            }
            throw e
        }
    }
}
