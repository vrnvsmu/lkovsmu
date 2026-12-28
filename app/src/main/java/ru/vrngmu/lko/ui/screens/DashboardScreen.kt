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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

@Composable
fun Avatar(name: String, url: String, size: Dp = 46.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
        .border(1.dp, rule, CircleShape), contentAlignment = Alignment.Center) {
        Text(name.split(" ").take(2).joinToString("") { it.take(1) }.uppercase(),
            color = accent, fontWeight = FontWeight.Bold)
        if (url.isNotBlank()) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun DashboardScreen(
    userProfile: UserProfile?, news: List<NewsItem>, groupMates: List<GroupMate>,
    onOpenGrades: () -> Unit, onOpenServices: () -> Unit,
    onOpenOrders: () -> Unit, onProfile: () -> Unit, retry: (() -> Unit)? = null
) {
    var article by remember { mutableStateOf<NewsItem?>(null) }
    var mate by remember { mutableStateOf<GroupMate?>(null) }
    var section by rememberSaveable { mutableStateOf("Новости") }
    var query by rememberSaveable { mutableStateOf("") }
    Box {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = pageInsets, verticalArrangement = gaps) {
            item {
                InfoRow(userProfile?.fullName.orEmpty(), userProfile?.group.orEmpty(), leading = {
                    Avatar(userProfile?.fullName.orEmpty(), userProfile?.avatarUrl.orEmpty())
                }, onClick = onProfile)
            }
            item {
                Glass(Modifier.fillMaxWidth()) {
                    Column {
                        listOf(
                            Triple("Зачётная книжка", Icons.Outlined.CheckCircle, onOpenGrades),
                            Triple("Услуги", Icons.Outlined.Create, onOpenServices),
                            Triple("Приказы", Icons.Outlined.List, onOpenOrders)
                        ).forEachIndexed { index, (title, icon, click) ->
                            if (index > 0) Divider(Modifier.padding(start = 48.dp), color = rule)
                            Row(Modifier.fillMaxWidth().clickable(onClick = click).padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gaps) {
                                Icon(icon, null, tint = accent)
                                Title(title, Modifier.weight(1f))
                                Icon(Icons.Outlined.KeyboardArrowRight, null, tint = muted)
                            }
                        }
                    }
                }
            }
            item {
                val tabs = listOf("Новости", "Моя группа")
                LensBar(tabs, tabs.indexOf(section)) { section = tabs[it] }
            }
            if (retry != null) item { InfoRow("Не удалось загрузить новости и группу", "Повторить", onClick = retry) }
            else if (section == "Новости") {
                if (news.isEmpty()) item { InfoRow("Новостей пока нет") }
                items(news) { n ->
                    InfoRow(n.title, n.date, leading = {
                        if (n.imageUrl.isBlank()) Orb(Icons.Outlined.Notifications)
                        else Box(contentAlignment = Alignment.Center) {
                            Orb(Icons.Outlined.Notifications)
                            AsyncImage(n.imageUrl, null, Modifier.size(74.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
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
            if (n.imageUrl.isNotBlank()) AsyncImage(n.imageUrl, null, Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)))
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
