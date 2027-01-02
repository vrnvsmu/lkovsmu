package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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
    val numbers = remember(semesterGrades) { semesterGrades.map { it.semesterNum }.distinct().sortedDescending() }
    var semester by rememberSaveable { mutableStateOf(if (showAll) null else numbers.firstOrNull()) }
    val selected = remember(semesterGrades, semester) { semesterGrades.filter { semester == null || it.semesterNum == semester }
        .sortedByDescending { it.semesterNum } }
    val filters = listOf("Все") + numbers.map { "$it семестр" }
    var detail by remember { mutableStateOf<Grade?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 17.dp)) {
        if (!showAll) Heading("Зачётная книжка")
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                Options(filters, semester?.let { "$it семестр" } ?: "Все") {
                    semester = it.substringBefore(" ").toIntOrNull()
                }
            }
            if (refresh != null) IconButton(onClick = refresh) {
                Icon(Icons.Outlined.Refresh, "Обновить зачётку")
            }
        }
        key(semester) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp), verticalArrangement = gaps) {
                if (selected.all { it.grades.isEmpty() }) item { InfoRow("Оценок пока нет") }
                for (term in selected) {
                    item(key = "term:${term.semesterNum}") { Title("${term.semesterNum} семестр" + if (term.courseNum > 0) "  ·  ${term.courseNum} курс" else "") }
                    itemsIndexed(term.grades, key = { index, _ -> "grade:${term.semesterNum}:$index" }) { _, g ->
                        Glass(Modifier.fillMaxWidth(), onClick = { detail = g }) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(g.disciplineName, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp, letterSpacing = (-.3).sp)
                                Note(listOf(g.type, g.date).filter(String::isNotBlank).joinToString("   ·   "))
                                ExamResult(g.gradeValue)
                            }
                        }
                    }
                }
            }
        }
    }
    detail?.let { g ->
        AcademicSheet({ detail = null }) { close -> ExamPanel(g, close) }
    }
}

@Composable
internal fun ExamPanel(grade: Grade, dismiss: () -> Unit) {
    AcademicPanel(grade.type.ifBlank { "Аттестация" }, grade.date, grade.disciplineName, dismiss, footer = {
        val fields = listOf("Часы" to grade.hours, "Зачётные единицы" to grade.credits)
            .filter { it.second.isNotBlank() }
        if (fields.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = gaps) {
            fields.forEach { (label, value) ->
                Column(Modifier.weight(1f).background(panel, RoundedCornerShape(20.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Note(label)
                    Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = ink)
                }
            }
        }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Note("Результат")
            ExamResult(grade.gradeValue, true)
        }
        if (grade.teacher.isNotBlank()) {
            Divider(color = rule)
            PanelLine {
                Icon(Icons.Outlined.Person, "Преподаватель", Modifier.size(21.dp), tint = muted)
                Text(grade.teacher, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

internal fun examScore(value: String): String = when (val v = value.trim().lowercase().replace('ё','е')) {
    "отлично", "зачет", "зачтено", "зачтена", "зачтен", "зачетно" -> "5"
    "хорошо" -> "4"
    "удовлетворительно" -> "3"
    "неудовлетворительно", "не зачтено", "незачтено", "не зачет", "незачет", "неявка" -> "2"
    else -> v
}

@Composable
private fun ExamResult(value: String, large: Boolean = false) {
    val fill = gradeTint(examScore(value))
    Text(value.ifBlank { "Без оценки" },
        Modifier.background(fill ?: MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        fontSize = if (large) 23.sp else 15.sp, lineHeight = if (large) 29.sp else 20.sp,
        color = if (fill == null) ink else tagInk, fontWeight = FontWeight.SemiBold)
}
