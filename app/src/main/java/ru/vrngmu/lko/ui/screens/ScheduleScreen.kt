package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.*
import ru.vrngmu.lko.data.api.*
import ru.vrngmu.lko.data.parser.*

private val ru = Locale("ru")
private fun LocalDate.label(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, ru)).replaceFirstChar { it.uppercase() }
private val modes = listOf("День", "Неделя", "Месяц")

@Composable
fun ScheduleScreen(store: Timetable, home: String, logout: () -> Unit) {
    val today = LocalDate.now(ZoneId.of("Europe/Moscow"))
    var epoch by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val date = LocalDate.ofEpochDay(epoch)
    var mode by rememberSaveable { mutableStateOf("День") }
    var teacher by rememberSaveable { mutableStateOf(false) }
    var id by rememberSaveable { mutableStateOf(home) }
    var title by rememberSaveable { mutableStateOf(home) }
    val target = DirectoryItem(id, title, teacher = teacher)
    var picker by remember { mutableStateOf(false) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("Все") }
    var refresh by remember { mutableStateOf(0) }
    val monday = date.with(DayOfWeek.MONDAY)
    val month = YearMonth.from(date)
    val periods = if (mode == "Неделя") listOf(YearMonth.from(monday), YearMonth.from(monday.plusDays(6))).distinct() else listOf(month)
    var entries by remember(target, periods) { mutableStateOf<List<ScheduleEntry>>(emptyList()) }
    var marks by remember(target, periods) { mutableStateOf<Map<ScheduleEntry, ResultMark>>(emptyMap()) }
    var loading by remember(target, periods) { mutableStateOf(true) }
    var error by remember(target, periods) { mutableStateOf("") }
    var checkingMarks by remember(target, periods) { mutableStateOf(false) }
    var journalError by remember(target, periods) { mutableStateOf(false) }
    var detail by remember { mutableStateOf<ScheduleEntry?>(null) }
    var force by remember { mutableStateOf(false) }
    val own = !teacher && home.isNotBlank() && home.equals(id, true)
    LaunchedEffect(target, periods, refresh) {
        loading = true
        error = ""
        journalError = false
        val reload = force
        force = false
        try {
            if (id.isBlank()) {
                error = "Выберите группу или преподавателя"
                return@LaunchedEffect
            }
            val rows = periods.flatMap { store.page(target, it, reload) }
            entries = rows
            store.preloadAdjacent(target, periods)
            loading = false
            marks = emptyMap()
            if (own) {
                checkingMarks = true
                try {
                    val journal = periods.flatMap { store.marks(it, reload).entries }.associate { it.toPair() }
                    marks = matchMarks(rows, journal)
                } catch (e: CancellationException) { throw e }
                catch (e: SessionExpired) { throw e }
                catch (_: Exception) { journalError = true }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: SessionExpired) { logout() }
        catch (_: Exception) { error = "Не удалось получить расписание. Повторить" }
        finally { loading = false; checkingMarks = false }
    }
    val types = remember(entries) { listOf("Все") + entries.map { it.type }.filter(String::isNotBlank).distinct() }
    val days = remember(entries, query, type, filters, periods) {
        periods.flatMap { period ->
            scheduleDays(entries, "", period, if (filters && type in types) type else "Все",
                if (filters) query else "").values.flatten()
        }.groupBy { it.localDate() }
    }
    fun move(step: Long) {
        epoch = when (mode) {
            "День" -> date.plusDays(step)
            "Неделя" -> date.plusWeeks(step)
            else -> date.plusMonths(step)
        }.toEpochDay()
    }
    val list = rememberLazyListState()
    val todayRequests = LocalTodayRequests.current
    LaunchedEffect(todayRequests) {
        todayRequests.collect {
            epoch = LocalDate.now(ZoneId.of("Europe/Moscow")).toEpochDay()
            mode = "День"
            list.scrollToItem(0)
        }
    }
    val swipe = Modifier.pointerInput(mode, date) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onDragEnd = {
                if (kotlin.math.abs(distance) > 46.dp.toPx()) move(if (distance > 0) -1 else 1)
            }
        ) { change, dx -> change.consume(); distance += dx }
    }
    LaunchedEffect(epoch, mode, target) { if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0) list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = pageInsets,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { picker = true }
                    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = muted)
                    Text(title.ifBlank { "Группа или преподаватель" }, Modifier.weight(1f, fill = false),
                        maxLines = 2, overflow = TextOverflow.Ellipsis, color = accent, fontWeight = FontWeight.Medium)
                    Icon(Icons.Outlined.KeyboardArrowDown, "Выбрать расписание", tint = muted)
                }
                IconButton(onClick = { filters = !filters }) {
                    Icon(Icons.Outlined.List, "Фильтры", tint = if (filters) accent else muted)
                }
                IconButton(onClick = { force = true; refresh++ }) {
                    Icon(Icons.Outlined.Refresh, "Обновить", tint = muted)
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AnimatedVisibility(visible = filters) {
                    Column(verticalArrangement = gaps) {
                        Field(query, "Предмет, аудитория, группа", { query = it })
                        Options(types, if (type in types) type else "Все") { type = it }
                    }
                }
                LensBar(modes, modes.indexOf(mode)) { mode = modes[it] }
                Glass(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { move(-1) }) { Icon(Icons.Outlined.KeyboardArrowLeft, "Назад", tint = muted) }
                        Divider(Modifier.width(1.dp).height(24.dp), color = rule)
                        val periodText = when (mode) {
                            "Месяц" -> date.label("LLLL yyyy")
                            "Неделя" -> monday.label("d MMM") + " – " + monday.plusDays(6).label("d MMM")
                            else -> date.label("d MMMM, EEE")
                        }
                        Crossfade(periodText, Modifier.weight(1f).clickable { mode = "Месяц" }, label = "date") {
                            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                                Text(it, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        Divider(Modifier.width(1.dp).height(24.dp), color = rule)
                        IconButton(onClick = { move(1) }) { Icon(Icons.Outlined.KeyboardArrowRight, "Вперёд", tint = muted) }
                    }
                }
                Box(swipe.fillMaxWidth()) {
                    val graded = remember(marks) { marks.keys.map { it.localDate() }.toSet() }
                    CalendarGrid(date, today, mode == "Месяц", days.keys, graded,
                        counts = days.mapValues { it.value.size }) {
                        epoch = it.toEpochDay()
                        mode = "День"
                    }
                }
                Box(Modifier.fillMaxWidth().height(2.dp)) {
                    if (loading || checkingMarks) LinearProgressIndicator(Modifier.fillMaxSize())
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (mode == "День") date.label("EEEE, d MMMM") else "Занятия",
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (date != today || mode != "День") {
                        TextButton(onClick = { epoch = today.toEpochDay(); mode = "День" }) { Text("Сегодня") }
                    } else if (!loading && error.isBlank()) {
                        Text("Пар: " + days[date].orEmpty().size, color = accent,
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        if (error.isNotBlank()) item {
            InfoRow(error, icon = Icons.Outlined.Refresh) { if (id.isBlank()) picker = true else { force = true; refresh++ } }
        }
        if (journalError) item { Note("Журнал недоступен. Обновите расписание, чтобы повторить запрос.") }
        if (!loading && error.isBlank()) {
            val dates = when (mode) {
                "День" -> listOf(date)
                "Неделя" -> (0L..6L).map { monday.plusDays(it) }
                else -> (1..month.lengthOfMonth()).map { month.atDay(it) }
            }.filter { !days[it].isNullOrEmpty() }
            if (dates.isEmpty()) item {
                InfoRow(if (filters) "По этим фильтрам занятий нет" else "Занятий нет",
                    if (mode == "День") "Смотреть неделю" else "Следующий период", Icons.Outlined.DateRange) {
                    if (mode == "День") mode = "Неделя" else move(1)
                }
            }
            dates.forEach { day ->
                if (mode != "День") item { Title(day.label("EEEE, d MMMM"), Modifier.padding(top = 12.dp)) }
                items(days[day].orEmpty()) { row ->
                    Box(swipe) {
                        Lesson(row, marks[row], teacher) { detail = row }
                    }
                }
            }
        }
    }
    if (picker) Directory(store, home, teacher, { picker = false }, logout) {
        id = it.id
        title = it.title
        teacher = it.teacher
        filters = false
        type = "Все"
        query = ""
        picker = false
    }
    detail?.let { row -> LessonDetail(row, marks[row], store) { detail = null } }
}

@Composable
internal fun CalendarGrid(date: LocalDate, today: LocalDate, full: Boolean, busy: Set<LocalDate?>,
                         graded: Set<LocalDate?>, counts: Map<LocalDate?, Int> = emptyMap(),
                         choose: (LocalDate) -> Unit) {
    val start = (if (full) date.withDayOfMonth(1) else date).with(DayOfWeek.MONDAY)
    val weeks = if (full) (date.lengthOfMonth() + date.withDayOfMonth(1).dayOfWeek.value + 5) / 7 else 1
    Column(Modifier.fillMaxWidth().animateContentSize(spring(.88f, 420f))) {
        Row(Modifier.padding(bottom = 4.dp)) {
            listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс").forEach {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(it, color = muted, fontSize = 12.sp) }
            }
        }
        repeat(weeks) { week ->
            val first = start.plusDays(week * 7L)
            val index = (date.toEpochDay() - first.toEpochDay()).toInt().takeIf { it in 0..6 } ?: -1
            key(first) {
                SlideTrack(7, index, Modifier.fillMaxWidth(), select = { choose(first.plusDays(it.toLong())) }) { i, selected ->
                    val d = first.plusDays(i.toLong())
                    val outside = full && d.month != date.month
                    val marked = d in graded
                    val count = counts[d] ?: if (d in busy) 1 else 0
                    val shape = RoundedCornerShape(5.dp)
                    val tile = when {
                        selected -> Modifier.background(selectionBrush)
                        d == today -> Modifier.background(panel).border(1.dp, accent, shape)
                        outside -> Modifier.background(MaterialTheme.colorScheme.surface)
                        else -> Modifier.background(panel)
                    }
                    val color = when {
                        selected -> MaterialTheme.colorScheme.onPrimary
                        outside -> muted
                        else -> accent
                    }
                    Column(Modifier.fillMaxWidth().padding(2.dp).clip(shape).then(tile)
                        .semantics {
                            stateDescription = d.label("d MMMM") +
                                (if (count > 0) ", занятий: $count" else "") +
                                (if (marked) ", есть оценка" else "")
                        }
                        .heightIn(min = 46.dp).padding(horizontal = 5.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.SpaceBetween) {
                        Text(d.dayOfMonth.toString(), color = color, fontSize = 14.sp, lineHeight = 17.sp,
                            fontWeight = if (selected || d == today) FontWeight.Bold else FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            repeat(count.coerceIn(if (marked) 1 else 0, 3)) { j ->
                                val dot = when {
                                    marked && j == 0 -> if (selected) Color(0xFF19532E) else scoreColor
                                    selected -> color
                                    else -> ink.copy(.8f)
                                }
                                Box(Modifier.size(5.dp).background(dot, RoundedCornerShape(1.dp)))
                            }
                        }
                    }
                }
            }
        }
    }
}
