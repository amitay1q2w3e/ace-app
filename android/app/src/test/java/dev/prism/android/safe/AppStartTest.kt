package dev.prism.android.safe

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.MainActivity
import dev.prism.android.PrismApp
import dev.prism.android.ui.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Starts the real app (application, view model, main screen) the way a phone does: 3.0.6 crashed right here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppStartTest {
    private val app get() = ApplicationProvider.getApplicationContext<PrismApp>()

    /** Runs [block] and fails on any error, including ones a coroutine throws to the thread's handler (as on a phone). */
    private fun noCrash(block: () -> Unit) {
        val errors = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        val thread = Thread.currentThread()
        val before = thread.uncaughtExceptionHandler
        val beforeDefault = Thread.getDefaultUncaughtExceptionHandler()
        val catcher = Thread.UncaughtExceptionHandler { _, e -> errors += e }
        thread.uncaughtExceptionHandler = catcher
        Thread.setDefaultUncaughtExceptionHandler(catcher)
        try {
            block()
            shadowOf(Looper.getMainLooper()).idle()
        } finally {
            thread.uncaughtExceptionHandler = before
            Thread.setDefaultUncaughtExceptionHandler(beforeDefault)
        }
        errors.firstOrNull()?.let { throw AssertionError("Crashed while starting", it) }
    }

    @Test fun viewModelStarts() {
        noCrash { assertFalse(MainViewModel(app).openPlayer.value) }
    }

    @Test fun mainScreenOpens() {
        noCrash {
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(controller.get().isFinishing)
            controller.pause().stop().destroy()
        }
    }

    @Test fun crashWhileStartingOpensTheSafeScreen() {
        app.getSharedPreferences("ace_crash_guard", 0).edit().putBoolean("startupCrash", true).putString("error", "Boom").commit()
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertTrue(activity.isFinishing)
        assertEquals(SafeModeActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)
        val safe = Robolectric.buildActivity(SafeModeActivity::class.java).setup().get()
        assertFalse(safe.isFinishing)
        CrashGuard.clear(app)
        assertFalse(CrashGuard.crashedLastTime(app))
    }

    @Test fun ensureInitializedIsIdempotent() {
        // Normal launch already ran the init; running it again (the safe-screen path) must not
        // rebuild settings/downloads/playback or crash.
        val settings = app.settings
        app.ensureInitialized()
        app.ensureInitialized()
        assertFalse(app.safeMode)
        assertTrue(settings === app.settings)
    }

    @Test fun healthyRunClearsTheFlag() {
        app.getSharedPreferences("ace_crash_guard", 0).edit().putBoolean("startupCrash", true).commit()
        CrashGuard.markHealthy(app)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(CrashGuard.crashedLastTime(app))
    }

    @Test fun onlyEarlyCrashesCount() {
        assertTrue(CrashGuard.isStartupCrash(healthy = false, sinceStartMs = 2_000))
        assertFalse(CrashGuard.isStartupCrash(healthy = false, sinceStartMs = 60_000))
        assertFalse(CrashGuard.isStartupCrash(healthy = true, sinceStartMs = 2_000))
    }

    @Test fun crashDescriptionOmitsExceptionMessages() {
        val d = CrashGuard.describe(RuntimeException("outer https://example.test/private", NullPointerException("inner content://private")))
        assertTrue(d.startsWith("NullPointerException"))
        assertFalse(d.contains("example.test"))
        assertFalse(d.contains("content://private"))
    }
}
