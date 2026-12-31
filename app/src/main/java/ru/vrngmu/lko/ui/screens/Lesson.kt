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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

import java.time.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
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

internal fun gradeTint(value: String): Color? = when (value.trim()) {
    "5", "10" -> mint
    "4", "8" -> Color(0xFFBADCF2)
    "3", "6" -> honey
    "2", "1" -> Color(0xFFFFB9AC)
    else -> null
}

@Composable
internal fun GradeBadge(value: String, modifier: Modifier = Modifier) {
    val fill = gradeTint(value)
    Text(value, modifier.background(fill ?: MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(11.dp))
        .widthIn(min = 34.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 16.sp, lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold, color = if (fill == null) ink else tagInk)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Mark(mark: ResultMark) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (mark.daily) Text("За день", Modifier.padding(vertical = 6.dp), color = muted)
        mark.values.forEach { GradeBadge(it) }
    }
}

@Composable
internal fun ScoreList(mark: ResultMark, details: List<ScoreDetail>, start: String,
                       loading: Boolean = false, retry: (() -> Unit)? = null) {
    val exact = details.filter { it.start == start && it.start != "00:00" }
    val resolved = mark.daily && exact.isNotEmpty() && details.all { it.start.isNotBlank() && it.start != "00:00" }
    val items = when {
        resolved -> exact
        details.map { it.value } == mark.values -> details
        else -> mark.values.map { ScoreDetail(it, "", "") }
    }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        if (mark.daily && !resolved) Note("Оценки за день")
        Row(horizontalArrangement = gaps) {
            Text("Оценка", Modifier.width(64.dp), color = muted, style = MaterialTheme.typography.labelLarge)
            Text("Тема", Modifier.weight(1f), color = muted, style = MaterialTheme.typography.labelLarge)
        }
        items.forEachIndexed { index, score ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gaps) {
                Box(Modifier.width(64.dp)) { GradeBadge(score.value) }
                Column(Modifier.weight(1f)) {
                    when {
                        loading -> CircularProgressIndicator(Modifier.size(20.dp)
                            .semantics { contentDescription = "Загрузка темы" }, strokeWidth = 2.dp, color = accent)
                        retry != null -> if (index == 0) {
                            Note("Не удалось загрузить тему")
                            TextButton(onClick = retry) { Text("Повторить") }
                        }
                        score.topic.isBlank() -> Note("Тема не указана")
                        else -> Text(score.topic, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (mark.daily && !resolved && score.start.isNotBlank() && score.start != "00:00") Note(score.start)
                }
            }
        }
    }
}

@Composable
private fun LessonLabels(row: ScheduleEntry, teacher: Boolean, featured: Boolean) {
    val tint = ink
    val chip = if (featured) panel.copy(.74f) else tile
    val person = if (teacher) row.group else row.teacher
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.background(chip, RoundedCornerShape(10.dp)).padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(14.dp)) {
                val r = size.minDimension / 2
                drawCircle(tint, radius = r * .88f, style = Stroke(r * .17f))
                drawLine(tint, center, center - Offset(0f, r * .5f), r * .16f, StrokeCap.Round)
                drawLine(tint, center, center + Offset(r * .4f, r * .21f), r * .16f, StrokeCap.Round)
            }
            Spacer(Modifier.width(5.dp))
            Text(row.time.substringBefore(" - "), fontSize = 13.sp, lineHeight = 17.sp, color = tint)
        }
        if (person.isNotEmpty()) {
            Row(Modifier.weight(1f, fill = false).background(chip, RoundedCornerShape(10.dp))
                .padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Person, null, Modifier.size(15.dp), tint = tint)
                Spacer(Modifier.width(4.dp))
                Text(person, fontSize = 13.sp, lineHeight = 17.sp, color = tint)
            }
        }
    }
}

@Composable
internal fun LessonDeck(rows: List<ScheduleEntry>, marks: Map<ScheduleEntry, ResultMark>,
                        teacher: Boolean, open: (ScheduleEntry) -> Unit) {
    if (rows.isEmpty()) return
    var selected by rememberSaveable { mutableStateOf(0) }
    val front = selected.coerceIn(rows.indices)
    val shape = RoundedCornerShape(26.dp)
    // Only the two following classes peek out. The complete day remains available in list view.
    Column(Modifier.fillMaxWidth().animateContentSize().padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy((-26).dp)) {
        for (depth in minOf(2, rows.lastIndex) downTo 1) {
            val index = (front + depth) % rows.size
            val row = rows[index]
            Box(Modifier.fillMaxWidth().padding(horizontal = (depth * 17).dp)
                .rotate(if (depth == 2) -3f else 2f)
                .clip(shape).background(if (depth == 2) MaterialTheme.colorScheme.surface else panel)
                .border(1.dp, rule, shape)
                .semantics { contentDescription = "Показать " + row.discipline + ", " + row.time }
                .clickable { selected = index }
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 36.dp)) {
                LessonLabels(row, teacher, false)
            }
        }
        val row = rows[front]
        val mark = marks[row]
        Box(Modifier.fillMaxWidth().clip(shape).background(lessonBrush)
            .border(1.dp, Color.White.copy(.25f), shape).clickable { open(row) }) {
            Column(Modifier.fillMaxWidth().heightIn(min = 226.dp).padding(19.dp),
                verticalArrangement = Arrangement.SpaceBetween) {
                LessonLabels(row, teacher, true)
                Text(row.discipline, Modifier.padding(top = 17.dp, bottom = 13.dp),
                    fontSize = 27.sp, lineHeight = 31.sp, letterSpacing = (-1).sp,
                    color = ink, fontWeight = FontWeight.Bold)
                val place = row.room.ifBlank { row.address }
                Column {
                    if (row.type.isNotBlank()) Text(row.type, style = MaterialTheme.typography.bodyMedium,
                        color = muted)
                    if (place.isNotBlank()) Text(place, color = ink, fontSize = 16.sp)
                }
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(row.time.replace(" - ", " – "), style = MaterialTheme.typography.labelLarge, color = ink)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        if (mark != null) DeckMarks(mark)
                    }
                    Icon(Icons.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp), tint = ink)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeckMarks(mark: ResultMark) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (mark.daily) Text("За день", Modifier.padding(vertical = 4.dp), color = ink, fontSize = 13.sp)
        mark.values.forEach { GradeBadge(it) }
    }
}

@Composable
private fun LessonTag(type: String, modifier: Modifier = Modifier) {
    val lecture = type.trim().startsWith("лекц", ignoreCase = true)
    val color = if (lecture) (if (night) Color(0xFFCAB6FF) else Color(0xFF6847B7)) else accent
    val label = when (type.lowercase().trim()) {
        "практическое занятие" -> "Практика"
        "лабораторная работа" -> "Лабораторная"
        else -> type.ifBlank { "Занятие" }
    }
    Text(label, modifier.background(color.copy(.105f), CircleShape)
        .padding(horizontal = 8.dp, vertical = 3.dp), color = color, fontSize = 12.sp,
        fontWeight = FontWeight.Medium, lineHeight = 15.sp)
}

internal fun clockMinute(value: String): Int? {
    val parts = value.trim().split(':')
    if (parts.size < 2) return null
    val hour = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
    val minute = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
    return hour * 60 + minute
}

internal fun ScheduleEntry.begin() = clockMinute(time.substringBefore(" - "))
internal fun ScheduleEntry.finish() = clockMinute(time.substringAfter(" - ", ""))
internal fun minutesLabel(minutes: Int) = listOfNotNull(
    if (minutes >= 60) "${minutes / 60} ч" else null,
    if (minutes % 60 != 0 || minutes == 0) "${minutes % 60} мин" else null).joinToString(" ")

@Composable
internal fun TimeTile(start: String, end: String) {
    Column(Modifier.widthIn(min = 52.dp).background(tile, RoundedCornerShape(14.dp))
        .padding(vertical = 9.dp, horizontal = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(start.ifBlank { "—" }, color = ink, fontSize = 14.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Bold, letterSpacing = (-.3).sp)
        if (end.isNotBlank()) Text(end, color = muted, fontSize = 12.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Lesson(row: ScheduleEntry, mark: ResultMark?, teacher: Boolean, open: () -> Unit) {
    val person = if (teacher) row.group else row.teacher
    Glass(Modifier.fillMaxWidth(), radius = 19.dp, onClick = open) {
        Row(Modifier.fillMaxWidth().padding(start = 11.dp, end = 14.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TimeTile(row.time.substringBefore(" - "), row.time.substringAfter(" - ", ""))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(row.discipline, fontSize = 16.sp, lineHeight = 20.sp,
                    letterSpacing = (-.35).sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (row.type.isNotBlank()) LessonTag(row.type, Modifier.widthIn(max = 132.dp))
                    if (row.room.isNotBlank()) Text(row.room, Modifier.padding(start = 6.dp),
                        fontSize = 12.sp, lineHeight = 16.sp, color = muted)
                }
                if (person.isNotBlank()) Text(person, style = MaterialTheme.typography.bodyMedium, color = muted)
                if (mark != null) Mark(mark)
            }
            Box(Modifier.size(23.dp).border(1.3.dp, muted.copy(.38f), CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.KeyboardArrowRight, null, Modifier.size(16.dp), tint = muted)
            }
        }
    }
}

@Composable
internal fun FeaturedLesson(row: ScheduleEntry, mark: ResultMark?, teacher: Boolean,
                            status: String, note: String, open: () -> Unit) {
    val person = if (teacher) row.group else row.teacher
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(lessonBrush)
        .clickable(onClick = open).padding(5.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(accent, CircleShape))
            Spacer(Modifier.width(7.dp))
            Text(status, Modifier.weight(1f), color = accent, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(note, color = accent, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(22.dp)).padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text(row.discipline, fontSize = 21.sp, lineHeight = 25.sp, letterSpacing = (-.55).sp,
                fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                LessonTag(row.type, Modifier.weight(1f, fill = false))
                if (row.room.isNotBlank() || row.address.isNotBlank()) {
                    Spacer(Modifier.width(12.dp))
                    Icon(Icons.Outlined.LocationOn, null, Modifier.size(17.dp), tint = muted)
                    Text(row.room.ifBlank { row.address }, Modifier.weight(1.4f, fill = false).padding(start = 4.dp),
                        style = MaterialTheme.typography.bodyMedium, color = ink)
                }
            }
            if (person.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Person, null, Modifier.size(18.dp), tint = muted)
                Text(person, Modifier.weight(1f).padding(start = 7.dp), style = MaterialTheme.typography.bodyMedium)
            }
            if (mark != null) Mark(mark)
        }
    }
}

@Composable
fun LessonDetail(row: ScheduleEntry, mark: ResultMark?, store: Timetable, dismiss: () -> Unit) {
    LessonSheet(row, mark, dismiss) {
        row to if (mark == null) emptyList() else store.details(row)
    }
}

@Composable
internal fun JournalLessonDetail(day: JournalDay, index: Int,
                                load: suspend (JournalDay, Int) -> GradeLesson, dismiss: () -> Unit) {
    val fallback = remember(day, index) {
        ScheduleEntry(date = day.key.date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")),
            dayOfWeek = "", time = "", type = "Журнал", discipline = day.title, address = "",
            room = "", teacher = "", department = "", group = "")
    }
    val mark = ResultMark(listOf(day.values[index]), false)
    LessonSheet(fallback, mark, dismiss) {
        val info = load(day, index)
        val start = info.score.start.takeUnless { it == "00:00" }.orEmpty()
        val lesson = info.lesson ?: fallback.copy(time = start)
        lesson to listOf(info.score)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LessonSheet(initial: ScheduleEntry, mark: ResultMark?, dismiss: () -> Unit,
                        load: suspend () -> Pair<ScheduleEntry, List<ScoreDetail>>) {
    var attempt by remember(initial, mark) { mutableStateOf(0) }
    var data by remember(initial, mark) { mutableStateOf(initial to emptyList<ScoreDetail>()) }
    var loading by remember(initial, mark, attempt) { mutableStateOf(mark != null) }
    var failed by remember(initial, mark, attempt) { mutableStateOf(false) }
    LaunchedEffect(initial, mark, attempt) {
        if (mark != null) {
            try { data = load() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { loading = false }
        }
    }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = state,
        containerColor = MaterialTheme.colorScheme.background, contentColor = ink, dragHandle = null, tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        scrimColor = Color(0xB2293036), windowInsets = WindowInsets.statusBars) {
        val retry: (() -> Unit)? = if (failed) ({ attempt++ }) else null
        LessonPanel(data.first, mark, data.second, loading, retry) { scope.launch { state.hide(); dismiss() } }
    }
}

@Composable
internal fun LessonPanel(row: ScheduleEntry, mark: ResultMark?, details: List<ScoreDetail>,
                         loading: Boolean = false, retry: (() -> Unit)? = null, dismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
        .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)
        .padding(top = 12.dp, bottom = 22.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CircleAction(Icons.Outlined.Close, "Закрыть", action = dismiss)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("Занятие", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            }
            Spacer(Modifier.width(46.dp))
        }
        Spacer(Modifier.height(17.dp))
        Note(row.date)
        Text(row.discipline, Modifier.padding(top = 4.dp, bottom = 16.dp), fontSize = 26.sp,
            lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.75).sp)
        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(25.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (row.time.isNotBlank()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(row.time.substringBefore(" - "), fontSize = 39.sp, lineHeight = 44.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = (-1.35).sp)
                    val end = row.time.substringAfter(" - ", "")
                    if (end.isNotBlank()) Text(" до $end", Modifier.padding(top = 9.dp),
                        fontSize = 17.sp, color = muted, fontWeight = FontWeight.SemiBold)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                LessonTag(row.type, Modifier.weight(1f, fill = false))
                val duration = (row.finish() ?: 0) - (row.begin() ?: 0)
                if (duration > 0 && row.begin() != null) {
                    Spacer(Modifier.width(10.dp))
                    Note(minutesLabel(duration))
                }
            }
            if (row.room.isNotBlank() || row.address.isNotBlank() || row.teacher.isNotBlank()) Divider(color = rule)
            if (row.room.isNotBlank() || row.address.isNotBlank()) PanelLine {
                Icon(Icons.Outlined.LocationOn, null, Modifier.size(21.dp), tint = muted)
                Column(Modifier.weight(1f)) {
                    if (row.room.isNotBlank()) Title(row.room)
                    if (row.address != row.room) Note(row.address)
                }
            }
            if (row.teacher.isNotBlank()) PanelLine {
                Icon(Icons.Outlined.Person, "Преподаватель", Modifier.size(21.dp), tint = muted)
                Text(row.teacher, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
            if (row.department.isNotBlank()) Note(row.department)
        }
        if (mark != null) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(22.dp)).padding(18.dp)) {
                ScoreList(mark, details, row.time.substringBefore(" - "), loading, retry)
            }
        }
    }
}

@Composable
private fun PanelLine(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp), content = content)
}
