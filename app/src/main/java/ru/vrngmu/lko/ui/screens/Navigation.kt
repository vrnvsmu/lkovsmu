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
            studentName: String = "", studentGroup: String = "",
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
    val schedule = route == "schedule"
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        val progress = route == "progress"
        val root = schedule || progress || route == "dashboard"
        Row(Modifier.fillMaxWidth().background(headerInk).padding(start = 18.dp, end = 12.dp)
            .heightIn(min = if (root) 78.dp else 58.dp), verticalAlignment = Alignment.CenterVertically) {
            if (root) {
                Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { open("profile") }
                    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    StudentMark()
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(studentName.trim().split(" ").take(2).joinToString(" ").ifBlank { "ВГМУ" },
                            fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium,
                            color = Color.White, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(if (studentGroup.isBlank()) "СТУДЕНТ" else "СТУДЕНТ  ·  $studentGroup",
                            color = honey, fontSize = 10.sp, lineHeight = 15.sp, letterSpacing = .5.sp,
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                ThemeMenu()
                Spacer(Modifier.width(6.dp))
            } else {
                IconButton(onClick = { open("dashboard") }) { Icon(Icons.Outlined.ArrowBack, "В кабинет", tint = Color.White) }
                Text("Личный кабинет", Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.Medium)
            }
            IconButton(onClick = { inbox = true; onRead(); refresh() }) {
                Box(Modifier.size(40.dp).background(Color(0xFF292A2E), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Notifications, "Уведомления", Modifier.size(20.dp), tint = mint)
                    if (unread || !notifications.isNullOrEmpty()) {
                        Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(8.dp).background(honey, CircleShape))
                    }
                }
            }
        }
        if (route == "dashboard" || progress) {
            Text(if (progress) "Успеваемость" else "Личный кабинет", Modifier.fillMaxWidth().background(headerInk)
                .padding(start = 20.dp, top = 12.dp, bottom = 21.dp), color = Color.White,
                fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-.8).sp, fontWeight = FontWeight.Medium)
        }
        Crossfade(route, Modifier.weight(1f).widthIn(max = 820.dp).fillMaxWidth(),
            animationSpec = tween(210), label = "page") { page ->
            pages.SaveableStateProvider(page) {
                CompositionLocalProvider(LocalTodayRequests provides today) { content(page, open) }
            }
        }
        Divider(color = rule, thickness = .5.dp)
        LensBar(listOf("Расписание", "Успеваемость", "Личный кабинет"), if (schedule) 0 else if (progress) 1 else 2,
            Modifier.fillMaxWidth(),
            listOf(Icons.Outlined.DateRange, Icons.Outlined.Star, Icons.Outlined.Person)) {
            if (schedule && it == 0) today.tryEmit(Unit)
            else open(listOf("schedule", "progress", "dashboard")[it])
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
    val track = if (dock) Modifier.background(panel)
        else Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp)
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
        if (!dock) Box(Modifier.matchParentSize().graphicsLayer { translationX = size.width * position / count }
            .wrapContentWidth(Alignment.Start)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(1f / count).clip(shape).background(fill))
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                val active = (drag?.let { (it + .5f).toInt() } ?: index) == i
                val color by animateColorAsState(when {
                    dock && active -> accent
                    dock -> ink
                    active -> headerInk
                    else -> muted
                }, label = "tab")
                val scale by animateFloatAsState(if (presses[i]) .91f else 1f,
                    spring(.57f, 520f), label = "touch")
                Column(Modifier.weight(1f)
                    .selectable(index == i, sources[i], indication = null, role = Role.Tab) { open(i) }
                    .heightIn(min = if (dock) 66.dp else 43.dp).padding(horizontal = 4.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (dock) {
                        Icon(icons[i], null, Modifier.size(23.dp), tint = if (active) {
                            if (night) mint else Color(0xFF559B84)
                        } else ink)
                        Spacer(Modifier.height(3.dp))
                    }
                    Text(label, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal, color = color,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = if (dock) MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp) else MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun StudentMark() {
    Canvas(Modifier.size(42.dp).clip(CircleShape)) {
        val w = size.width
        val h = w * .48f
        drawRect(Color(0xFFF2F2EB), size = androidx.compose.ui.geometry.Size(h, h))
        drawArc(mint, 0f, 90f, true, topLeft = androidx.compose.ui.geometry.Offset(.04f*w, -h),
            size = androidx.compose.ui.geometry.Size(2*h, 2*h))
        drawArc(Color(0xFFED9971), 0f, 90f, true, topLeft = androidx.compose.ui.geometry.Offset(-h, .04f*w),
            size = androidx.compose.ui.geometry.Size(2*h, 2*h))
        drawOval(honey, topLeft = androidx.compose.ui.geometry.Offset(.49f*w, .49f*w),
            size = androidx.compose.ui.geometry.Size(.55f*w, .55f*w))
    }
}
