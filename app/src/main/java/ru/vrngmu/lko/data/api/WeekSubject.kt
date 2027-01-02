package ru.vrngmu.lko.data.api

import com.google.gson.JsonParser
import java.time.LocalDate
import ru.vrngmu.lko.data.parser.JournalKey
import ru.vrngmu.lko.data.parser.outcomes

internal data class WeekSubject(val title: String, val cells: Map<LocalDate, JournalDay>,
                                val summary: List<String> = emptyList())

internal fun parseWeek(raw: String, monday: LocalDate): List<WeekSubject> {
    val root = JsonParser.parseString(raw).asJsonObject
    val dates = root.get("days")?.takeIf { it.isJsonArray }?.asJsonArray
    if (dates != null && dates.size() > 0) {
        check(dates[0].asJsonObject.get("full").asString == monday.toString())
    }
    val lessons = root.get("lessons")
    val rows = if (lessons.isJsonArray) lessons.asJsonArray.toList()
        else lessons.asJsonObject.entrySet().map { it.value }
    check(rows.isNotEmpty() || root.get("cacheBuilding")?.asBoolean != true)
    return rows.map { row ->
        val source = row.asJsonObject
        val title = source.get("title").asString.trim()
        val items = source.get("items")?.takeIf { it.isJsonObject }?.asJsonObject
        val cells = mutableMapOf<LocalDate, JournalDay>()
        for (i in 0L..6L) {
            val date = monday.plusDays(i)
            val events = items?.get(date.toString())?.takeIf { it.isJsonArray }?.asJsonArray ?: continue
            if (events.size() == 0) continue
            val marks = events.filter { it.isJsonObject }.flatMap { it.asJsonObject.outcomes() }
            val key = JournalKey(date, title.lowercase().replace(Regex("\\s+"), " "))
            cells[date] = JournalDay(key, title, marks.map { it.first }, weekSource = source)
        }
        val summary = listOf("rating" to "Рейтинг", "avg_mark" to "Средний балл", "count_absent" to "Пропуски")
            .mapNotNull { (field, label) ->
                source.get(field)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }?.let { "$label $it" }
            }
        WeekSubject(title, cells, summary)
    }
}

internal fun List<WeekSubject>.missedDays(): Set<LocalDate> =
    flatMap { row -> row.cells.filterValues { "Н" in it.values }.keys }.toSet()
