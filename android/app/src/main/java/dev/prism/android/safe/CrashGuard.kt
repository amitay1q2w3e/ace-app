package dev.prism.android.safe

import android.content.Context
import android.os.SystemClock

/**
 * Notices when Ace closes by itself while it is still starting. The next launch then opens
 * [SafeModeActivity] instead of the full app, which can fetch the latest version, so a broken
 * update can always be replaced from inside Ace.
 */
object CrashGuard {
    private const val PREFS = "ace_crash_guard"
    private const val STARTUP_CRASH = "startupCrash"
    private const val ERROR = "error"
    /** A crash this soon after the app started counts as a crash while starting. */
    private const val STARTUP_MS = 45_000L
    private const val VERSION = "versionCode"
    @Volatile private var startedAt = 0L
    @Volatile private var healthy = false

    /** First thing in Application.onCreate. */
    fun install(context: Context) {
        val app = context.applicationContext
        startedAt = SystemClock.elapsedRealtime()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                if (isStartupCrash(healthy, SystemClock.elapsedRealtime() - startedAt)) {
                    // commit(), not apply(): the process is about to end.
                    prefs(app).edit().putBoolean(STARTUP_CRASH, true).putString(ERROR, describe(error))
                        .putInt(VERSION, dev.prism.android.BuildConfig.VERSION_CODE).commit()
                }
            }
            previous?.uncaughtException(thread, error)
        }
    }

    internal fun isStartupCrash(healthy: Boolean, sinceStartMs: Long) = !healthy && sinceStartMs in 0..STARTUP_MS

    /** The full app has been on screen for a while: crashes from now on aren't startup crashes. */
    fun markHealthy(context: Context) {
        healthy = true
        prefs(context).edit().remove(STARTUP_CRASH).remove(ERROR).apply()
    }

    /** True when the last launch of this same version closed while starting: an update gets a fresh start. */
    fun crashedLastTime(context: Context): Boolean {
        val now = dev.prism.android.BuildConfig.VERSION_CODE
        return prefs(context).getBoolean(STARTUP_CRASH, false) && prefs(context).getInt(VERSION, now) == now
    }

    /**
     * Starts the startup-crash window again. Used when the person leaves the safe screen and the
     * full app init runs in the same process, long after this process started: a crash in that
     * init must still count as a startup crash, or the safe screen would not come back.
     */
    fun rearm() {
        startedAt = SystemClock.elapsedRealtime()
        healthy = false
    }

    fun lastError(context: Context): String = prefs(context).getString(ERROR, null).orEmpty()

    fun clear(context: Context) { prefs(context).edit().remove(STARTUP_CRASH).remove(ERROR).commit() }

    /** The error's type and message and where it happened: no personal data. */
    internal fun describe(t: Throwable): String {
        val root = generateSequence(t) { it.cause }.last()
        val at = root.stackTrace.firstOrNull { it.className.startsWith("dev.prism") } ?: root.stackTrace.firstOrNull()
        return (root.javaClass.simpleName + (root.message?.let { ": $it" } ?: "") + (at?.let { "\nat ${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } ?: "")).take(400)
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
