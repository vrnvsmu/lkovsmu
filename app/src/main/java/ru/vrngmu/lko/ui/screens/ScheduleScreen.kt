package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

@Composable
fun ScheduleScreen(
    schedule: List<ScheduleEntry>, selectedGroup: String, scheduleMessage: String?,
    currentMonthIndex: Int, currentYear: Int, onNextMonth: (String) -> Unit,
    onPrevMonth: (String) -> Unit, onGroupSelected: (String) -> Unit
) {
    var group by rememberSaveable(selectedGroup) { mutableStateOf(selectedGroup) }
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("Все") }
    var lesson by remember { mutableStateOf<ScheduleEntry?>(null) }
    val month = YearMonth.of(currentYear, currentMonthIndex + 1)
    val label = month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale("ru"))).replaceFirstChar { it.uppercase() }
    val types = remember(schedule) { listOf("Все") + schedule.map { it.type }.filter(String::isNotBlank).distinct() }
    val filter = type.takeIf { it in types } ?: "Все"
    LaunchedEffect(types, scheduleMessage) {
        if (scheduleMessage == null && type !in types) type = "Все"
    }
    val days = remember(schedule, filter, query, month, selectedGroup) {
        scheduleDays(schedule, selectedGroup, month, filter, query)
    }
    val suggestions = remember(group, selectedGroup, schedule) {
        val known = listOf(selectedGroup) + schedule.map { it.group } + listOf(
            "П-301", "П-302", "П-303", "П-304", "М-301", "М-302", "М-303",
            "СТОМ-301", "СТОМ-302", "Л-301", "Л-302", "Л-303", "Л-304", "Л-305",
            "КП-301", "МП-301", "ФАРМ-301"
        )
        known.distinct().filter { group.isNotBlank() && group != selectedGroup &&
            it.contains(group.trim(), true) && !it.equals(group.trim(), true) }.take(5)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pageInsets, verticalArrangement = gaps) {
        item { Heading("Расписание", selectedGroup) }
        item {
            Glass(Modifier.fillMaxWidth(), 28.dp) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onPrevMonth(selectedGroup) }, enabled = selectedGroup.isNotBlank()) {
                        Icon(Icons.Outlined.KeyboardArrowLeft, "Предыдущий месяц")
                    }
                    Crossfade(label, Modifier.weight(1f), label = "month") {
                        Text(it, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { onNextMonth(selectedGroup) }, enabled = selectedGroup.isNotBlank()) {
                        Icon(Icons.Outlined.KeyboardArrowRight, "Следующий месяц")
                    }
                }
            }
        }
        item {
            Field(group, "Номер группы", { group = it }) {
                if (group.isNotBlank()) {
                    type = "Все"
                    onGroupSelected(group.trim().uppercase())
                }
            }
        }
        if (suggestions.isNotEmpty()) item {
            Options(suggestions, "") {
                group = it
                type = "Все"
                onGroupSelected(it)
            }
        }
        item { Field(query, "Предмет, преподаватель, аудитория", { query = it }) }
        if (types.size > 1) item { Options(types, filter) { type = it } }
        if (scheduleMessage != null) item {
            if (scheduleMessage.startsWith("Загружаем")) LinearProgressIndicator(Modifier.fillMaxWidth())
            else InfoRow(scheduleMessage)
        } else if (days.isEmpty()) item {
            if (query.isNotBlank() || filter != "Все") {
                InfoRow("Ничего не найдено", "Сбросить фильтры", Icons.Outlined.Refresh) { query = ""; type = "Все" }
            } else InfoRow("На этот месяц занятий нет", icon = Icons.Outlined.DateRange)
        }
        days.forEach { (day, rows) ->
            item { Title("$day   ·   ${rows.first().dayOfWeek}", Modifier.padding(top = 8.dp)) }
            items(rows) { l ->
                Glass(Modifier.fillMaxWidth(), onClick = { lesson = l }) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(l.time, color = accent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Title(l.discipline)
                        Note(listOf(l.type, l.room).filter(String::isNotBlank).joinToString("   ·   "))
                        Note(l.teacher)
                    }
                }
            }
        }
    }
    lesson?.let { l ->
        Detail(l.discipline, { lesson = null }) {
            Title("${l.date}   ·   ${l.time}")
            Facts("Занятие" to l.type, "Группа" to l.group, "Аудитория" to l.room, "Адрес" to l.address,
                "Преподаватель" to l.teacher, "Кафедра" to l.department)
        }
    }
}
