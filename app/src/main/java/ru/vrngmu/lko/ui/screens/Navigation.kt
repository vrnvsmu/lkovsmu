package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.ui.theme.*

private data class Tab(val route: String, val title: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("dashboard", "Главная", Icons.Outlined.Home),
    Tab("schedule", "Пары", Icons.Outlined.DateRange),
    Tab("grades", "Зачётка", Icons.Outlined.List),
    Tab("services", "Услуги", Icons.Outlined.Create),
    Tab("profile", "Профиль", Icons.Outlined.Person)
)

@Composable
fun Cabinet(route: String?, notices: List<String>, open: (String) -> Unit, content: @Composable () -> Unit) {
    val index = tabs.indexOfFirst { it.route == route }.coerceAtLeast(0)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp && maxHeight >= 428.dp
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (wide) SideMenu(index, open)
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (notices.isNotEmpty()) {
                    Glass(Modifier.padding(top = 6.dp, start = 12.dp, end = 12.dp), 16.dp) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Warning, null, Modifier.size(16.dp), MaterialTheme.colorScheme.error)
                            Text(notices.joinToString("\n"), Modifier.padding(start = 6.dp),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Box(Modifier.weight(1f).widthIn(max = 850.dp).fillMaxWidth()) { content() }
                if (!wide) BottomMenu(index, open)
            }
        }
    }
}

@Composable
private fun BottomMenu(index: Int, open: (String) -> Unit) {
    Glass(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 480.dp).fillMaxWidth(), 40.dp, solid = true) {
        BoxWithConstraints(Modifier.padding(5.dp)) {
            val width = maxWidth / tabs.size
            val showLabel = width >= 60.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.24f
            val x by animateDpAsState(width * index, spring(.74f, 450f), label = "tab")
            val tail by animateDpAsState(width * index, spring(.8f, 260f), label = "lens")
            val tint = accent
            Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.width(width).height(58.dp)
                .graphicsLayer {
                    val stretch = (kotlin.math.abs(x.value - tail.value) / width.value).coerceIn(0f, .22f)
                    scaleX = 1f + stretch
                    scaleY = 1f - stretch * .42f
                }
                .background(Brush.linearGradient(listOf(tint.copy(.23f), tint.copy(.10f))), CircleShape)
                .border(1.dp, Color.White.copy(.34f), CircleShape))
            Row {
                tabs.forEachIndexed { i, t ->
                    val color by animateColorAsState(if (index == i) accent else muted, label = "icon")
                    Column(Modifier.width(width).height(58.dp).clip(CircleShape)
                        .selectable(index == i, role = Role.Tab) { open(t.route) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(t.icon, if (showLabel) null else t.title, tint = color)
                        if (showLabel) Text(t.title, fontSize = 10.sp, lineHeight = 14.sp,
                            fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun SideMenu(index: Int, open: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    Glass(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), 32.dp) {
        Column(Modifier.animateContentSize(spring(.8f, 430f)).width(if (expanded) 182.dp else 72.dp)
            .verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(Icons.Outlined.Menu, if (expanded) "Свернуть меню" else "Развернуть меню")
                }
                if (expanded) Title("ВГМУ")
            }
            tabs.forEachIndexed { i, t ->
                val color by animateColorAsState(if (index == i) accent else muted, label = "rail")
                val bg by animateColorAsState(if (index == i) accent.copy(.15f) else Color.Transparent, label = "rail fill")
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(CircleShape).background(bg)
                    .selectable(index == i, role = Role.Tab) { open(t.route) }.padding(horizontal = 14.dp),
                    horizontalArrangement = gaps, verticalAlignment = Alignment.CenterVertically) {
                    Icon(t.icon, if (expanded) null else t.title, tint = color)
                    if (expanded) Text(if (i == 1) "Расписание" else t.title, color = color, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
