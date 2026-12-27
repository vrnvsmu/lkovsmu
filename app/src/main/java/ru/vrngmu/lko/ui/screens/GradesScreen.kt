package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vrngmu.lko.data.model.SemesterGrades
import ru.vrngmu.lko.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(
    semesterGrades: List<SemesterGrades>
) {
    // Список семестров: 1, 2, 3, 4
    val availableSemesters = if (semesterGrades.isNotEmpty()) {
        semesterGrades.map { it.semesterNum }.sorted()
    } else {
        listOf(1, 2, 3, 4)
    }

    var selectedSemester by remember { mutableStateOf(availableSemesters.lastOrNull() ?: 4) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateLight)
            .padding(16.dp)
    ) {
        Text(
            text = "Зачётная книжка",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = SlateDark,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Горизонтальный переключатель семестров (1, 2, 3, 4 семестры)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            availableSemesters.forEach { semNum ->
                val isSelected = selectedSemester == semNum
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedSemester = semNum },
                    label = {
                        Text(
                            text = "$semNum Семестр",
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IndigoPrimary,
                        selectedLabelColor = Color.White,
                        containerColor = Color.White,
                        labelColor = SlateDark
                    ),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        }

        val currentSemesterData = semesterGrades.find { it.semesterNum == selectedSemester }

        if (currentSemesterData == null || currentSemesterData.grades.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "📖", fontSize = 36.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "В $selectedSemester семестре записей не найдено",
                        color = SlateMedium,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(currentSemesterData.grades) { grade ->
                    val isExam = grade.type.lowercase().contains("экзамен")
                    val isDiffZachet = grade.type.lowercase().contains("диф")

                    val cardBg = when {
                        isExam -> Color(0xFFFAF5FF) // Сиреневый для Экзамена
                        isDiffZachet -> Color(0xFFFFFBEB) // Нежно-оранжевый для Диф. зачёта
                        else -> Color(0xFFF0FDF4) // Нежно-зелёный для Обычного зачёта
                    }

                    val cardBorder = when {
                        isExam -> androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE9D5FF))
                        isDiffZachet -> androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFDE68A))
                        else -> androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFBBF7D0))
                    }

                    val (badgeBg, badgeText) = when {
                        isExam -> Pair(Color(0xFFF3E8FF), Color(0xFF7E22CE))
                        isDiffZachet -> Pair(AmberLight, AmberWarning)
                        else -> Pair(EmeraldLight, EmeraldSuccess)
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = cardBg),
                        border = cardBorder,
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = grade.disciplineName,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SlateDark,
                                    modifier = Modifier.weight(1f)
                                )

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = badgeBg,
                                    modifier = Modifier.padding(start = 8.dp)
                                ) {
                                    Text(
                                        text = grade.gradeValue,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeText
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Форма: ${grade.type}",
                                    fontSize = 12.sp,
                                    color = SlateMedium
                                )
                                Text(
                                    text = "Часы: ${grade.hours} (${grade.credits} з.е.)",
                                    fontSize = 12.sp,
                                    color = SlateMedium
                                )
                            }

                            if (grade.teacher.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Преподаватель: ${grade.teacher}",
                                    fontSize = 12.sp,
                                    color = SlateMedium
                                )
                            }

                            if (grade.date.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Дата сдачи: ${grade.date}",
                                    fontSize = 11.sp,
                                    color = SlateMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
