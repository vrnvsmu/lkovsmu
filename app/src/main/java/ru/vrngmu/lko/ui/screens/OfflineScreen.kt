package ru.vrngmu.lko.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ru.vrngmu.lko.data.parser.Snapshot
import ru.vrngmu.lko.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineScreen(snapshot: Snapshot, close: () -> Unit) {
    BackHandler(onBack = close)
    var selected by remember(snapshot) { mutableStateOf(if ("Расписание" in snapshot) "Расписание" else snapshot.keys.first()) }
    var query by remember(selected) { mutableStateOf("") }
    val groups = remember(selected) { snapshot.getValue(selected).map { it.group }.filter { it.isNotBlank() }.distinct() }
    var group by remember(selected) { mutableStateOf("") }
    val rows = remember(selected, query, group) {
        snapshot.getValue(selected).filter {
            (group.isEmpty() || it.group == group) &&
                (it.title.contains(query.trim(), true) || it.detail.contains(query.trim(), true))
        }
    }
    Column(Modifier.fillMaxSize().background(SlateLight).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Архив ВГМУ", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = close) { Text("Закрыть") }
        }
        Text("Только записи из файла. Данные могут быть неполными или устаревшими.",
            style = MaterialTheme.typography.bodySmall, color = SlateMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (section in snapshot.keys.sortedBy { it != "Расписание" }) {
                FilterChip(selected == section, { selected = section }, { Text(section) })
            }
        }
        if (selected == "Расписание" && groups.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (name in listOf("") + groups) {
                    FilterChip(group == name, { group = name }, { Text(name.ifBlank { "Все группы" }) })
                }
            }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Поиск по разделу") }, shape = RoundedCornerShape(14.dp))
        Text("Записей в выборке: ${rows.size}", Modifier.padding(vertical = 10.dp),
            style = MaterialTheme.typography.labelLarge, color = IndigoPrimary)
        key(selected, query, group) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(rows) { row ->
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(row.title, style = MaterialTheme.typography.titleMedium, color = SlateDark)
                            Spacer(Modifier.height(6.dp))
                            Text(row.detail, style = MaterialTheme.typography.bodyMedium, color = SlateMedium)
                        }
                    }
                }
            }
        }
    }
}
