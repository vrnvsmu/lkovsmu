package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

@Composable
fun Avatar(name: String, url: String, size: Dp = 46.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
        .border(1.dp, Color.White.copy(.65f), CircleShape), contentAlignment = Alignment.Center) {
        Text(name.split(" ").take(2).joinToString("") { it.take(1) }.uppercase(),
            color = accent, fontWeight = FontWeight.Bold)
        if (url.isNotBlank()) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

private data class Shortcut(val title: String, val icon: ImageVector, val tone: Color, val open: () -> Unit)

@Composable
private fun Tile(item: Shortcut, modifier: Modifier) {
    Glass(modifier, onClick = item.open) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.rotate(-12f).size(48.dp).background(item.tone.copy(.24f), RoundedCornerShape(15.dp)))
                Box(Modifier.offset(5.dp, 2.dp).size(48.dp).clip(RoundedCornerShape(15.dp))
                    .background(Brush.linearGradient(listOf(lerp(item.tone, Color.White, .35f), item.tone)))
                    .border(1.dp, Color.White.copy(.65f), RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(item.icon, null, Modifier.size(28.dp), tint = Color.White)
                }
                Icon(Icons.Outlined.ArrowForward, null, Modifier.align(Alignment.TopEnd).rotate(-45f).size(18.dp), tint = muted)
            }
            Title(item.title)
        }
    }
}

@Composable
fun DashboardScreen(
    userProfile: UserProfile?, news: List<NewsItem>, groupMates: List<GroupMate>,
    onOpenGrades: () -> Unit, onOpenSchedule: () -> Unit, onOpenServices: () -> Unit,
    onOpenOrders: () -> Unit, onProfile: () -> Unit
) {
    var article by remember { mutableStateOf<NewsItem?>(null) }
    var mate by remember { mutableStateOf<GroupMate?>(null) }
    var section by rememberSaveable { mutableStateOf("Новости") }
    var query by rememberSaveable { mutableStateOf("") }
    val shortcuts = listOf(
        Shortcut("Расписание", Icons.Outlined.DateRange, Color(0xFF2264E8), onOpenSchedule),
        Shortcut("Зачётка", Icons.Outlined.CheckCircle, Color(0xFF008C86), onOpenGrades),
        Shortcut("Услуги", Icons.Outlined.Create, Color(0xFF7850D8), onOpenServices),
        Shortcut("Приказы", Icons.Outlined.List, Color(0xFFDF622B), onOpenOrders)
    )
    val date = LocalDate.now(ZoneId.of("Europe/Moscow")).format(DateTimeFormatter.ofPattern("d MMMM", Locale("ru")))
    BoxWithConstraints {
        val columns = if (maxWidth >= 630.dp) 4 else 2
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pageInsets, verticalArrangement = gaps) {
            item {
                Heading("Мой ВГМУ", listOf(date, userProfile?.group.orEmpty()).filter { it.isNotBlank() }.joinToString("   ·   ")) {
                    IconButton(onClick = onProfile, modifier = Modifier.size(52.dp)
                        .semantics { contentDescription = "Профиль" }) {
                        Avatar(userProfile?.fullName.orEmpty(), userProfile?.avatarUrl.orEmpty(), 50.dp)
                    }
                }
            }
            items(shortcuts.chunked(columns)) { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = gaps) {
                    row.forEach { Tile(it, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
            item { Options(listOf("Новости", "Моя группа"), section) { section = it } }
            if (section == "Новости") {
                if (news.isEmpty()) item { InfoRow("Новостей пока нет") }
                items(news) { n ->
                    InfoRow(n.title, n.date, leading = {
                        if (n.imageUrl.isBlank()) Orb(Icons.Outlined.Notifications)
                        else Box(contentAlignment = Alignment.Center) {
                            Orb(Icons.Outlined.Notifications)
                            AsyncImage(n.imageUrl, null, Modifier.size(74.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                        }
                    }) { article = n }
                }
            } else {
                item { Field(query, "Поиск по имени", { query = it }) }
                val people = groupMates.filter { it.fullName.contains(query.trim(), true) }
                if (people.isEmpty()) item { InfoRow("Никого не найдено") }
                items(people) { member ->
                    InfoRow(member.fullName, member.status, leading = { Avatar(member.fullName, member.avatarUrl) }) { mate = member }
                }
            }
        }
    }
    article?.let { n ->
        Detail(n.title, { article = null }) {
            Note(n.date)
            if (n.imageUrl.isNotBlank()) AsyncImage(n.imageUrl, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)))
            Text(n.fullText)
        }
    }
    mate?.let { m ->
        Detail(m.fullName, { mate = null }) {
            Avatar(m.fullName, m.avatarUrl, 82.dp)
            Facts("Группа" to m.group, "Курс" to m.course.takeIf { it > 0 }?.toString().orEmpty(),
                "Подразделение" to m.departmentTitle, "Статус" to m.status, "Личный номер" to m.personalNumber)
        }
    }
}
