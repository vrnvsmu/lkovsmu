package ru.vrngmu.lko.account

import android.app.*
import android.app.job.*
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.*
import ru.vrngmu.lko.MainActivity
import ru.vrngmu.lko.R

private const val JOB = 23015
private const val CHANNEL = "grades"
internal const val OPEN_GRADES = "ru.vrngmu.lko.GRADES"

internal fun scheduleChecks(context: Context, enabled: Boolean): Boolean {
    val scheduler = context.getSystemService(JobScheduler::class.java)
    if (!enabled) {
        scheduler.cancel(JOB)
        return true
    }
    if (scheduler.getPendingJob(JOB) != null) return true
    val job = JobInfo.Builder(JOB, ComponentName(context, GradeJob::class.java))
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        .setPersisted(true).setPeriodic(15 * 60_000L).build()
    return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
}

internal fun notificationsAllowed(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "Оценки ВГМУ", NotificationManager.IMPORTANCE_DEFAULT))
    return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
}

internal fun notifyChanges(context: Context, messages: List<String>) {
    if (messages.isEmpty() || !notificationsAllowed(context)) return
    val manager = context.getSystemService(NotificationManager::class.java)
    val intent = Intent(context, MainActivity::class.java).setAction(OPEN_GRADES)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val action = PendingIntent.getActivity(context, JOB, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val public = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_grade)
        .setContentTitle("ВГМУ").setContentText("Обновление в личном кабинете").build()
    val style = Notification.InboxStyle()
    messages.take(6).forEach { style.addLine(it) }
    val notification = Notification.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_grade).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(public)
        .setContentTitle(if (messages.size == 1) "Обновление в ВГМУ" else "Изменения оценок · ${messages.size}")
        .setContentText(messages.first()).setStyle(style).setAutoCancel(true).setContentIntent(action).build()
    manager.notify(JOB, notification)
}

class GradeJob : JobService() {
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = CoroutineScope(Dispatchers.Main).launch {
            val retry = try {
                withContext(Dispatchers.IO) { Accounts.get(applicationContext).poll() }
                false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { true }
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return false
    }
}
