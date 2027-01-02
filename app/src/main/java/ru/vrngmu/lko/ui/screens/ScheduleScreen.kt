package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextOverflow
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
private val dateLabels = listOf("d MMMM", "d MMM", "LLLL", "EEEE, d MMM")
    .associateWith { DateTimeFormatter.ofPattern(it, ru) }
private fun LocalDate.label(pattern: String) = format(dateLabels.getValue(pattern)).replaceFirstChar { it.uppercase() }
private val modes = listOf("День", "Неделя", "Месяц")
private val modeLabels = listOf("1д", "7д", "30д")

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun ScheduleScreen(store: Timetable, home: String, logout: () -> Unit, clock: Clock = Clock.system(campusZone)) {
    val now by produceState(LocalDateTime.now(clock), clock) {
        while (true) {
            delay(60_000L - clock.millis() % 60_000L)
            value = LocalDateTime.now(clock)
        }
    }
    val today = now.toLocalDate()
    val minute = now.hour * 60 + now.minute
    val plan = LocalStudyPlan.current
    var search by rememberSaveable { mutableStateOf(false) }
    var epoch by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val date = LocalDate.ofEpochDay(epoch)
    var mode by rememberSaveable { mutableStateOf("День") }
    var teacher by rememberSaveable { mutableStateOf(false) }
    var id by rememberSaveable { mutableStateOf(home) }
    var title by rememberSaveable { mutableStateOf(home) }
    val target = DirectoryItem(id, title, teacher = teacher)
    var picker by remember { mutableStateOf(false) }
    var monthDay by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("Все") }
    var refresh by remember { mutableStateOf(0) }
    val monday = date.with(DayOfWeek.MONDAY)
    val month = YearMonth.from(date)
    val periods = if (mode == "Неделя") listOf(YearMonth.from(monday), YearMonth.from(monday.plusDays(6))).distinct() else listOf(month)
    var entries by remember(target, periods) { mutableStateOf<List<ScheduleEntry>>(emptyList()) }
    var marks by remember(target, periods) { mutableStateOf<Map<ScheduleEntry, ResultMark>>(emptyMap()) }
    var missed by remember(target, periods) { mutableStateOf<Set<LocalDate>>(emptySet()) }
    var loading by remember(target, periods) { mutableStateOf(true) }
    var error by remember(target, periods) { mutableStateOf("") }
    var checkingMarks by remember(target, periods) { mutableStateOf(false) }
    var journalError by remember(target, periods) { mutableStateOf(false) }
    var reminder by remember { mutableStateOf<ScheduleEntry?>(null) }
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
                    missed = absenceDates(journal)
                    marks = if (rows.size < 25) matchMarks(rows, journal) else withContext(Dispatchers.Default) { matchMarks(rows, journal) }
                } catch (e: CancellationException) { throw e }
                catch (e: SessionExpired) { throw e }
                catch (_: Exception) { journalError = true }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: SessionExpired) { logout() }
        catch (_: Exception) { error = "Не удалось получить расписание. Повторить" }
        finally { loading = false; checkingMarks = false }
    }
    var catalog by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val types = remember(entries, type, catalog) {
        scheduleTypes(catalog + entries.map { it.type }, type)
    }
    LaunchedEffect(types) { if (catalog != types) catalog = ArrayList(types) }
    val selectedType = type
    val days = remember(entries, query, selectedType, periods) {
        periods.flatMap { period ->
            scheduleDays(entries, "", period, selectedType, query).values.flatten()
        }.groupBy { it.localDate() }
    }
    val showBreaks = plan?.showBreaks ?: true
    val dayBreaks = remember(entries, days, showBreaks) {
        if (!showBreaks) emptyMap() else {
            // Search and type filters must never turn a hidden class into free time.
            val complete = entries.groupBy { it.localDate() }
            days.mapValues { (day, visible) -> lessonBreaks(complete[day].orEmpty(), visible) }
        }
    }
    val crossing = mode == "День" && YearMonth.from(monday) != YearMonth.from(monday.plusDays(6))
    // A neighbouring month only affects the calendar at a week boundary.
    val revision = if (crossing) store.cacheRevision.collectAsState().value else 0L
    val assessments = remember(entries, revision, target, mode, monday, month) {
        val adjacent = if (mode == "День") {
            listOf(YearMonth.from(monday), YearMonth.from(monday.plusDays(6))).distinct()
                .filter { it != month }.flatMap { store.cached(target, it) }
        } else emptyList()
        assessmentDates(entries + adjacent)
    }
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
    var editingDates by remember(plan) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = editingDates) { editingDates = false }
    var compactMode by rememberSaveable { mutableStateOf("День") }
    fun setMode(value: String) {
        editingDates = false
        if (value == "Месяц" && mode != "Месяц") compactMode = mode
        monthDay = false
        mode = value
    }
    val view = androidx.compose.ui.platform.LocalView.current
    fun move(step: Long) {
        view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        monthDay = false
        epoch = when (mode) {
            "День" -> date.plusDays(step)
            "Неделя" -> date.plusWeeks(step)
            else -> date.plusMonths(step)
        }.toEpochDay()
    }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val hint = LocalGuide.current.step
    // Open the real calendar for the pencil tip. Keep the date, filters and
    // previously selected range when leaving the guided steps.
    var savedMode by rememberSaveable { mutableStateOf<String?>(null) }
    var savedFocus by rememberSaveable { mutableStateOf(false) }
    var savedSearch by rememberSaveable { mutableStateOf(false) }
    var savedEpoch by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedQuery by rememberSaveable { mutableStateOf("") }
    var savedType by rememberSaveable { mutableStateOf("Все") }
    var guideDate by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(hint) {
        if (hint != null) {
            if (savedMode == null) {
                savedEpoch = epoch
                savedQuery = query
                savedType = type
                query = ""
                type = "Все"
                savedMode = mode
                savedFocus = monthDay
                savedSearch = search
            }
            search = false
            setMode(when {
                hint == Hint.Pencil -> "Месяц"
                hint == Hint.Layout || hint == Hint.Week -> if (guideDate == null) "День" else "Неделя"
                else -> "День"
            })
            list.scrollToItem(0)
        } else savedMode?.let {
            setMode(it)
            monthDay = savedFocus
            search = savedSearch
            savedEpoch?.let { original -> epoch = original }
            query = savedQuery
            type = savedType
            guideDate = null
            savedEpoch = null
            savedMode = null
        }
    }
    // Wait for the first real page. A late response must not take over a
    // date the student has already picked, or run after the tips are closed.
    LaunchedEffect(hint == Hint.Layout || hint == Hint.Week, target, loading, savedEpoch, epoch) {
        if (hint !in listOf(Hint.Layout, Hint.Week) || guideDate != null ||
            loading || epoch != savedEpoch || id.isBlank() || error.isNotEmpty()) return@LaunchedEffect
        val chosen = findTeachingDay(date, entries) { period ->
            try { store.page(target, period, false) }
            catch (e: CancellationException) { throw e }
            catch (_: SessionExpired) { logout(); emptyList() }
            catch (_: Exception) { emptyList() }
        } ?: return@LaunchedEffect
        ensureActive()
        guideDate = chosen.toEpochDay()
        epoch = chosen.toEpochDay()
        setMode("Неделя")
    }
    val tasks = plan?.tasks.orEmpty()
    val dailyTasks = remember(tasks, query, selectedType) {
        if (selectedType != "Все") return@remember emptyMap<LocalDate, List<StudyTask>>()
        tasks.filter { it.title.contains(query.trim(), true) || it.notes.contains(query.trim(), true) }
            .groupBy { LocalDate.ofEpochDay(it.day) }
    }
    SideEffect { if (plan != null) plan.date = epoch }
    LaunchedEffect(plan?.jump) {
        plan?.jump?.let { targetDay ->
            epoch = targetDay
            setMode("День")
            query = ""
            type = "Все"
            list.scrollToItem(0)
            plan.jump = null
        }
    }
    val todayRequests = LocalTodayRequests.current
    LaunchedEffect(todayRequests) {
        todayRequests.collect {
            epoch = LocalDate.now(clock).toEpochDay()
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
    // One recognizer for the entire viewport, including gaps and empty days.
    // The phone header owns date picking, search chips and segmented controls.
    val periodSwipe = Modifier.pointerInput(list, mode, date) {
        val threshold = 42.dp.toPx()
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val header = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "calendar" }
            if (header != null && down.position.y < header.offset + header.size) return@awaitEachGesture
            var horizontal = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed) break
                val delta = change.position - down.position
                val x = kotlin.math.abs(delta.x)
                val y = kotlin.math.abs(delta.y)
                if (!horizontal && maxOf(x, y) >= slop) {
                    if (x <= 1.25f * y) break
                    horizontal = true
                }
                if (horizontal) change.consume()
                if (!change.pressed) {
                    if (horizontal && x > threshold && x > 1.4f * y) {
                        move(if (delta.x < 0f) 1L else -1L)
                    }
                    break
                }
            }
        }
    }
    LaunchedEffect(epoch, mode, target, monthDay, query, selectedType) { if (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0) list.scrollToItem(0) }
    val page = (mode == "Месяц") to if (mode == "Месяц") month.atDay(1) else monday
    val calendar = updateTransition(page, label = "calendar")
    // Compose 1.5 keeps recycled days in the accessibility tree when a long
    // list contracts to one day. Retire that pool once the transition settles.
    val focused = mode == "День" || monthDay
    var hadMultipleDays by remember { mutableStateOf(false) }
    var listGeneration by remember { mutableStateOf(0) }
    LaunchedEffect(focused, calendar.currentState, page) {
        if (!focused) hadMultipleDays = true
        else if (hadMultipleDays && calendar.currentState == page) {
            hadMultipleDays = false
            listGeneration++
        }
    }
    androidx.activity.compose.BackHandler(enabled = search && !picker && detail == null && reminder == null) { search = false }
    val full = mode == "Месяц"
    val action = if (full) "Свернуть календарь" else "Развернуть календарь"
    val filtered = query.isNotBlank() || selectedType != "Все"
    val toggleSearch = { search = !search }

    // A lecture may not have a matching schedule row. Use the journal itself
    // and include the visible tail of the neighbouring month in day mode.
    val adjacent = if (crossing && own) listOf(YearMonth.from(monday), YearMonth.from(monday.plusDays(6)))
        .firstOrNull { it != month } else null
    var extra by remember(target, adjacent) { mutableStateOf<Set<LocalDate>>(emptySet()) }
    LaunchedEffect(target, adjacent, refresh) {
        if (adjacent != null) {
            try { extra = absenceDates(store.marks(adjacent, false)) }
            catch (e: CancellationException) { throw e }
            catch (_: SessionExpired) { logout() }
            catch (_: Exception) { extra = emptySet() }
        }
    }
    val absences = remember(missed, extra) { missed + extra }
    val graded = remember(marks) { marks.keys.map { it.localDate() }.toSet() }
    val dates: @Composable (Boolean) -> Unit = { monthly ->
        val period = if (monthly) month.atDay(1) else monday
        Box(swipe.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
            AnimatedContent(period, transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                val enter = slideInHorizontally(tween(285)) { direction * it } + fadeIn(tween(175))
                val exit = slideOutHorizontally(tween(285)) { -direction * it } + fadeOut(tween(205))
                (enter togetherWith exit).using(SizeTransform(clip = true) { _, _ -> tween(285) })
            }, contentAlignment = Alignment.TopCenter, label = "datePage") { visible ->
                val frozen = remember(visible) {
                    mutableStateOf(CalendarFrame(date, counts, graded, dailyTasks.keys, assessments, absences))
                }
                val live = period == visible && monthly == full
                val frame = if (live) CalendarFrame(date, counts, graded, dailyTasks.keys, assessments, absences) else frozen.value
                if (live) SideEffect { frozen.value = frame }
                CalendarGrid(frame.date, today, monthly, frame.counts.keys, frame.graded,
                    frame.counts, frame.tasks, frame.assessments, plan?.redDates.orEmpty(), frame.absences) { picked ->
                    if (live) {
                        if (monthly && editingDates && plan != null) plan.toggleRedDate(picked)
                        else {
                            epoch = picked.toEpochDay()
                            if (monthly) monthDay = true else setMode("День")
                        }
                    }
                }
            }
        }
    }
    val bottom = plan?.bottomControls == true
    ScheduleLayout(list, listGeneration to tasks.map { it.id }, full, bottom, periodSwipe, header = {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 6.dp)
            .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = action) {
                    setMode(when {
                        !full -> "Месяц"
                        monthDay -> "День"
                        else -> compactMode
                    })
                }, verticalAlignment = Alignment.CenterVertically) {
                val yearColor = muted.copy(.65f)
                val heading = buildAnnotatedString {
                    when {
                        full -> {
                            append(date.label("LLLL"))
                            withStyle(SpanStyle(color = yearColor)) { append(" " + date.year) }
                        }
                        mode == "Неделя" -> append("Неделя")
                        date == today -> append(date.label("d MMMM"))
                        date == today.plusDays(1) -> append("Завтра")
                        date == today.minusDays(1) -> append("Вчера")
                        else -> append(date.label("d MMMM"))
                    }
                }
                Text(heading, Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold,
                    fontSize = if (full) 20.sp else 24.sp, lineHeight = 26.sp,
                    color = ink, letterSpacing = (-1).sp)
                val angle = animateFloatAsState(if (full) 180f else 0f, tween(300), label = "calendarArrow")
                Icon(Icons.Outlined.KeyboardArrowDown, action,
                    Modifier.size(21.dp).graphicsLayer { rotationZ = angle.value }, tint = muted)
            }
            ThemeMenu()
            Box(Modifier.highlightHint(Hint.Find, CircleShape)) {
                CircleAction(Icons.Outlined.Search, "Поиск и фильтры", search || filtered, toggleSearch)
            }
            BellButton()
        }
        if (!own && title.isNotBlank()) {
            Row(Modifier.fillMaxWidth().clickable { picker = true }.padding(horizontal = 18.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Icon(Icons.Outlined.KeyboardArrowDown, null, tint = muted)
            }
        }
        AnimatedVisibility(full && editingDates) {
            Row(Modifier.fillMaxWidth().padding(start = 21.dp, end = 17.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(calendarRed, CircleShape))
                Text("Нажмите на дату, чтобы поставить или снять отметку",
                    Modifier.padding(start = 8.dp), color = muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
        AnimatedVisibility(search) {
            Column(Modifier.fillMaxWidth().padding(start = 17.dp, end = 12.dp, top = 7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Field(query, "Поиск по расписанию", { query = it }) }
                    IconButton(onClick = { picker = true }) {
                        Icon(Icons.Outlined.AccountBox, "Группа или преподаватель", tint = ink)
                    }
                    IconButton(onClick = { force = true; refresh++ }) {
                        Icon(Icons.Outlined.Refresh, "Обновить", tint = ink)
                    }
                }
                Options(types, selectedType) { type = it }
            }
        }
        if (filtered && !search) {
            Text(listOf(selectedType.takeIf { it != "Все" }.orEmpty(), query).filter { it.isNotBlank() }
                .joinToString(" · "), Modifier.clickable { search = true }.padding(start = 18.dp, top = 8.dp),
                color = accent, style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.fillMaxWidth().testTag("monthArea")) {
            calendar.AnimatedVisibility(visible = { it.first },
                enter = expandVertically(expandFrom = Alignment.Top, animationSpec = tween(330, easing = FastOutSlowInEasing)) +
                    fadeIn(tween(225)) + slideInVertically(tween(330)) { -it / 7 },
                exit = shrinkVertically(shrinkTowards = Alignment.Top, animationSpec = tween(265)) +
                    fadeOut(tween(160)) + slideOutVertically(tween(265)) { -it / 7 }
            ) { dates(true) }
        }
        if (mode != "День" || date != today) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 36.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (full && monthDay) {
                    Text("Весь месяц", Modifier.clickable { monthDay = false }.padding(vertical = 8.dp),
                        fontSize = 14.sp, color = accent, fontWeight = FontWeight.SemiBold)
                } else if (mode == "Неделя") Note(monday.label("d MMM") + " – " + monday.plusDays(6).label("d MMM"))
                Spacer(Modifier.weight(1f))
                Text("Сегодня", Modifier.clickable {
                    epoch = today.toEpochDay()
                    if (full) monthDay = true else setMode("День")
                }.padding(vertical = 8.dp), color = accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (loading || checkingMarks) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
    }, controls = { hideWeek ->
        if (bottom) Divider(color = ink.copy(alpha = .09f))
        AnimatedVisibility(visible = !full && !hideWeek,
            enter = expandVertically(expandFrom = if (bottom) Alignment.Bottom else Alignment.Top, animationSpec = tween(250)) + fadeIn(tween(190)),
            exit = shrinkVertically(shrinkTowards = if (bottom) Alignment.Bottom else Alignment.Top, animationSpec = tween(210)) + fadeOut(tween(140))
        ) {
            Box(Modifier.testTag("weekArea").highlightHint(Hint.Week)) { dates(false) }
        }
        Row(Modifier.fillMaxWidth().padding(start = 17.dp, end = 12.dp, top = 0.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.highlightHint(Hint.Layout, CircleShape)) {
                ScheduleModes(mode) { next ->
                    if (mode == next) scope.launch { list.animateScrollToItem(0) }
                    setMode(next)
                }
            }
            Spacer(Modifier.weight(1f))
            if (full) {
                if (plan != null) Box(Modifier.highlightHint(Hint.Pencil, CircleShape)) {
                    CircleAction(
                        if (editingDates) Icons.Outlined.Check else Icons.Outlined.Create,
                        if (editingDates) "Готово" else "Отметить дни", editingDates
                    ) { editingDates = !editingDates }
                }
            }
            Spacer(Modifier.weight(1f))
            CircleAction(Icons.Outlined.KeyboardArrowLeft, "Назад") { move(-1) }
            CircleAction(Icons.Outlined.KeyboardArrowRight, "Вперёд") { move(1) }
        }
    }) {
        if (error.isNotBlank()) item {
            Box(Modifier.padding(horizontal = 17.dp)) {
                InfoRow(error, icon = Icons.Outlined.Refresh) { if (id.isBlank()) picker = true else { force = true; refresh++ } }
            }
        }
        if (journalError) item { Box(Modifier.padding(horizontal = 17.dp)) {
            Note("Журнал недоступен. Обновите расписание, чтобы повторить запрос.")
        } }
        if (!loading || tasks.isNotEmpty()) {
            val dates = when (mode) {
                "День" -> listOf(date)
                "Неделя" -> (0L..6L).map { monday.plusDays(it) }
                else -> if (monthDay) listOf(date) else (1..month.lengthOfMonth()).map { month.atDay(it) }
            }.filter { !days[it].isNullOrEmpty() || !dailyTasks[it].isNullOrEmpty() }
            if (!loading && error.isBlank() && dates.isEmpty()) item {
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
            dates.forEachIndexed { slot, day ->
                val lessons = days[day].orEmpty()
                val personal = dailyTasks[day].orEmpty()
                val single = mode == "День"
                val nowMinute = minute.takeIf { day == today }
                val active = activeLessonIndex(lessons, nowMinute)
                val summary = buildList {
                    if (lessons.size > 1) add(pairCount(lessons.size))
                    if (personal.isNotEmpty()) add("Дел: " + personal.size)
                }.joinToString(" · ")
                // Compose only visible lessons, even for long days on the tablet pane.
                // Keep the viewport slots when changing date. Date-based keys leave old
                // lessons (including the current-lesson badge) in the Compose 1.5 reuse pool.
                if (!single) item(key = "heading:$slot", contentType = "dayHeading") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 5.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(day.label("EEEE, d MMM"), Modifier.weight(1f), fontWeight = FontWeight.Bold,
                            fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-.3).sp)
                        if (summary.isNotBlank()) Note(summary)
                    }
                }
                itemsIndexed(lessons, key = { index, _ -> "lesson:$slot:$index" },
                    contentType = { _, _ -> "lesson" }) { index, row ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        dayBreaks[day]?.get(index)?.let { GapLine(it) }
                        val remaining = if (index == active) row.finish()?.minus(minute) else null
                        key(row) {
                            Lesson(row, marks[row], teacher, { reminder = row }, remaining) { detail = row }
                        }
                    }
                }
                if (personal.isNotEmpty() && plan != null) {
                    if (single) item {
                        Text("Мои дела", Modifier.padding(start = 18.dp, top = 6.dp),
                            fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                    items(personal, key = { it.id }) { task ->
                        Box(Modifier.padding(horizontal = 16.dp)) { TaskRow(task, plan) }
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
    reminder?.let { row -> ReminderSheet(row) { reminder = null } }
    detail?.let { row -> LessonDetail(row, marks[row], store) { detail = null } }
}

private val calendarRed @Composable get() = if (night) Color(0xFFFF999B) else Color(0xFFC52232)

internal suspend fun findTeachingDay(origin: LocalDate, rows: List<ScheduleEntry>,
                                    fetch: suspend (YearMonth) -> List<ScheduleEntry>): LocalDate? {
    fun nearest(items: List<ScheduleEntry>) = items.mapNotNull { it.localDate() }
        .minByOrNull { kotlin.math.abs(it.toEpochDay() - origin.toEpochDay()) }
    nearest(rows)?.let { return it }
    val month = YearMonth.from(origin)
    for (delta in listOf(-1L, 1L, -2L, 2L)) {
        nearest(fetch(month.plusMonths(delta)))?.let { return it }
    }
    return null
}

internal fun assessmentDates(entries: List<ScheduleEntry>): Set<LocalDate> =
    entries.asSequence().filter { isAssessment(it.type) }.mapNotNull { it.localDate() }.toSet()

internal fun absenceDates(journal: Map<JournalKey, List<String>>): Set<LocalDate> =
    journal.filterValues { cells -> cells.any { "Н" in it.split(", ") } }.keys.map { it.date }.toSet()

private data class CalendarFrame(val date: LocalDate, val counts: Map<LocalDate?, Int>,
                                 val graded: Set<LocalDate?>, val tasks: Set<LocalDate>,
                                 val assessments: Set<LocalDate>, val absences: Set<LocalDate>)

@Composable
internal fun CalendarGrid(date: LocalDate, today: LocalDate, full: Boolean, busy: Set<LocalDate?>,
                         graded: Set<LocalDate?>, counts: Map<LocalDate?, Int> = emptyMap(),
                         taskDays: Set<LocalDate> = emptySet(), assessments: Set<LocalDate> = emptySet(),
                         redDates: Set<LocalDate> = emptySet(), absences: Set<LocalDate> = emptySet(), choose: (LocalDate) -> Unit) {
    val month = YearMonth.from(date)
    val start = (if (full) month.atDay(1) else date).with(DayOfWeek.MONDAY)
    val offset = if (full) month.atDay(1).dayOfWeek.value - 1 else 0
    val length = if (full) month.lengthOfMonth() else 7
    val weeks = (offset + length + 6) / 7
    val card = if (full) Modifier.background(panel, RoundedCornerShape(27.dp)).padding(horizontal = 7.dp, vertical = 13.dp)
        else Modifier
    Column(Modifier.fillMaxWidth().then(card)) {
        Row(Modifier.padding(bottom = 3.dp)) {
            listOf("ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ", "ВС").forEachIndexed { index, label ->
                val active = !full && index == date.dayOfWeek.value - 1
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(label, color = if (active) ink else muted, fontSize = 11.sp, lineHeight = 15.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
        repeat(weeks) { week ->
            val first = start.plusDays(week * 7L)
            val index = (date.toEpochDay() - first.toEpochDay()).toInt().takeIf { it in 0..6 } ?: -1
            val valid = maxOf(0, offset - week * 7) until minOf(7, offset + length - week * 7)
            key(first) {
                SlideTrack(7, index, Modifier.fillMaxWidth(), valid = valid, showRipple = full,
                    select = { choose(first.plusDays(it.toLong())) }) { i, selected ->
                    val d = first.plusDays(i.toLong())
                    val absent = d in absences
                    val marked = absent || d in graded
                    val count = counts[d] ?: if (d in busy) 1 else 0
                    val current = d == today
                    val red = d in redDates
                    val assessment = d in assessments
                    val fill = when {
                        red && selected -> Color(0xFFBE2639)
                        red -> calendarRed.copy(if (night) .23f else .14f)
                        full && selected -> Color(0xFF2D79F6)
                        full && current -> actionInk
                        full && count > 0 -> accent.copy(.076f)
                        selected -> panel
                        // Fade the surface itself. Transparent black produces a grey midpoint.
                        else -> panel.copy(alpha = 0f)
                    }
                    val tint = when {
                        red && selected -> Color.White
                        red -> calendarRed
                        full && selected -> Color.White
                        full && current -> inverseInk
                        else -> ink
                    }
                    val focus = animateFloatAsState(if (selected) 1f else 0f,
                        spring(.79f, 480f, .002f), label = "dateFocus")
                    val sweep = if (!full && count > 0) 90f * count.coerceAtMost(4) else 0f
                    val base = if (night) rule else Color(0xFFE5E5E8)
                    val arc = if (red) calendarRed else if (selected || current) Color(0xFF3886FF)
                        else if (night) Color(0xFF557FBE) else Color(0xFFB4D1FF)
                    Box(Modifier.fillMaxWidth().height(47.dp).semantics {
                        stateDescription = d.label("d MMMM") + ", занятий: $count" +
                            (if (assessment) ", зачёт или экзамен" else "") +
                            (if (red) ", отмечено красным" else "") +
                            (if (absent) ", пропуск" else if (marked) ", есть оценка" else "") + (if (d in taskDays) ", личные дела" else "")
                    }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(if (full) 37.dp else 40.dp).graphicsLayer {
                            scaleX = .96f + .065f * focus.value
                            scaleY = scaleX
                            translationY = -1.5.dp.toPx() * focus.value
                        }.background(fill, CircleShape)
                            .then(if (red && current && !selected) Modifier.border(1.dp, calendarRed, CircleShape) else Modifier)
                            .drawBehind {
                                if (!full) {
                                    val stroke = 3.dp.toPx()
                                    val r = size.minDimension / 2f - stroke / 2f
                                    drawCircle(base, radius = r, style = Stroke(stroke))
                                    if (sweep > 0) drawArc(arc, -90f, sweep, false,
                                        topLeft = center - Offset(r, r), size = Size(2*r, 2*r),
                                        style = Stroke(stroke, cap = StrokeCap.Round))
                                }
                            }, contentAlignment = Alignment.Center) {
                            Text(d.dayOfMonth.toString(), color = tint, fontSize = 15.sp, lineHeight = 18.sp,
                                fontWeight = if (selected || current) FontWeight.Bold else FontWeight.SemiBold)
                            if (marked || d in taskDays) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)
                                .then(if (absent && (selected || current))
                                    Modifier.background(panel, CircleShape).padding(1.dp) else Modifier)
                                .size(if (marked) 9.dp else 4.dp, if (marked) 2.dp else 4.dp)
                                .background(when {
                                    absent -> calendarRed
                                    red || (full && (selected || current)) -> tint
                                    else -> accent
                                }, CircleShape))
                        }
                        if (count > 0) Text(count.toString(), Modifier.align(Alignment.TopEnd)
                            .clearAndSetSemantics {}.padding(top = 1.dp, end = 1.dp)
                            .background(if (full) panel else MaterialTheme.colorScheme.background, CircleShape)
                            .padding(horizontal = 3.dp, vertical = 1.dp), fontSize = 10.sp, lineHeight = 12.sp,
                            color = if (assessment) calendarRed else accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

internal fun activeLessonIndex(rows: List<ScheduleEntry>, minute: Int?): Int {
    if (minute == null) return -1
    return rows.indexOfFirst { row ->
        val start = row.begin()
        val end = row.finish()
        start != null && end != null && minute in start until end
    }
}

private fun pairCount(count: Int): String {
    val noun = when {
        count % 100 in 11..14 -> "пар"
        count % 10 == 1 -> "пара"
        count % 10 in 2..4 -> "пары"
        else -> "пар"
    }
    return "$count $noun"
}

// Only adjacent visible lessons may have a separator. Subgroups can overlap,
// so count free time from the latest end in the entire preceding block.
internal fun lessonBreaks(all: List<ScheduleEntry>, visible: List<ScheduleEntry>): Map<Int, Int> {
    val result = mutableMapOf<Int, Int>()
    val ordered = all.sortedBy { it.begin() ?: Int.MAX_VALUE }
    var end = 0
    var next = 0
    var lastVisible = -1
    for ((i, row) in ordered.withIndex()) {
        val start = row.begin() ?: continue
        if (row == visible.getOrNull(next)) {
            if (next > 0 && lastVisible == i - 1 && end in 1 until start) result[next] = start - end
            lastVisible = i
            next++
        }
        end = row.finish()?.takeIf { it > start }?.let { maxOf(end, it) } ?: 0
    }
    return result
}

@Composable
internal fun DayLessons(rows: List<ScheduleEntry>, marks: Map<ScheduleEntry, ResultMark>, teacher: Boolean,
                        active: Int, minute: Int, breaks: Map<Int, Int>, modifier: Modifier,
                        remind: (ScheduleEntry) -> Unit, open: (ScheduleEntry) -> Unit) {
    Column(modifier) {
        rows.forEachIndexed { index, row ->
            if (index > 0) {
                val gap = breaks[index]
                if (gap != null) GapLine(gap) else Spacer(Modifier.height(11.dp))
            }
            key(row, index) {
                val remaining = if (index == active) row.finish()?.minus(minute) else null
                Lesson(row, marks[row], teacher, { remind(row) }, remaining) { open(row) }
            }
        }
    }
}

@Composable
private fun GapLine(minutes: Int) {
    val line = muted.copy(.25f)
    Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Divider(Modifier.weight(1f), color = line)
        Text("Перерыв · " + minutesLabel(minutes), color = muted, fontSize = 12.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.Medium)
        Divider(Modifier.weight(1f), color = line)
    }
}

@Composable
private fun ScheduleModes(mode: String, onMode: (String) -> Unit) {
    val index = modes.indexOf(mode)
    val choose by rememberUpdatedState(onMode)
    var drag by remember { mutableStateOf<Float?>(null) }
    val position = animateFloatAsState(drag ?: index.toFloat(),
        spring(.87f, if (drag == null) 490f else 1750f), label = "range")
    Box(Modifier.width(126.dp).clip(CircleShape).background(panel).padding(3.dp)
        .pointerInput(Unit) {
            fun pick(x: Float) = (x * modes.size / size.width - .5f).coerceIn(0f, modes.lastIndex.toFloat())
            detectHorizontalDragGestures(onDragStart = { drag = pick(it.x) },
                onDragEnd = { drag?.let { choose(modes[(it + .5f).toInt()]) }; drag = null },
                onDragCancel = { drag = null }) { change, _ -> change.consume(); drag = pick(change.position.x) }
        }) {
        Box(Modifier.matchParentSize().graphicsLayer { translationX = size.width * position.value / modes.size }
            .wrapContentWidth(Alignment.Start)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(1f / modes.size).background(actionInk, CircleShape))
        }
        Row(Modifier.fillMaxWidth()) {
            modes.forEachIndexed { i, label ->
                val selected = (drag?.let { (it + .5f).toInt() } ?: index) == i
                val tint by animateColorAsState(if (selected) inverseInk else ink, tween(175), label = "rangeText")
                Box(Modifier.weight(1f).heightIn(min = 34.dp).clip(CircleShape)
                    .selectable(selected, role = Role.Tab) { onMode(label) }
                    .semantics { contentDescription = label }.padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center) {
                    Text(modeLabels[i], color = tint, fontSize = 14.sp, lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// On phones the header is the first row of the same scrollable list as the
// classes. On wide screens the calendar has its own column beside the list.
@Composable
private fun ScheduleLayout(list: LazyListState, generation: Any, monthly: Boolean, bottom: Boolean, periodSwipe: Modifier,
                           header: @Composable ColumnScope.() -> Unit,
                           controls: @Composable ColumnScope.(Boolean) -> Unit,
                           lessons: LazyListScope.() -> Unit) {
    val plan = LocalStudyPlan.current
    val hint = LocalGuide.current.step
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 740.dp && maxHeight >= 330.dp
        val paneWidth = (maxWidth * .42f).coerceIn(370.dp, 484.dp)
        val height = maxHeight
        val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 26.dp.toPx() }
        var hideWeek by remember(bottom, monthly, wide, hint) { mutableStateOf(false) }
        // A shrinking dock changes scroll offsets at the end of a short list.
        // Listen only to touch deltas, never to layout-induced offset changes.
        val follow = remember(list, threshold, bottom, monthly, wide, hint) {
            object : NestedScrollConnection {
                private var travel = 0f
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (bottom && !monthly && !wide && hint == null && source == NestedScrollSource.Drag) {
                        val dy = available.y
                        if (dy * travel < 0f) travel = 0f
                        travel += dy
                        if (travel > threshold) hideWeek = false
                        if (travel < -threshold && (list.canScrollForward || list.canScrollBackward)) hideWeek = true
                    }
                    return Offset.Zero
                }
            }
        }
        val atStart by remember(list) { derivedStateOf { !list.canScrollBackward } }
        LaunchedEffect(atStart, monthly, bottom) { if (atStart) hideWeek = false }
        // Keep the viewport and its end inset constant for the entire drag.
        // Only the overlay moves, so the final lesson stays reachable.
        val dockSpace = if (bottom && !wide) minOf(47.dp, height * .48f) else 0.dp
        val weekSpace = if (bottom && !wide && !monthly) minOf(76.dp, height * .48f - dockSpace) else 0.dp
        val top: @Composable ColumnScope.() -> Unit = {
            header()
            if (!bottom) controls(false)
        }
        val schedule: @Composable (Modifier) -> Unit = { modifier ->
            key(generation) {
                LazyColumn(modifier.then(periodSwipe).testTag("scheduleList"), state = list,
                    contentPadding = PaddingValues(top = if (wide) 9.dp else 0.dp, bottom = 12.dp + weekSpace),
                    verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    if (!wide) item(key = "calendar") {
                        Column(Modifier.fillMaxWidth(), content = top)
                    }
                    lessons()
                }
            }
        }
        val dock: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().heightIn(max = height * .48f)
                .verticalScroll(rememberScrollState(), reverseScrolling = true)) { controls(hideWeek) }
        }
        if (wide) {
            val scroll = rememberScrollState()
            LaunchedEffect(monthly, hint) { scroll.scrollTo(0) }
            Row(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                Column(Modifier.width(paneWidth).fillMaxHeight()) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), content = top)
                    if (bottom) dock()
                }
                schedule(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Box(Modifier.fillMaxSize().nestedScroll(follow)) {
                schedule(Modifier.fillMaxSize().padding(bottom = dockSpace))
                if (bottom) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)) { dock() }
            }
        }
        if (plan != null && hint != null) ScheduleHint(plan, hint, wide)
    }
}
