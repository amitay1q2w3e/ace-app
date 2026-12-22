package dev.prism.android.ui

import dev.prism.android.lang.tr
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Sizes in decimal units, like the phone's own Files app (1 MB = 1,000,000 bytes). */
object Format {
    fun bytes(b: Long): String = when {
        b < 0 -> "—"
        b < 1_000 -> "${b} B"
        b < 1_000_000 -> String.format(Locale.getDefault(), "%.0f KB", b / 1e3)
        b < 1_000_000_000 -> String.format(Locale.getDefault(), "%.1f MB", b / 1e6)
        else -> String.format(Locale.getDefault(), "%.2f GB", b / 1e9)
    }

    fun speed(bps: Long) = "${bytes(bps)}/s"

    fun clock(sec: Long): String {
        if (sec < 0) return ""
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        return if (h > 0) String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, s)
        else String.format(Locale.getDefault(), "%d:%02d", m, s)
    }

    fun eta(sec: Long): String = when {
        sec < 0 -> ""
        sec < 60 -> tr("{0}s left", sec)
        else -> tr("{0} left", clock(sec))
    }

    fun ago(ms: Long, now: Long = System.currentTimeMillis()): String {
        val d = abs(now - ms) / 1000
        return when {
            d < 60 -> tr("Just now")
            d < 3600 -> tr("{0} min ago", d / 60)
            d < 86_400 -> tr("{0} h ago", d / 3600)
            d < 2 * 86_400 -> tr("Yesterday")
            else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))
        }
    }

    fun host(url: String): String = runCatching { java.net.URL(url).host.removePrefix("www.").removePrefix("m.") }.getOrDefault(url)
}
