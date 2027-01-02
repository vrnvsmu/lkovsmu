package ru.vrngmu.lko.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.foundation.selection.selectableGroup

internal val LocalTodayRequests = compositionLocalOf<kotlinx.coroutines.flow.Flow<Unit>> {
    kotlinx.coroutines.flow.emptyFlow()
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun Cabinet(notifications: List<String>?, refresh: () -> Unit,
            history: List<String> = emptyList(), unread: Boolean = false,
            showInbox: Boolean = false, onRead: () -> Unit = {},
            studentName: String = "", studentGroup: String = "", studentId: String = "",
            introduce: Boolean = false,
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
    ObserveRedDates(plan, studentId, route)
    var step by rememberSaveable(studentId) {
        mutableStateOf(if (introduce && !plan.guideDone) Hint.Layout else null)
    }
    val guide = Guide(step) { next ->
        step = next
        if (next == null) plan.completeGuide() else open("schedule")
    }
    val bell = InboxAction(unread || !notifications.isNullOrEmpty()) { inbox = true; onRead(); refresh() }
    val labels = listOf("Расписание", "Успеваемость", "Личный кабинет")
    val routes = listOf("schedule", "progress", "dashboard")
    val index = routes.indexOf(route).takeIf { it >= 0 } ?: 2
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 1240.dp).fillMaxSize()) {
            // Header and body travel together. The dock stays mounted at a fixed height.
            AnimatedContent(route, Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter, transitionSpec = {
                val direction = if (routes.indexOf(targetState) > routes.indexOf(initialState)) 1 else -1
                val enter = fadeIn(tween(190, 50)) + slideInHorizontally(tween(280)) { direction * it / 9 }
                val exit = fadeOut(tween(145)) + slideOutHorizontally(tween(210)) { -direction * it / 12 }
                (enter togetherWith exit).using(null)
            }, label = "page") { page ->
                Column(Modifier.widthIn(max = if (page in routes) 1240.dp else 780.dp).fillMaxSize()) {
                    val pageIndex = routes.indexOf(page).takeIf { it >= 0 } ?: 2
                    if (page != "schedule") {
                        val root = page in routes
                        Row(Modifier.fillMaxWidth().padding(start = if (root) 18.dp else 12.dp, end = 12.dp,
                            top = 9.dp, bottom = 5.dp).heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!root) CircleAction(Icons.Outlined.ArrowBack, "В кабинет") { open("dashboard") }
                            Text(labels[pageIndex], Modifier.weight(1f).padding(end = 4.dp),
                                fontSize = if (root) 26.sp else 20.sp, lineHeight = 30.sp,
                                letterSpacing = (-.8).sp, fontWeight = FontWeight.Bold)
                            ThemeMenu()
                            Spacer(Modifier.width(5.dp))
                            BellButton(bell)
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        pages.SaveableStateProvider(page) {
                            CompositionLocalProvider(LocalTodayRequests provides today, LocalStudyPlan provides plan,
                                LocalInbox provides bell, LocalGuide provides guide) { content(page, open) }
                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center) {
                val selectTab: (Int) -> Unit = {
                    if (route == "schedule" && it == 0) today.tryEmit(Unit) else open(routes[it])
                }
                if (maxWidth >= 560.dp) {
                    LensBar(labels, index, Modifier.widthIn(max = 620.dp).fillMaxWidth(), selectTab)
                } else BottomTabs(labels, index, selectTab)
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
        val fill by animateColorAsState(if (on) actionInk else panel, tween(180), label = "button")
        val color by animateColorAsState(if (on) inverseInk else ink, tween(180), label = "buttonIcon")
        Box(Modifier.size(40.dp).background(fill, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(21.dp), tint = color)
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
    var drag by remember { mutableStateOf<Float?>(null) }
    val position by animateFloatAsState(drag ?: index.toFloat(),
        spring(.89f, if (drag == null) 380f else 1550f, .001f), label = "dockPosition")
    BoxWithConstraints(Modifier.widthIn(max = 262.dp).fillMaxWidth()
        .shadow(6.dp, CircleShape, ambientColor = Color.Black.copy(.13f), spotColor = Color.Black.copy(.12f))
        .background(panel, CircleShape).padding(4.dp).selectableGroup()) {
        val cell = minOf(48.dp, maxWidth / 5)
        val extra = maxWidth - cell * labels.size
        val pill = cell + extra
        val labelSize = if (pill < 140.dp) 12.sp else 14.sp
        // Map a drag against the positions at touch down. Animated labels must never
        // move the hit boundaries under a stationary finger.
        Box(Modifier.fillMaxWidth().height(48.dp).clip(CircleShape).pointerInput(cell, extra) {
            var anchor = 0
            fun track(x: Float) {
                val w = cell.toPx()
                val remaining = extra.toPx()
                fun center(i: Int) = w * (i + .5f) + when {
                    i < anchor -> 0f
                    i == anchor -> remaining / 2
                    else -> remaining
                }
                drag = when {
                    x <= center(0) -> 0f
                    x >= center(2) -> 2f
                    x < center(1) -> (x - center(0)) / (center(1) - center(0))
                    else -> 1f + (x - center(1)) / (center(2) - center(1))
                }
            }
            detectHorizontalDragGestures(
                onDragStart = { anchor = current; track(it.x) },
                onDragCancel = { drag = null },
                onDragEnd = {
                    val choice = drag?.let { (it + .5f).toInt() }
                    drag = null
                    if (choice != null && choice != current) choose(choice)
                }
            ) { change, _ -> change.consume(); track(change.position.x) }
        }) {
            val x = position.coerceIn(0f, labels.lastIndex.toFloat())
            Box(Modifier.width(pill).fillMaxHeight().graphicsLayer { translationX = cell.toPx() * x }
                .background(tile, CircleShape))
            Row(Modifier.fillMaxSize()) {
                labels.forEachIndexed { i, label ->
                    val fraction = (1f - kotlin.math.abs(x - i)).coerceAtLeast(0f)
                    val selected = index == i
                    Row(Modifier.width(cell + extra * fraction).fillMaxHeight().clip(CircleShape)
                        .selectable(selected, role = Role.Tab) { choose(i) }
                        .semantics { text = AnnotatedString(label) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        Icon(icons[i], null, Modifier.size(20.dp), tint = lerp(muted, ink, fraction))
                        Box(Modifier.widthIn(max = (pill - 31.dp) * fraction).clipToBounds()
                            .graphicsLayer { alpha = fraction * fraction }) {
                            Text(label, Modifier.clearAndSetSemantics {}.padding(start = 6.dp)
                                .wrapContentWidth(Alignment.Start, unbounded = true),
                                fontWeight = FontWeight.SemiBold, fontSize = labelSize, lineHeight = 17.sp,
                                maxLines = 1, letterSpacing = (-.25).sp, color = ink)
                        }
                    }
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
    val presses = sources.map { it.collectIsPressedAsState() }
    val fill = selectionBrush
    val shape = CircleShape
    val navigate by rememberUpdatedState(open)
    val activeIndex by rememberUpdatedState(index)
    var drag by remember { mutableStateOf<Float?>(null) }
    val position = animateFloatAsState(drag ?: index.toFloat(), spring(.88f, if (drag == null) 510f else 1800f), label = "lens")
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
        Box(Modifier.matchParentSize().graphicsLayer { translationX = size.width * position.value / count }
            .wrapContentWidth(Alignment.Start)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(1f / count).clip(shape).background(fill))
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, label ->
                val active = (drag?.let { (it + .5f).toInt() } ?: index) == i
                val color by animateColorAsState(if (active) inverseInk else ink, label = "tab")
                val scale = animateFloatAsState(if (presses[i].value) .91f else 1f,
                    spring(.57f, 520f), label = "touch")
                Column(Modifier.weight(1f)
                    .selectable(index == i, sources[i], indication = null, role = Role.Tab) { open(i) }
                    .heightIn(min = 41.dp).padding(horizontal = 4.dp)
                    .graphicsLayer { scaleX = scale.value; scaleY = scale.value },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(label, fontWeight = if (active) FontWeight.Medium else FontWeight.Normal, color = color,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}


// Keep the calendar and profile controls reachable while scrolling the right pane.
@Composable
internal fun PaneLists(state: LazyListState, padding: PaddingValues, spacing: Arrangement.Vertical,
                       leading: LazyListScope.() -> Unit, body: LazyListScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val split = maxWidth >= 740.dp && maxHeight >= 330.dp
        if (split) {
            val leftWidth = (maxWidth * .42f).coerceIn(370.dp, 484.dp)
            Row(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                LazyColumn(Modifier.width(leftWidth).fillMaxHeight(),
                    contentPadding = padding, verticalArrangement = spacing, content = leading)
                LazyColumn(Modifier.weight(1f).fillMaxHeight().padding(top = 14.dp), state = state,
                    contentPadding = padding, verticalArrangement = spacing, content = body)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = padding,
                verticalArrangement = spacing) { leading(); body() }
        }
    }
}
