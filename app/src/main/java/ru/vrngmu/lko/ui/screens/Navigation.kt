package ru.vrngmu.lko.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
import ru.vrngmu.lko.ui.theme.*

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role

internal val LocalTodayRequests = compositionLocalOf<kotlinx.coroutines.flow.Flow<Unit>> {
    kotlinx.coroutines.flow.emptyFlow()
}

@Composable
fun Cabinet(notices: List<String>, notifications: List<String>?, refresh: () -> Unit,
            history: List<String> = emptyList(), unread: Boolean = false,
            showInbox: Boolean = false, onRead: () -> Unit = {},
            content: @Composable (String, (String) -> Unit) -> Unit) {
    var route by rememberSaveable { mutableStateOf("schedule") }
    val today = remember { kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val pages = rememberSaveableStateHolder()
    val open: (String) -> Unit = remember { { page -> route = page } }
    BackHandler(enabled = route != "schedule") {
        open(if (route == "dashboard") "schedule" else "dashboard")
    }
    var inbox by remember { mutableStateOf(false) }
    LaunchedEffect(showInbox) {
        if (showInbox) { inbox = true; onRead() }
    }
    val schedule = route == "schedule"
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 820.dp).fillMaxWidth().padding(start = 18.dp, end = 16.dp, top = 8.dp),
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
            if (schedule || route == "dashboard") {
                ThemeMenu()
                Spacer(Modifier.width(8.dp))
            }
            Glass(Modifier.size(46.dp), onClick = { inbox = true; onRead(); refresh() }) {
                Box(Modifier.align(Alignment.Center)) {
                    Icon(Icons.Outlined.Notifications, "Уведомления")
                    if (unread || !notifications.isNullOrEmpty()) Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(accent, CircleShape))
                }
            }
        }
        Crossfade(route, Modifier.weight(1f).widthIn(max = 820.dp).fillMaxWidth(),
            animationSpec = tween(210), label = "page") { page ->
            pages.SaveableStateProvider(page) {
                CompositionLocalProvider(LocalTodayRequests provides today) { content(page, open) }
            }
        }
        LensBar(listOf("Расписание", "Личный кабинет"), if (schedule) 0 else 1,
            Modifier.padding(horizontal = 16.dp, vertical = 9.dp).widthIn(max = 440.dp),
            listOf(Icons.Outlined.DateRange, Icons.Outlined.Person)) {
            if (schedule && it == 0) today.tryEmit(Unit)
            else open(if (it == 0) "schedule" else "dashboard")
        }
    }
    if (inbox) Detail("Уведомления", { inbox = false }) {
        if (history.isNotEmpty()) {
            Title("Изменения оценок")
            history.forEach { Text(it); Divider(color = ink.copy(.08f)) }
            Title("Уведомления портала")
        }
        when {
            notifications == null -> Note("Не удалось прочитать уведомления портала")
            notifications.isEmpty() -> Note("Нет уведомлений")
            else -> notifications.forEach { Text(it); Divider(color = ink.copy(.08f)) }
        }
        TextButton(onClick = refresh) { Text("Обновить") }
    }
}

@Composable
internal fun LensBar(labels: List<String>, index: Int, modifier: Modifier = Modifier,
                     icons: List<ImageVector> = emptyList(), open: (Int) -> Unit) {
    val count = labels.size
    val dock = icons.isNotEmpty()
    val sources = remember(count) { List(count) { MutableInteractionSource() } }
    val presses = sources.map { it.collectIsPressedAsState().value }
    val dim = night
    val blue = accent
    val surface = if (dim) Color(0xFF282D35) else Color.White
    val navigate by rememberUpdatedState(open)
    val activeIndex by rememberUpdatedState(index)
    var drag by remember { mutableStateOf<Float?>(null) }
    val position by animateFloatAsState(drag ?: index.toFloat(), spring(.78f, if (drag == null) 380f else 1600f), label = "lens")
    val tail by animateFloatAsState(drag ?: index.toFloat(), spring(.83f, 175f), label = "trailing edge")
    val lift by animateFloatAsState(if (drag == null && !presses.any { it }) 0f else 1f, spring(.65f, 450f), label = "lift")
    Box(modifier.fillMaxWidth()
        .shadow(if (dock) 7.dp else 0.dp, CircleShape, spotColor = ink.copy(.15f)).clip(CircleShape)
        .background(Brush.linearGradient(listOf(surface.copy(.68f), surface.copy(.28f), surface.copy(.60f))))
        .border(1.dp, Color.White.copy(if (dim) .17f else .85f), CircleShape)
        .pointerInput(count) {
            detectHorizontalDragGestures(
                onDragStart = { drag = (it.x * count / size.width - .5f).coerceIn(0f, count - 1f) },
                onDragCancel = { drag = null },
                onDragEnd = {
                    drag?.takeIf { (it + .5f).toInt() != activeIndex }?.let { navigate((it + .5f).toInt()) }
                    drag = null
                }
            ) { change, _ ->
                change.consume()
                drag = (change.position.x * count / size.width - .5f).coerceIn(0f, count - 1f)
            }
        }.padding(5.dp)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width / count
            val h = size.height
            val stretch = kotlin.math.abs(position - tail).coerceAtMost(.35f)
            val left = w * minOf(position, tail) - 3.dp.toPx() * lift
            val right = w * (1 + maxOf(position, tail)) + 3.dp.toPx() * lift
            val inset = h * (.16f * stretch - .04f * lift)
            val origin = Offset(left, inset)
            val extent = Size(right-left, h-2*inset)
            val round = CornerRadius(extent.height/2)
            val end = Offset(right, h)
            drawRoundRect(Brush.linearGradient(listOf(blue.copy(.28f), surface.copy(.67f), blue.copy(.26f)),
                origin, end), origin, extent, round)
            val shine = Offset(left + w * (.2f + .52f * position / (count-1)), 0f)
            drawRoundRect(Brush.radialGradient(listOf(Color.White.copy(if (dim) .17f else .65f), Color.Transparent),
                shine, w * .5f), origin, extent, round)
            drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(.88f), blue.copy(.19f), Color.White.copy(.58f)),
                origin, end), origin, extent, round, style = Stroke(1.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                val color by animateColorAsState(if (index == i) blue else muted, label = "tab")
                val scale by animateFloatAsState(if (presses[i]) .91f else 1f,
                    spring(.57f, 520f), label = "touch")
                Column(Modifier.weight(1f)
                    .selectable(index == i, sources[i], indication = null, role = Role.Tab) { open(i) }
                    .heightIn(min = if (dock) 56.dp else 44.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (dock) Icon(icons[i], null, Modifier.size(23.dp), tint = color)
                    Text(label, fontWeight = FontWeight.SemiBold, color = color,
                        style = if (dock) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
