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
import ru.vrngmu.lko.data.model.UniversityOrder
import ru.vrngmu.lko.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    orders: List<UniversityOrder>
) {
    var selectedOrder by remember { mutableStateOf<UniversityOrder?>(null) }

    selectedOrder?.let { order ->
        AlertDialog(
            onDismissRequest = { selectedOrder = null },
            confirmButton = {
                TextButton(onClick = { selectedOrder = null }) {
                    Text("Закрыть", color = IndigoPrimary, fontWeight = FontWeight.Bold)
                }
            },
            title = {
                Text(
                    text = "Приказ № ${order.number}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = SlateDark
                )
            },
            text = {
                Column {
                    Text(text = "Дата издания: ${order.date}", fontSize = 12.sp, color = SlateMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = order.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = SlateDark)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = order.content.ifEmpty { "Приказ опубликован ректоратом ВГМУ им. Н.Н. Бурденко и занесён в электронное личное дело обучающегося." },
                        fontSize = 13.sp,
                        color = SlateDark
                    )
                }
            },
            shape = RoundedCornerShape(20.dp),
            containerColor = Color.White
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SlateLight)
            .padding(16.dp)
    ) {
        Text(
            text = "Приказы",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = SlateDark,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        if (orders.isEmpty()) {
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
                    Text(text = "📜", fontSize = 36.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Приказы загружаются",
                        color = SlateMedium,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(orders) { order ->
                    Card(
                        onClick = { selectedOrder = order },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Приказ № ${order.number}",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = IndigoPrimary
                                )
                                Text(
                                    text = order.date,
                                    fontSize = 12.sp,
                                    color = SlateMedium
                                )
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = order.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SlateDark
                            )

                            if (order.content.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = order.content,
                                    fontSize = 13.sp,
                                    color = SlateMedium,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
