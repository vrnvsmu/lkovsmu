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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role

internal val LocalTodayRequests = compositionLocalOf<kotlinx.coroutines.flow.Flow<Unit>> {
    kotlinx.coroutines.flow.emptyFlow()
}

@Composable
fun Cabinet(notifications: List<String>?, refresh: () -> Unit,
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
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
            .padding(start = if (schedule || route == "dashboard") 16.dp else 2.dp, end = 4.dp)
            .heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!schedule && route != "dashboard") {
                IconButton(onClick = { open("dashboard") }) { Icon(Icons.Outlined.ArrowBack, "В кабинет") }
            }
            Text(if (schedule) "Расписание" else "Личный кабинет", Modifier.weight(1f),
                fontSize = 18.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp)
            if (schedule || route == "dashboard") ThemeMenu()
            IconButton(onClick = { inbox = true; onRead(); refresh() }) {
                Box {
                    Icon(Icons.Outlined.Notifications, "Уведомления", tint = muted)
                    if (unread || !notifications.isNullOrEmpty()) {
                        Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(accent, CircleShape))
                    }
                }
            }
        }
        Divider(color = rule)
        Crossfade(route, Modifier.weight(1f).widthIn(max = 820.dp).fillMaxWidth(),
            animationSpec = tween(210), label = "page") { page ->
            pages.SaveableStateProvider(page) {
                CompositionLocalProvider(LocalTodayRequests provides today) { content(page, open) }
            }
        }
        val routes = listOf("schedule", "grades", "services", "dashboard")
        Divider(color = rule)
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
            LensBar(listOf("Расписание", "Зачётка", "Сервисы", "Личный кабинет"),
                routes.indexOf(route).takeIf { it >= 0 } ?: routes.lastIndex,
                Modifier.widthIn(max = 600.dp),
                listOf(Icons.Outlined.DateRange, Icons.Outlined.CheckCircle, Icons.Outlined.Create, Icons.Outlined.Person)) {
                if (schedule && it == 0) today.tryEmit(Unit) else open(routes[it])
            }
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
    val fill = selectionBrush
    val shape = RoundedCornerShape(6.dp)
    val navigate by rememberUpdatedState(open)
    val activeIndex by rememberUpdatedState(index)
    var drag by remember { mutableStateOf<Float?>(null) }
    val position by animateFloatAsState(drag ?: index.toFloat(), spring(.78f, if (drag == null) 380f else 1600f), label = "lens")
    val track = if (dock) Modifier else Modifier.clip(shape).background(MaterialTheme.colorScheme.surface)
    Box(modifier.fillMaxWidth().then(track)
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
        }) {
        if (!dock) {
            Box(Modifier.matchParentSize().graphicsLayer { translationX = size.width * position / count }
                .wrapContentWidth(Alignment.Start, unbounded = false)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(1f / count).clip(shape).background(fill))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                val active = (drag?.let { (it + .5f).toInt() } ?: index) == i
                val color by animateColorAsState(when {
                    dock && active -> MaterialTheme.colorScheme.secondary
                    dock -> muted
                    active -> MaterialTheme.colorScheme.onPrimary
                    else -> ink
                }, label = "tab")
                val scale by animateFloatAsState(if (presses[i]) .91f else 1f,
                    spring(.57f, 520f), label = "touch")
                Column(Modifier.weight(1f)
                    .selectable(index == i, sources[i], indication = null, role = Role.Tab) { open(i) }
                    .heightIn(min = if (dock) 62.dp else 44.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (dock) {
                        Icon(icons[i], null, Modifier.size(22.dp), tint = color)
                        Spacer(Modifier.height(3.dp))
                    }
                    Text(label, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, color = color,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = if (dock) MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp) else MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
