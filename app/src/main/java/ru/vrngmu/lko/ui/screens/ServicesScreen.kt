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
import ru.vrngmu.lko.ui.viewmodel.SectionState

@Composable
fun ServicesScreen(services: List<ServiceCategory>, session: ru.vrngmu.lko.data.api.LkoNetworkClient, state: SectionState?, retry: () -> Unit) {
    var portal by remember { mutableStateOf<String?>(null) }
    portal?.let { ServicePortal(session, it) { portal = null } }
    var selected by remember { mutableStateOf<ServiceItem?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val sections = remember(services, query) {
        services.mapNotNull { category ->
            val rows = category.items.filter { s ->
                listOf(category.title, s.title, s.description).any { it.contains(query.trim(), true) }
            }
            if (rows.isEmpty()) null else category.title to rows
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = pageInsets, verticalArrangement = gaps) {
        item { Heading("Услуги", "Каталог ВГМУ") }
        item { InfoRow("Подать заявление", "Открыть услуги ВГМУ", Icons.Outlined.Create) { portal = "" } }
        if (state != SectionState.Ready) {
            item { SectionStatus(state, retry) }
            return@LazyColumn
        }
        item { Field(query, "Найти услугу", { query = it }) }
        if (sections.isEmpty()) item { InfoRow(if (query.isBlank()) "Нет доступных услуг" else "Ничего не найдено") }
        sections.forEach { (category, rows) ->
            item { Title(category, Modifier.padding(top = 8.dp)) }
            items(rows) { s -> InfoRow(s.title, icon = Icons.Outlined.Create) { selected = s } }
        }
    }
    selected?.let { s ->
        Detail(s.title, { selected = null }) {
            Note(s.category)
            if (s.description.isNotBlank()) Text(s.description)
            Button(onClick = { selected = null; portal = s.title }, Modifier.fillMaxWidth()) {
                Text("Открыть на сайте ВГМУ")
            }
        }
    }
}

@Composable
fun SectionContent(state: SectionState?, title: String, retry: () -> Unit, content: @Composable () -> Unit) {
    if (state == SectionState.Ready) content()
    else Column(Modifier.fillMaxSize().padding(pageInsets), verticalArrangement = gaps) {
        Heading(title)
        SectionStatus(state, retry)
    }
}

@Composable
private fun SectionStatus(state: SectionState?, retry: () -> Unit) {
    if (state == SectionState.Failed) {
        InfoRow("Не удалось загрузить раздел", "Повторить", Icons.Outlined.Refresh, onClick = retry)
    } else LinearProgressIndicator(Modifier.fillMaxWidth())
}
