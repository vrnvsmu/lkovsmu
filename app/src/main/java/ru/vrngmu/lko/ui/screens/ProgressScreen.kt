@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.*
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
                            book: @Composable () -> Unit) {
    var page by rememberSaveable { mutableStateOf(0) }
    val pages = rememberSaveableStateHolder()
    var picked by remember { mutableStateOf<Pair<JournalDay, Int>?>(null) }
    picked?.let { (day, index) ->
        JournalLessonDetail(day, index, loadLesson) { picked = null }
    }
    Column(Modifier.fillMaxSize()) {
        LensBar(listOf("Журнал", "Зачётка"), page,
            Modifier.padding(start = 17.dp, end = 17.dp, top = 5.dp)) { page = it }
        Crossfade(page, Modifier.weight(1f), animationSpec = tween(220), label = "grades") { tab ->
            pages.SaveableStateProvider(tab) {
                if (tab == 0) StudentJournal(course, load, { day, index -> picked = day to index }) else book()
            }
        }
    }
}

@Composable
private fun StudentJournal(course: Int, load: suspend (YearMonth, Boolean) -> List<JournalDay>,
                           open: (JournalDay, Int) -> Unit) {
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
    var rows by remember(periods) { mutableStateOf(emptyMap<YearMonth, List<JournalDay>>()) }
    var failed by remember(periods) { mutableStateOf(emptyList<YearMonth>()) }
    var done by remember(periods) { mutableStateOf(0) }
    var request by remember(periods) { mutableStateOf(0) }
    val currentLoad by rememberUpdatedState(load)
    LaunchedEffect(periods, request) {
        val missing = mutableListOf<YearMonth>()
        failed = emptyList()
        done = 0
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
                rows = rows + (month to result)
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
            done = i + 1
        }
        failed = missing
        done = periods.size
    }

    val subjects = remember(rows) {
        rows.values.flatten().sortedByDescending { it.key.date }.groupBy { it.key.subject }
            .values.sortedWith(compareByDescending<List<JournalDay>> { it.first().key.date }.thenBy { it.first().title })
    }
    val filtered = subjects.filter { it.first().title.contains(query.trim(), ignoreCase = true) }
    val loading = done < periods.size
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                var showYears by remember { mutableStateOf(false) }
                Box {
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
                Box {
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
                if (years.size > 1) YearButton("Все годы", allYears, false) {
                    allYears = !allYears
                    half = 0
                }
            }
            AnimatedVisibility(search) {
                Box(Modifier.padding(top = 8.dp)) { Field(query, "Название предмета", { query = it }) }
            }
            Spacer(Modifier.height(4.dp))
            val total = filtered.sumOf { group -> group.sumOf { it.values.size } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Оценки", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text(total.toString(), Modifier.background(accent.copy(.12f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp), color = accent,
                    style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(10.dp))
                Note("Предметов  ${filtered.size}")
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { search = !search; if (!search) query = "" }) {
                    Icon(if (search) Icons.Outlined.Close else Icons.Outlined.Search, "Поиск по предметам", tint = ink)
                }
                IconButton(enabled = !loading, onClick = { request++ }) {
                    Icon(Icons.Outlined.Refresh, "Обновить оценки", tint = if (loading) muted else ink)
                }
            }
            if (loading) LinearProgressIndicator((done.toFloat() / periods.size).coerceIn(0f, 1f),
                Modifier.fillMaxWidth().padding(top = 4.dp).semantics {
                    stateDescription = "Загружено месяцев $done из ${periods.size}"
                })
        }
        // Keep controls mounted and animate them independently of the period's list.
        key(periods) {
            val list = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = gaps) {
                if (failed.isNotEmpty()) item {
                    val label = failed.take(3).joinToString(", ") { it.format(monthFormat) } +
                        if (failed.size > 3) " и ещё ${failed.size - 3}" else ""
                    InfoRow("Не удалось обновить $label", "Повторить", Icons.Outlined.Refresh) { request++ }
                }
                if (!loading && filtered.isEmpty() && failed.isEmpty()) item {
                    InfoRow(if (query.isBlank()) "За этот период оценок нет" else "Предмет не найден")
                }
                items(filtered, key = { it.first().key.subject }) { days ->
                    val key = days.first().key.subject
                    SubjectGrades(days, expanded == key, open) { expanded = if (expanded == key) null else key }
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
    Row(Modifier.clip(CircleShape).background(fill).selectable(selected, role = Role.Button, onClick = click)
        .animateContentSize(tween(190)).heightIn(min = 44.dp).padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = tint)
        if (menu) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.KeyboardArrowDown, description, Modifier.size(18.dp), tint = tint)
        }
    }
}

@Composable
private fun SubjectGrades(days: List<JournalDay>, expanded: Boolean,
                          open: (JournalDay, Int) -> Unit, toggle: () -> Unit) {
    val total = days.sumOf { it.values.size }
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().animateContentSize(tween(235)).padding(bottom = if (expanded) 4.dp else 16.dp)) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle)
                .semantics { stateDescription = if (expanded) "Раскрыто" else "Свёрнуто" }
                .heightIn(min = 52.dp).padding(start = 17.dp, end = 17.dp, top = 16.dp, bottom = 13.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(days.first().title, Modifier.weight(1f), fontSize = 17.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp)
                Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    if (expanded) "Свернуть" else "Все оценки с датами", tint = muted)
            }
            if (expanded) {
                days.forEach { day ->
                    // Each mark owns one full-width target, even on dates with repeated marks.
                    day.values.forEachIndexed { index, value ->
                        Divider(Modifier.padding(horizontal = 17.dp), color = rule)
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Открыть занятие") {
                            open(day, index)
                        }.semantics { contentDescription = gradeDescription(day, index) }
                            .heightIn(min = 54.dp).padding(horizontal = 17.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(day.key.date.format(dateFormat), Modifier.weight(1f), color = ink,
                                style = MaterialTheme.typography.bodyMedium)
                            if (day.values.size > 1) {
                                Note("${index + 1} из ${day.values.size}")
                                Spacer(Modifier.width(12.dp))
                            }
                            GradeBadge(value)
                            Icon(Icons.Outlined.KeyboardArrowRight, null, Modifier.padding(start = 8.dp).size(18.dp), tint = muted)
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
