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
 * Swaps the launcher icon by enabling one alias and disabling the others. Every icon is a normal
 * choice for everyone, kept until the person picks another: nothing changes by time.
 * Some launchers take a moment to redraw, or drop a home-screen shortcut.
 */
object AppIcons {
    private const val PREFS = "ace_icon"

    private fun sp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun chosen(c: Context): AppIcon = AppIcon.of(sp(c).getString("chosen", null)) ?: AppIcon.DEFAULT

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

    /**
     * Makes the launcher show the chosen icon; cheap when nothing changes. Older versions had a
     * timed icon: its leftover setting and alarm are removed here, and whatever icon shows now is kept.
     */
    fun apply(c: Context) {
        val p = sp(c)
        if (p.contains("special") || p.contains("until")) {
            // The timed icon is gone: keep the icon the person sees now as their choice.
            if (!p.contains("chosen") || p.getString("special", null) != null && System.currentTimeMillis() < p.getLong("until", 0)) {
                p.edit().putString("chosen", current(c).name).apply()
            }
            p.edit().remove("special").remove("until").apply()
            runCatching {
                val am = c.getSystemService(AlarmManager::class.java)
                val pi = PendingIntent.getBroadcast(c, 0, Intent(c, IconReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
                if (pi != null) { am?.cancel(pi); pi.cancel() }
            }
        }
        val want = chosen(c)
        if (current(c) != want) {
            val pm = c.packageManager
            // The new one first, so there is never a moment with no launcher entry.
            pm.setComponentEnabledSetting(component(c, want), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            for (icon in AppIcon.entries) if (icon != want) {
                pm.setComponentEnabledSetting(component(c, icon), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }
    }

    private fun component(c: Context, icon: AppIcon) = ComponentName(c.packageName, "dev.prism.android.${icon.alias}")
}

/** Kept so an alarm set by an older version lands somewhere harmless; it only re-applies the chosen icon. */
class IconReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { AppIcons.apply(context) }
    }
}
