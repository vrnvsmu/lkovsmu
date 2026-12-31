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
        Row(Modifier.padding(horizontal = if (items.size > 1) 12.dp else 0.dp), horizontalArrangement = gaps) {
            Text("Оценка", Modifier.width(64.dp), color = muted, style = MaterialTheme.typography.labelLarge)
            Text("Тема", Modifier.weight(1f), color = muted, style = MaterialTheme.typography.labelLarge)
        }
        items.forEachIndexed { index, score ->
            val block = if (items.size > 1) Modifier.background(tile, RoundedCornerShape(15.dp))
                .padding(horizontal = 12.dp, vertical = 13.dp) else Modifier
            Row(Modifier.fillMaxWidth().then(block), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gaps) {
                Box(Modifier.width(64.dp)) { GradeBadge(score.value) }
                Column(Modifier.weight(1f)) {
                    when {
                        loading -> CircularProgressIndicator(Modifier.size(20.dp)
                            .semantics { if (index == 0) contentDescription = "Загрузка темы" }, strokeWidth = 2.dp, color = accent)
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
private fun LessonTag(type: String, modifier: Modifier = Modifier) {
    val lecture = type.trim().startsWith("лекц", ignoreCase = true)
    val color = if (lecture) (if (night) Color(0xFFCAB6FF) else Color(0xFF6847B7)) else accent
    val label = when (type.lowercase().trim()) {
        "практическое занятие", "практические занятия" -> "Практика"
        "лекции" -> "Лекция"
        "лабораторная работа", "лабораторные работы" -> "Лабораторная"
        else -> type.ifBlank { "Занятие" }
    }
    Text(label, modifier.background(color.copy(.105f), CircleShape)
        .padding(horizontal = 8.dp, vertical = 3.dp), color = color, fontSize = 12.sp,
        fontWeight = FontWeight.Medium, lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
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
internal fun Lesson(row: ScheduleEntry, mark: ResultMark?, teacher: Boolean,
                    remind: () -> Unit, modifier: Modifier = Modifier, open: () -> Unit) {
    val person = if (teacher) row.group else row.teacher
    Glass(modifier.fillMaxWidth(), radius = 19.dp, onClick = open) {
        Row(Modifier.align(Alignment.CenterStart).fillMaxWidth().padding(start = 11.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                TimeTile(row.time.substringBefore(" - "), row.time.substringAfter(" - ", ""))
                ReminderBell(row, remind)
            }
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
                            status: String, note: String, remind: () -> Unit, open: () -> Unit) {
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(row.discipline, Modifier.weight(1f), fontSize = 21.sp, lineHeight = 25.sp,
                    letterSpacing = (-.55).sp, fontWeight = FontWeight.Bold)
                ReminderBell(row, remind)
            }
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
                                load: suspend (JournalDay, Int) -> GradeLesson,
                                resolve: (List<String>) -> Unit, dismiss: () -> Unit) {
    val indices = day.groupFor(index)
    val fallback = remember(day, index) {
        ScheduleEntry(date = day.key.date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")),
            dayOfWeek = "", time = day.starts.getOrNull(index).orEmpty().takeUnless { it == "00:00" }.orEmpty(),
            type = "Журнал", discipline = day.title, address = "", room = "",
            teacher = day.teachers.getOrNull(index).orEmpty(), department = "", group = "")
    }
    val mark = ResultMark(indices.map { day.values[it] }, false)
    LessonSheet(fallback, mark, dismiss, journal = true) {
        val info = load(day, index)
        // One portal response contains every score on this subject/date, including
        // repeated marks. Preserve the journal order, never group by numerical value.
        val scores = info.dayScores.ifEmpty {
            day.values.indices.map { i ->
                when {
                    i == index -> info.score
                    i in indices -> load(day, i).score
                    else -> ScoreDetail(day.values[i], "", day.starts.getOrNull(i).orEmpty())
                }
            }
        }
        val times = scores.mapIndexed { i, score ->
            score.start.takeUnless { it.isBlank() || it == "00:00" } ?: day.starts.getOrNull(i).orEmpty()
        }
        val sameLesson = day.copy(starts = times).groupFor(index).map { scores[it] }
        resolve(times)
        val start = times[index].takeUnless { it == "00:00" }.orEmpty()
        val lesson = info.lesson ?: fallback.copy(time = start)
        val teacher = sameLesson.map { it.teacher }.filter(String::isNotBlank).distinct().joinToString(", ")
        lesson.copy(teacher = teacher.ifBlank { fallback.teacher }.ifBlank { lesson.teacher }) to sameLesson
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LessonSheet(initial: ScheduleEntry, mark: ResultMark?, dismiss: () -> Unit, journal: Boolean = false,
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
    AcademicSheet(dismiss) { close ->
        val retry: (() -> Unit)? = if (failed) ({ attempt++ }) else null
        val shown = if (journal && data.second.isNotEmpty()) ResultMark(data.second.map { it.value }, false) else mark
        LessonPanel(data.first, shown, data.second, loading, retry, close)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AcademicSheet(dismiss: () -> Unit, body: @Composable (() -> Unit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = state,
        containerColor = MaterialTheme.colorScheme.background, contentColor = ink, dragHandle = null, tonalElevation = 0.dp,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        scrimColor = Color(0xB2293036), windowInsets = WindowInsets.statusBars) {
        body { scope.launch { state.hide(); dismiss() } }
    }
}

@Composable
internal fun LessonPanel(row: ScheduleEntry, mark: ResultMark?, details: List<ScoreDetail>,
                         loading: Boolean = false, retry: (() -> Unit)? = null, dismiss: () -> Unit) {
    AcademicPanel("Занятие", row.date, row.discipline, dismiss, footer = {
        if (mark != null) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(22.dp)).padding(18.dp)) {
                ScoreList(mark, details, row.time.substringBefore(" - "), loading, retry)
            }
        }
    }) {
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
}

@Composable
internal fun AcademicPanel(heading: String, date: String, discipline: String, dismiss: () -> Unit,
                           footer: @Composable () -> Unit = {}, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
        .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)
        .padding(top = 12.dp, bottom = 22.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CircleAction(Icons.Outlined.Close, "Закрыть", action = dismiss)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(heading, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            }
            Spacer(Modifier.width(46.dp))
        }
        Spacer(Modifier.height(17.dp))
        if (date.isNotBlank()) Note(date)
        Text(discipline, Modifier.padding(top = 4.dp, bottom = 16.dp), fontSize = 26.sp,
            lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.75).sp)
        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(25.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            body()
        }
        footer()
    }
}

@Composable
internal fun PanelLine(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp), content = content)
}
