package dev.prism.android.feedback

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import dev.prism.android.BuildConfig

/**
 * Feedback inbox: opens the user's own email app with a prefilled message.
 * No server, no new permissions, nothing is sent until the user taps Send.
 */
object Feedback {

    /**
     * TODO(owner): set the real feedback inbox address before release.
     * Placeholder on purpose: no support address exists in the repo yet,
     * and a personal address must not be hardcoded without the owner's say.
     */
    const val FEEDBACK_EMAIL = "CHANGE_ME_FEEDBACK_INBOX@example.com"

    const val SUBJECT = "Ace feedback"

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

    /** ACTION_SENDTO + mailto: only email apps answer, no chooser full of chat apps. */
    fun intent(): Intent = Intent(Intent.ACTION_SENDTO).apply {
        data = Uri.parse("mailto:")
        putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
        putExtra(Intent.EXTRA_SUBJECT, SUBJECT)
        putExtra(Intent.EXTRA_TEXT, body())
    }

    /** True if an email app opened. False (no email app) lets the UI explain. */
    fun open(context: Context): Boolean = try {
        context.startActivity(intent())
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
