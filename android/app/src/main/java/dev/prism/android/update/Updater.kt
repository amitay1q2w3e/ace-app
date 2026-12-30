package dev.prism.android.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.ContentValues
import android.content.pm.PackageInstaller
import android.os.Environment
import android.provider.MediaStore
import android.os.Build
import androidx.core.content.edit
import dev.prism.android.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Release(val version: String, val notes: String, val apkUrl: String, val apkSize: Long, val sha256: String = "")

/**
 * Updates from the update file in the project's GitHub repository. An update is the same app (same package, same
 * signing key) installed over itself, so downloads, library and settings all stay. Android
 * refuses an APK signed with any other key, so a tampered file cannot install.
 */
object Updater {
    const val REPO = "amitay1q2w3e/ace-app"
    /** The update file in the repository: version, notes and the APKs' paths, sizes and SHA-256. */
    private const val RAW = "https://raw.githubusercontent.com/$REPO/main/"
    private const val API = RAW + "updates/latest.json"

    fun current(): String = BuildConfig.VERSION_NAME

    /** True when [a] is a newer version than [b] ("1.10.0" > "1.9.2"). */
    fun isNewer(a: String, b: String): Boolean {
        val x = a.trimStart('v', 'V').split('.', '-').mapNotNull { it.toIntOrNull() }
        val y = b.trimStart('v', 'V').split('.', '-').mapNotNull { it.toIntOrNull() }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    /** The APK for this phone: the 32-bit build on phones without 64-bit support, else the normal one. */
    internal fun pickAsset(names: List<String>, is64: Boolean): String? {
        val apks = names.filter { it.endsWith(".apk", true) }
        val small = apks.filter { "32bit" in it.lowercase() || "armeabi" in it.lowercase() }
        val emulator = apks.filter { "x86" in it.lowercase() }
        return if (is64) (apks - small.toSet() - emulator.toSet()).firstOrNull() else small.firstOrNull()
    }

    /**
     * updates/latest.json: {"version": "1.3.1", "notes": "...",
     *   "apks": {"arm64": {"path": "updates/Ace-arm64.apk", "size": 1, "sha256": "..."}, "32bit": {...}}}
     */
    internal fun parse(json: String, is64: Boolean): Release? {
        val root = Json.parseToJsonElement(json).jsonObject
        fun JsonObject.s(k: String) = this[k]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }.orEmpty()
        val apks = runCatching { root["apks"]!!.jsonObject }.getOrNull() ?: return null
        val a = runCatching { apks[if (is64) "arm64" else "32bit"]!!.jsonObject }.getOrNull() ?: return null
        val path = a.s("path")
        // Only files inside this repository's updates/ folder.
        if (!Regex("""^updates/[A-Za-z0-9._-]+\.apk$""").matches(path)) return null
        val sha = a.s("sha256").lowercase()
        if (!Regex("^[0-9a-f]{64}$").matches(sha)) return null
        return Release(
            version = root.s("version").trimStart('v', 'V'),
            notes = root.s("notes").trim().take(4000),
            apkUrl = RAW + path,
            apkSize = a["size"]?.jsonPrimitive?.longOrNull ?: -1,
            sha256 = sha,
        )
    }

    /** An older version, so a person can go back to it (see [parseOlder]). */
    data class Previous(val version: String, val apkUrl: String, val sha256: String, val size: Long)

    @Volatile private var lastOlder: List<Previous> = emptyList()
    /** The versions before this one named in the last update check, newest first (3 at most). */
    fun older(): List<Previous> = lastOlder

    /** The "older" list of the update file, or its single "previous" entry. Only this repository's GitHub files are accepted. */
    internal fun parseOlder(json: String, is64: Boolean): List<Previous> {
        val root = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return emptyList()
        val list = (root["older"] as? JsonArray)?.filterIsInstance<JsonObject>() ?: listOfNotNull(root["previous"] as? JsonObject)
        return list.mapNotNull { parsePrevious(it, is64) }.distinctBy { it.version }
    }

    /** What can be offered in version [now]: the 3 newest that are older than it. */
    internal fun offer(list: List<Previous>, now: String): List<Previous> =
        list.filter { isNewer(now, it.version) && it.version != BROKEN }.sortedWith { a, b -> if (isNewer(a.version, b.version)) -1 else 1 }.take(3)

    /** 3.0.6 closes while starting. */
    private const val BROKEN = "3.0.6"

    private fun parsePrevious(prev: JsonObject, is64: Boolean): Previous? {
        val a = (prev["apks"] as? JsonObject)?.get(if (is64) "arm64" else "32bit") as? JsonObject ?: return null
        val url = (a["url"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (!url.startsWith("https://raw.githubusercontent.com/$REPO/") || !url.endsWith(".apk")) return null
        val sha = (a["sha256"] as? JsonPrimitive)?.contentOrNull.orEmpty().lowercase()
        if (!Regex("^[0-9a-f]{64}$").matches(sha)) return null
        val version = (prev["version"] as? JsonPrimitive)?.contentOrNull.orEmpty().trimStart('v', 'V')
        if (version.isBlank()) return null
        return Previous(version, url, sha, (a["size"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: -1)
    }

    private const val MAX_MANIFEST = 256 * 1024

    /** Reads text, refusing more than [max] bytes. */
    internal fun readCapped(input: java.io.InputStream, max: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > max) throw IOException("The update file is too large")
            out.write(buf, 0, n)
        }
        return out.toString("UTF-8")
    }

    /** True once per version: the first time the person is told about [version]. */
    fun firstMention(context: Context, version: String): Boolean {
        val sp = state(context)
        if (sp.getString(MENTIONED, null) == version) return false
        sp.edit { putString(MENTIONED, version) }
        return true
    }

    /** The installer said no (cancelled, no space, ...): the UI shows it and lets the person try again. */
    internal fun installFailed(status: Int) {
        _error.value = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "the installation was cancelled"
            else if (status == PackageInstaller.STATUS_FAILURE_STORAGE) "not enough free space"
            else "Android couldn't install it"
    }

    /** The newest release if it is newer than this app, else null. Blocks: call off the main thread. */
    fun check(context: Context): Release? {
        if (dev.prism.android.BuildConfig.MOM) return null // another app, another key: Ace's updates can't install over it
        val c = open(API).apply { setRequestProperty("Cache-Control", "no-cache") }
        try {
            if (c.responseCode != 200) throw IOException("GitHub answered ${c.responseCode}")
            val body = c.inputStream.use { readCapped(it, MAX_MANIFEST) }
            lastOlder = offer(parseOlder(body, Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()), current())
            val r = parse(body, Build.SUPPORTED_64_BIT_ABIS.isNotEmpty())
            state(context).edit { putLong(LAST_CHECK, System.currentTimeMillis()) }
            return r?.takeIf { isNewer(it.version, current()) }
        } finally {
            c.disconnect()
        }
    }


    // ---- Download that survives leaving the screen ----
    // The work runs in this application-level scope, not in a view model or activity, so leaving
    // Ace's UI does not cancel it. If the whole process dies, the partial file below is resumed.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val _progress = MutableStateFlow<Float?>(null)
    /** Update download progress 0..1, or null when no update download is running. */
    val progress: StateFlow<Float?> = _progress.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    /** Why the last background update failed, for the UI to show once; clear with [clearError]. */
    val error: StateFlow<String?> = _error.asStateFlow()
    fun clearError() { _error.value = null }

    /** What the person asked to install, while [job] works; null while it only gets an update ready. */
    private var wanted: Release? = null
    private var reached = 0f

    /** Downloads and installs [r] in the background; a second call while running does nothing. */
    fun installInBackground(context: Context, r: Release) {
        synchronized(this) {
            if (wanted != null && job?.isActive == true) return
            _error.value = null
            wanted = r
            // Already on its way in the background: it goes on from there, now with its progress shown.
            _progress.value = if (job?.isActive == true) reached else 0f
            if (job?.isActive != true) start(context.applicationContext, r)
        }
    }

    /**
     * Gets a new version ready while on Wi-Fi, so that Update only has to install it. Installs nothing.
     * Not on mobile data, and not when the phone is nearly full.
     */
    fun prefetch(context: Context, r: Release) {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        if (cm == null || cm.activeNetwork == null || cm.isActiveNetworkMetered) return
        if (context.cacheDir.usableSpace < 500L * 1024 * 1024) return
        synchronized(this) { if (job?.isActive != true) start(context.applicationContext, r) }
    }

    /** Waits for [prefetch]; for the background check, which must not end while it downloads. */
    internal fun awaitPrefetch() = kotlinx.coroutines.runBlocking { job?.join() }

    private fun start(app: Context, first: Release) {
        reached = 0f
        job = scope.launch {
            var r = first
            while (true) {
                var installed = false
                val result = runCatching {
                    val apk = download(app, r) { p -> reached = p; if (wanted != null) _progress.value = p }
                    val go = synchronized(this@Updater) { wanted }
                    if (go != null && go == r) { _progress.value = 1f; install(app, apk); installed = true }
                }
                // One step, so a tap at this very moment is either seen here or starts a new job.
                val next = synchronized(this@Updater) {
                    val w = wanted
                    // Asked for while the download was ending, or another version than the one prepared.
                    if (w != null && (w != r || (!asked && !installed))) { asked = true; w } else {
                        if (w != null) result.exceptionOrNull()?.let { _error.value = it.message?.take(100) ?: "no connection" }
                        wanted = null; _progress.value = null; asked = false
                        job = null
                        null
                    }
                } ?: break
                r = next
            }
        }
    }
    private var asked = false

    /** Where to resume a partial download of [apkSize] bytes: its length, or 0 to start over. */
    internal fun resumeOffset(partLength: Long, apkSize: Long): Long =
        if (partLength > 0 && (apkSize <= 0 || partLength < apkSize)) partLength else 0L

    /**
     * Downloads the APK into the app's cache. [onProgress] gets 0..1.
     * A partial file from an interrupted attempt is resumed with an HTTP Range request when the
     * server allows it, and a finished, hash-verified file is reused as-is, so leaving Ace (or
     * cancelling the installer) never restarts the download from zero.
     */
    fun download(context: Context, r: Release, onProgress: (Float) -> Unit): File {
        val tag = "${r.version}-${r.sha256.take(8)}".replace(Regex("[^A-Za-z0-9._-]"), "_")
        val out = File(context.cacheDir, "update-$tag.apk")
        val part = File(context.cacheDir, "update-$tag.apk.part")
        if (out.isFile && (r.apkSize <= 0 || out.length() == r.apkSize) &&
            (r.sha256.isEmpty() || sha256(out) == r.sha256)) {
            onProgress(1f); return out
        }
        var offset = resumeOffset(if (part.isFile) part.length() else 0L, r.apkSize)
        if (offset == 0L) part.delete()
        var url = r.apkUrl
        var c = open(url)
        if (offset > 0) c.setRequestProperty("Range", "bytes=$offset-")
        // GitHub sends release files through a redirect to its file host.
        repeat(5) {
            if (c.responseCode in 301..308) {
                url = c.getHeaderField("Location") ?: throw IOException("Bad redirect")
                if (!url.startsWith("https://")) throw IOException("Refusing a non-https download")
                c.disconnect(); c = open(url)
                if (offset > 0) c.setRequestProperty("Range", "bytes=$offset-")
            }
        }
        try {
            when (c.responseCode) {
                206 -> Unit // Resuming from offset.
                200 -> offset = 0L // Server ignored the Range: start over.
                416 -> if (r.apkSize > 0 && part.length() == r.apkSize) offset = r.apkSize
                    else { part.delete(); throw IOException("Download failed (HTTP 416)") }
                else -> throw IOException("Download failed (HTTP ${c.responseCode})")
            }
            val total = if (r.apkSize > 0) r.apkSize else offset + c.contentLengthLong.coerceAtLeast(0)
            var done = offset
            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
            if (c.responseCode != 416) c.inputStream.use { input ->
                java.io.FileOutputStream(part, offset > 0).use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (r.apkSize > 0 && done + n > r.apkSize) {
                            part.delete()
                            throw IOException("The download is larger than published")
                        }
                        o.write(buf, 0, n); done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (r.apkSize > 0 && done != r.apkSize) throw IOException("Download incomplete")
            if (r.sha256.isNotEmpty() && sha256(part) != r.sha256) { part.delete(); throw IOException("The download is damaged. Try again.") }
            out.delete()
            if (!part.renameTo(out)) { part.copyTo(out, overwrite = true); part.delete() }
        } finally {
            c.disconnect()
        }
        return out
    }

    /**
     * Copies a verified APK into the public Downloads folder (so it survives uninstalling Ace) and returns
     * its name. The file is removed again if the copy fails.
     */
    fun saveToDownloads(context: Context, apk: File, name: String): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Can't write to Downloads")
        try {
            resolver.openOutputStream(uri)?.use { o -> apk.inputStream().use { it.copyTo(o) } } ?: throw IOException("Can't write to Downloads")
            val shown = resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            if (shown < 1) throw IOException("Can't write to Downloads")
            // Android may have renamed it ("Ace-3.0.8 (1).apk"): return the name the person will see.
            return resolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: name
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        } finally {
            apk.delete()
        }
    }

    /** Hands the APK to Android's installer, which asks the person to confirm. */
    fun install(context: Context, apk: File) {
        val pi = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("ace.apk", 0, apk.length()).use { o -> apk.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            val intent = Intent(context, InstallReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            state(context).edit(commit = true) { putBoolean(INSTALLING, true) }
            s.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }

    /** Removes update files that are no longer needed: about 60 MB each. */
    fun clearOldFiles(context: Context) {
        context.cacheDir.listFiles()?.filter { f ->
            FILE.find(f.name)?.let { !isNewer(it.groupValues[1], current()) } == true
        }?.forEach { it.delete() }
    }
    private val FILE = Regex("""^update-(\d+(?:\.\d+)*)-.*\.apk(\.part)?$""")

    private fun sha256(f: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000; readTimeout = 30_000; instanceFollowRedirects = false
        setRequestProperty("User-Agent", "Ace/${current()} (Android)")
    }

    internal fun state(context: Context) = context.applicationContext.getSharedPreferences("ace_update", Context.MODE_PRIVATE)
    private const val MENTIONED = "mentionedVersion"
    private const val LAST_CHECK = "lastCheck"
    private const val INSTALLING = "installing"

    /** True once, when this version was installed by Ace itself. */
    internal fun wasInstalling(context: Context): Boolean {
        val sp = state(context)
        return sp.getBoolean(INSTALLING, false).also { if (it) sp.edit { remove(INSTALLING) } }
    }
}

/** Gets the installer's answer; when Android needs the person's OK, opens its confirm screen. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
        // Failure statuses are the positive ones; success (0) restarts Ace by itself.
        if (status > PackageInstaller.STATUS_SUCCESS) { Updater.wasInstalling(context); Updater.installFailed(status) }
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** Runs in the new version right after Android put it in. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (Updater.wasInstalling(context)) dev.prism.android.service.Notifications.updated(context, Updater.current())
    }
}
