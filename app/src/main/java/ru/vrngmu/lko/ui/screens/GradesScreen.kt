package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

@Composable
fun GradesScreen(semesterGrades: List<SemesterGrades>, showAll: Boolean = false, refresh: (() -> Unit)? = null) {
    val numbers = semesterGrades.map { it.semesterNum }.distinct().sortedDescending()
    var semester by rememberSaveable { mutableStateOf(if (showAll) null else numbers.firstOrNull()) }
    val selected = semesterGrades.filter { semester == null || it.semesterNum == semester }
        .sortedByDescending { it.semesterNum }
    val filters = listOf("Все") + numbers.map { "$it семестр" }
    var detail by remember { mutableStateOf<Grade?>(null) }
    // A semester switch replaces the whole list, including its section headings.
    key(semester) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pageInsets, verticalArrangement = gaps) {
            if (!showAll) item { Heading("Зачётная книжка") }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Options(filters, semester?.let { "$it семестр" } ?: "Все") {
                            semester = it.substringBefore(" ").toIntOrNull()
                        }
                    }
                    if (refresh != null) IconButton(onClick = refresh) {
                        Icon(Icons.Outlined.Refresh, "Обновить зачётку")
                    }
                }
            }
            if (selected.all { it.grades.isEmpty() }) item { InfoRow("Оценок пока нет") }
            for (term in selected) {
                item { Title("${term.semesterNum} семестр" + if (term.courseNum > 0) "  ·  ${term.courseNum} курс" else "") }
                items(term.grades) { g ->
                    Glass(Modifier.fillMaxWidth(), onClick = { detail = g }) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(g.disciplineName, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp, letterSpacing = (-.3).sp)
                            Note(listOf(g.type, g.date).filter(String::isNotBlank).joinToString("   ·   "))
                            Text(g.gradeValue.ifBlank { "Без оценки" }, Modifier.background(accent.copy(.11f), CircleShape)
                                .padding(horizontal = 9.dp, vertical = 4.dp), color = accent, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
    detail?.let { g ->
        Detail(g.disciplineName, { detail = null }) {
            Facts("Результат" to g.gradeValue, "Форма контроля" to g.type, "Преподаватель" to g.teacher,
                "Дата сдачи" to g.date, "Часы" to g.hours, "Зачётные единицы" to g.credits)
        }
    }
}
