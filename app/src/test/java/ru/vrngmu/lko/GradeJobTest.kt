package ru.vrngmu.lko

import android.app.Notification
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import ru.vrngmu.lko.account.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GradeJobTest {
    @Test fun schedulesOnlyOnePersistedJobAndCancels() {
        val context: Context = RuntimeEnvironment.getApplication()
        val scheduler = context.getSystemService(JobScheduler::class.java)
        assertTrue(scheduleChecks(context, true))
        assertTrue(scheduleChecks(context, true))
        val job = scheduler.allPendingJobs.single()
        assertTrue(job.isPeriodic)
        assertTrue(job.isPersisted)
        assertEquals(900000L, job.intervalMillis)
        scheduleChecks(context, false)
        assertTrue(scheduler.allPendingJobs.isEmpty())
    }

    @Test fun notificationHasPrivateContentsAndRedactedPublicVersion() {
        val context: Context = RuntimeEnvironment.getApplication()
        val manager = context.getSystemService(NotificationManager::class.java)
        notifyChanges(context, listOf("Химия · 5"))
        val n = manager.activeNotifications.single().notification
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        assertEquals("Химия · 5", n.extras.getString(Notification.EXTRA_TEXT))
        assertFalse(n.publicVersion.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("Химия"))
        assertNotNull(n.contentIntent)
    }
}
