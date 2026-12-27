package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role

@Composable
fun Cabinet(route: String?, notices: List<String>, notifications: List<String>?,
            refresh: () -> Unit, open: (String) -> Unit, content: @Composable () -> Unit) {
    var inbox by remember { mutableStateOf(false) }
    val schedule = route == "schedule" || route == null
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 820.dp).fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (!schedule && route != "dashboard") {
                IconButton(onClick = { open("dashboard") }) { Icon(Icons.Outlined.ArrowBack, "В кабинет") }
            }
            Column(Modifier.weight(1f)) {
                Text(if (schedule) "Расписание" else "Личный кабинет", fontSize = 23.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp)
                if (notices.isNotEmpty()) Text(notices.joinToString("\n"),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            IconButton(onClick = { inbox = true; refresh() }) {
                Box {
                    Icon(Icons.Outlined.Notifications, "Уведомления")
                    if (!notifications.isNullOrEmpty()) Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(accent, CircleShape))
                }
            }
        }
        Box(Modifier.weight(1f).widthIn(max = 820.dp).fillMaxWidth()) { content() }
        LensBar(if (schedule) 0 else 1, open)
    }
    if (inbox) Detail("Уведомления", { inbox = false }) {
        when {
            notifications == null -> Note("Не удалось прочитать уведомления портала")
            notifications.isEmpty() -> Note("Нет уведомлений")
            else -> notifications.forEach { Text(it); Divider(color = ink.copy(.08f)) }
        }
        TextButton(onClick = refresh) { Text("Обновить") }
    }
}

@Composable
private fun LensBar(index: Int, open: (String) -> Unit) {
    val dim = night
    val blue = accent
    val surface = if (dim) Color(0xFF282D35) else Color.White
    val navigate by rememberUpdatedState(open)
    var drag by remember { mutableStateOf<Float?>(null) }
    val position by animateFloatAsState(drag ?: index.toFloat(), spring(.78f, if (drag == null) 380f else 1600f), label = "lens")
    val tail by animateFloatAsState(drag ?: index.toFloat(), spring(.83f, 175f), label = "trailing edge")
    val lift by animateFloatAsState(if (drag == null) 0f else 1f, spring(.65f, 450f), label = "lift")
    Box(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).widthIn(max = 440.dp).fillMaxWidth()
        .shadow(8.dp, CircleShape, spotColor = ink.copy(.26f)).clip(CircleShape)
        .background(Brush.linearGradient(listOf(surface.copy(.94f), blue.copy(.09f), surface.copy(.94f))))
        .border(1.dp, Color.White.copy(if (dim) .17f else .85f), CircleShape)
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { drag = (it.x * 2 / size.width - .5f).coerceIn(0f, 1f) },
                onDragCancel = { drag = null },
                onDragEnd = {
                    navigate(if ((drag ?: 0f) < .5f) "schedule" else "dashboard")
                    drag = null
                }
            ) { change, _ ->
                change.consume()
                drag = (change.position.x * 2 / size.width - .5f).coerceIn(0f, 1f)
            }
        }.padding(5.dp)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width / 2
            val h = size.height
            val stretch = kotlin.math.abs(position - tail).coerceAtMost(.35f)
            val left = w * minOf(position, tail) - 3.dp.toPx() * lift
            val right = w * (1 + maxOf(position, tail)) + 3.dp.toPx() * lift
            val inset = h * (.16f * stretch - .04f * lift)
            val origin = Offset(left, inset)
            val extent = Size(right-left, h-2*inset)
            val round = CornerRadius(h/2)
            val end = Offset(right, h)
            drawRoundRect(Brush.linearGradient(listOf(blue.copy(.24f), blue.copy(.09f), blue.copy(.22f)),
                origin, end), origin, extent, round)
            val shine = Offset(left + w * (.24f + .5f * position), 0f)
            drawRoundRect(Brush.radialGradient(listOf(Color.White.copy(if (dim) .17f else .65f), Color.Transparent),
                shine, w * .5f), origin, extent, round)
            drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(.88f), blue.copy(.19f), Color.White.copy(.58f)),
                origin, end), origin, extent, round, style = Stroke(1.dp.toPx()))
        }
        Row(Modifier.heightIn(min = 54.dp)) {
            listOf("Расписание", "Личный кабинет").forEachIndexed { i, label ->
                val color by animateColorAsState(if (index == i) blue else muted, label = "tab")
                Column(Modifier.weight(1f).clip(CircleShape).selectable(index == i, role = Role.Tab) {
                    open(if (i == 0) "schedule" else "dashboard")
                }.heightIn(min = 54.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Icon(if (i == 0) Icons.Outlined.DateRange else Icons.Outlined.Person, null,
                        Modifier.size(22.dp), tint = color)
                    Text(label, fontWeight = FontWeight.SemiBold, color = color, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
