package dev.prism.android.safe

import dev.prism.android.lang.tr
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.prism.android.BuildConfig
import dev.prism.android.MainActivity
import dev.prism.android.feedback.Feedback
import dev.prism.android.update.Updater

/**
 * Shown instead of the full app after Ace closed while starting. Depends on nothing the full app
 * sets up (no view model, browser or player), so it opens even when those are broken, and it can
 * install the latest version from here.
 */
class SafeModeActivity : ComponentActivity() {
    private var status by mutableStateOf("")
    private var progress by mutableStateOf<Float?>(null)
    private var busy by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val error = CrashGuard.lastError(this)
        // The installer was cancelled or failed: say so and let the person try again.
        lifecycleScope.launch {
            Updater.error.collect { why ->
                if (why != null) { busy = false; progress = null; status = tr("Not updated: {0}. You can try again.", why); Updater.clearError() }
            }
        }
        setContent {
            val side = if (dev.prism.android.lang.Lang.rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides side) { MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Spacer(Modifier.height(24.dp))
                        Text(tr("Ace had a problem starting"), style = MaterialTheme.typography.headlineSmall)
                        Text(tr("Ace {0} closed while opening. Getting the latest version usually fixes it. Your downloads and settings are kept.", BuildConfig.VERSION_NAME))
                        Button(onClick = ::update, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(tr("Get the latest version")) }
                        OutlinedButton(onClick = ::openAce, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(tr("Try opening Ace again")) }
                        OutlinedButton(onClick = ::reportCrash, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(tr("Report this crash")) }
                        Text(tr("Reporting opens your email app with the details filled in. Nothing is sent until you tap Send."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                        if (status.isNotEmpty()) Text(status)
                        if (error.isNotEmpty()) Text(tr("Details: {0}", error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } }
        }
    }

    private fun reportCrash() {
        if (!Feedback.openCrashReport(this, CrashGuard.lastError(this))) {
            status = tr("No email app found. Nothing was sent. You can email {0} instead.", Feedback.FEEDBACK_EMAIL)
        }
    }

    private fun openAce() {
        CrashGuard.clear(this)
        // The full init runs now, in this process: a crash in it is a startup crash again.
        CrashGuard.rearm()
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private fun update() {
        busy = true
        status = tr("Checking for a new version…")
        Thread({
            try {
                val r = Updater.check(this)
                if (r == null) {
                    runOnUiThread { busy = false; status = tr("No newer version yet. A fix is on its way: try again in a little while.") }
                    return@Thread
                }
                runOnUiThread { status = tr("Downloading Ace {0}…", r.version); progress = 0f }
                val apk = Updater.download(this, r) { p -> runOnUiThread { progress = p } }
                // The crash note stays until the install works: it belongs to this version only.
                Updater.clearError()
                runOnUiThread { status = tr("Installing… confirm on the next screen.") }
                Updater.install(this, apk)
            } catch (t: Throwable) {
                runOnUiThread { busy = false; progress = null; status = tr("Couldn't get the update. Check your connection and try again.") }
            }
        }, "ace-safe-update").start()
    }
}
