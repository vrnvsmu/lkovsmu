package ru.vrngmu.lko.ui.screens

import java.time.YearMonth
import ru.vrngmu.lko.data.model.ScheduleEntry

internal fun scheduleDays(
    entries: List<ScheduleEntry>, group: String, month: YearMonth, type: String, query: String
): Map<String, List<ScheduleEntry>> {
    val term = query.trim()
    return entries.filter { entry ->
        val parts = entry.date.split(".")
        val day = parts.first().toIntOrNull() ?: return@filter false
        month.isValidDay(day) && parts.getOrNull(1)?.toIntOrNull() == month.monthValue &&
            parts.getOrNull(2)?.toIntOrNull() == month.year &&
            (group.isBlank() || group.equals("Все", true) || entry.group.isBlank() || entry.group.equals(group, true)) &&
            (type == "Все" || typeLabel(entry.type) == typeLabel(type)) &&
            (term.isEmpty() || listOf(entry.discipline, entry.teacher, entry.room, entry.address, entry.department, entry.group)
                .any { it.contains(term, true) })
    }.sortedWith(compareBy(
        { it.date.substringBefore('.').toInt() },
        { it.time.substringBefore(':').trim().toIntOrNull() ?: 24 },
        { it.time.substringAfter(':').take(2).toIntOrNull() ?: 0 }
    )).groupBy { it.date }
}

private val standardTypes = listOf("Все", "Практические занятия", "Лекции", "Зачёт",
    "Зачёт дифференцированный", "Экзамен", "Групповые консультации", "Семинары",
    "Лабораторные работы", "Практика")
private val spaces = Regex("""\s+""")
private fun typeKey(value: String) = value.trim().lowercase().replace('ё','е').replace(spaces, " ")
private val typeLabels = standardTypes.associateBy(::typeKey) + mapOf(
    "лекция" to "Лекции", "практическое занятие" to "Практические занятия",
    "дифференцированный зачет" to "Зачёт дифференцированный", "экзамены" to "Экзамен",
    "семинар" to "Семинары", "лабораторная работа" to "Лабораторные работы",
    "групповая консультация" to "Групповые консультации")
private fun typeLabel(value: String) = typeLabels[typeKey(value)] ?: value.trim()

internal fun scheduleTypes(available: List<String>, selected: String) =
    (standardTypes + available + selected).map(::typeLabel).filter(String::isNotBlank).distinct()
