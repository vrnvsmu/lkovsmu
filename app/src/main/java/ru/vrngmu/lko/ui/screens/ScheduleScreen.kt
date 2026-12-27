package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vrngmu.lko.data.model.ScheduleEntry
import ru.vrngmu.lko.ui.theme.*

private val monthNames = listOf(
    "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
    "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    schedule: List<ScheduleEntry>,
    selectedGroup: String,
    scheduleMessage: String?,
    currentMonthIndex: Int,
    currentYear: Int,
    onNextMonth: (String) -> Unit,
    onPrevMonth: (String) -> Unit,
    onGroupSelected: (String) -> Unit = {}
) {
    var searchMode by remember { mutableStateOf(0) } // 0 = По группе, 1 = По преподавателю, 2 = По предмету

    var groupSearch by remember(selectedGroup) { mutableStateOf(selectedGroup) }
    var teacherSearch by remember { mutableStateOf("") }
    var subjectSearch by remember { mutableStateOf("") }

    var selectedTypeFilter by remember { mutableStateOf("Все") }
    var selectedLesson by remember { mutableStateOf<ScheduleEntry?>(null) }

    val allGroupsList = listOf(
        "П-301", "П-302", "П-303", "П-304", 
        "М-301", "М-302", "М-303", 
        "СТОМ-301", "СТОМ-302", 
        "Л-301", "Л-302", "Л-303", "Л-304", "Л-305",
        "КП-301", "МП-301", "ФАРМ-301"
    )
    val filterTypes = listOf("Все", "Лекция", "Практическое занятие", "Семинар", "Лабораторное занятие", "Экзамен")

    // Фильтрация с учетом выбранного месяца, года, режимов поиска и типа занятия
    val filteredSchedule = remember(schedule, currentMonthIndex, currentYear, searchMode, groupSearch, teacherSearch, subjectSearch, selectedTypeFilter) {
        val currentGroup = groupSearch.trim().uppercase()

        schedule.filter { entry ->
            // Сначала строго проверяем месяц и год!
            val dateParts = entry.date.split(".")
            val matchesMonth = dateParts.size >= 3 &&
                    dateParts[1].toIntOrNull() == (currentMonthIndex + 1) &&
                    dateParts[2].toIntOrNull() == currentYear

            if (!matchesMonth) return@filter false

            val matchesSearch = when (searchMode) {
                0 -> {
                    currentGroup.isEmpty() || currentGroup == "ВСЕ" || entry.group.equals(currentGroup, ignoreCase = true)
                }
                1 -> teacherSearch.isEmpty() || entry.teacher.contains(teacherSearch, ignoreCase = true)
                else -> subjectSearch.isEmpty() || entry.discipline.contains(subjectSearch, ignoreCase = true) || entry.room.contains(subjectSearch, ignoreCase = true)
            }

            val matchesType = selectedTypeFilter == "Все" || entry.type.contains(selectedTypeFilter, ignoreCase = true)

            matchesSearch && matchesType
        }
    }

    // Модальное окно "Информация о событии" (Карточка занятия)
    selectedLesson?.let { lesson ->
        AlertDialog(
            onDismissRequest = { selectedLesson = null },
            confirmButton = {
                TextButton(onClick = { selectedLesson = null }) {
                    Text("Закрыть", color = IndigoPrimary, fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Text(
                    text = "Информация о событии",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = SlateDark
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Дата", fontSize = 11.sp, color = SlateMedium)
                            Text(lesson.date, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SlateDark)
                        }
                        Column {
                            Text("День", fontSize = 11.sp, color = SlateMedium)
                            Text(lesson.dayOfWeek, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SlateDark)
                        }
                        Column {
                            Text("Начало", fontSize = 11.sp, color = SlateMedium)
                            Text(lesson.time.split("-").firstOrNull()?.trim().orEmpty(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SlateDark)
                        }
                        Column {
                            Text("Окончание", fontSize = 11.sp, color = SlateMedium)
                            Text(lesson.time.split("-").lastOrNull()?.trim().orEmpty(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SlateDark)
                        }
                    }

                    Divider(color = SlateLight)

                    Column {
                        Text("Дисциплина", fontSize = 11.sp, color = SlateMedium)
                        Text(lesson.discipline, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = SlateDark)
                    }

                    Column {
                        Text("Тип", fontSize = 11.sp, color = SlateMedium)
                        Text(lesson.type, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = SlateDark)
                    }

                    Column {
                        Text("Преподаватель", fontSize = 11.sp, color = SlateMedium)
                        Text(
                            text = lesson.teacher.ifEmpty { "Не назначен (уточняется деканатом)" },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (lesson.teacher.isEmpty()) AmberWarning else SlateDark
                        )
                    }

                    Column {
                        Text("Адрес", fontSize = 11.sp, color = SlateMedium)
                        Text(lesson.address, fontSize = 13.sp, color = SlateDark)
                    }

                    Column {
                        Text("Аудитория / URL", fontSize = 11.sp, color = SlateMedium)
                        Text(lesson.room, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = SlateDark)
                    }

                    Column {
                        Text("Группа", fontSize = 11.sp, color = SlateMedium)
                        Text(
                            text = lesson.group.ifEmpty { groupSearch },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = IndigoPrimary
                        )
                    }
                }
            },
            shape = RoundedCornerShape(20.dp),
            containerColor = Color.White
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateLight)
            .padding(16.dp)
    ) {
        Text(
            text = "Расписание занятий",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = SlateDark,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        // Селектор Месяца и Года
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onPrevMonth(groupSearch) }) {
                    Text(text = "◀", color = IndigoPrimary, fontSize = 16.sp)
                }

                Text(
                    text = "${monthNames.getOrElse(currentMonthIndex) { "Сентябрь" }} $currentYear",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = IndigoPrimary
                )

                IconButton(onClick = { onNextMonth(groupSearch) }) {
                    Text(text = "▶", color = IndigoPrimary, fontSize = 16.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3 вкладки поиска: По группе / По преподавателю / По предмету
        TabRow(
            selectedTabIndex = searchMode,
            containerColor = Color.White,
            contentColor = IndigoPrimary,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White, RoundedCornerShape(12.dp))
        ) {
            Tab(
                selected = searchMode == 0,
                onClick = { searchMode = 0 },
                text = { Text("По группе", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = searchMode == 1,
                onClick = { searchMode = 1 },
                text = { Text("По преподу", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = searchMode == 2,
                onClick = { searchMode = 2 },
                text = { Text("По предмету", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Строки ввода
        when (searchMode) {
            0 -> {
                Column {
                    OutlinedTextField(
                        value = groupSearch,
                        onValueChange = { groupSearch = it },
                        placeholder = { Text("Номер группы (например, П-301)", fontSize = 13.sp) },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = {
                                if (groupSearch.isNotBlank()) {
                                    onGroupSelected(groupSearch.trim().uppercase())
                                }
                            }) {
                                Text("🔍", fontSize = 14.sp)
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            if (groupSearch.isNotBlank()) {
                                onGroupSelected(groupSearch.trim().uppercase())
                            }
                        }),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = TextFieldDefaults.outlinedTextFieldColors(
                            containerColor = Color.White,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBorderColor = IndigoPrimary
                        )
                    )

                    // Выдаем похожие варианты, когда начинаем писать!
                    val suggestions = remember(groupSearch) {
                        val query = groupSearch.trim().uppercase()
                        if (query.isNotEmpty() && !allGroupsList.contains(query)) {
                            allGroupsList.filter { it.contains(query) }
                        } else {
                            emptyList()
                        }
                    }

                    if (suggestions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                suggestions.take(5).forEach { group ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                groupSearch = group
                                                onGroupSelected(group)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("👥  ", fontSize = 14.sp)
                                        Text(
                                            text = group,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = SlateDark
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                OutlinedTextField(
                    value = teacherSearch,
                    onValueChange = { teacherSearch = it },
                    placeholder = { Text("ФИО преподавателя (например, Лозинская)", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = TextFieldDefaults.outlinedTextFieldColors(
                        containerColor = Color.White,
                        unfocusedBorderColor = Color.Transparent,
                        focusedBorderColor = IndigoPrimary
                    )
                )
            }
            2 -> {
                OutlinedTextField(
                    value = subjectSearch,
                    onValueChange = { subjectSearch = it },
                    placeholder = { Text("Название предмета или аудитория...", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = TextFieldDefaults.outlinedTextFieldColors(
                        containerColor = Color.White,
                        unfocusedBorderColor = Color.Transparent,
                        focusedBorderColor = IndigoPrimary
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Фильтры по типу занятий
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            filterTypes.forEach { type ->
                val isSelected = selectedTypeFilter == type
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedTypeFilter = type },
                    label = {
                        Text(
                            text = type,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IndigoPrimary,
                        selectedLabelColor = Color.White,
                        containerColor = Color.White,
                        labelColor = SlateDark
                    ),
                    shape = RoundedCornerShape(10.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (filteredSchedule.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "📅", fontSize = 36.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = scheduleMessage ?: "Занятия не найдены",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = SlateDark
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (scheduleMessage == null) "Проверьте месяц, группу и фильтры" else "",
                        fontSize = 12.sp,
                        color = SlateMedium
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filteredSchedule) { entry ->
                    Card(
                        onClick = { selectedLesson = entry },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${entry.date} (${entry.dayOfWeek})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = IndigoPrimary
                                )
                                Text(
                                    text = "⏰ ${entry.time}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SlateDark
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = entry.discipline,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = SlateDark
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            val typeBadgeColor = when {
                                entry.type.contains("Лекция") || entry.type.contains("Л") -> Pair(EmeraldLight, EmeraldSuccess)
                                entry.type.contains("Семинар") || entry.type.contains("С") -> Pair(AmberLight, AmberWarning)
                                entry.type.contains("Лаборатор") -> Pair(IndigoBackground, IndigoPrimary)
                                else -> Pair(SlateLight, SlateDark)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = typeBadgeColor.first
                                    ) {
                                        Text(
                                            text = if (entry.type == "Лекция") "Лекция" else entry.type,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = typeBadgeColor.second
                                        )
                                    }

                                    if (entry.room.isNotEmpty()) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "🚪 ${entry.room}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = SlateDark
                                        )
                                    }
                                }

                                // Кнопка "i" для вызова модального окна
                                Box(
                                    modifier = Modifier
                                        .background(IndigoBackground, shape = CircleShape)
                                        .size(26.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "ℹ",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = IndigoPrimary
                                    )
                                }
                            }

                            if (entry.address.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "📍 ${entry.address}",
                                    fontSize = 12.sp,
                                    color = SlateMedium
                                )
                            }

                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "👤 Преподаватель: ${entry.teacher.ifEmpty { "Не назначен" }}",
                                fontSize = 12.sp,
                                color = if (entry.teacher.isEmpty()) AmberWarning else SlateMedium,
                                fontWeight = if (entry.teacher.isEmpty()) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    }
}
