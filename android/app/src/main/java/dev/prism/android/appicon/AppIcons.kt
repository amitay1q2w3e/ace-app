package dev.prism.android.appicon

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dev.prism.android.R

/** A launcher icon: an activity-alias in the manifest with its own picture. */
enum class AppIcon(val alias: String, val label: String, val res: Int) {
    MONKEY("IconMonkey", "Monkey", R.mipmap.ic_launcher),
    CODE("IconCode", "Code", R.mipmap.ic_launcher_code),
    FESTIVE("IconFestive", "Festive", R.mipmap.ic_launcher_festive);

    companion object {
        /** The icon the manifest enables; keep in step with android:enabled="true" there. */
        val DEFAULT = MONKEY
        fun of(name: String?) = entries.firstOrNull { it.name == name }
    }
}

/**
 * Swaps the launcher icon by enabling one alias and disabling the others. A "special" icon can be set
 * for a few days; when its time is up Ace puts the usual one back (on the next app open, and by an
 * alarm if Ace isn't opened). Some launchers take a moment to redraw, or drop a home-screen shortcut.
 */
object AppIcons {
    private const val PREFS = "ace_icon"

    private fun sp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun chosen(c: Context): AppIcon = AppIcon.of(sp(c).getString("chosen", null)) ?: AppIcon.DEFAULT
    fun special(c: Context): AppIcon? = AppIcon.of(sp(c).getString("special", null))
    fun specialUntil(c: Context): Long = sp(c).getLong("until", 0)

    /** The icon that should show now. */
    fun wanted(c: Context, now: Long = System.currentTimeMillis()): AppIcon {
        val s = special(c)
        return if (s != null && now < specialUntil(c)) s else chosen(c)
    }

    fun current(c: Context): AppIcon {
        val pm = c.packageManager
        return AppIcon.entries.firstOrNull { icon ->
            when (pm.getComponentEnabledSetting(component(c, icon))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.DEFAULT
                else -> false
            }
        } ?: AppIcon.DEFAULT
    }

    fun choose(c: Context, icon: AppIcon) {
        sp(c).edit().putString("chosen", icon.name).apply()
        apply(c)
    }

    /** Shows [icon] for [days] days, then the chosen icon again. */
    fun startSpecial(c: Context, icon: AppIcon, days: Int) {
        val until = System.currentTimeMillis() + days.coerceIn(1, 30) * 86_400_000L
        sp(c).edit().putString("special", icon.name).putLong("until", until).apply()
        apply(c)
    }

    fun endSpecial(c: Context) {
        sp(c).edit().remove("special").remove("until").apply()
        apply(c)
    }

    /** Makes the launcher show [wanted]; cheap when nothing changes. Also re-arms the end-of-special alarm. */
    fun apply(c: Context) {
        val want = wanted(c)
        if (special(c) != null && System.currentTimeMillis() >= specialUntil(c)) sp(c).edit().remove("special").remove("until").apply()
        if (current(c) != want) {
            val pm = c.packageManager
            // The new one first, so there is never a moment with no launcher entry.
            pm.setComponentEnabledSetting(component(c, want), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            for (icon in AppIcon.entries) if (icon != want) {
                pm.setComponentEnabledSetting(component(c, icon), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(c, 0, Intent(c, IconReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (special(c) != null) am.set(AlarmManager.RTC, specialUntil(c) + 1000, pi) else am.cancel(pi)
    }

    private fun component(c: Context, icon: AppIcon) = ComponentName(c.packageName, "dev.prism.android.${icon.alias}")
}

/** Puts the usual icon back when a special icon's days are over. */
class IconReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { AppIcons.apply(context) }
    }
}
