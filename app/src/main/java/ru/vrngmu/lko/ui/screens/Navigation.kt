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
        val root = schedule || route == "dashboard"
        Row(Modifier.widthIn(max = 820.dp).fillMaxWidth().padding(top = 12.dp)
            .padding(start = if (root) 20.dp else 2.dp, end = 8.dp)
            .heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!schedule && route != "dashboard") {
                IconButton(onClick = { open("dashboard") }) { Icon(Icons.Outlined.ArrowBack, "В кабинет") }
            }
            Text(if (schedule) "Расписание" else "Личный кабинет", Modifier.weight(1f),
                fontSize = if (schedule) 34.sp else if (root) 28.sp else 20.sp,
                fontWeight = FontWeight.Light, letterSpacing = (-1).sp, lineHeight = 36.sp)
            if (root) ThemeMenu()
            IconButton(onClick = { inbox = true; onRead(); refresh() }) {
                Box {
                    Icon(Icons.Outlined.Notifications, "Уведомления", tint = muted)
                    if (unread || !notifications.isNullOrEmpty()) {
                        Box(Modifier.align(Alignment.TopEnd).size(8.dp).background(accent, CircleShape))
                    }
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
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp).widthIn(max = 430.dp),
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
    val fill = selectionBrush
    val shape = CircleShape
    val navigate by rememberUpdatedState(open)
    val activeIndex by rememberUpdatedState(index)
    var drag by remember { mutableStateOf<Float?>(null) }
    val position by animateFloatAsState(drag ?: index.toFloat(), spring(.78f, if (drag == null) 380f else 1600f), label = "lens")
    val track = Modifier.clip(shape).background(MaterialTheme.colorScheme.surface)
        .then(if (dock) Modifier.border(1.dp, rule.copy(.6f), shape).padding(6.dp) else Modifier.padding(3.dp))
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
        Box(Modifier.matchParentSize().graphicsLayer { translationX = size.width * position / count }
            .wrapContentWidth(Alignment.Start)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(1f / count).clip(shape).background(fill))
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                val active = (drag?.let { (it + .5f).toInt() } ?: index) == i
                val color by animateColorAsState(if (active) peachInk else muted, label = "tab")
                val scale by animateFloatAsState(if (presses[i]) .91f else 1f,
                    spring(.57f, 520f), label = "touch")
                Row(Modifier.weight(1f)
                    .selectable(index == i, sources[i], indication = null, role = Role.Tab) { open(i) }
                    .heightIn(min = if (dock) 50.dp else 43.dp).padding(horizontal = 4.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    if (dock) {
                        Icon(icons[i], null, Modifier.size(19.dp), tint = color)
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(label, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal, color = color,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = if (dock) MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp) else MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
