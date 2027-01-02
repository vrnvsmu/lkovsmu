package ru.vrngmu.lko.data.parser

import com.google.gson.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import org.jsoup.Jsoup
import ru.vrngmu.lko.data.model.ScheduleEntry

data class DirectoryItem(val id: String, val title: String, val department: String = "", val teacher: Boolean = false)
data class JournalKey(val date: LocalDate, val subject: String)
data class ResultMark(val values: List<String>, val daily: Boolean)
data class ScoreDetail(val value: String, val topic: String, val start: String, val teacher: String = "")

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

// LKO returns attendance on the event, independently of its marks. Keep the
// same sequence in the calendar, history and topic lookup (including repeats).
internal fun JsonObject.outcomes(): List<Pair<String, JsonObject>> {
    val grades = get("marks")?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty()
        .filter { it.isJsonObject }.mapNotNull { item ->
            val record = item.asJsonObject
            val raw = record.text("mark_value_standard").ifBlank { return@mapNotNull null }
            val value = if (raw.lowercase() in setOf("h", "н", "нб", "н/б", "отсутствие", "отсутствовал", "отсутствовала")) "Н" else raw
            value to record
        }
    val flag = text("absent").lowercase()
    val missing = flag in setOf("true", "h", "н", "нб", "н/б", "да", "absent", "отсутствовал", "отсутствовала", "отсутствие") ||
        (flag.toIntOrNull() ?: 0) > 0
    return if (missing && grades.none { it.first == "Н" }) listOf("Н" to this) + grades else grades
}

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
                if (!event.isJsonObject) continue
                val grades = event.asJsonObject.outcomes().map { it.first }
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
        if ("Н" in value && rows.size > 1 && rows.size == marks.size) {
            rows.forEachIndexed { index, row ->
                val corresponding = marks[index].split(", ").filter(String::isNotBlank)
                if (corresponding.isNotEmpty()) result[row] = ResultMark(corresponding, false)
            }
        } else if (value.isNotEmpty()) rows.forEach { result[it] = ResultMark(value, rows.size > 1) }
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

// Only read instructor fields from the actual lesson or mark. A bare "fio" in
// the enclosing record can identify the student instead.
private fun teacherNames(value: JsonElement?): List<String> {
    if (value == null || value.isJsonNull) return emptyList()
    if (value.isJsonArray) return value.asJsonArray.flatMap { teacherNames(it) }
    if (value.isJsonPrimitive) {
        val name = value.asString.trim()
        return listOfNotNull(name.takeIf { it.any(Char::isLetter) && it.none(Char::isDigit) && it != "null" })
    }
    val person = value.asJsonObject
    val name = person.text("fio").ifBlank { person.text("full_name") }.ifBlank {
        listOf("last_name", "first_name", "middle_name").map { person.text(it) }
            .filter { it.isNotBlank() }.joinToString(" ")
    }.ifBlank { person.text("name") }
    if (name.isNotBlank()) return listOf(name)
    return person.entrySet().filter { (key, child) ->
        key.toIntOrNull() != null || child.isJsonObject || key == "user"
    }.flatMap { teacherNames(it.value) }
}

private fun JsonObject.teacherLabel(): String {
    for (field in listOf("teachers", "teacher", "teacher_fio", "teacherFio", "teacher_name",
            "teacherName", "teacher_full_name", "lecturer", "employee_fio")) {
        val names = teacherNames(get(field)).distinct()
        if (names.isNotEmpty()) return names.joinToString(", ")
    }
    val employee = listOf("emp_last", "emp_first", "emp_middle")
        .map { text(it) }.filter { it.isNotBlank() }.joinToString(" ")
    if (employee.isNotBlank()) return employee
    return listOf("teacher_last_name", "teacher_first_name", "teacher_middle_name")
        .map { text(it) }.filter { it.isNotBlank() }.joinToString(" ")
}

internal fun scoreDetails(subject: JsonObject, date: LocalDate, details: JsonArray): List<ScoreDetail> {
    val topics = details.map { it.asJsonObject }.filter { it.text("start_date").take(10) == date.toString() }
        .filter { it.text("id").isNotBlank() }.associateBy { it.text("id") }
    val events = subject.getAsJsonObject("items").getAsJsonArray(date.toString())
    return events.flatMap { event ->
        val item = event.asJsonObject
        item.outcomes().map { (value, grade) ->
            val info = topics[grade.text("id")] ?: topics[item.text("id")]
                ?: topics[grade.text("lesson_id")] ?: topics[item.text("lesson_id")]
                ?: topics.values.singleOrNull()?.takeIf { events.size() == 1 }
            val teacher = info?.teacherLabel().orEmpty().ifBlank { grade.teacherLabel() }
                .ifBlank { item.teacherLabel() }
            val start = info?.text("start_date").orEmpty().ifBlank { grade.text("start_date") }
                .ifBlank { item.text("start_date") }
            ScoreDetail(value, info?.text("subject").orEmpty(), start.drop(11).take(5), teacher)
        }
    }
}


internal data class WeekLesson(val marks: List<String>, val topic: String, val teacher: String,
    val start: String, val attendance: String, val rating: String, val homework: String,
    val location: String)

// A lecture may have an event ID and a topic but no marks. Never join by array position.
internal fun weekLessons(source: JsonObject, date: LocalDate, details: JsonArray,
                         schedule: List<ScheduleEntry> = emptyList()): List<WeekLesson> {
    val events = source.getAsJsonObject("items").getAsJsonArray(date.toString())
        .filter { it.isJsonObject }.map { it.asJsonObject }
    val lessons = schedule.filter { it.journalKey() == key(date, source.text("title")) }
    val hits = details.filter { it.isJsonObject }.map { it.asJsonObject }
        .filter { it.text("start_date").take(10) == date.toString() }
    return hits.map { info ->
        val id = info.text("id")
        val item = events.firstOrNull { event ->
            id.isNotBlank() && (event.text("id") == id || event.outcomes().any { it.second.text("id") == id })
        } ?: events.singleOrNull()?.takeIf { hits.size == 1 && (id.isBlank() || it.text("id").isBlank()) }
        val grades = item?.outcomes().orEmpty().map { it.first }
        val missing = "Н" in grades || info.outcomes().any { it.first == "Н" }
        val attendance = when {
            missing -> "Отсутствовал"
            info.text("absent").lowercase() in listOf("0", "false") -> "Присутствовал"
            else -> ""
        }
        val start = info.text("start_date").drop(11).take(5).takeUnless { it == "00:00" }.orEmpty()
        val entry = if (start.isBlank()) lessons.singleOrNull() else lessons.singleOrNull {
            it.time.substringBefore(" - ").trim().padStart(5, '0') == start
        }
        WeekLesson(if (missing && "Н" !in grades) listOf("Н") + grades else grades,
            info.text("subject"), info.teacherLabel().ifBlank { entry?.teacher.orEmpty() },
            entry?.time?.takeIf { start.isNotBlank() } ?: start, attendance,
            info.text("rating").ifBlank { source.text("rating") }, info.text("homework"),
            listOfNotNull(entry?.type, entry?.room, entry?.address).filter { it.isNotBlank() }.joinToString(" · "))
    }
}
