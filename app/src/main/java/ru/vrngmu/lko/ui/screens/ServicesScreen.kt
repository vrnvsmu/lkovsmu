package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vrngmu.lko.data.model.ServiceCategory
import ru.vrngmu.lko.data.model.ServiceItem
import ru.vrngmu.lko.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServicesScreen(
    services: List<ServiceCategory>
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedService by remember { mutableStateOf<ServiceItem?>(null) }

    selectedService?.let { service ->
        AlertDialog(
            onDismissRequest = { selectedService = null },
            title = { Text(service.title) },
            text = { Text("${service.category}\n\nЗдесь доступен только просмотр. Для подачи заявления используйте личный кабинет ВГМУ. Приложение ничего не отправляет.") },
            confirmButton = {
                TextButton(onClick = { selectedService = null }) { Text("Закрыть") }
            }
        )
    }

    val filteredServices = remember(services, searchQuery) {
        if (searchQuery.isEmpty()) {
            services
        } else {
            services.mapNotNull { category ->
                val matchingItems = category.items.filter {
                    it.title.contains(searchQuery, ignoreCase = true) ||
                            category.title.contains(searchQuery, ignoreCase = true)
                }
                if (matchingItems.isNotEmpty()) {
                    ServiceCategory(title = category.title, items = matchingItems)
                } else null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateLight)
            .padding(16.dp)
    ) {
        Text(
            text = "Витрина услуг и заявлений",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = SlateDark,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Поиск услуги или справки...", fontSize = 13.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.outlinedTextFieldColors(
                containerColor = Color.White,
                unfocusedBorderColor = Color.Transparent,
                focusedBorderColor = IndigoPrimary
            )
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (filteredServices.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "📝", fontSize = 36.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Услуги не найдены",
                        color = SlateMedium,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(filteredServices) { category ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = category.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = IndigoPrimary
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            category.items.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SlateDark
                                        )
                                    }

                                    Button(
                                        onClick = { selectedService = item },
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = IndigoBackground),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "Подробнее",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = IndigoPrimary
                                        )
                                    }
                                }
                                Divider(color = SlateLight)
                            }
                        }
                    }
                }
            }
        }
    }
}
