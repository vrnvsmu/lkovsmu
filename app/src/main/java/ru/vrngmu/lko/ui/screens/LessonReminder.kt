package ru.vrngmu.lko.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ru.vrngmu.lko.data.model.ScheduleEntry
import ru.vrngmu.lko.data.parser.localDate
import ru.vrngmu.lko.ui.theme.*

private fun ScheduleEntry.locationLabel() = listOf(room, address)
    .map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(", ")

// Leave the choice of calendar, notification offset and final save to its own app.
// No calendar read/write access, no private background alarms or duplicate events.
internal fun lessonEvent(row: ScheduleEntry, note: String): Intent? {
    val midnight = row.localDate()?.atStartOfDay(campusZone) ?: return null
    val start = row.begin() ?: return null
    val end = row.finish()?.takeIf { it > start }
    fun instant(minutes: Int) = midnight.plusMinutes(minutes.toLong()).toInstant().toEpochMilli()
    return Intent(Intent.ACTION_INSERT, Events.CONTENT_URI).apply {
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, instant(start))
        if (end != null) putExtra(CalendarContract.EXTRA_EVENT_END_TIME, instant(end))
        putExtra(Events.TITLE, row.discipline)
        putExtra(Events.EVENT_TIMEZONE, campusZone.id)
        putExtra(Events.EVENT_LOCATION, row.locationLabel())
        putExtra(Events.DESCRIPTION, listOf(note.trim(), row.type, row.teacher)
            .filter { it.isNotBlank() }.joinToString("\n"))
    }
}

@Composable
internal fun ReminderBell(row: ScheduleEntry, onClick: () -> Unit) {
    if (row.begin() == null || row.localDate() == null) return
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(33.dp).background(accent.copy(.105f), CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Notifications, "Напоминание о паре · " + row.discipline,
                Modifier.size(19.dp), tint = accent)
        }
    }
}

@Composable
internal fun ReminderSheet(row: ScheduleEntry, dismiss: () -> Unit) {
    val context = LocalContext.current
    var note by rememberSaveable(row.date, row.time, row.discipline) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    AcademicSheet(dismiss) { close ->
        Box(Modifier.imePadding()) {
            AcademicPanel("Напоминание", row.date + "   ·   " + row.time.replace(" - ", "–"),
                row.discipline, close, footer = {
                    Spacer(Modifier.height(15.dp))
                    if (error.isNotBlank()) Text(error, Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.error)
                    Button(onClick = {
                        val event = lessonEvent(row, note) ?: return@Button
                        try {
                            context.startActivity(event)
                            dismiss()
                        } catch (_: ActivityNotFoundException) {
                            error = "На телефоне нет приложения для добавления событий. Установите календарь и повторите."
                        } catch (_: SecurityException) {
                            error = "Android не разрешил открыть календарь. Проверьте настройки приложения календаря."
                        }
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = actionInk, contentColor = inverseInk)) {
                        Text("Открыть календарь")
                    }
                }) {
                if (row.locationLabel().isNotBlank()) Title(row.locationLabel())
                OutlinedTextField(note, { note = it.take(2000) }, Modifier.fillMaxWidth(),
                    label = { Text("Заметка к паре") }, placeholder = { Text("Например, взять халат") },
                    shape = RoundedCornerShape(16.dp), minLines = 2, maxLines = 4)
                Note("В календаре выберите время уведомления и сохраните событие.")
            }
        }
    }
}
