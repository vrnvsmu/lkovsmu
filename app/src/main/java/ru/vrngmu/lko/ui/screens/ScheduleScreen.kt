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
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.selection.selectable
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
private val modeLabels = listOf("1д", "7д", "30д")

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
    var stacked by rememberSaveable { mutableStateOf(false) }
    var monthDay by rememberSaveable { mutableStateOf(false) }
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
    val selectedType = type.takeIf { it in types } ?: "Все"
    val days = remember(entries, query, selectedType, periods) {
        periods.flatMap { period ->
            scheduleDays(entries, "", period, selectedType, query).values.flatten()
        }.groupBy { it.localDate() }
    }
    val revision by store.cacheRevision.collectAsState()
    val counts = remember(days, revision, target, mode, monday, month, selectedType, query) {
        val total = days.mapValues { it.value.size }.toMutableMap()
        if (mode == "День") {
            val other = listOf(YearMonth.from(monday), YearMonth.from(monday.plusDays(6))).firstOrNull { it != month }
            if (other != null) {
                val adjacent = scheduleDays(store.cached(target, other), "", other, selectedType, query)
                total.putAll(adjacent.values.flatten().groupingBy { it.localDate() }.eachCount())
            }
        }
        total
    }
    var compactMode by rememberSaveable { mutableStateOf("День") }
    fun setMode(value: String) {
        if (value == "Месяц" && mode != "Месяц") compactMode = mode
        monthDay = false
        mode = value
    }
    fun move(step: Long) {
        monthDay = false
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
            setMode("День")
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
    key(mode, stacked, monthDay) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)) {
            item {
                Column {
                    Row(Modifier.fillMaxWidth().background(headerInk, RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                        .padding(start = 4.dp, end = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { move(-1) }) { Icon(Icons.Outlined.KeyboardArrowLeft, "Назад", tint = Color.White) }
                        val full = mode == "Месяц"
                        val action = if (full) "Свернуть календарь" else "Развернуть календарь"
                        Row(Modifier.weight(1f).heightIn(min = 48.dp)
                            .clickable(role = Role.Button, onClickLabel = action) {
                                setMode(when {
                                    !full -> "Месяц"
                                    monthDay -> "День"
                                    else -> compactMode
                                })
                            }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            Text(date.label("LLLL yyyy"), Modifier.weight(1f, fill = false),
                                fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Color.White,
                                lineHeight = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            Icon(if (full) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                                action, Modifier.size(19.dp), tint = mint)
                        }
                        IconButton(onClick = { move(1) }) { Icon(Icons.Outlined.KeyboardArrowRight, "Вперёд", tint = Color.White) }
                        ScheduleModes(mode) { setMode(it) }
                    }
                    if (!own && title.isNotBlank()) {
                        Row(Modifier.fillMaxWidth().clickable { picker = true }.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            Icon(Icons.Outlined.KeyboardArrowDown, null, tint = muted)
                        }
                    }
                    Box(swipe.fillMaxWidth().padding(horizontal = 11.dp).padding(top = 11.dp)) {
                        val graded = remember(marks) { marks.keys.map { it.localDate() }.toSet() }
                        CalendarGrid(date, today, mode == "Месяц", counts.keys, graded, counts) { picked ->
                            epoch = picked.toEpochDay()
                            if (mode == "Месяц") monthDay = true else setMode("День")
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 9.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Field(query, "Поиск по расписанию", { query = it })
                        }
                        IconButton(onClick = { picker = true }) {
                            Icon(Icons.Outlined.AccountBox, "Группа или преподаватель", tint = if (own) muted else accent)
                        }
                        IconButton(onClick = { force = true; refresh++ }) {
                            Icon(Icons.Outlined.Refresh, "Обновить", tint = muted)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 6.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Options(types, selectedType) { type = it } }
                        if (mode == "День") {
                            IconButton(onClick = { stacked = !stacked }) {
                                if (stacked) Icon(Icons.Outlined.List, "Показать списком", tint = accent)
                                else Icon(Icons.Outlined.DateRange, "Свернуть в стопку", tint = muted)
                            }
                        } else Spacer(Modifier.width(8.dp))
                    }
                    if (mode != "День" || date != today) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (mode == "Месяц" && monthDay) {
                                TextButton(onClick = { monthDay = false }) { Text("Весь месяц") }
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = {
                                epoch = today.toEpochDay()
                                if (mode == "Месяц") monthDay = true else setMode("День")
                            }) { Text("Сегодня") }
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
                    else -> if (monthDay) listOf(date) else (1..month.lengthOfMonth()).map { month.atDay(it) }
                }.filter { !days[it].isNullOrEmpty() }
                if (dates.isEmpty()) item {
                    val filtered = selectedType != "Все" || query.isNotBlank()
                    val single = mode == "Месяц" && monthDay
                    Box(Modifier.padding(horizontal = 14.dp)) {
                        val message = when {
                            filtered -> "По этим фильтрам занятий нет"
                            single -> date.label("d MMMM") + " · занятий нет"
                            else -> "Занятий нет"
                        }
                        if (single) InfoRow(message, icon = Icons.Outlined.DateRange)
                        else InfoRow(message, if (mode == "День") "Смотреть неделю" else "Следующий период",
                            Icons.Outlined.DateRange) {
                            if (mode == "День") setMode("Неделя") else move(1)
                        }
                    }
                }
                dates.forEach { day ->
                    val lessons = days[day].orEmpty()
                    if (mode != "День") item {
                        Text(day.label("EEEE, d MMMM"), Modifier.padding(start = 19.dp, top = 12.dp), color = accent,
                            style = MaterialTheme.typography.titleMedium)
                    }
                    if (mode == "День" && stacked) {
                        item {
                            Box(swipe.fillMaxWidth().padding(horizontal = 15.dp)) {
                                key(day, target, type, query) {
                                    LessonDeck(lessons, marks, teacher) { detail = it }
                                }
                            }
                        }
                    } else {
                        items(lessons) { row ->
                            Box(swipe.padding(horizontal = 14.dp)) {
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
        monthDay = false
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
    val month = YearMonth.from(date)
    val start = (if (full) month.atDay(1) else date).with(DayOfWeek.MONDAY)
    val offset = if (full) month.atDay(1).dayOfWeek.value - 1 else 0
    val length = if (full) month.lengthOfMonth() else 7
    val weeks = (offset + length + 6) / 7
    Column(Modifier.fillMaxWidth().animateContentSize(spring(.88f, 420f))) {
        Row(Modifier.padding(bottom = 3.dp)) {
            listOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС").forEach { label ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(label, color = muted, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        repeat(weeks) { week ->
            val first = start.plusDays(week * 7L)
            val index = (date.toEpochDay() - first.toEpochDay()).toInt().takeIf { it in 0..6 } ?: -1
            val valid = maxOf(0, offset - week * 7) until minOf(7, offset + length - week * 7)
            key(first) {
                SlideTrack(7, index, Modifier.fillMaxWidth(), valid = valid,
                    select = { choose(first.plusDays(it.toLong())) }) { i, selected ->
                    val d = first.plusDays(i.toLong())
                    val marked = d in graded
                    val count = counts[d] ?: if (d in busy) 1 else 0
                    val tile = if (night) Color(0xFF1E2024) else Color(0xFFEBEEF3)
                    val shape = RoundedCornerShape(12.dp)
                    Box(Modifier.fillMaxWidth().padding(2.dp).heightIn(min = if (full) 44.dp else 51.dp)
                        .background(if (selected) mint else tile, shape)
                        .then(if (!selected && d == today) Modifier.border(1.dp, accent, shape) else Modifier)
                        .semantics {
                            stateDescription = d.label("d MMMM") + ", занятий: $count" +
                                (if (marked) ", есть оценка" else "")
                        }, contentAlignment = Alignment.Center) {
                        Text(d.dayOfMonth.toString(), Modifier.padding(top = 6.dp, bottom = 3.dp),
                            color = if (selected) headerInk else ink, fontSize = 16.sp, lineHeight = 20.sp,
                            fontWeight = if (selected || d == today) FontWeight.Bold else FontWeight.Medium)
                        if (count > 0) {
                            Text(count.toString(), Modifier.align(Alignment.TopEnd).clearAndSetSemantics {}
                                .padding(end = 4.dp, top = 1.dp),
                                color = if (selected) Color(0xFF204637) else accent, fontSize = 10.sp,
                                lineHeight = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (marked) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
                            .size(12.dp, 2.dp).background(if (selected) headerInk else scoreColor, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleModes(mode: String, onMode: (String) -> Unit) {
    val index = modes.indexOf(mode)
    val choose by rememberUpdatedState(onMode)
    var drag by remember { mutableStateOf<Int?>(null) }
    Row(Modifier.clip(CircleShape).background(Color(0xFF2D2E31)).padding(3.dp)
        .pointerInput(Unit) {
            fun pick(x: Float) = (x * modes.size / size.width).toInt().coerceIn(modes.indices)
            detectHorizontalDragGestures(onDragStart = { drag = pick(it.x) },
                onDragEnd = { drag?.let { choose(modes[it]) }; drag = null },
                onDragCancel = { drag = null }) { change, _ -> change.consume(); drag = pick(change.position.x) }
        }) {
        modes.forEachIndexed { i, label ->
            val selected = (drag ?: index) == i
            val tint = if (selected) headerInk else Color(0xFFD4D5D8)
            Box(Modifier.widthIn(min = 43.dp).heightIn(min = 39.dp).clip(CircleShape)
                .background(if (selected) Color.White else Color.Transparent)
                .selectable(selected, role = Role.Tab) { onMode(label) }
                .semantics { contentDescription = label }.padding(horizontal = 6.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center) {
                Text(modeLabels[i], color = tint, fontSize = 14.sp, lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
