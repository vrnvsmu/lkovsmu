package ru.vrngmu.lko.data.parser

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import org.jsoup.Jsoup
import java.io.Reader
import java.net.URI
import java.util.Base64

data class OfflineRow(val title: String, val detail: String, val group: String = "")
typealias Snapshot = Map<String, List<OfflineRow>>

/** Only render allowlisted response fields. Never replay requests or load remote resources. */
object OfflineHar {
    private val routes = setOf(
        "/student/book/list", "/student/orders", "/services/my/requests", "/journal/get",
        "/schedule/groups/list", "/schedule/teachers/list",
        "/livewire/message/schedule-group-main", "/livewire/message/schedule-teacher-main"
    )

    private inline fun JsonReader.fields(visit: (String) -> Unit) {
        beginObject()
        while (hasNext()) visit(nextName())
        endObject()
    }

    private fun route(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.scheme !in setOf("http", "https") || uri.host != "lko.vrngmu.ru") return null
        return uri.rawPath.takeIf { it in routes }
    }

    private fun JsonReader.entry(process: (String, String) -> Unit) {
        var path: String? = null
        var seenRequest = false
        var status = 0
        var text = ""
        var encoding = ""
        fields { key ->
            when (key) {
                "request" -> {
                    fields { if (it == "url") path = route(nextString()) else skipValue() }
                    seenRequest = true
                }
                "response" -> if (seenRequest && path == null) skipValue() else fields { field ->
                    when (field) {
                        "status" -> status = nextInt()
                        "content" -> fields { item ->
                            when {
                                peek() != JsonToken.STRING -> skipValue()
                                item == "text" -> text = nextString()
                                item == "encoding" -> encoding = nextString()
                                else -> skipValue()
                            }
                        }
                        else -> skipValue()
                    }
                }
                else -> skipValue()
            }
        }
        val selected = path ?: return
        if (status != 200 || text.length !in 1..5_000_000) return
        if (encoding == "base64") {
            text = runCatching { Base64.getMimeDecoder().decode(text).toString(Charsets.UTF_8) }
                .getOrNull() ?: return
        }
        process(selected, text)
    }

    fun read(source: Reader): Snapshot {
        val sections = linkedMapOf<String, LinkedHashSet<OfflineRow>>()
        fun add(section: String, title: String, detail: String, group: String = "") {
            if (title.isBlank()) return
            val rows = sections.getOrPut(section) { linkedSetOf() }
            if (rows.size < 3000) rows.add(OfflineRow(title.take(240), detail.take(600), group.take(80)))
        }
        fun parse(path: String, text: String) {
            when (path) {
                "/student/book/list" -> LkoParser.parseGrades(text).forEach { semester ->
                    semester.grades.forEach {
                        add("Зачётка", it.disciplineName,
                            "${semester.semesterNum} семестр · ${it.type} · ${it.gradeValue}\n${it.date}  ${it.teacher}")
                    }
                }
                "/student/orders" -> LkoParser.parseOrders(text).forEach {
                    add("Приказы", it.title, "${it.date} · № ${it.number}\n${it.content}")
                }
                "/services/my/requests" -> LkoParser.parseServices(text).forEach { category ->
                    category.items.forEach { add("Услуги", it.title, category.title) }
                }
                "/journal/get" -> {
                    val lessons = JsonParser.parseString(text).asJsonObject.getAsJsonObject("lessons")
                    for ((_, subject) in lessons.entrySet()) {
                        val lesson = subject.asJsonObject
                        val items = lesson["items"]?.takeIf { it.isJsonObject } ?: continue
                        for ((date, day) in items.asJsonObject.entrySet()) {
                            for ((index, event) in day.asJsonArray.withIndex()) {
                                val slot = if (day.asJsonArray.size() > 1) " · занятие ${index + 1}" else ""
                                val marks = event.asJsonObject["marks"]?.takeIf { it.isJsonArray }
                                    ?.asJsonArray?.mapNotNull { it.asJsonObject.value("mark_value_standard") }
                                    .orEmpty()
                                add("Успеваемость", lesson.value("title").orEmpty(),
                                    "$date$slot · " + marks.joinToString().ifBlank { "Без оценки" })
                            }
                        }
                    }
                }
                else -> {
                    val teacher = path.contains("teacher")
                    val name = if (teacher) "schedule-teacher-main" else "schedule-group-main"
                    val state = if (path.startsWith("/livewire/")) JsonParser.parseString(text).asJsonObject
                    else Jsoup.parse(text).select("[wire:initial-data]").asSequence()
                        .map { JsonParser.parseString(it.attr("wire:initial-data")).asJsonObject }
                        .firstOrNull { it.getAsJsonObject("fingerprint")?.value("name") == name } ?: return
                    val events = state.getAsJsonObject("serverMemo")?.getAsJsonObject("data")?.get("events")
                    LkoParser.parseScheduleEvents(events).forEach {
                        add(if (teacher) "Преподаватели" else "Расписание", it.discipline,
                            "${it.date} · ${it.time} · ${it.group}\n${it.type} · ${it.teacher}\n${it.room} ${it.address}".trim(), it.group)
                    }
                }
            }
        }
        JsonReader(source).use { reader ->
            reader.fields { root ->
                if (root != "log") reader.skipValue() else reader.fields { field ->
                    if (field != "entries") reader.skipValue() else {
                        reader.beginArray()
                        while (reader.hasNext()) reader.entry { path, text ->
                            // A missing or malformed response must not hide other usable sections.
                            try { parse(path, text) } catch (_: RuntimeException) { }
                        }
                        reader.endArray()
                    }
                }
            }
        }
        return sections.mapValues { (section, rows) ->
            if (section in setOf("Расписание", "Преподаватели")) rows.sortedBy {
                val date = it.detail.take(10).split(".").reversed().joinToString()
                date + it.detail.drop(10)
            } else rows.toList()
        }
    }

    private fun JsonObject.value(key: String) = get(key)?.takeIf(JsonElement::isJsonPrimitive)?.asString
}
