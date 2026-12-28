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
    var stacked by rememberSaveable { mutableStateOf(true) }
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
    // Dispose the previous lazy layout when switching between month, list and deck.
    // The scroll state lives outside this group and is still restored across tab changes.
    key(mode, stacked) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = pageInsets,
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable {
                            mode = if (mode == "Месяц") "День" else "Месяц"
                        }, verticalAlignment = Alignment.CenterVertically) {
                            val caption = if (date.year == today.year) date.label("LLLL") else date.label("LLLL yyyy")
                            Text(caption, Modifier.weight(1f, fill = false), fontSize = 19.sp,
                                fontWeight = FontWeight.Normal, letterSpacing = (-.3).sp)
                            Icon(if (mode == "Месяц") Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                                "Открыть или свернуть месяц", tint = muted)
                        }
                        if (date != today || mode != "День") {
                            TextButton(onClick = { epoch = today.toEpochDay(); mode = "День" }) { Text("Сегодня") }
                        }
                        IconButton(onClick = { move(-1) }) { Icon(Icons.Outlined.KeyboardArrowLeft, "Назад", tint = muted) }
                        IconButton(onClick = { move(1) }) { Icon(Icons.Outlined.KeyboardArrowRight, "Вперёд", tint = muted) }
                    }
                    Spacer(Modifier.height(9.dp))
                    Box(swipe.fillMaxWidth()) {
                        val graded = remember(marks) { marks.keys.map { it.localDate() }.toSet() }
                        CalendarGrid(date, today, mode == "Месяц", days.keys, graded) {
                            epoch = it.toEpochDay()
                            mode = "День"
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    LensBar(modes, modes.indexOf(mode)) { mode = modes[it] }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clip(CircleShape).clickable { picker = true }
                            .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), tint = muted)
                            Text(title.ifBlank { "Группа или преподаватель" }, Modifier.weight(1f, fill = false),
                                maxLines = 2, overflow = TextOverflow.Ellipsis, color = muted,
                                style = MaterialTheme.typography.bodyMedium)
                            Icon(Icons.Outlined.KeyboardArrowDown, "Выбрать расписание", Modifier.size(18.dp), tint = muted)
                        }
                        IconButton(onClick = { filters = !filters }) {
                            Icon(Icons.Outlined.List, "Фильтры", Modifier.size(22.dp), tint = if (filters) accent else muted)
                        }
                        IconButton(onClick = { force = true; refresh++ }) {
                            Icon(Icons.Outlined.Refresh, "Обновить", Modifier.size(20.dp), tint = muted)
                        }
                    }
                    AnimatedVisibility(visible = filters) {
                        Column(verticalArrangement = gaps) {
                            Field(query, "Предмет, аудитория, группа", { query = it })
                            Options(types, if (type in types) type else "Все") { type = it }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(2.dp)) {
                        if (loading || checkingMarks) LinearProgressIndicator(Modifier.fillMaxSize())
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
                    val lessons = days[day].orEmpty()
                    if (mode != "День") item {
                        Text(day.label("EEEE, d MMMM"), Modifier.padding(top = 12.dp), color = accent,
                            style = MaterialTheme.typography.titleMedium)
                    }
                    if (mode == "День" && stacked) {
                        item {
                            Box(swipe.fillMaxWidth()) {
                                key(day, target, type, query, filters) {
                                    LessonDeck(lessons, marks, teacher) { detail = it }
                                }
                            }
                        }
                    } else {
                        if (mode == "День") item {
                            TextButton(onClick = { stacked = true }) { Text("Свернуть в стопку") }
                        }
                        items(lessons) { row ->
                            Box(swipe) {
                                Lesson(row, marks[row], teacher) { detail = row }
                            }
                        }
                    }
                    if (mode == "День" && stacked && lessons.size > 1) item {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextButton(onClick = { stacked = false }) {
                                Text("Все занятия · " + lessons.size, color = muted)
                                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp), tint = muted)
                            }
                        }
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
                         graded: Set<LocalDate?>,
                         choose: (LocalDate) -> Unit) {
    val start = (if (full) date.withDayOfMonth(1) else date).with(DayOfWeek.MONDAY)
    val weeks = if (full) (date.lengthOfMonth() + date.withDayOfMonth(1).dayOfWeek.value + 5) / 7 else 1
    Column(Modifier.fillMaxWidth().animateContentSize(spring(.88f, 420f))) {
        Row {
            listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс").forEachIndexed { index, label ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(label, color = if (!full && date.dayOfWeek.value == index + 1) accent else muted, fontSize = 12.sp) }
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
                    val color = when {
                        selected -> accent
                        outside -> muted.copy(.6f)
                        else -> ink
                    }
                    Column(Modifier.fillMaxWidth().semantics {
                        stateDescription = d.label("d MMMM") + (if (d in busy) ", есть занятия" else "") +
                            (if (marked) ", есть оценка" else "")
                    }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(d.dayOfMonth.toString(), color = color, fontSize = 19.sp, lineHeight = 24.sp,
                            fontWeight = if (selected || d == today) FontWeight.SemiBold else FontWeight.Light)
                        Spacer(Modifier.height(6.dp))
                        Box(Modifier.size(6.dp).background(when {
                            marked -> scoreColor
                            selected -> accent
                            d in busy -> ink
                            else -> Color.Transparent
                        }, CircleShape))
                    }
                }
            }
        }
    }
}
