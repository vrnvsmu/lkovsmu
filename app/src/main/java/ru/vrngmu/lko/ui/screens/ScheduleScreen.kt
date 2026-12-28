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
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.text.AnnotatedString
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
    var stacked by rememberSaveable { mutableStateOf(false) }
    var tools by remember { mutableStateOf(false) }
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
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)) {
            item {
                Column {
                    Row(Modifier.fillMaxWidth().background(headerInk, RoundedCornerShape(bottomStart = 9.dp, bottomEnd = 9.dp))
                        .padding(start = 19.dp, end = 5.dp, top = 7.dp, bottom = 13.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { picker = true }.padding(vertical = 5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Расписание", Modifier.weight(1f, fill = false), color = Color.White,
                                    fontSize = 27.sp, lineHeight = 32.sp, letterSpacing = (-.9).sp,
                                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Outlined.KeyboardArrowDown, "Выбрать расписание",
                                    Modifier.size(19.dp), tint = Color.LightGray)
                            }
                            if (!own && title.isNotBlank()) Text(title, color = honey, fontSize = 12.sp,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        ScheduleModes(mode) { mode = it }
                        IconButton(onClick = { tools = true }) {
                            Icon(Icons.Outlined.MoreVert, "Настройки расписания", tint = if (filters || stacked) mint else Color.White)
                        }
                    }
                    if (mode != "День" || date != today) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(date.label("LLLL yyyy"), Modifier.weight(1f).clickable { mode = "Месяц" },
                                fontWeight = FontWeight.Medium)
                            TextButton(onClick = { epoch = today.toEpochDay(); mode = "День" }) { Text("Сегодня") }
                        }
                    } else Spacer(Modifier.height(15.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(24.dp).height(66.dp).clickable { move(-1) }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.KeyboardArrowLeft, "Назад", Modifier.size(18.dp), tint = muted)
                        }
                        Box(swipe.weight(1f)) {
                            val graded = remember(marks) { marks.keys.map { it.localDate() }.toSet() }
                            CalendarGrid(date, today, mode == "Месяц", days.keys, graded,
                                counts = days.mapValues { it.value.size }) {
                                epoch = it.toEpochDay()
                                mode = "День"
                            }
                        }
                        Box(Modifier.width(24.dp).height(66.dp).clickable { move(1) }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.KeyboardArrowRight, "Вперёд", Modifier.size(18.dp), tint = muted)
                        }
                    }
                    AnimatedVisibility(visible = filters) {
                        Column(Modifier.padding(horizontal = 15.dp, vertical = 10.dp), verticalArrangement = gaps) {
                            Field(query, "Предмет, аудитория, группа", { query = it })
                            Options(types, if (type in types) type else "Все") { type = it }
                            TextButton(onClick = { filters = false; type = "Все"; query = "" }) { Text("Убрать фильтры") }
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
                        Text(day.label("EEEE, d MMMM"), Modifier.padding(start = 19.dp, top = 12.dp), color = accent,
                            style = MaterialTheme.typography.titleMedium)
                    }
                    if (mode == "День" && stacked) {
                        item {
                            Box(swipe.fillMaxWidth().padding(horizontal = 15.dp)) {
                                key(day, target, type, query, filters) {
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
    if (tools) Detail("Расписание", { tools = false }) {
        InfoRow(title.ifBlank { "Выбрать расписание" }, "Группа или преподаватель", Icons.Outlined.Search) {
            tools = false
            picker = true
        }
        InfoRow("Фильтры", if (filters) "Скрыть" else "Предмет, аудитория или тип занятия", Icons.Outlined.List) {
            tools = false
            filters = !filters
        }
        InfoRow("Обновить", "Расписание и оценки", Icons.Outlined.Refresh) {
            tools = false
            force = true
            refresh++
        }
        InfoRow(if (stacked) "Показать списком" else "Свернуть в стопку",
            "Занятия за выбранный день", Icons.Outlined.DateRange) {
            tools = false
            mode = "День"
            stacked = !stacked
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
        repeat(weeks) { week ->
            val first = start.plusDays(week * 7L)
            val index = (date.toEpochDay() - first.toEpochDay()).toInt().takeIf { it in 0..6 } ?: -1
            key(first) {
                SlideTrack(7, index, Modifier.fillMaxWidth(), select = { choose(first.plusDays(it.toLong())) }) { i, selected ->
                    val d = first.plusDays(i.toLong())
                    val outside = full && d.month != date.month
                    val marked = d in graded
                    val count = counts[d] ?: if (d in busy) 1 else 0
                    val color = if (outside) muted.copy(.65f) else ink
                    val tile = if (night) Color(0xFF1E2024) else Color(0xFFEEF0F4)
                    Column(Modifier.fillMaxWidth().padding(2.dp).background(tile, RoundedCornerShape(10.dp))
                        .semantics {
                            stateDescription = d.label("d MMMM") + (if (count > 0) ", занятий: $count" else "") +
                                (if (marked) ", есть оценка" else "")
                        }.padding(top = 5.dp, bottom = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Box(Modifier.padding(top = 3.dp).size(34.dp)
                                .background(if (selected) panel else Color.Transparent, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Text(d.dayOfMonth.toString(), color = color, fontSize = 16.sp,
                                    fontWeight = if (selected || d == today) FontWeight.Bold else FontWeight.Medium)
                            }
                            if (selected && count > 0) {
                                Box(Modifier.align(Alignment.TopEnd).clearAndSetSemantics {}
                                    .defaultMinSize(16.dp, 16.dp).background(mint, CircleShape),
                                    contentAlignment = Alignment.Center) {
                                    Text(count.toString(), color = headerInk, fontSize = 10.sp, lineHeight = 12.sp,
                                        fontWeight = FontWeight.Bold)
                                }
                            } else if (count > 0 || marked) {
                                Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(5.dp)
                                    .background(if (marked) scoreColor else muted.copy(.45f), CircleShape))
                            }
                        }
                        Text(d.label("EEE").trimEnd('.').uppercase(ru), color = color, fontSize = 10.sp,
                            lineHeight = 14.sp, fontWeight = FontWeight.Medium)
                        Box(Modifier.padding(top = 3.dp).size(10.dp, 2.dp)
                            .background(if (marked) scoreColor else Color.Transparent, CircleShape))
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
            Box(Modifier.size(35.dp).clip(CircleShape)
                .background(if (selected) Color.White else Color.Transparent)
                .selectable(selected, role = Role.Tab) { onMode(label) }
                .semantics { text = AnnotatedString(label) }, contentAlignment = Alignment.Center) {
                when (i) {
                    0 -> Icon(Icons.Outlined.List, null, Modifier.size(20.dp), tint = tint)
                    1 -> Canvas(Modifier.size(17.dp)) {
                        val w = size.width
                        repeat(3) { k ->
                            drawRoundRect(tint, androidx.compose.ui.geometry.Offset(k * w * .37f, w * .09f),
                                androidx.compose.ui.geometry.Size(w * .24f, w * .82f),
                                androidx.compose.ui.geometry.CornerRadius(w * .07f))
                        }
                    }
                    else -> Icon(Icons.Outlined.DateRange, null, Modifier.size(18.dp), tint = tint)
                }
            }
        }
    }
}
