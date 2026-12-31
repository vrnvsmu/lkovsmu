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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.selection.selectableGroup

internal val LocalTodayRequests = compositionLocalOf<kotlinx.coroutines.flow.Flow<Unit>> {
    kotlinx.coroutines.flow.emptyFlow()
}

@Composable
fun Cabinet(notifications: List<String>?, refresh: () -> Unit,
            history: List<String> = emptyList(), unread: Boolean = false,
            showInbox: Boolean = false, onRead: () -> Unit = {},
            studentName: String = "", studentGroup: String = "", studentId: String = "",
            content: @Composable (String, (String) -> Unit) -> Unit) {
    var route by rememberSaveable { mutableStateOf("schedule") }
    val today = remember { kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val pages = rememberSaveableStateHolder()
    val open: (String) -> Unit = remember { { page -> route = page } }
    BackHandler(enabled = route != "schedule") {
        open(if (route == "dashboard" || route == "progress") "schedule" else "dashboard")
    }
    var inbox by remember { mutableStateOf(false) }
    LaunchedEffect(showInbox) {
        if (showInbox) { inbox = true; onRead() }
    }
    val context = LocalContext.current
    val plan = remember(studentId, studentName) {
        StudyPlan(context, studentId.ifBlank { studentName + "|" + studentGroup })
    }
    val bell = InboxAction(unread || !notifications.isNullOrEmpty()) { inbox = true; onRead(); refresh() }
    val labels = listOf("Расписание", "Успеваемость", "Личный кабинет")
    val routes = listOf("schedule", "progress", "dashboard")
    val index = routes.indexOf(route).takeIf { it >= 0 } ?: 2
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 820.dp).fillMaxSize()) {
            if (route != "schedule") {
                val root = route in routes
                Row(Modifier.fillMaxWidth().padding(start = if (root) 18.dp else 12.dp, end = 12.dp,
                    top = 9.dp, bottom = 5.dp).heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!root) CircleAction(Icons.Outlined.ArrowBack, "В кабинет") { open("dashboard") }
                    Text(labels[index], Modifier.weight(1f).padding(end = 4.dp),
                        fontSize = if (root) 26.sp else 20.sp, lineHeight = 30.sp,
                        letterSpacing = (-.8).sp, fontWeight = FontWeight.Bold)
                    ThemeMenu()
                    Spacer(Modifier.width(5.dp))
                    BellButton(bell)
                }
            }
            Crossfade(route, Modifier.weight(1f).fillMaxWidth(), animationSpec = tween(210), label = "page") { page ->
                pages.SaveableStateProvider(page) {
                    CompositionLocalProvider(LocalTodayRequests provides today, LocalStudyPlan provides plan,
                        LocalInbox provides bell) { content(page, open) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f, fill = false)) {
                    BottomTabs(labels, index) {
                        if (route == "schedule" && it == 0) today.tryEmit(Unit) else open(routes[it])
                    }
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(54.dp).clip(CircleShape).background(actionInk)
                    .clickable(role = Role.Button) { plan.create(route == "schedule") },
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Add, "Добавить дело", Modifier.size(26.dp), tint = inverseInk)
                }
            }
        }
        plan.draft?.let { task ->
            TaskEditor(task, plan, onClose = { plan.draft = null }) { saved ->
                plan.jump = saved.day
                plan.draft = null
                open("schedule")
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

internal class InboxAction(val unread: Boolean, val open: () -> Unit)
internal val LocalInbox = compositionLocalOf { InboxAction(false) {} }

@Composable
internal fun CircleAction(icon: ImageVector, label: String, on: Boolean = false, action: () -> Unit) {
    Box(Modifier.size(46.dp).clip(CircleShape).clickable(role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp).background(if (on) actionInk else panel, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(21.dp), tint = if (on) inverseInk else ink)
        }
    }
}

@Composable
internal fun BellButton(bell: InboxAction = LocalInbox.current) {
    Box {
        CircleAction(Icons.Outlined.Notifications, "Уведомления", action = bell.open)
        if (bell.unread) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(9.dp)
            .background(accent, CircleShape).border(1.dp, panel, CircleShape))
    }
}

@Composable
private fun BottomTabs(labels: List<String>, index: Int, select: (Int) -> Unit) {
    val icons = listOf(Icons.Outlined.DateRange, Icons.Outlined.Star, Icons.Outlined.Person)
    val choose by rememberUpdatedState(select)
    val current by rememberUpdatedState(index)
    val spans = remember { mutableMapOf<Int, IntRange>() }
    var hover by remember { mutableStateOf<Int?>(null) }
    Row(Modifier.shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(.13f),
            spotColor = Color.Black.copy(.12f)).background(panel, CircleShape).padding(4.dp)
        .selectableGroup().pointerInput(Unit) {
            fun pick(x: Float) = spans.entries.firstOrNull { x.toInt() in it.value }?.key
            detectHorizontalDragGestures(onDragStart = { hover = pick(it.x) }, onDragCancel = { hover = null },
                onDragEnd = { hover?.takeIf { it != current }?.let { choose(it) }; hover = null }) { change, _ ->
                change.consume()
                hover = pick(change.position.x)
            }
        }, verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            val selected = index == i
            val fill by animateColorAsState(if ((hover ?: index) == i) tile else panel, label = "dock")
            Row(Modifier.then(if (selected) Modifier.weight(1f, fill = false) else Modifier.width(48.dp))
                .onPlaced {
                    val left = it.positionInParent().x.toInt()
                    spans[i] = left until left + it.size.width
                }
                .heightIn(min = 48.dp).clip(CircleShape).background(fill)
                .selectable(selected, role = Role.Tab) { select(i) }
                .semantics { if (!selected) text = AnnotatedString(label) }
                .padding(horizontal = if (selected) 13.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(icons[i], null, Modifier.size(20.dp), tint = if (selected) ink else muted)
                if (selected) {
                    Spacer(Modifier.width(7.dp))
                    Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 17.sp,
                        letterSpacing = (-.25).sp, color = ink)
                }
            }
        }
    }
}

@Composable
internal fun LensBar(labels: List<String>, index: Int, modifier: Modifier = Modifier,
                     open: (Int) -> Unit) {
    val count = labels.size
    val sources = remember(count) { List(count) { MutableInteractionSource() } }
    val presses = sources.map { it.collectIsPressedAsState().value }
    val fill = selectionBrush
    val shape = CircleShape
    val navigate by rememberUpdatedState(open)
    val activeIndex by rememberUpdatedState(index)
    var drag by remember { mutableStateOf<Float?>(null) }
    val position by animateFloatAsState(drag ?: index.toFloat(), spring(.78f, if (drag == null) 380f else 1600f), label = "lens")
    val track = Modifier.clip(shape).background(panel).padding(4.dp)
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
                val color by animateColorAsState(if (active) inverseInk else ink, label = "tab")
                val scale by animateFloatAsState(if (presses[i]) .91f else 1f,
                    spring(.57f, 520f), label = "touch")
                Column(Modifier.weight(1f)
                    .selectable(index == i, sources[i], indication = null, role = Role.Tab) { open(i) }
                    .heightIn(min = 41.dp).padding(horizontal = 4.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(label, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal, color = color,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
