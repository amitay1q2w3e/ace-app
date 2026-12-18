package dev.prism.android.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.edit
import dev.prism.android.BuildConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
    private const val DAY_MS = 24L * 60 * 60 * 1000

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

    /** The newest release if it is newer than this app, else null. Blocks: call off the main thread. */
    fun check(context: Context): Release? {
        val c = open(API).apply { setRequestProperty("Cache-Control", "no-cache") }
        try {
            if (c.responseCode != 200) throw IOException("GitHub answered ${c.responseCode}")
            val r = parse(c.inputStream.bufferedReader().readText(), Build.SUPPORTED_64_BIT_ABIS.isNotEmpty())
            state(context).edit { putLong(LAST_CHECK, System.currentTimeMillis()) }
            return r?.takeIf { isNewer(it.version, current()) }
        } finally {
            c.disconnect()
        }
    }

    /** At most once a day, quietly. */
    fun dueForCheck(context: Context) = System.currentTimeMillis() - state(context).getLong(LAST_CHECK, 0) !in 0 until DAY_MS

    /** Downloads the APK into the app's cache. [onProgress] gets 0..1. */
    fun download(context: Context, r: Release, onProgress: (Float) -> Unit): File {
        val out = File(context.cacheDir, "update.apk")
        out.delete()
        var url = r.apkUrl
        var c = open(url)
        // GitHub sends release files through a redirect to its file host.
        repeat(5) {
            if (c.responseCode in 301..308) {
                url = c.getHeaderField("Location") ?: throw IOException("Bad redirect")
                if (!url.startsWith("https://")) throw IOException("Refusing a non-https download")
                c.disconnect(); c = open(url)
            }
        }
        try {
            if (c.responseCode != 200) throw IOException("Download failed (HTTP ${c.responseCode})")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: r.apkSize
            var done = 0L
            c.inputStream.use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n); done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (r.apkSize > 0 && done != r.apkSize) throw IOException("Download incomplete")
            if (r.sha256.isNotEmpty() && sha256(out) != r.sha256) { out.delete(); throw IOException("The download is damaged. Try again.") }
        } finally {
            c.disconnect()
        }
        return out
    }

    /** Hands the APK to Android's installer, which asks the person to confirm. */
    fun install(context: Context, apk: File, r: Release) {
        state(context).edit { putString(PENDING_NOTES, r.notes); putString(PENDING_VERSION, r.version) }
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
            s.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }

    /**
     * The "What's new" text to show once after an update: the release notes saved before installing,
     * else the notes bundled in the app. Null when there is nothing new to show.
     */
    fun takeWhatsNew(context: Context): Pair<String, String>? {
        val sp = state(context)
        val code = BuildConfig.VERSION_CODE
        val seen = sp.getInt(SEEN_CODE, 0)
        sp.edit { putInt(SEEN_CODE, code) }
        if (seen == 0 || seen >= code) {
            // First run ever (seen = 0) is a fresh install unless an older version left data behind.
            if (!(seen == 0 && context.getSharedPreferences("prism_settings", Context.MODE_PRIVATE).all.isNotEmpty())) return null
        }
        val saved = sp.getString(PENDING_NOTES, null)?.takeIf { sp.getString(PENDING_VERSION, null) == current() }
        sp.edit { remove(PENDING_NOTES); remove(PENDING_VERSION) }
        val text = saved?.takeIf { it.isNotBlank() }
            ?: runCatching { context.assets.open("whatsnew.txt").bufferedReader().readText().trim() }.getOrNull()
            ?: return null
        return "What's new in Ace ${current()}" to text
    }

    private fun sha256(f: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000; readTimeout = 30_000; instanceFollowRedirects = false
        setRequestProperty("User-Agent", "Ace/${current()} (Android)")
    }

    private fun state(context: Context) = context.applicationContext.getSharedPreferences("ace_update", Context.MODE_PRIVATE)
    private const val LAST_CHECK = "lastCheck"
    private const val SEEN_CODE = "seenVersionCode"
    private const val PENDING_NOTES = "pendingNotes"
    private const val PENDING_VERSION = "pendingVersion"
}

/** Gets the installer's answer; when Android needs the person's OK, opens its confirm screen. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
