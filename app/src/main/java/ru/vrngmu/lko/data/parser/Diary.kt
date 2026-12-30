package ru.vrngmu.lko.data.parser

import com.google.gson.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import org.jsoup.Jsoup
import ru.vrngmu.lko.data.model.ScheduleEntry

data class DirectoryItem(val id: String, val title: String, val department: String = "", val teacher: Boolean = false)
data class JournalKey(val date: LocalDate, val subject: String)
data class ResultMark(val values: List<String>, val daily: Boolean)
data class ScoreDetail(val value: String, val topic: String, val start: String)

private fun JsonObject.text(name: String) = get(name)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()

internal fun directory(data: JsonElement?, teacher: Boolean): List<DirectoryItem> {
    val rows = when {
        data == null -> emptyList()
        data.isJsonArray -> data.asJsonArray.toList()
        data.isJsonObject -> data.asJsonObject.entrySet().map { it.value }
        else -> emptyList()
    }
    return rows.filter { it.isJsonObject }.mapNotNull {
        val row = it.asJsonObject
        val group = row.text("group_title")
        val item = if (teacher) DirectoryItem(row.text("id"), row.text("fio").ifBlank {
            listOf("last_name", "first_name", "middle_name").joinToString(" ") { row.text(it) }.trim()
        }, row.text("department").ifBlank { row.text("department_fio") }, true)
        else DirectoryItem(group, group, row.text("department_title"))
        item.takeIf { it.id.isNotBlank() && it.title.isNotBlank() }
    }.distinctBy { it.id }
}

private val dateFormat = DateTimeFormatter.ofPattern("d.M.uuuu")
fun ScheduleEntry.localDate(): LocalDate? = runCatching { LocalDate.parse(date, dateFormat) }.getOrNull()
private fun key(date: LocalDate, name: String) = JournalKey(date, name.trim().lowercase().replace(Regex("\\s+"), " "))

internal fun journalRows(raw: String, subjects: MutableMap<JournalKey, JsonObject>? = null): Map<JournalKey, List<String>> {
    val lessons = JsonParser.parseString(raw).asJsonObject.get("lessons")
    if (lessons.isJsonArray && lessons.asJsonArray.size() == 0) return emptyMap()
    val result = mutableMapOf<JournalKey, MutableList<String>>()
    for ((_, value) in lessons.asJsonObject.entrySet()) {
        val subject = value.asJsonObject
        val items = subject.get("items")?.takeIf { it.isJsonObject } ?: continue
        for ((iso, entries) in items.asJsonObject.entrySet()) {
            val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: continue
            if (!entries.isJsonArray) continue
            subjects?.put(key(date, subject.text("title")), subject)
            for (event in entries.asJsonArray) {
                val grades = event.asJsonObject.get("marks")?.takeIf { it.isJsonArray }?.asJsonArray
                    ?.map { it.asJsonObject.text("mark_value_standard") }?.filter { it.isNotBlank() }.orEmpty()
                result.getOrPut(key(date, subject.text("title"))) { mutableListOf() }.add(grades.joinToString(", "))
            }
        }
    }
    return result
}

fun matchMarks(entries: List<ScheduleEntry>, journal: Map<JournalKey, List<String>>): Map<ScheduleEntry, ResultMark> {
    val result = mutableMapOf<ScheduleEntry, ResultMark>()
    for ((k, rows) in entries.groupBy { entry -> entry.localDate()?.let { key(it, entry.discipline) } }) {
        val marks = journal[k] ?: continue
        val value = marks.flatMap { it.split(", ") }.filter(String::isNotBlank)
        if (value.isNotEmpty()) rows.forEach { result[it] = ResultMark(value, rows.size > 1) }
    }
    return result
}

internal fun portalNotices(html: String): List<String>? {
    val menu = Jsoup.parse(html).select("[wire:initial-data]").firstOrNull {
        it.attr("wire:initial-data").contains("user-notifications-menu")
    } ?: return null
    val area = menu.selectFirst(".overflow-y-auto") ?: return null
    return area.children().map { it.text().trim() }.filter { it.isNotBlank() && it != "Нет уведомлений" }
}

internal fun ScheduleEntry.journalKey() = localDate()?.let { key(it, discipline) }

internal fun scoreDetails(subject: JsonObject, date: LocalDate, details: JsonArray): List<ScoreDetail> {
    val topics = details.map { it.asJsonObject }.filter { it.text("start_date").take(10) == date.toString() }
        .filter { it.text("id").isNotBlank() }.associateBy { it.text("id") }
    val events = subject.getAsJsonObject("items").getAsJsonArray(date.toString())
    return events.flatMap { event ->
        val item = event.asJsonObject
        val marks = item["marks"]?.takeIf { it.isJsonArray }?.asJsonArray ?: return@flatMap emptyList()
        marks.mapNotNull { mark ->
            val grade = mark.asJsonObject
            val value = grade.text("mark_value_standard").ifBlank { return@mapNotNull null }
            val info = topics[grade.text("id")] ?: topics[item.text("id")]
            ScoreDetail(value, info?.text("subject").orEmpty(),
                info?.text("start_date")?.drop(11)?.take(5).orEmpty())
        }
    }
}
