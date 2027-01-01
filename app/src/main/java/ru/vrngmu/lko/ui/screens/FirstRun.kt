package ru.vrngmu.lko.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.ui.theme.*

@Composable
internal fun LayoutPicker(plan: StudyPlan) {
    LensBar(listOf("Вверху", "Внизу"), if (plan.bottomControls) 1 else 0) { plan.placeControls(it == 1) }
}

internal enum class Hint(val title: String, val body: String) {
    Layout("Где удобнее листать?", "Выберите, где будут дни недели, режимы и стрелки. Позже это можно изменить в профиле."),
    Week("Как читать неделю", "Цифра в углу показывает число пар. Каждая пара заполняет четверть кольца. Черта под датой означает, что есть оценка. Красная цифра — зачёт или экзамен. Красная «Н» в карточке — пропуск."),
    Pencil("Важные даты", "В режиме «30д» нажмите карандаш, коснитесь нужных дат и нажмите галочку. Повторное касание снимает красную отметку."),
    Notes("Заметка к паре", "Нажмите колокольчик под временем занятия. Введите заметку и сохраните событие в календаре телефона, чтобы получить напоминание."),
    Find("Поиск и оценки", "Лупа открывает фильтры. Значок рядом с поиском позволяет выбрать группу или преподавателя. Во вкладке со звездой нажмите строку журнала, чтобы увидеть темы и оценки.")
}

internal class Guide(val step: Hint?, val show: (Hint?) -> Unit)
internal val LocalGuide = compositionLocalOf { Guide(null) {} }

@Composable
internal fun Modifier.highlightHint(hint: Hint, shape: Shape = RoundedCornerShape(22.dp)): Modifier =
    if (LocalGuide.current.step == hint) border(2.dp, accent, shape) else this

// A small non-modal card over the live timetable. The highlighted control remains usable.
@Composable
internal fun BoxWithConstraintsScope.ScheduleHint(plan: StudyPlan, step: Hint, wide: Boolean) {
    val guide = LocalGuide.current
    val steps = Hint.values()
    var compact by rememberSaveable(step) { mutableStateOf(false) }
    val aboveDock = plan.bottomControls && !wide
    val below = when {
        !aboveDock || maxHeight < 450.dp -> 0.dp
        step == Hint.Pencil -> 50.dp
        else -> 126.dp
    }
    BackHandler { if (compact) compact = false else guide.show(steps.getOrNull(step.ordinal - 1)) }
    val place = when {
        wide && step == Hint.Notes -> Alignment.BottomStart
        wide -> Alignment.BottomEnd
        aboveDock && maxHeight < 450.dp -> Alignment.TopCenter
        else -> Alignment.BottomCenter
    }
    val width = if (wide) maxWidth * .42f else 440.dp
    Surface(Modifier.align(place).padding(start = 13.dp, end = 13.dp, bottom = below + 10.dp, top = 8.dp)
        .widthIn(max = width).fillMaxWidth().heightIn(max = (maxHeight - below) * .68f)
        .animateContentSize(tween(190)), shape = RoundedCornerShape(23.dp), color = panel,
        border = BorderStroke(2.dp, accent.copy(.75f)), shadowElevation = 0.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().clickable { compact = !compact }.heightIn(min = 45.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("${step.ordinal + 1}/${steps.size}", color = accent, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold)
                Text(step.title, Modifier.weight(1f).padding(horizontal = 10.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                }, color = ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 21.sp)
                Icon(if (compact) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    if (compact) "Раскрыть подсказку" else "Свернуть подсказку", tint = muted)
            }
            if (!compact) {
                Text(step.body, color = muted, fontSize = 14.sp, lineHeight = 20.sp)
                if (step == Hint.Layout) {
                    Spacer(Modifier.height(12.dp))
                    LayoutPicker(plan)
                }
                Row(Modifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (step != Hint.Find) TextButton(onClick = { guide.show(null) }) { Text("Пропустить", color = muted) }
                    Spacer(Modifier.weight(1f))
                    if (step.ordinal > 0) IconButton(onClick = { guide.show(steps[step.ordinal - 1]) }) {
                        Icon(Icons.Outlined.ArrowBack, "Предыдущая подсказка", tint = ink)
                    }
                    Button(onClick = { guide.show(steps.getOrNull(step.ordinal + 1)) },
                        colors = ButtonDefaults.buttonColors(containerColor = actionInk, contentColor = inverseInk)) {
                        Text(if (step == Hint.Find) "Готово" else "Далее")
                    }
                }
            }
        }
    }
}
