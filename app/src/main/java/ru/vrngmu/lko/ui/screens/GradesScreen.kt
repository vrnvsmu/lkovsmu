package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

@Composable
fun GradesScreen(semesterGrades: List<SemesterGrades>) {
    val numbers = semesterGrades.map { it.semesterNum }.distinct().sortedDescending()
    var semester by rememberSaveable { mutableStateOf(numbers.firstOrNull()) }
    val selected = semesterGrades.firstOrNull { it.semesterNum == semester }
    var detail by remember { mutableStateOf<Grade?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pageInsets, verticalArrangement = gaps) {
        item { Heading("Зачётная книжка", selected?.courseNum?.takeIf { it > 0 }?.let { "$it курс" }.orEmpty()) }
        item {
            Options(numbers.map { "$it семестр" }, "$semester семестр") { semester = it.substringBefore(" ").toInt() }
        }
        if (selected == null || selected.grades.isEmpty()) item { InfoRow("Оценок пока нет") }
        else items(selected.grades) { g ->
            Glass(Modifier.fillMaxWidth(), onClick = { detail = g }) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(g.disciplineName, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp, letterSpacing = (-.3).sp)
                    Note(listOf(g.type, g.date).filter(String::isNotBlank).joinToString("   ·   "))
                    Text(g.gradeValue.ifBlank { "Без оценки" }, Modifier.background(honey, CircleShape)
                        .padding(horizontal = 9.dp, vertical = 4.dp), color = tagInk, fontWeight = FontWeight.Medium)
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
