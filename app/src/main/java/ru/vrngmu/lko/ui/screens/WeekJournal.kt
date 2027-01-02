@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.vrngmu.lko.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import ru.vrngmu.lko.data.api.*
import ru.vrngmu.lko.data.parser.WeekLesson
import ru.vrngmu.lko.ui.theme.*

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale("ru"))
private val fullDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale("ru"))

@Composable
internal fun WeekJournal(load: suspend (LocalDate) -> List<WeekSubject>,
                         loadDetails: suspend (JournalDay) -> List<WeekLesson>) {
    val context = LocalContext.current
    val today = LocalDate.now(ZoneId.of("Europe/Moscow"))
    var anchor by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val selected = LocalDate.ofEpochDay(anchor)
    val monday = selected.with(DayOfWeek.MONDAY)
    var focus by rememberSaveable(monday.toEpochDay()) { mutableStateOf<Int?>(null) }
    val sunday = monday.plusDays(6)
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var request by remember { mutableStateOf(0) }
    var rows by remember(monday, request) { mutableStateOf<List<WeekSubject>?>(null) }
    var failed by remember(monday, request) { mutableStateOf(false) }
    val fetch by rememberUpdatedState(load)
    LaunchedEffect(monday, request) {
        try {
            val result = fetch(monday)
            rows = if (result.isEmpty()) { delay(300); fetch(monday) } else result
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    var summary by rememberSaveable { mutableStateOf(false) }
    var selectedDay by remember { mutableStateOf<JournalDay?>(null) }
    selectedDay?.let { day -> WeekDetails(day, loadDetails) { selectedDay = null } }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 5.dp)) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxWidth < 560.dp * scale
        val short = maxHeight < 320.dp * scale
        val toolbar: @Composable () -> Unit = {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Row(Modifier.fillMaxWidth(if (compact) 1f else .51f), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ anchor -= 7L }) { Icon(Icons.Outlined.KeyboardArrowLeft, "Предыдущая неделя") }
                    val start = monday.format(if (monday.year == sunday.year) shortDate else fullDate)
                    TextButton(onClick = {
                        DatePickerDialog(context, { _, y, m, d -> focus = null; anchor = LocalDate.of(y, m + 1, d).toEpochDay() },
                            selected.year, selected.monthValue - 1, selected.dayOfMonth).show()
                    }, modifier = Modifier.weight(1f)) {
                        Text("$start – ${sunday.format(fullDate)}", Modifier.weight(1f, fill = false),
                            color = ink, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.Outlined.KeyboardArrowDown, "Выбрать дату", tint = ink)
                    }
                    IconButton({ anchor += 7L }) { Icon(Icons.Outlined.KeyboardArrowRight, "Следующая неделя") }
                }
                TextButton({ focus = null; anchor = today.toEpochDay() }) { Text("Сегодня", color = ink) }
                TextButton({ summary = !summary }, Modifier.semantics { this.selected = summary },
                    colors = ButtonDefaults.textButtonColors(containerColor = if (summary) panel else Color.Transparent)) {
                    Text("Сводка", color = ink)
                }
                IconButton({ search = !search; if (!search) query = "" }) {
                    Icon(if (search) Icons.Outlined.Close else Icons.Outlined.Search, "Поиск по предметам")
                }
                IconButton({ request++ }) { Icon(Icons.Outlined.Refresh, "Обновить неделю") }
            }
            if (search) {
                Field(query, "Название предмета", { query = it })
                Spacer(Modifier.height(8.dp))
            }
        }
        val visible = rows.orEmpty().filter { it.title.contains(query.trim(), true) }
        val dates = List(7) { monday.plusDays(it.toLong()) }
        val focused = focus?.let { dates[it] }
        val displayed = if (focused == null) visible else visible.filter { focused in it.cells }
        val missed = remember(rows) { rows.orEmpty().missedDays() }
        val header: @Composable () -> Unit = {
            WeekLine(dates, today, null, compact, summary, missed, focused, { index ->
                focus = if (focus == index) null else index
            }) {}
            if (focused != null) TextButton({ focus = null }, Modifier.fillMaxWidth()) {
                Text("${focused.format(fullDate)}  ·  Вся неделя", color = ink)
            }
        }
        Column {
            if (!short) toolbar()
            val ready = !failed && visible.isNotEmpty()
            val grid = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(panel)
            Column(if (ready && !short) grid.weight(1f) else Modifier.fillMaxWidth()) {
                if (ready && !short) header()
                val list = androidx.compose.foundation.lazy.rememberLazyListState()
                LaunchedEffect(monday, query, summary, focus) { list.scrollToItem(0) }
                LazyColumn(Modifier.weight(1f), state = list) {
                    if (short) item { Column { toolbar() } }
                    when {
                        failed -> item { InfoRow("Не удалось загрузить неделю", "Повторить", Icons.Outlined.Refresh) { request++ } }
                        rows == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        !ready -> item { InfoRow(if (query.isBlank()) "На этой неделе занятий нет" else "Предмет не найден") }
                        else -> {
                            if (short) item { header() }
                            if (displayed.isEmpty()) item { InfoRow("На этот день занятий не найдено") }
                            items(displayed) { subject ->
                                Divider(color = rule)
                                if (focused != null) {
                                    val day = subject.cells.getValue(focused)
                                    Column(Modifier.fillMaxWidth().background(panel)
                                        .clickable(onClickLabel = "Открыть занятие") { selectedDay = day }
                                        .padding(14.dp)) {
                                        Text(subject.title, color = ink, fontWeight = FontWeight.SemiBold)
                                        if (day.values.isEmpty()) Note("Без оценки")
                                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            day.values.forEach { Text(it, color = weekInk(it), fontWeight = FontWeight.Bold) }
                                        }
                                        if (summary) Note(subject.summary.joinToString(" · "))
                                    }
                                } else WeekLine(dates, today, subject, compact, summary) { selectedDay = it }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekLine(dates: List<LocalDate>, today: LocalDate, row: WeekSubject?, compact: Boolean,
                     summary: Boolean, missed: Set<LocalDate> = emptySet(), focused: LocalDate? = null,
                     pick: (Int) -> Unit = {}, open: (JournalDay) -> Unit) {
    val subject: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(row?.title ?: "Дисциплина", color = if (row == null) muted else ink,
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            if (row != null && summary) Text(row.summary.joinToString("  ·  ").ifBlank { "Сводка недоступна" },
                Modifier.padding(top = 4.dp), color = muted, style = MaterialTheme.typography.labelMedium)
        }
    }
    val line = rule
    val filled = ink.copy(.065f)
    val red = if (night) Color(0xFFFF999B) else Color(0xFFBD2033)
    Column(Modifier.fillMaxWidth().background(panel)) {
        if (row != null && compact) subject(Modifier.fillMaxWidth())
        Box {
            // Let the tallest subject or group of marks size the row. The second layer
            // covers that entire height, including whitespace around a short grade.
            Row(Modifier.fillMaxWidth().drawBehind {
                val column = size.width / (if (compact) 7f else 10f)
                dates.forEachIndexed { index, date ->
                    val x = column * (index + (if (compact) 0 else 3))
                    val day = row?.cells?.get(date)
                    if (day != null) drawRect(if ("Н" in day.values) red.copy(.12f) else filled,
                        Offset(x, 0f), Size(column, size.height))
                    if (x > 0) drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                }
            }, verticalAlignment = Alignment.CenterVertically) {
                if (!compact) subject(Modifier.weight(3f))
                dates.forEachIndexed { index, date ->
                    val day = row?.cells?.get(date)
                    Box(Modifier.weight(1f).heightIn(min = if (compact) 46.dp else 56.dp)
                        .padding(horizontal = 1.dp, vertical = 5.dp), contentAlignment = Alignment.Center) {
                        if (row == null) Column(Modifier.fillMaxWidth().heightIn(min = 46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (date == focused) ink.copy(.12f) else Color.Transparent)
                            .semantics { selected = date == focused
                                contentDescription = date.format(fullDate) + if (date in missed) ", пропуск" else ""
                            }.clickable(role = Role.Button, onClickLabel = "Показать занятия за день") { pick(index) },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")[index], color = muted,
                                style = MaterialTheme.typography.labelMedium)
                            Text(date.dayOfMonth.toString(), fontWeight = FontWeight.Bold, color = ink,
                                textDecoration = if (date == today && date !in missed) androidx.compose.ui.text.style.TextDecoration.Underline else null)
                            if (date in missed) Spacer(Modifier.width(18.dp).height(3.dp)
                                .background(red, RoundedCornerShape(2.dp)))
                        } else if (day != null) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                day.values.forEach { value ->
                                    Text(value, fontWeight = FontWeight.Bold, softWrap = false,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = weekInk(value))
                                }
                            }
                        }
                    }
                }
            }
            if (row != null) Row(Modifier.matchParentSize()) {
                if (!compact) Spacer(Modifier.weight(3f))
                dates.forEach { date ->
                    val day = row.cells[date]
                    if (day == null) Spacer(Modifier.weight(1f)) else {
                        val label = day.values.joinToString(", ") { if (it == "Н") "пропуск" else "оценка $it" }
                        Box(Modifier.weight(1f).fillMaxHeight().semantics {
                            contentDescription = "${row.title}, ${date.format(fullDate)}, ${label.ifEmpty { "без оценки" }}"
                        }.clickable(role = Role.Button, onClickLabel = "Открыть занятие") { open(day) })
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekDetails(day: JournalDay, load: suspend (JournalDay) -> List<WeekLesson>, dismiss: () -> Unit) {
    var retry by remember { mutableStateOf(0) }
    var records by remember(retry) { mutableStateOf<List<WeekLesson>?>(null) }
    LaunchedEffect(day, retry) {
        try { records = load(day) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { records = emptyList() }
    }
    AcademicSheet(dismiss) { close ->
        AcademicPanel("Занятие", day.key.date.format(fullDate), day.title, close) {
            val result = records
            if (result.isNullOrEmpty()) {
                if (day.values.isNotEmpty()) Text(day.values.joinToString("  "), fontWeight = FontWeight.Bold)
                if (result == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else InfoRow("Данные занятия недоступны", "Повторить", Icons.Outlined.Refresh) { retry++ }
            } else result.forEachIndexed { index, entry ->
                if (index > 0) Divider(color = rule)
                val missing = "Н" in entry.marks
                val value = entry.marks.joinToString("  ").ifBlank { "Без оценки" }
                Text(listOf(entry.start, value, entry.attendance).filter { it.isNotBlank() }.joinToString(" · "),
                    color = if (missing) (if (night) Color(0xFFFF999B) else Color(0xFFBD2033)) else ink,
                    fontWeight = FontWeight.SemiBold)
                Text(entry.topic.ifBlank { "Тема не указана" }, style = MaterialTheme.typography.titleMedium)
                if (entry.location.isNotBlank()) Note(entry.location)
                if (entry.teacher.isNotBlank()) PanelLine { Icon(Icons.Outlined.Person, "Преподаватель"); Text(entry.teacher) }
                if (entry.homework.isNotBlank()) Text("Задание · ${entry.homework}")
                if (entry.rating.isNotBlank()) Note("Рейтинг по дисциплине · ${entry.rating}")
            }
        }
    }
}

@Composable
private fun weekInk(value: String): Color = when (value.trim()) {
    "5", "10" -> if (night) Color(0xFF76E0B0) else Color(0xFF006241)
    "4", "8" -> if (night) Color(0xFF8ECDFF) else Color(0xFF0056A6)
    "3", "6" -> if (night) Color(0xFFFFCB67) else Color(0xFF915600)
    "Н", "2", "1" -> if (night) Color(0xFFFF999B) else Color(0xFFB41126)
    else -> ink
}
