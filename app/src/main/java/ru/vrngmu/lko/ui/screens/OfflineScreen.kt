package ru.vrngmu.lko.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ru.vrngmu.lko.data.parser.Snapshot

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
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pageInsets, verticalArrangement = gaps) {
        item { Heading("Архив ВГМУ") { TextButton(onClick = close) { Text("Закрыть") } } }
        item { Note("Только записи из файла. Данные могут быть неполными или устаревшими.") }
        item { Options(snapshot.keys.sortedBy { it != "Расписание" }, selected) { selected = it } }
        if (selected == "Расписание" && groups.size > 1) {
            item {
                Options(listOf("Все группы") + groups, group.ifBlank { "Все группы" }) {
                    group = if (it == "Все группы") "" else it
                }
            }
        }
        item { Field(query, "Поиск по разделу", { query = it }) }
        item { Title("Записей в выборке: ${rows.size}") }
        items(rows) { row ->
            Glass(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Title(row.title)
                    Spacer(Modifier.height(6.dp))
                    Note(row.detail)
                }
            }
        }
    }
}
