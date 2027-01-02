@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.vrngmu.lko.data.api.JournalDay
import ru.vrngmu.lko.data.api.GradeLesson
import ru.vrngmu.lko.data.api.SessionExpired
import ru.vrngmu.lko.ui.theme.*

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale("ru"))
private val monthFormat = DateTimeFormatter.ofPattern("LLL yyyy", Locale("ru"))
private fun academicYear(now: YearMonth) = if (now.monthValue >= 9) now.year else now.year - 1

internal fun journalPeriods(now: YearMonth, startYear: Int, throughYear: Int,
                           half: Int = 0): List<YearMonth> {
    val end = minOf(now, YearMonth.of(throughYear + 1, 8))
    val start = YearMonth.of(startYear, 9)
    return generateSequence(end) { it.minusMonths(1) }.takeWhile { it >= start }
        .filter { half == 0 || half == (if (it.monthValue in 2..8) 2 else 1) }.toList()
}

@Composable
internal fun ProgressScreen(course: Int, load: suspend (YearMonth, Boolean) -> List<JournalDay>,
                            loadLesson: suspend (JournalDay, Int) -> GradeLesson,
                            loadWeek: (suspend (LocalDate) -> List<ru.vrngmu.lko.data.api.WeekSubject>)? = null,
                            book: @Composable () -> Unit) {
    var page by rememberSaveable { mutableStateOf(0) }
    val pages = rememberSaveableStateHolder()
    val tablet = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600
    var weekly by rememberSaveable { mutableStateOf(false) }
    val canSwitch = tablet && loadWeek != null
    var picked by remember { mutableStateOf<Pair<JournalDay, Int>?>(null) }
    val resolvedTimes = remember { mutableStateMapOf<JournalDay, List<String>>() }
    picked?.let { (day, index) ->
        JournalLessonDetail(day, index, loadLesson, { times ->
            if (times != day.starts) resolvedTimes[day] = times
        }) { picked = null }
    }
    Column(Modifier.fillMaxSize()) {
        LensBar(listOf("Журнал", "Зачётка"), page,
            Modifier.padding(start = 17.dp, end = 17.dp, top = 5.dp)) { page = it }
        if (page == 0 && canSwitch) {
            LensBar(listOf("По предметам", "За неделю"), if (weekly) 1 else 0,
                Modifier.padding(start = 17.dp, end = 17.dp, top = 8.dp)) { weekly = it == 1 }
        }
        Crossfade(if (page == 0 && canSwitch && weekly) 2 else page, Modifier.weight(1f), animationSpec = tween(220), label = "grades") { tab ->
            pages.SaveableStateProvider(tab) {
                if (tab == 0) StudentJournal(course, load, resolvedTimes) { day, index ->
                    picked = day to index
                } else if (tab == 2 && loadWeek != null) {
                    WeekJournal(loadWeek) { day, index -> picked = day to index }
                } else book()
            }
        }
    }
}

@Composable
private fun StudentJournal(course: Int, load: suspend (YearMonth, Boolean) -> List<JournalDay>,
                           resolvedTimes: MutableMap<JournalDay, List<String>>,
                           open: (JournalDay, Int) -> Unit) {
    val plan = LocalStudyPlan.current
    var localRating by rememberSaveable { mutableStateOf(false) }
    val showRating = plan?.showRatings ?: localRating
    val now = YearMonth.now(ZoneId.of("Europe/Moscow"))
    val current = academicYear(now)
    val first = current - (course.takeIf { it in 1..10 } ?: 6) + 1
    val years = (current downTo first).toList()
    var selectedYear by rememberSaveable(current) { mutableStateOf(current) }
    var allYears by rememberSaveable(current) { mutableStateOf(false) }
    var half by rememberSaveable(current) { mutableStateOf(0) }
    val termBase = if (course in 1..10) 2 * (selectedYear - first) else 0
    fun termName(n: Int) = if (n == 0) "Семестр" else "${termBase + n} семестр"
    val year = if (allYears) 0 else selectedYear
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable(year, half) { mutableStateOf<String?>(null) }
    val periods = remember(now, year, first, half) {
        if (year == 0) journalPeriods(now, first, current) else journalPeriods(now, year, year, half)
    }
    // A new period owns its results. Do not retain a derivedStateOf that captured
    // the previous period's map when both lists were empty during a quick switch.
    var rows by remember(periods) { mutableStateOf(emptyMap<YearMonth, List<JournalDay>>(), referentialEqualityPolicy()) }
    var failed by remember(periods) { mutableStateOf(emptyList<YearMonth>()) }
    var done by remember(periods) { mutableStateOf(0) }
    var request by remember(periods) { mutableStateOf(0) }
    val currentLoad by rememberUpdatedState(load)
    LaunchedEffect(periods, request) {
        val missing = mutableListOf<YearMonth>()
        failed = emptyList()
        done = 0
        val batch = rows.toMutableMap()
        var lastPublish = 0L
        var consecutiveFailures = 0
        for ((i, month) in periods.withIndex()) {
            try {
                val result = try {
                    currentLoad(month, request > 0)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SessionExpired) {
                    throw e
                } catch (_: Exception) {
                    delay(350)
                    currentLoad(month, true)
                }
                currentCoroutineContext().ensureActive()
                batch[month] = result
                consecutiveFailures = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                missing.add(month)
                // Only stop after retries, or immediately on a confirmed logout.
                if (e is SessionExpired || ++consecutiveFailures >= 3) {
                    missing.addAll(periods.drop(i + 1))
                    break
                }
            }
            // Cache hits can complete dozens of months in the same frame.
            val time = System.nanoTime()
            if (i == 0 || time - lastPublish >= 120_000_000L) {
                rows = batch.toMap()
                done = i + 1
                lastPublish = time
            }
        }
        if (done != periods.size) rows = batch.toMap()
        failed = missing
        done = periods.size
    }

    fun term(day: JournalDay): String {
        val date = day.key.date
        val start = academicYear(YearMonth.from(date))
        val number = if (date.monthValue in 2..8) 2 else 1
        val semester = if (course in 1..10) 2 * (start - first) + number else number
        return "$semester семестр · $start/${(start + 1).toString().takeLast(2)}"
    }
    fun subjectId(day: JournalDay) = if (showRating) term(day) + "|" + day.key.subject else day.key.subject
    // Never capture mutable Compose state from a background worker.
    val ratingMode = showRating
    fun groupDays(input: Map<YearMonth, List<JournalDay>>): List<List<JournalDay>> =
        input.values.flatten().sortedByDescending { it.key.date }
            .groupBy { if (ratingMode) term(it) + "|" + it.key.subject else it.key.subject }
            .values.sortedWith(compareByDescending<List<JournalDay>> { it.first().key.date }.thenBy { it.first().title })
    val subjects by key(periods, ratingMode) {
        produceState(emptyList<List<JournalDay>>(), rows) {
            val input = rows
            value = if (input.values.sumOf { it.size } < 75) groupDays(input)
                else withContext(Dispatchers.Default) { groupDays(input) }
        }
    }
    val filtered = remember(subjects, query) {
        val text = query.trim()
        if (text.isEmpty()) subjects else subjects.filter { it.first().title.contains(text, ignoreCase = true) }
    }
    val loading = done < periods.size
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp)) {
            Row(Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                var showYears by remember { mutableStateOf(false) }
                Box(Modifier.weight(1f)) {
                    YearButton("${selectedYear}/${(selectedYear + 1).toString().takeLast(2)}", !allYears, years.size > 1) {
                        if (years.size > 1) showYears = true
                    }
                    DropdownMenu(expanded = showYears, onDismissRequest = { showYears = false }) {
                        years.forEach { start ->
                            DropdownMenuItem(text = { Text("$start/${start + 1}") }, onClick = {
                                showYears = false
                                if (selectedYear != start) half = 0
                                selectedYear = start
                                allYears = false
                            })
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    var showTerms by remember { mutableStateOf(false) }
                    YearButton(termName(half), half > 0, true, "Выбор семестра") { showTerms = true }
                    DropdownMenu(expanded = showTerms, onDismissRequest = { showTerms = false }) {
                        for (n in 0..2) {
                            DropdownMenuItem(text = { Text(if (n == 0) "Оба семестра" else termName(n)) },
                                onClick = {
                                    showTerms = false
                                    allYears = false
                                    half = n
                                })
                        }
                    }
                }
                if (years.size > 1) Box(Modifier.weight(1f)) {
                    YearButton("Все годы", allYears, false) {
                        allYears = !allYears
                        half = 0
                    }
                }
            }
            AnimatedVisibility(search) {
                Box(Modifier.padding(top = 8.dp)) { Field(query, "Название предмета", { query = it }) }
            }
            Spacer(Modifier.height(4.dp))
            val total = remember(filtered) { filtered.sumOf { group -> group.sumOf { it.values.size } } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Оценки", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text(total.toString(), Modifier.background(accent.copy(.12f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp), color = accent,
                    style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(10.dp))
                Row(Modifier.weight(1f).clip(CircleShape).toggleable(showRating, role = Role.Checkbox) {
                    if (plan != null) plan.displayRatings(it) else localRating = it
                    expanded = null
                }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center) {
                    Checkbox(showRating, null, colors = CheckboxDefaults.colors(checkedColor = accent,
                        uncheckedColor = muted))
                    Spacer(Modifier.width(6.dp))
                    Text("Рейтинг", color = if (showRating) accent else muted,
                        style = MaterialTheme.typography.labelLarge)
                }
                IconButton(onClick = { search = !search; if (!search) query = "" }) {
                    Icon(if (search) Icons.Outlined.Close else Icons.Outlined.Search, "Поиск по предметам", tint = ink)
                }
                IconButton(enabled = !loading, onClick = { resolvedTimes.clear(); request++ }) {
                    Icon(Icons.Outlined.Refresh, "Обновить оценки", tint = if (loading) muted else ink)
                }
            }
            if (loading) LinearProgressIndicator((done.toFloat() / periods.size).coerceIn(0f, 1f),
                Modifier.fillMaxWidth().padding(top = 4.dp).semantics {
                    stateDescription = "Загружено месяцев $done из ${periods.size}"
                })
        }
        // Keep controls mounted and animate them independently of the period's list.
        // Toggling semester ratings changes the identity and number of subject rows.
        // Discard the old slots, including their accessibility actions.
        key(periods, showRating) {
            val list = rememberLazyGridState()
            LazyVerticalGrid(GridCells.Adaptive(360.dp), Modifier.fillMaxSize(), horizontalArrangement = gaps, state = list, contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = gaps) {
                if (failed.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    val label = failed.take(3).joinToString(", ") { it.format(monthFormat) } +
                        if (failed.size > 3) " и ещё ${failed.size - 3}" else ""
                    InfoRow("Не удалось обновить $label", "Повторить", Icons.Outlined.Refresh) { request++ }
                }
                if (!loading && filtered.isEmpty() && failed.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    InfoRow(if (query.isBlank()) "За этот период оценок нет" else "Предмет не найден")
                }
                items(filtered, key = { subjectId(it.first()) }) { days ->
                    val key = subjectId(days.first())
                    val label = if (showRating) term(days.first()) else ""
                    val dated = if (expanded != key) days else days.map { day -> resolvedTimes[day]?.let { day.copy(starts = it) } ?: day }
                    SubjectGrades(dated, expanded == key, label, open) {
                        expanded = if (expanded == key) null else key
                    }
                }
            }
        }
    }
}

@Composable
private fun YearButton(text: String, selected: Boolean, menu: Boolean,
                       description: String = "Выбор учебного года", click: () -> Unit) {
    val tint by animateColorAsState(if (selected) inverseInk else ink, tween(190), label = "filterText")
    val fill by animateColorAsState(if (selected) actionInk else panel, tween(190), label = "filter")
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(fill).selectable(selected, role = Role.Button, onClick = click)
        .heightIn(min = 44.dp).padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, color = tint,
            fontSize = if (text.length > 9) 12.sp else 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (menu) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.KeyboardArrowDown, description, Modifier.size(18.dp), tint = tint)
        }
    }
}

@Composable
private fun SubjectGrades(days: List<JournalDay>, expanded: Boolean, term: String,
                          open: (JournalDay, Int) -> Unit, toggle: () -> Unit) {
    val total = remember(days) { days.sumOf { it.values.size } }
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().animateContentSize(tween(235)).padding(bottom = if (expanded) 4.dp else 16.dp)) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle)
                .semantics { stateDescription = if (expanded) "Раскрыто" else "Свёрнуто" }
                .heightIn(min = 52.dp).padding(start = 17.dp, end = 17.dp, top = 16.dp, bottom = 13.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(days.first().title, fontSize = 17.sp, lineHeight = 22.sp,
                        fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp)
                    if (term.isNotBlank()) Text(term, Modifier.padding(top = 4.dp), color = muted,
                        style = MaterialTheme.typography.labelMedium)
                }
                if (term.isNotBlank()) {
                    val rating = days.firstOrNull { it.rating.isNotBlank() }?.rating ?: "—"
                    Column(Modifier.padding(horizontal = 8.dp).background(accent.copy(.09f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Рейтинг", color = accent, fontSize = 11.sp, lineHeight = 14.sp)
                        Text(rating, color = accent, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)
                    }
                }
                Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    if (expanded) "Свернуть" else "Все оценки с датами", tint = muted)
            }
            if (expanded) {
                days.forEach { day ->
                    val groups = day.groups()
                    groups.forEach { indices ->
                        val index = indices.first()
                        Divider(Modifier.padding(horizontal = 17.dp), color = rule)
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Открыть занятие") {
                            open(day, index)
                        }.semantics { contentDescription = indices.joinToString(". ") { gradeDescription(day, it) } }
                            .heightIn(min = 54.dp).padding(horizontal = 17.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(day.key.date.format(dateFormat), color = ink, style = MaterialTheme.typography.bodyMedium)
                                if (groups.size > 1) day.starts.getOrNull(index)?.takeIf {
                                    it.isNotBlank() && it != "00:00"
                                }?.let { Note(it) }
                            }
                            Row(Modifier.widthIn(max = 166.dp).horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                indices.forEach { GradeBadge(day.values[it]) }
                            }
                        }
                    }
                }
            } else {
                FlowRow(Modifier.padding(horizontal = 17.dp), horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    var shown = 0
                    for (day in days) {
                        if (shown >= 6) break
                        for (index in 0 until minOf(day.values.size, 6 - shown)) {
                            JournalBadge(day, index, open)
                            shown++
                        }
                    }
                    if (total > 6) GradeBadge("+${total - 6}", Modifier.clip(RoundedCornerShape(11.dp))
                        .clickable(role = Role.Button, onClickLabel = "Все оценки с датами", onClick = toggle))
                }
            }
        }
    }
}

private fun gradeDescription(day: JournalDay, index: Int) =
    "Оценка " + day.values[index] + ", " + day.title + ", " +
        day.key.date.format(dateFormat) + ", запись " + (index + 1)

@Composable
private fun JournalBadge(day: JournalDay, index: Int, open: (JournalDay, Int) -> Unit) {
    val label = gradeDescription(day, index)
    GradeBadge(day.values[index], Modifier.clip(RoundedCornerShape(11.dp))
        .clickable(role = Role.Button, onClickLabel = "Открыть занятие") { open(day, index) }
        .semantics { contentDescription = label })
}
