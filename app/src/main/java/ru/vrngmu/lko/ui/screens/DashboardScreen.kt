package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import ru.vrngmu.lko.data.model.GroupMate
import ru.vrngmu.lko.data.model.NewsItem
import ru.vrngmu.lko.data.model.UserProfile
import ru.vrngmu.lko.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    userProfile: UserProfile?,
    news: List<NewsItem>,
    groupMates: List<GroupMate>,
    onOpenGrades: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenGroup: () -> Unit,
    onOpenServices: () -> Unit,
    onOpenOrders: () -> Unit
) {
    var selectedDashboardTab by remember { mutableStateOf(0) } // 0 = Новости, 1 = Моя группа
    var selectedNews by remember { mutableStateOf<NewsItem?>(null) }
    var selectedGroupMate by remember { mutableStateOf<GroupMate?>(null) }

    // Модальное окно просмотра новости полностью
    selectedNews?.let { newsItem ->
        AlertDialog(
            onDismissRequest = { selectedNews = null },
            confirmButton = {
                TextButton(onClick = { selectedNews = null }) {
                    Text("Закрыть", color = IndigoPrimary, fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Text(text = newsItem.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = SlateDark)
            },
            text = {
                Column {
                    if (newsItem.imageUrl.isNotEmpty()) {
                        AsyncImage(
                            model = newsItem.imageUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    Text(text = "🕒 ${newsItem.date}", fontSize = 12.sp, color = SlateMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = newsItem.fullText.ifEmpty { "Полный текст публикации доступен в личном кабинете ВГМУ им. Н.Н. Бурденко." },
                        fontSize = 14.sp,
                        color = SlateDark
                    )
                }
            },
            shape = RoundedCornerShape(20.dp),
            containerColor = Color.White
        )
    }

    // Модальное окно просмотра карточки одногруппника
    selectedGroupMate?.let { mate ->
        AlertDialog(
            onDismissRequest = { selectedGroupMate = null },
            confirmButton = {
                TextButton(onClick = { selectedGroupMate = null }) {
                    Text("Закрыть", color = IndigoPrimary, fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (mate.avatarUrl.isNotEmpty()) {
                        AsyncImage(
                            model = mate.avatarUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .background(IndigoBackground, shape = CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = mate.fullName.take(1), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = IndigoPrimary)
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(text = mate.fullName, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = SlateDark)
                        Text(text = "Группа ${mate.group}", fontSize = 13.sp, color = SlateMedium)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(text = "Факультет: ${mate.departmentTitle}", fontSize = 13.sp, color = SlateDark)
                    Text(text = "Курс: ${mate.course} курс", fontSize = 13.sp, color = SlateDark)
                    Text(text = "Личный номер: ${mate.personalNumber.ifEmpty { "Засекречен" }}", fontSize = 13.sp, color = SlateDark)
                    Text(text = "Статус: ${mate.status}", fontSize = 13.sp, color = EmeraldSuccess, fontWeight = FontWeight.SemiBold)
                }
            },
            shape = RoundedCornerShape(20.dp),
            containerColor = Color.White
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateLight)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Приветствие и Профиль
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = IndigoPrimary)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Личный кабинет студента",
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = userProfile?.fullName ?: "Дюмин Вадим Иванович",
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Группа: ${userProfile?.group ?: "П-301"} | 3 курс | Педиатрический",
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 13.sp
                            )
                        }

                        if (userProfile?.avatarUrl.orEmpty().isNotEmpty()) {
                            AsyncImage(
                                model = userProfile?.avatarUrl,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .background(Color.White.copy(alpha = 0.2f), shape = CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = "👨‍⚕️", fontSize = 26.sp)
                            }
                        }
                    }
                }
            }
        }

        // Быстрые кнопки сервисов вуза
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionCard(
                        title = "Зачётка",
                        icon = "📚",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenGrades
                    )
                    QuickActionCard(
                        title = "Расписание",
                        icon = "📅",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenSchedule
                    )
                    QuickActionCard(
                        title = "Группа",
                        icon = "👥",
                        modifier = Modifier.weight(1f),
                        onClick = { selectedDashboardTab = 1 }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionCard(
                        title = "Заявления",
                        icon = "📝",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenServices
                    )
                    QuickActionCard(
                        title = "Приказы",
                        icon = "📜",
                        modifier = Modifier.weight(1f),
                        onClick = onOpenOrders
                    )
                }
            }
        }

        // Переключатель вкладок "Новости" / "Моя группа"
        item {
            TabRow(
                selectedTabIndex = selectedDashboardTab,
                containerColor = Color.White,
                contentColor = IndigoPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(12.dp))
            ) {
                Tab(
                    selected = selectedDashboardTab == 0,
                    onClick = { selectedDashboardTab = 0 },
                    text = { Text("Новости ВГМУ", fontWeight = FontWeight.SemiBold) }
                )
                Tab(
                    selected = selectedDashboardTab == 1,
                    onClick = { selectedDashboardTab = 1 },
                    text = { Text("Моя группа (${groupMates.size.ifEmpty { "15" }})", fontWeight = FontWeight.SemiBold) }
                )
            }
        }

        // Вкладка 1: Новости (кликабельные)
        if (selectedDashboardTab == 0) {
            if (news.isEmpty()) {
                item {
                    Text(
                        text = "Новостей пока нет",
                        color = SlateMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                items(news) { item ->
                    Card(
                        onClick = { selectedNews = item },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            if (item.imageUrl.isNotEmpty()) {
                                AsyncImage(
                                    model = item.imageUrl,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                            }
                            Text(
                                text = item.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = SlateDark
                            )
                            if (item.date.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "🕒 ${item.date}",
                                    fontSize = 12.sp,
                                    color = SlateMedium
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Вкладка 2: Состав группы с АВАТАРКАМИ
            if (groupMates.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(text = "👥", fontSize = 36.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Группа П-301",
                                fontWeight = FontWeight.Bold,
                                color = SlateDark
                            )
                            Text(
                                text = "Загрузка студентов...",
                                color = SlateMedium,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            } else {
                items(groupMates) { mate ->
                    Card(
                        onClick = { selectedGroupMate = mate },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (mate.avatarUrl.isNotEmpty()) {
                                AsyncImage(
                                    model = mate.avatarUrl,
                                    contentDescription = mate.fullName,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .background(IndigoBackground, shape = CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mate.fullName.take(1),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = IndigoPrimary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column {
                                Text(
                                    text = mate.fullName,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = SlateDark
                                )
                                Text(
                                    text = "Группа ${mate.group} • ${mate.status}",
                                    fontSize = 12.sp,
                                    color = SlateMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickActionCard(
    title: String,
    icon: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(72.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(text = icon, fontSize = 20.sp)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = SlateDark
            )
        }
    }
}

private fun Int.ifEmpty(default: () -> String): String {
    return if (this == 0) default() else this.toString()
}
