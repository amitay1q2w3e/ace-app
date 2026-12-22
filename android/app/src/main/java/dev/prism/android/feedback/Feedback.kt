package dev.prism.android.feedback

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import dev.prism.android.BuildConfig

/**
 * Feedback and crash reports: opens the user's own email app with a prefilled message
 * to the Ace inbox. No server, no new permissions, no analytics, and nothing
 * is sent until the user taps Send in their email app.
 */
object Feedback {

    /** Where feedback and crash reports go (chosen by the owner, 2026-12-22). */
    const val FEEDBACK_EMAIL = "piercing.academyil+ace@gmail.com"

    const val SUBJECT = "Ace feedback"

    const val CRASH_SUBJECT = "Ace crash report"

    /** Prefilled body: prompts for the user, then the facts that help reproduce. */
    fun body(
        appVersion: String = BuildConfig.VERSION_NAME,
        androidVersion: String = Build.VERSION.RELEASE ?: "?",
        deviceModel: String = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { !it.isNullOrBlank() }
            .joinToString(" ")
            .ifBlank { "?" },
    ): String = """
        What happened (or your idea):

        Steps to reproduce:

        ---
        Ace version: $appVersion
        Android version: $androidVersion
        Device: $deviceModel
    """.trimIndent()

    /**
     * Prefilled crash-report body. [crashDetails] is the short error summary Ace already
     * keeps for its safe screen (error type/message and where it happened, no personal
     * data; [scrub] takes out any link or file name); it is only included when the user chooses to send this email.
     */
    fun crashBody(
        crashDetails: String = "",
        appVersion: String = BuildConfig.VERSION_NAME,
        androidVersion: String = Build.VERSION.RELEASE ?: "?",
        deviceModel: String = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { !it.isNullOrBlank() }
            .joinToString(" ")
            .ifBlank { "?" },
    ): String = buildString {
        appendLine("Ace closed while starting. What were you doing just before?")
        appendLine()
        appendLine("---")
        appendLine("Ace version: $appVersion")
        appendLine("Android version: $androidVersion")
        appendLine("Device: $deviceModel")
        val details = scrub(crashDetails).trim()
        if (details.isNotEmpty()) {
            appendLine()
            appendLine("Crash details:")
            append(details)
        }
    }.trimEnd()

    /** Takes out links and file paths: an error message can hold what the person was opening. */
    internal fun scrub(text: String): String = text
        .replace(Regex("""\b[a-z][a-z0-9+.-]*://\S+|\b(?:magnet|content|file|data|acestream):\S+""", RegexOption.IGNORE_CASE), "[link]")
        .replace(Regex("""\bwww\.\S+""", RegexOption.IGNORE_CASE), "[link]")
        // To the end of the line: file names can have spaces.
        .replace(Regex("""/(?:storage|sdcard|data|mnt)/[^\n]*"""), "[file]")

    /** ACTION_SENDTO + mailto: only email apps answer, no chooser full of chat apps. */
    fun intent(): Intent = emailIntent(SUBJECT, body())

    fun crashIntent(crashDetails: String = ""): Intent = emailIntent(CRASH_SUBJECT, crashBody(crashDetails))

    private fun emailIntent(subject: String, text: String): Intent = Intent(Intent.ACTION_SENDTO).apply {
        data = Uri.parse("mailto:")
        putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }

    /** True if an email app opened. False (no email app) lets the UI explain. */
    fun open(context: Context): Boolean = openIntent(context, intent())

    /** Same as [open], prefilled as a crash report. Nothing is auto-sent. */
    fun openCrashReport(context: Context, crashDetails: String = ""): Boolean =
        openIntent(context, crashIntent(crashDetails))

    private fun openIntent(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
