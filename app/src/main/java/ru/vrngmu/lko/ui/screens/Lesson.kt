package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

import java.time.*
import kotlinx.coroutines.*
import ru.vrngmu.lko.data.api.*
import ru.vrngmu.lko.data.parser.*

@Composable
fun Directory(store: Timetable, home: String, initial: Boolean, dismiss: () -> Unit,
              logout: () -> Unit, choose: (DirectoryItem) -> Unit) {
    var teacher by remember { mutableStateOf(initial) }
    var query by remember(teacher) { mutableStateOf("") }
    var choices by remember(teacher, query) { mutableStateOf<List<DirectoryItem>>(emptyList()) }
    var status by remember(teacher, query) { mutableStateOf("") }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(query, teacher, attempt) {
        if (query.trim().length < 2) return@LaunchedEffect
        status = "Ищем…"
        delay(400)
        try {
            choices = store.find(teacher, query)
            status = if (choices.isEmpty()) "Совпадений нет" else ""
        } catch (e: CancellationException) { throw e }
        catch (_: SessionExpired) { logout() }
        catch (_: Exception) { status = "Ошибка поиска. Повторить" }
    }
    Detail("Выбор расписания", dismiss) {
        Options(listOf("Группа", "Преподаватель"), if (teacher) "Преподаватель" else "Группа") {
            teacher = it == "Преподаватель"
        }
        Field(query, if (teacher) "Фамилия преподавателя" else "Номер группы", { query = it }) { attempt++ }
        if (home.isNotBlank()) TextButton(onClick = { choose(DirectoryItem(home, home)) }) {
            Text("Моя группа · $home")
        }
        if (query.trim().length < 2) Note("Введите хотя бы два символа")
        else if (status.startsWith("Ошибка")) TextButton(onClick = { attempt++ }) { Text(status) }
        else Note(status)
        if (choices.isNotEmpty()) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
            items(choices) { option ->
                Column(Modifier.fillMaxWidth().clickable { choose(option) }.padding(vertical = 12.dp)) {
                    Title(option.title)
                    Note(option.department)
                }
                Divider(color = ink.copy(.08f))
            }
        }
    }
}

@Composable
private fun ScoreBadge(value: String) {
    Box(Modifier.defaultMinSize(minWidth = 34.dp, minHeight = 32.dp)
        .background(scoreColor.copy(.12f), RoundedCornerShape(5.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center) {
        Text(value, color = scoreColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Mark(mark: ResultMark) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (mark.daily) Text("За день", Modifier.padding(vertical = 6.dp), color = muted)
        mark.values.forEach { ScoreBadge(it) }
    }
}

@Composable
internal fun ScoreList(mark: ResultMark, details: List<ScoreDetail>, start: String) {
    val exact = details.filter { it.start == start && it.start != "00:00" }
    val resolved = mark.daily && exact.isNotEmpty() && details.all { it.start.isNotBlank() && it.start != "00:00" }
    val items = when {
        resolved -> exact
        details.map { it.value } == mark.values -> details
        else -> mark.values.map { ScoreDetail(it, "", "") }
    }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(when {
            mark.daily && !resolved -> "Оценки за день"
            items.size == 1 -> "Оценка"
            else -> "Оценки за занятие"
        }, color = muted, style = MaterialTheme.typography.labelLarge)
        items.forEachIndexed { index, score ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gaps) {
                ScoreBadge(score.value)
                val label = score.topic.ifBlank {
                    if (items.size > 1) "Запись № ${index + 1}" else ""
                }
                if (label.isNotEmpty()) Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (mark.daily && !resolved && score.start.isNotBlank() && score.start != "00:00") Note(score.start)
            }
        }
    }
}

@Composable
fun Lesson(row: ScheduleEntry, mark: ResultMark?, teacher: Boolean, open: () -> Unit) {
    Glass(Modifier.fillMaxWidth(), onClick = open) {
        Row(Modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.time, color = accent, style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(10.dp))
                    Text(row.type, Modifier.weight(1f), color = muted, style = MaterialTheme.typography.bodySmall)
                }
                Title(row.discipline)
                val place = row.room.ifBlank { row.address }
                val person = if (teacher) row.group else row.teacher
                Note(listOf(place, person).filter(String::isNotBlank).joinToString(" · "))
                if (mark != null) Mark(mark)
            }
            Box(Modifier.fillMaxHeight().width(1.dp).background(rule))
            Icon(Icons.Outlined.KeyboardArrowRight, null, Modifier.padding(horizontal = 5.dp).size(18.dp), muted)
        }
    }
}

@Composable
fun LessonDetail(row: ScheduleEntry, mark: ResultMark?, store: Timetable, dismiss: () -> Unit) {
    var details by remember(row, mark) { mutableStateOf(emptyList<ScoreDetail>()) }
    LaunchedEffect(row, mark) {
        if (mark != null) {
            try { details = store.details(row) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Monthly scores are still available. */ }
        }
    }
    Detail(row.discipline, dismiss) {
        Text(listOf(row.type, row.date).filter(String::isNotBlank).joinToString("  ·  "), color = muted)
        Text(row.time, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = accent)
        if (mark != null) ScoreList(mark, details, row.time.substringBefore(" - "))
        listOf(
            Triple(Icons.Outlined.LocationOn, row.room, row.address),
            Triple(Icons.Outlined.Person, row.teacher, row.department),
            Triple(Icons.Outlined.AccountBox, row.group, "Группа")
        ).forEachIndexed { index, (icon, name, extra) ->
            if (name.isNotBlank() || (index != 2 && extra.isNotBlank())) {
                Row(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(6.dp)).padding(12.dp),
                    horizontalArrangement = gaps) {
                    Icon(icon, null, tint = accent)
                    Box(Modifier.width(1.dp).height(24.dp).background(rule))
                    Column {
                        if (name.isNotBlank()) Title(name)
                        Note(extra)
                    }
                }
            }
        }
    }
}
