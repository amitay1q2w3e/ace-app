package dev.prism.android.update

import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import dev.prism.android.BuildConfig
import dev.prism.android.PrismApp
import dev.prism.android.safe.CrashGuard
import dev.prism.android.service.Notifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateNoticeTest {
    private val app get() = ApplicationProvider.getApplicationContext<PrismApp>()

    @Test fun startingAcePlansTheRegularCheck() {
        val job = app.getSystemService(JobScheduler::class.java).getPendingJob(UpdateCheckJob.JOB_ID)
        assertNotNull(job)
        assertTrue(job!!.isPeriodic && job.isPersisted)
    }

    @Test fun theOldTwelveHourPlanBecomesHourly() {
        val js = app.getSystemService(JobScheduler::class.java)
        js.schedule(android.app.job.JobInfo.Builder(UpdateCheckJob.JOB_ID, android.content.ComponentName(app, UpdateCheckJob::class.java)).setPeriodic(12 * 3600_000L).build())
        UpdateCheckJob.schedule(app)
        assertEquals(3600_000L, js.getPendingJob(UpdateCheckJob.JOB_ID)!!.intervalMillis)
    }

    @Test fun oneNotificationPerVersionAndTapOpensAce() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(Updater.firstMention(app, "9.0.0"))
        assertFalse(Updater.firstMention(app, "9.0.0"))
        assertTrue(Updater.firstMention(app, "9.0.1"))
        Notifications.updateAvailable(app, "9.0.1")
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("Ace 9.0.1 is out", shown.extras.getString("android.title"))
        assertEquals("dev.prism.android.MainActivity", shadowOf(shown.contentIntent).savedIntent.component?.className)
        // The tap on the notification is the one tap: it starts the update.
        assertEquals(Notifications.ACTION_UPDATE, shadowOf(shown.contentIntent).savedIntent.action)
    }

    @Test fun afterAnUpdateByAceThereIsAWayBackIn() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        val replaced = android.content.Intent(android.content.Intent.ACTION_MY_PACKAGE_REPLACED)
        UpdatedReceiver().onReceive(app, replaced)
        assertEquals(0, nm.allNotifications.size) // installed by hand: the person is already there
        Updater.state(app).edit().putBoolean("installing", true).commit()
        UpdatedReceiver().onReceive(app, replaced)
        assertEquals("Ace was updated to ${Updater.current()}", nm.allNotifications.single().extras.getString("android.title"))
        UpdatedReceiver().onReceive(app, replaced)
        assertEquals(1, nm.allNotifications.size)
    }

    @Test fun cancelledInstallIsReported() {
        Updater.clearError()
        var seen: String? = null
        // Off the main thread: an open Ace screen (main thread) shows the message and clears it at once.
        kotlin.concurrent.thread {
            InstallReceiver().onReceive(app, android.content.Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_ABORTED))
            seen = Updater.error.value
        }.join()
        assertEquals("the installation was cancelled", seen)
        Updater.clearError()
    }

    @Test fun updateFileSizeIsCapped() {
        assertEquals("abc", Updater.readCapped("abc".byteInputStream(), 3))
        assertThrows(IOException::class.java) { Updater.readCapped("abcd".byteInputStream(), 3) }
    }

    @Test fun crashNoteBelongsToOneVersion() {
        val sp = app.getSharedPreferences("ace_crash_guard", 0)
        sp.edit().putBoolean("startupCrash", true).putInt("versionCode", BuildConfig.VERSION_CODE).commit()
        assertTrue(CrashGuard.crashedLastTime(app))
        sp.edit().putInt("versionCode", BuildConfig.VERSION_CODE - 1).commit()
        assertFalse(CrashGuard.crashedLastTime(app))
        CrashGuard.clear(app)
    }
}
