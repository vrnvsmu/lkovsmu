package ru.vrngmu.lko.account

import com.google.gson.JsonObject
import ru.vrngmu.lko.data.model.SemesterGrades
import ru.vrngmu.lko.data.parser.JournalKey
import java.time.format.DateTimeFormatter

internal data class GradeLine(val id: String, val label: String, val value: String)

internal fun journalLines(rows: Map<JournalKey, List<String>>): List<GradeLine> =
    rows.map { (key, marks) ->
        val date = key.date.format(DateTimeFormatter.ofPattern("dd.MM"))
        val subject = key.subject.replaceFirstChar { it.uppercase() }
        GradeLine("${key.date}|${key.subject}", "$subject · $date",
            marks.filter(String::isNotBlank).sorted().joinToString(", "))
    }

internal fun bookLines(semesters: List<SemesterGrades>): List<GradeLine> =
    semesters.flatMap { sem ->
        sem.grades.map { grade ->
            val label = "${grade.disciplineName} · ${grade.type} · ${sem.semesterNum} сем."
            GradeLine(label.lowercase(), label, grade.gradeValue.trim())
        }
    }.groupBy { it.id }.values.map { group ->
        group.first().copy(value = group.map { it.value }.filter { it !in listOf("", "-", "–", "—") }
            .sorted().joinToString(", "))
    }

// Missing rows are not deletions. A partially returned journal must not cause duplicates.
internal fun recordChanges(state: JsonObject, section: String, rows: List<GradeLine>,
                           baseline: Boolean = !state.has(section)): List<String> {
    val known = state.getAsJsonObject(section) ?: JsonObject()
    val changes = mutableListOf<String>()
    for ((id, label, value) in rows) {
        if (value.isBlank()) continue
        val old = known[id]?.asString
        if (!baseline && old != value) {
            changes += if (old == null) "$label · $value" else "$label · $old → $value"
        }
        known.addProperty(id, value)
    }
    state.add(section, known)
    return changes
}
