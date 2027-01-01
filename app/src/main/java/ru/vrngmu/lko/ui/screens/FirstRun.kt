package ru.vrngmu.lko.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.ui.theme.*
import java.time.LocalDate

@Composable
internal fun LayoutPicker(plan: StudyPlan) {
    LensBar(listOf("Вверху", "Внизу"), if (plan.bottomControls) 1 else 0) { plan.placeControls(it == 1) }
}

@Composable
private fun Tip(icon: ImageVector, title: String, description: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(42.dp).background(accent.copy(.11f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(21.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Title(title)
            Text(description, color = muted, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}

@Composable
private fun LayoutPreview(bottom: Boolean) {
    val controls: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("  1д     7д     30д  ", Modifier.background(actionInk, CircleShape).padding(7.dp),
                color = inverseInk, fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Outlined.KeyboardArrowLeft, null)
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Outlined.KeyboardArrowRight, null)
        }
    }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background, RoundedCornerShape(22.dp))
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("14 сентября", Modifier.weight(1f), fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Icon(Icons.Outlined.Search, null)
            Spacer(Modifier.width(14.dp))
            Icon(Icons.Outlined.Notifications, null)
        }
        if (!bottom) controls()
        listOf("08:15" to "Фармакология", "11:00" to "Анатомия").forEach { (time, title) ->
            Row(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(14.dp)).padding(12.dp)) {
                Text(time, fontSize = 14.sp, color = accent)
                Spacer(Modifier.width(14.dp))
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (bottom) controls()
    }
}

@Composable
internal fun FirstRun(plan: StudyPlan, finish: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(0) }
    val titles = listOf("Где удобнее управлять?", "Как читать календарь", "Отметки и напоминания", "Расписание и оценки")
    val skip = { plan.completeGuide(); finish() }
    BackHandler { if (page > 0) page-- else skip() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${page + 1} из 4", color = muted)
                Spacer(Modifier.weight(1f))
                if (page < 3) TextButton(onClick = skip) { Text("Пропустить") } else ThemeMenu()
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) {
                    Box(Modifier.weight(1f).height(4.dp).background(if (it <= page) accent else rule, CircleShape))
                }
            }
            Crossfade(page, Modifier.weight(1f), animationSpec = tween(220), label = "guide") { step ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(titles[step], fontWeight = FontWeight.Bold, fontSize = 29.sp, lineHeight = 33.sp,
                        letterSpacing = (-.8).sp)
                    when (step) {
                        0 -> {
                            Text("Выберите, где будут дни недели, режимы просмотра и стрелки.", color = muted)
                            LayoutPicker(plan)
                            Glass(Modifier.fillMaxWidth()) {
                                Box(Modifier.padding(12.dp)) {
                                    Crossfade(plan.bottomControls, label = "layout") { LayoutPreview(it) }
                                }
                            }
                            Note("Месяц всегда раскрывается сверху. Поменять расположение можно в профиле.")
                        }
                        1 -> {
                            val monday = LocalDate.of(2026, 9, 14)
                            val rows = listOf(1, 2, 3, 4, 2).mapIndexed { i, n -> monday.plusDays(i.toLong()) to n }.toMap()
                            var selected by remember { mutableStateOf(monday.plusDays(2)) }
                            Glass(Modifier.fillMaxWidth()) {
                                Box(Modifier.padding(horizontal = 5.dp, vertical = 18.dp)) {
                                    CalendarGrid(selected, monday, false, rows.keys, setOf(monday.plusDays(2)),
                                        counts = rows, assessments = setOf(monday.plusDays(4))) { selected = it }
                                }
                            }
                            Tip(Icons.Outlined.DateRange,"Сколько пар","Число в углу показывает количество пар. Каждая пара заполняет четверть кольца. Попробуйте провести по датам.")
                            Tip(Icons.Outlined.Star,"Есть оценка","Черта под числом означает, что за этот день уже выставили оценку.")
                            Tip(Icons.Outlined.Info,"Зачёт или экзамен","В такой день счётчик пар красный. В расписании красным выделен и тип занятия.")
                        }
                        2 -> {
                            Tip(Icons.Outlined.Create,"Отметьте важные дни","Нажмите «30д», затем карандаш. Коснитесь нужных дат и нажмите галочку. Повторное касание в режиме правки снимает отметку.")
                            Tip(Icons.Outlined.Notifications,"Добавьте заметку","Нажмите колокольчик под временем пары и запишите, что взять с собой. Откройте календарь телефона и сохраните событие с напоминанием.")
                            Tip(Icons.Outlined.DateRange,"Вернитесь к сегодняшнему дню","Ещё раз нажмите открытый раздел «Расписание» в нижнем меню.")
                        }
                        else -> {
                            Tip(Icons.Outlined.Search,"Найдите пару","Лупа открывает поиск и фильтры. Значок человека рядом со строкой поиска позволяет выбрать другую группу или преподавателя.")
                            Tip(Icons.Outlined.Star,"Узнайте тему занятия","В журнале нажмите на строку с оценками. Если их несколько, у каждой будет своя тема, когда она доступна в ЛКО.")
                            Tip(Icons.Outlined.Person,"Настройте приложение","Нажмите на своё имя в личном кабинете. В профиле можно поменять управление, скрыть перерывы и пройти знакомство ещё раз.")
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (page > 0) {
                    CircleAction(Icons.Outlined.ArrowBack, "Назад") { page-- }
                    Spacer(Modifier.width(12.dp))
                }
                Button(onClick = { if (page == 3) skip() else page++ },
                    modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = actionInk, contentColor = inverseInk)) {
                    Text(if (page == 3) "Готово" else "Далее", fontSize = 16.sp)
                }
            }
        }
    }
}
