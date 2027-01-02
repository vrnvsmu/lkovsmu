package ru.vrngmu.lko.ui.screens

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.*

internal data class RedCalendar(val id: Long, val name: String, val account: String)
private const val title = "ЛКО · Важная дата"

internal fun redTag(number: String): String {
    val hash = java.security.MessageDigest.getInstance("SHA-256")
        .digest(("lko-red-v1|" + number.trim()).toByteArray())
    return "LKO-RED-" + hash.take(12).joinToString("") { "%02x".format(it) } + "|"
}

private fun calendars(resolver: ContentResolver): List<RedCalendar> = buildList {
    resolver.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME),
        "${Calendars.SYNC_EVENTS}=1 AND ${Calendars.ACCOUNT_TYPE}<>? AND ${Calendars.CALENDAR_ACCESS_LEVEL}>=?",
        arrayOf(CalendarContract.ACCOUNT_TYPE_LOCAL, Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null)?.use { c ->
        while (c.moveToNext()) add(RedCalendar(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty()))
    }
}

internal fun syncCalendar(resolver: ContentResolver, calendar: RedCalendar, number: String,
                          pending: Map<LocalDate, Boolean>): Set<LocalDate> {
    check(calendars(resolver).any { it.id == calendar.id && it.account == calendar.account })
    val tag = redTag(number)
    val existing = mutableMapOf<LocalDate, MutableList<Long>>()
    val selection = "${Events.CALENDAR_ID}=? AND ${Events.TITLE}=? AND ${Events.ALL_DAY}=1 AND ${Events.DELETED}=0 AND ${Events.DESCRIPTION} LIKE ?"
    val args = arrayOf(calendar.id.toString(), title, "$tag%")
    checkNotNull(resolver.query(Events.CONTENT_URI, arrayOf(Events._ID, Events.DESCRIPTION, Events.DTSTART, Events.RRULE),
        selection, args, null)).use { cursor ->
        while (cursor.moveToNext()) {
            val day = LocalDate.ofEpochDay(Math.floorDiv(cursor.getLong(2), 86400000L))
            if (cursor.getString(1)?.trim() == tag + day && cursor.getString(3).isNullOrBlank())
                existing.getOrPut(day) { mutableListOf() }.add(cursor.getLong(0))
        }
    }
    for ((day, on) in pending) {
        if (on && day !in existing) {
            val start = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            checkNotNull(resolver.insert(Events.CONTENT_URI, ContentValues().apply {
                put(Events.CALENDAR_ID, calendar.id)
                put(Events.TITLE, title)
                put(Events.DESCRIPTION, tag + day)
                put(Events.ALL_DAY, 1)
                put(Events.DTSTART, start)
                put(Events.DTEND, start + 86400000L)
                put(Events.EVENT_TIMEZONE, "UTC")
                put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
                put(Events.HAS_ALARM, 0)
            }))
            existing[day] = mutableListOf()
        } else if (!on) {
            existing.remove(day)?.forEach { id ->
                check(resolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null) == 1)
            }
        }
    }
    return existing.keys.toSet()
}

@Composable
internal fun RedCalendarSetting(plan: StudyPlan) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var choices by remember { mutableStateOf<List<RedCalendar>?>(null) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.size == 2 && grants.values.all { it }) scope.launch {
            choices = withContext(Dispatchers.IO) { runCatching { calendars(context.contentResolver) }.getOrDefault(emptyList()) }
        } else plan.calendarIssue = true
    }
    Title("Синхронизация красных дат")
    val calendar = plan.redCalendar
    Note(calendar?.name ?: "Выберите один личный облачный календарь на обоих устройствах. Даты будут видны в нём как события на весь день.")
    if (plan.calendarIssue) Note("Проверьте доступ к календарю. Изменения сохранены на устройстве.")
    TextButton(onClick = {
        if (calendar != null) plan.connectCalendar(null)
        else request.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
    }) { Text(if (calendar != null) "Отключить" else "Выбрать календарь") }
    choices?.let { list ->
        Detail("Красные даты", { choices = null }) {
            Note(if (list.isEmpty()) "Подключите облачный календарь в настройках устройства."
                else "Существующие отметки добавятся в выбранный календарь. Люди с доступом к нему могут видеть даты.")
            list.forEach { option ->
                TextButton(onClick = { plan.connectCalendar(option); choices = null }) {
                    Text(option.name + " · " + option.account)
                }
            }
        }
    }
}

@Composable
internal fun ObserveRedDates(plan: StudyPlan, number: String, route: String) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val calendar = plan.redCalendar ?: return
    if (number.isBlank()) return
    LaunchedEffect(lifecycle, plan, calendar, route, LocalDate.ofEpochDay(plan.date).withDayOfMonth(1), plan.pendingDates) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(300)
            while (isActive) {
                plan.syncRedDates(calendar, number)
                delay(60000)
            }
        }
    }
}
