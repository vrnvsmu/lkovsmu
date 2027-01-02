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
import ru.vrngmu.lko.ui.theme.*

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale("ru"))
private val fullDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale("ru"))

@Composable
internal fun WeekJournal(load: suspend (LocalDate) -> List<WeekSubject>,
                         open: (JournalDay, Int) -> Unit) {
    val context = LocalContext.current
    val today = LocalDate.now(ZoneId.of("Europe/Moscow"))
    var anchor by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    val selected = LocalDate.ofEpochDay(anchor)
    val monday = selected.with(DayOfWeek.MONDAY)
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
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ anchor -= 7L }) { Icon(Icons.Outlined.KeyboardArrowLeft, "Предыдущая неделя") }
            val start = monday.format(if (monday.year == sunday.year) shortDate else fullDate)
            TextButton(onClick = {
                DatePickerDialog(context, { _, y, m, d -> anchor = LocalDate.of(y, m + 1, d).toEpochDay() },
                    selected.year, selected.monthValue - 1, selected.dayOfMonth).show()
            }, modifier = Modifier.weight(1f)) {
                Text("$start – ${sunday.format(fullDate)}", color = ink, fontWeight = FontWeight.SemiBold)
                Icon(Icons.Outlined.KeyboardArrowDown, "Выбрать дату", tint = ink)
            }
            IconButton({ anchor += 7L }) { Icon(Icons.Outlined.KeyboardArrowRight, "Следующая неделя") }
            TextButton({ anchor = today.toEpochDay() }) { Text("Сегодня", color = accent) }
            IconButton({ search = !search; if (!search) query = "" }) {
                Icon(if (search) Icons.Outlined.Close else Icons.Outlined.Search, "Поиск по предметам")
            }
            IconButton({ request++ }) { Icon(Icons.Outlined.Refresh, "Обновить неделю") }
        }
        if (search) {
            Field(query, "Название предмета", { query = it })
            Spacer(Modifier.height(8.dp))
        }
        val visible = rows.orEmpty().filter { it.title.contains(query.trim(), true) }
        when {
            failed -> InfoRow("Не удалось загрузить неделю", "Повторить", Icons.Outlined.Refresh) { request++ }
            rows == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            visible.isEmpty() -> InfoRow(if (query.isBlank()) "На этой неделе занятий нет" else "Предмет не найден")
            else -> key(monday, query) {
                val dates = List(7) { monday.plusDays(it.toLong()) }
                BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = 14.dp)) {
                    val width = maxOf(maxWidth, 560.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))
                    Column(Modifier.clip(RoundedCornerShape(20.dp)).background(panel)
                        .horizontalScroll(rememberScrollState()).width(width)) {
                        WeekLine(dates, today, null, open)
                        LazyColumn(Modifier.weight(1f, fill = false)) {
                            items(visible) { subject ->
                                Divider(color = rule)
                                WeekLine(dates, today, subject, open)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekLine(dates: List<LocalDate>, today: LocalDate, row: WeekSubject?,
                     open: (JournalDay, Int) -> Unit) {
    val highlight = accent.copy(.09f)
    val quiet = muted.copy(.045f)
    val line = rule
    // FlowRow needs the actual column width to determine its height. Measure
    // content normally and paint full-height separators after the tallest cell wins.
    Row(Modifier.fillMaxWidth().background(if (row == null) accent.copy(.055f) else panel)
        .drawBehind {
            val column = size.width / 10f
            dates.forEachIndexed { index, date ->
                val x = column * (3 + index)
                val color = when {
                    date == today -> highlight
                    row != null && date !in row.cells -> quiet
                    else -> Color.Transparent
                }
                drawRect(color, Offset(x, 0f), Size(column, size.height))
                drawLine(line, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            }
        }, verticalAlignment = Alignment.CenterVertically) {
        Text(row?.title ?: "Дисциплина", Modifier.weight(3f).padding(horizontal = 12.dp, vertical = 10.dp),
            color = if (row == null) muted else ink, style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium)
        dates.forEachIndexed { index, date ->
            val day = row?.cells?.get(date)
            Box(Modifier.weight(1f).heightIn(min = 56.dp).padding(horizontal = 2.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center) {
                if (row == null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(listOf("Пн","Вт","Ср","Чт","Пт","Сб","Вс")[index], color = muted,
                        style = MaterialTheme.typography.labelMedium)
                    Text(date.dayOfMonth.toString(), fontWeight = FontWeight.Bold,
                        color = if (date == today) accent else ink)
                } else if (day != null && day.values.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        day.values.forEachIndexed { i, value ->
                            val label = "${row.title}, ${date.format(fullDate)}, " +
                                if (value == "Н") "отсутствие" else "оценка $value"
                            val fill = gradeTint(value)
                            Box(Modifier.clip(RoundedCornerShape(10.dp))
                                .background(fill ?: MaterialTheme.colorScheme.surfaceVariant)
                                .clickable(role = Role.Button, onClickLabel = "Открыть занятие") { open(day, i) }
                                .semantics { contentDescription = label }
                                .sizeIn(minWidth = 31.dp, minHeight = 34.dp).padding(4.dp),
                                contentAlignment = Alignment.Center) {
                                Text(value, fontWeight = FontWeight.SemiBold,
                                    color = if (value == "Н") Color(0xFFB41126) else if (fill == null) ink else tagInk)
                            }
                        }
                    }
                }
            }
        }
    }
}
