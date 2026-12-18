package dev.prism.android.status

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import dev.prism.android.data.Kind
import dev.prism.android.engine.Publisher
import dev.prism.android.engine.Saved
import java.io.File
import java.io.IOException

/** A photo or video someone posted as their WhatsApp status, as WhatsApp keeps it on the phone. */
data class StatusItem(val uri: Uri, val name: String, val mime: String, val size: Long, val modified: Long) {
    val isVideo: Boolean get() = mime.startsWith("video/")
}

/**
 * WhatsApp keeps the statuses you have watched for about a day in a hidden .Statuses folder. The person
 * opens that folder once with the system picker (Ace can't see it otherwise); Ace lists it and copies
 * the ones they pick to their own storage. Nothing is sent anywhere.
 */
object StatusSaver {
    private const val STORAGE = "com.android.externalstorage.documents"

    /** Where the picker should open: WhatsApp's status folder (the newer place on Android 11+). */
    fun initialUri(business: Boolean = false): Uri {
        val pkg = if (business) "com.whatsapp.w4b" else "com.whatsapp"
        val app = if (business) "WhatsApp Business" else "WhatsApp"
        val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "Android/media/$pkg/$app/Media/.Statuses" else "$app/Media/.Statuses"
        return DocumentsContract.buildDocumentUri(STORAGE, "primary:$path")
    }

    /** True when the picked folder looks like a status folder; a wrong pick is still listed. */
    fun looksRight(tree: Uri): Boolean =
        runCatching { DocumentsContract.getTreeDocumentId(tree).endsWith(".Statuses") }.getOrDefault(false)

    fun list(context: Context, treeUri: String): List<StatusItem> {
        val tree = Uri.parse(treeUri)
        val parent = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val out = mutableListOf<StatusItem>()
        context.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1).orEmpty()
                val mime = c.getString(2).orEmpty().ifBlank { Publisher.mimeOf(name, Kind.FILE) }
                if (name.startsWith(".") || !(mime.startsWith("image/") || mime.startsWith("video/"))) continue
                out += StatusItem(
                    DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)),
                    name, mime, c.getLong(3), c.getLong(4),
                )
            }
        }
        return out.sortedByDescending { it.modified }
    }

    fun videoFrame(context: Context, uri: Uri): Bitmap? = runCatching {
        MediaMetadataRetriever().run {
            try {
                setDataSource(context, uri)
                getScaledFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 360, 640)
            } finally {
                release()
            }
        }
    }.getOrNull()

    /** Copies one status to the person's storage (their chosen folder, else Movies or Download → Ace). */
    fun save(context: Context, item: StatusItem, treeUri: String): Saved {
        val tmp = File(context.cacheDir, "status-${System.nanoTime()}-${item.name.filter { it.isLetterOrDigit() || it == '.' }.take(60)}")
        try {
            (context.contentResolver.openInputStream(item.uri) ?: throw IOException("Couldn't open the status")).use { i ->
                tmp.outputStream().use { i.copyTo(it, 1 shl 16) }
            }
            val ext = item.name.substringAfterLast('.', if (item.isVideo) "mp4" else "jpg")
            val name = "Status ${java.text.SimpleDateFormat("yyyy-MM-dd HH.mm.ss", java.util.Locale.US).format(item.modified.takeIf { it > 0 } ?: System.currentTimeMillis())}.$ext"
            return Publisher.publish(context, tmp, if (item.isVideo) Kind.VIDEO else Kind.FILE, name, item.mime, treeUri)
        } finally {
            tmp.delete()
        }
    }
}
