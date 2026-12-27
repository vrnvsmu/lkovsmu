package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.data.model.*

@Composable
fun OrdersScreen(orders: List<UniversityOrder>, back: () -> Unit) {
    var selected by remember { mutableStateOf<UniversityOrder?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val rows = orders.filter { listOf(it.title, it.date, it.number, it.content).any { v -> v.contains(query.trim(), true) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pageInsets, verticalArrangement = gaps) {
        item { Heading("Приказы") { IconButton(onClick = back) { Icon(Icons.Outlined.Close, "К главной") } } }
        item { Field(query, "Название, номер или дата", { query = it }) }
        if (rows.isEmpty()) item { InfoRow(if (query.isBlank()) "Приказов нет" else "Ничего не найдено") }
        items(rows) { order ->
            InfoRow(order.title, listOf(order.number, order.date).joinToString("   ·   "), Icons.Outlined.List) { selected = order }
        }
    }
    selected?.let { order ->
        Detail(order.title, { selected = null }) {
            Facts("Номер" to order.number, "Дата" to order.date)
            Text(order.content)
        }
    }
}
