@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.vrngmu.lko.ui.screens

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
import ru.vrngmu.lko.data.api.JournalDay
import ru.vrngmu.lko.data.api.GradeLesson
import ru.vrngmu.lko.data.api.SessionExpired
import ru.vrngmu.lko.ui.theme.*

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale("ru"))
private val monthFormat = DateTimeFormatter.ofPattern("LLL yyyy", Locale("ru"))
private fun academicYear(now: YearMonth) = if (now.monthValue >= 9) now.year else now.year - 1

internal fun journalPeriods(now: YearMonth, startYear: Int, throughYear: Int): List<YearMonth> {
    val end = minOf(now, YearMonth.of(throughYear + 1, 8))
    val start = YearMonth.of(startYear, 9)
    return generateSequence(end) { it.minusMonths(1) }.takeWhile { it >= start }.toList()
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
            Modifier.padding(start = 15.dp, end = 15.dp, top = 14.dp)) { page = it }
        Box(Modifier.weight(1f)) {
            pages.SaveableStateProvider(page) {
                if (page == 0) StudentJournal(course, load, { day, index -> picked = day to index }) else book()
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
    val year = if (allYears) 0 else selectedYear
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable(year) { mutableStateOf<String?>(null) }
    val periods = remember(now, year, first) {
        if (year == 0) journalPeriods(now, first, current) else journalPeriods(now, year, year)
    }
    val rows = remember(periods) { mutableStateMapOf<YearMonth, List<JournalDay>>() }
    var failed by remember(periods) { mutableStateOf(emptyList<YearMonth>()) }
    var done by remember(periods) { mutableStateOf(0) }
    var request by remember(periods) { mutableStateOf(0) }
    val currentLoad by rememberUpdatedState(load)
    LaunchedEffect(periods, request) {
        val missing = mutableListOf<YearMonth>()
        var consecutiveFailures = 0
        failed = emptyList()
        done = 0
        for ((i, month) in periods.withIndex()) {
            try {
                rows[month] = currentLoad(month, request > 0)
                consecutiveFailures = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                missing.add(month)
                consecutiveFailures++
                // Avoid hammering the portal if it is down or the session has expired.
                if (e is SessionExpired || consecutiveFailures >= 3) {
                    missing.addAll(periods.drop(i + 1))
                    break
                }
            }
            done = i + 1
        }
        failed = missing
        done = periods.size
    }

    val subjects by remember(rows) { derivedStateOf {
        rows.values.flatten().sortedByDescending { it.key.date }.groupBy { it.key.subject }
            .values.sortedWith(compareByDescending<List<JournalDay>> { it.first().key.date }.thenBy { it.first().title })
    } }
    val filtered = subjects.filter { it.first().title.contains(query.trim(), ignoreCase = true) }
    val loading = done < periods.size
    val list = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = pageInsets, verticalArrangement = gaps) {
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    var showYears by remember { mutableStateOf(false) }
                    Box {
                        YearButton("${selectedYear}/${(selectedYear + 1).toString().takeLast(2)}", !allYears, years.size > 1) {
                            if (years.size > 1) showYears = true
                        }
                        DropdownMenu(expanded = showYears, onDismissRequest = { showYears = false }) {
                            years.forEach { start ->
                                DropdownMenuItem(text = { Text("$start/${start + 1}") }, onClick = {
                                    showYears = false
                                    selectedYear = start
                                    allYears = false
                                })
                            }
                        }
                    }
                    if (years.size > 1) {
                        Spacer(Modifier.width(6.dp))
                        YearButton("Все годы", allYears, false) { allYears = !allYears }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { search = !search; if (!search) query = "" }) {
                        Icon(if (search) Icons.Outlined.Close else Icons.Outlined.Search, "Поиск по предметам", tint = ink)
                    }
                    IconButton(enabled = !loading, onClick = { request++ }) {
                        Icon(Icons.Outlined.Refresh, "Обновить оценки", tint = if (loading) muted else ink)
                    }
                }
                if (search) {
                    Spacer(Modifier.height(8.dp))
                    Field(query, "Название предмета", { query = it })
                }
                Spacer(Modifier.height(10.dp))
                val total = filtered.sumOf { group -> group.sumOf { it.values.size } }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Оценки", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Text(total.toString(), Modifier.background(honey, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 3.dp), color = tagInk,
                        style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                    Note(if (loading) "Загрузка  $done / ${periods.size}" else "Предметов  ${filtered.size}")
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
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

@Composable
private fun YearButton(text: String, selected: Boolean, menu: Boolean, click: () -> Unit) {
    val tint = if (selected) headerInk else ink
    val style = if (selected) Modifier.background(selectionBrush) else Modifier.border(1.dp, rule, CircleShape)
    Row(Modifier.clip(CircleShape).then(style).selectable(selected, role = Role.Button, onClick = click)
        .heightIn(min = 44.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = tint)
        if (menu) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.KeyboardArrowDown, "Выбор учебного года", Modifier.size(18.dp), tint = tint)
        }
    }
}

@Composable
private fun SubjectGrades(days: List<JournalDay>, expanded: Boolean,
                          open: (JournalDay, Int) -> Unit, toggle: () -> Unit) {
    val total = days.sumOf { it.values.size }
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = toggle)
                .semantics { stateDescription = if (expanded) "Раскрыто" else "Свёрнуто" }
                .heightIn(min = 52.dp).padding(start = 17.dp, end = 17.dp, top = 16.dp, bottom = 13.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(days.first().title, Modifier.weight(1f), fontSize = 18.sp, lineHeight = 23.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp)
                Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    if (expanded) "Свернуть" else "Все оценки с датами", tint = muted)
            }
            if (expanded) {
                days.forEach { day ->
                    Divider(Modifier.padding(horizontal = 17.dp), color = rule)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp).padding(top = 12.dp,
                        bottom = if (day == days.last()) 0.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(day.key.date.format(dateFormat), Modifier.weight(1f), color = muted,
                            style = MaterialTheme.typography.bodyMedium)
                        FlowRow(Modifier.widthIn(max = 165.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            day.values.indices.forEach { index -> JournalBadge(day, index, open) }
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

@Composable
private fun JournalBadge(day: JournalDay, index: Int, open: (JournalDay, Int) -> Unit) {
    val label = "Оценка " + day.values[index] + ", " + day.title + ", " +
        day.key.date.format(dateFormat) + ", запись " + (index + 1)
    GradeBadge(day.values[index], Modifier.clip(RoundedCornerShape(11.dp))
        .clickable(role = Role.Button, onClickLabel = "Открыть занятие") { open(day, index) }
        .semantics { contentDescription = label })
}
