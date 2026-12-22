package dev.prism.android.engine

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import dev.prism.android.data.Kind
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

data class Saved(val uri: Uri, val name: String, val size: Long, val mime: String)

class ChosenFolderException(cause: Throwable) : IOException(
    "Couldn't save to the chosen folder. Pick it again in Settings, then tap Retry.",
    cause,
)

/**
 * Puts finished files where the person (and every other app) can find them: videos in
 * Movies/Ace, audio in Music/Ace, everything else in Download/Ace. Needs no storage
 * permission: files an app adds to MediaStore are its own.
 */
object Publisher {
    const val FOLDER = "Ace"

    private val KNOWN = mapOf(
        "mp4" to "video/mp4", "m4v" to "video/mp4", "webm" to "video/webm", "mkv" to "video/x-matroska",
        "mov" to "video/quicktime", "3gp" to "video/3gpp", "ogv" to "video/ogg", "avi" to "video/x-msvideo",
        "ts" to "video/mp2t", "flv" to "video/x-flv",
        "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "opus" to "audio/ogg", "ogg" to "audio/ogg",
        "oga" to "audio/ogg", "flac" to "audio/flac", "wav" to "audio/x-wav", "weba" to "audio/webm",
    )

    fun mimeOf(name: String, kind: Kind): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (kind == Kind.AUDIO && ext == "webm") return "audio/webm"
        if (kind == Kind.AUDIO && ext == "mp4") return "audio/mp4"
        return KNOWN[ext] ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /** Throws [NoSpaceException] unless [bytes] fit in shared storage with some room to spare. */
    fun ensureSpace(context: Context, bytes: Long) {
        val dir = context.getExternalFilesDir(null) ?: return
        val free = runCatching { StatFs(dir.path).availableBytes }.getOrNull() ?: return
        if (free < bytes + RESERVE) throw NoSpaceException()
    }

    fun publish(context: Context, file: File, kind: Kind, displayName: String = file.name, mimeHint: String? = null, treeUri: String = ""): Saved {
        val size = file.length()
        val mime = mimeHint?.takeIf { it.contains('/') && it != "application/octet-stream" } ?: mimeOf(displayName, kind)
        return withChosenFolder(
            treeUri,
            { publishToTree(context, file, Uri.parse(treeUri), displayName, mime) },
            { publishToDefault(context, file, displayName, mime, size) },
        )
    }

    internal fun <T> withChosenFolder(treeUri: String, chosen: () -> T, default: () -> T): T {
        if (treeUri.isEmpty()) return default()
        return try {
            chosen()
        } catch (e: Exception) {
            // A full phone or card isn't the folder's fault: say that instead.
            if (SegmentedDownloader.isNoSpace(e)) throw NoSpaceException()
            throw ChosenFolderException(e)
        }
    }

    private fun publishToDefault(context: Context, file: File, displayName: String, mime: String, size: Long): Saved {
        ensureSpace(context, size)
        val r = context.contentResolver
        val uri = when {
            mime.startsWith("video/") -> insert(r, MediaStore.Video.Media.getContentUri(VOLUME), "${Environment.DIRECTORY_MOVIES}/$FOLDER", displayName, mime)
            mime.startsWith("audio/") -> insert(r, MediaStore.Audio.Media.getContentUri(VOLUME), "${Environment.DIRECTORY_MUSIC}/$FOLDER", displayName, mime)
            mime.startsWith("image/") -> insert(r, MediaStore.Images.Media.getContentUri(VOLUME), "${Environment.DIRECTORY_PICTURES}/$FOLDER", displayName, mime)
            else -> null
        } ?: insert(r, MediaStore.Downloads.getContentUri(VOLUME), "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER", displayName, mime)
            ?: throw IOException("Couldn't create the file in shared storage")

        try {
            val out = r.openOutputStream(uri, "w") ?: throw IOException("Couldn't open the new file")
            out.use { o ->
                FileInputStream(file).use { input ->
                    if (o is FileOutputStream) {
                        val src = input.channel
                        val dst = o.channel
                        var pos = 0L
                        while (pos < size) {
                            val n = src.transferTo(pos, size - pos, dst)
                            if (n <= 0) throw IOException("Copy stopped at $pos of $size bytes")
                            pos += n
                        }
                        o.fd.sync()
                    } else {
                        input.copyTo(o, 1 shl 16)
                    }
                }
            }
            r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) {
            runCatching { r.delete(uri, null, null) }
            throw t
        }
        // MediaStore adds " (1)" when the name is taken: report the name it really has.
        val name = runCatching {
            r.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: displayName
        return Saved(uri, name, size, mime)
    }

    private fun publishToTree(context: Context, file: File, tree: Uri, displayName: String, mime: String): Saved {
        val r = context.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val uri = DocumentsContract.createDocument(r, parent, mime, displayName) ?: throw IOException("Couldn't create the file in the chosen folder")
        try {
            (r.openOutputStream(uri, "w") ?: throw IOException("Couldn't open the new file")).use { o ->
                FileInputStream(file).use { it.copyTo(o, 1 shl 16) }
            }
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(r, uri) }
            throw t
        }
        val name = runCatching {
            r.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: displayName
        return Saved(uri, name, file.length(), mime)
    }

    /** A readable name for a folder picked with the system picker, e.g. "Download/Ace". */
    fun folderLabel(treeUri: String): String =
        runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(treeUri)).substringAfter(':').ifBlank { "Phone storage" } }.getOrDefault("Chosen folder")

    private fun insert(r: ContentResolver, collection: Uri, relativePath: String, name: String, mime: String): Uri? = runCatching {
        r.insert(collection, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        })
    }.getOrNull()

    /** Whether the saved file is still there (it may have been deleted in another app). */
    fun exists(context: Context, uri: Uri): Boolean = runCatching {
        val column = if (DocumentsContract.isDocumentUri(context, uri)) DocumentsContract.Document.COLUMN_DOCUMENT_ID else MediaStore.MediaColumns._ID
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { it.moveToFirst() } ?: false
    }.getOrDefault(false)

    /**
     * Deletes a saved file. Returns null when it is gone, or the system's confirmation dialog to
     * show when Android wants the person to agree (files from before a reinstall are not ours).
     */
    fun delete(context: Context, uri: Uri): IntentSender? {
        val r = context.contentResolver
        if (DocumentsContract.isDocumentUri(context, uri)) {
            DocumentsContract.deleteDocument(r, uri)
            return null
        }
        return try {
            r.delete(uri, null, null)
            null
        } catch (e: SecurityException) {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> MediaStore.createDeleteRequest(r, listOf(uri)).intentSender
                e is RecoverableSecurityException -> e.userAction.actionIntent.intentSender
                else -> throw e
            }
        }
    }

    private const val VOLUME = MediaStore.VOLUME_EXTERNAL_PRIMARY
    private const val RESERVE = 64L * 1024 * 1024
}
