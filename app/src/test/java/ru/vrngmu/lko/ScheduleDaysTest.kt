package ru.vrngmu.lko

import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.vrngmu.lko.data.model.ScheduleEntry
import ru.vrngmu.lko.ui.screens.scheduleDays

class ScheduleDaysTest {
    private val month = YearMonth.of(2026, 2)
    private val lesson = ScheduleEntry("10.02.2026", "Вт", "09:00", "Лекция", "Анатомия",
        "Корпус", "212", "Иванова", "Кафедра", "А-1")

    @Test fun daysAreOrderedAndScopedToMonthAndGroup() {
        val entries = listOf(lesson, lesson.copy(date = "2.02.2026", group = ""),
            lesson.copy(date = "01.03.2026"), lesson.copy(date = "29.02.2026"),
            lesson.copy(date = "01.02.2025"), lesson.copy(group = "А-2"), lesson.copy(date = ""))
        val days = scheduleDays(entries, "а-1", month, "Все", "")
        assertEquals(listOf("2.02.2026", "10.02.2026"), days.keys.toList())
        assertEquals(listOf(lesson), days[lesson.date])
    }

    @Test fun singleDigitHoursSortBeforeTen() {
        val times = listOf("10:30", "8:30", "08:15")
        val rows = scheduleDays(times.map { lesson.copy(time = it) }, "", month, "Все", "")
        assertEquals(listOf("08:15", "8:30", "10:30"), rows.getValue(lesson.date).map { it.time })
    }

    @Test fun searchWorksTogetherWithType() {
        val lessons = listOf(lesson, lesson.copy(type = "Семинар"))
        for (term in listOf("анат", " ИВАНОВА ", "212", "корп", "каф")) {
            assertEquals(listOf(lesson), scheduleDays(lessons, "А-1", month, "Лекция", term)[lesson.date])
        }
    }
}
