package ru.vrngmu.lko

import com.google.gson.JsonParser
import java.time.YearMonth
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import ru.vrngmu.lko.data.api.*
import ru.vrngmu.lko.data.parser.*

class TimetableTest {
    @Test fun topicsWithoutGradeSurviveReordering() {
        val raw = """{"lessons":[{"title":"Физика","rating":0,"avg_mark":4.5,"count_absent":"0-1","items":{
          "2026-02-02":[{"id":"a","marks":[]},{"id":"b","marks":[{"mark_value_standard":5}]}]}}]}"""
        val day = month.atDay(2)
        val row = parseWeek(raw, day).single()
        assertEquals(3, row.summary.size)
        val details = JsonParser.parseString("""[
          {"id":"b","start_date":"2026-02-02T10:30:00","subject":"Волны","absent":0},
          {"id":"a","start_date":"2026-02-02T00:00:00","subject":"Лекция","emp_last":"Иванов","absent":0},
          {"id":"c","start_date":"2026-02-03T08:30:00","subject":"Оптика"}]""").asJsonArray
        val rows = weekLessons(row.cells.getValue(day).weekSource!!, day, details)
        assertEquals(2, rows.size)
        assertEquals(listOf("5"), rows.first().marks)
        assertEquals(WeekLesson(emptyList(),"Лекция","Иванов","","Присутствовал","0","",""), rows.last())
    }

    @Test fun latinAbsenceInScheduleHistoryAndWeek() {
        val raw = """{"lessons":{"x":{"title":"Анатомия","items":{
          "2026-02-02":[{"absent":"H","marks":[{"mark_value_standard":4}]}],
          "2026-02-03":[{"absent":"H","marks":[]}],
          "2026-02-04":[{"absent":"H","marks":[{"mark_value_standard":"H"}]}],
          "2026-02-05":[{"absent":"","marks":[]}],
          "2026-02-09":[{"absent":"H"}]}},"y":{"title":"Физика","items":[]}}}"""
        val sources = mutableMapOf<JournalKey,com.google.gson.JsonObject>()
        val rows = journalRows(raw, sources)
        val entry = LkoParser.parseScheduleEvents(JsonParser.parseString("[$event]")).single()
        val mixed = listOf("Н", "4")
        assertEquals(mixed, matchMarks(listOf(entry), rows)[entry]?.values)
        val days = journalDays(month, rows, sources)
        assertEquals(listOf(mixed, listOf("Н"), listOf("Н"), listOf("Н")), days.map { it.values })
        assertEquals(setOf(2, 3, 4, 9).map { month.atDay(it) }.toSet(),
            ru.vrngmu.lko.ui.screens.absenceDates(rows))
        val week = parseWeek(raw, month.atDay(2))
        assertEquals(2, week.size)
        assertEquals(setOf(2, 3, 4).map { month.atDay(it) }.toSet(), week.missedDays())
        assertEquals(mixed, week.first().cells[month.atDay(2)]?.values)
        assertEquals(4, week.first().cells.size)
        assertTrue(week.last().cells.isEmpty())
    }

    @Test fun weeklyGridCoversBothYears() {
        val monday = java.time.LocalDate.of(2026,12,28)
        val raw = """{"lessons":{"x":{"title":"А","items":{"2026-12-28":[{"absent":"H"}],
          "2027-01-03":[{"marks":[{"mark_value_standard":5}]}]}}}}"""
        assertEquals(setOf(monday, monday.plusDays(6)), parseWeek(raw, monday).single().cells.keys)
    }

    @Test fun attendanceIsSeparateFromGradesAndKeptInDetails() {
        val raw = """{"lessons":{"x":{"title":"Анатомия","items":{
          "2026-02-02":[{"id":"a","absent":"Н","marks":[]},{"id":"b","absent":false,"marks":[{"mark_value_standard":"4"}]}],
          "2026-02-03":[{"absent":"0"},{"absent":"","marks":[]},{"absent":null,"absent_valid":"1"}],
          "2026-02-04":[{"absent":true},{"absent":1,"marks":[{"mark_value_standard":"н"}]}]}}}}"""
        val subjects = mutableMapOf<JournalKey,com.google.gson.JsonObject>()
        val rows = journalRows(raw, subjects)
        val day = JournalKey(month.atDay(2),"анатомия")
        assertEquals(listOf("Н","4"), rows[day])
        val first = LkoParser.parseScheduleEvents(JsonParser.parseString("[$event]")).single()
        val second = first.copy(time="12:00")
        val mapped = matchMarks(listOf(first,second),rows)
        assertEquals(listOf("Н"), mapped[first]?.values)
        assertEquals(listOf("4"), mapped[second]?.values)
        val history = journalDays(month, rows, subjects)
        assertEquals(2, history.size)
        assertEquals(listOf("Н","Н"),history.first { it.key.date.dayOfMonth == 4 }.values)
        val details = scoreDetails(subjects.getValue(day),day.date,
            JsonParser.parseString("""[{"id":"a","start_date":"2026-02-02 08:15","subject":"Кости"}]""").asJsonArray)
        assertEquals("Кости",details.first().topic)
        assertEquals("Н",details.first().value)
    }

    @Test fun holidayGuideCanCrossNewYearAndStopsAtFirstAvailableMonth() = runBlocking {
        val first = LkoParser.parseScheduleEvents(JsonParser.parseString("[$event]")).single()
        val january = java.time.LocalDate.of(2027,1,1)
        val day = ru.vrngmu.lko.ui.screens.findTeachingDay(january,emptyList()) {
            assertEquals(YearMonth.of(2026,12),it)
            listOf(first.copy(date="04.12.2026"),first.copy(date="23.12.2026"))
        }
        assertEquals(java.time.LocalDate.of(2026,12,23),day)
        assertNull(ru.vrngmu.lko.ui.screens.findTeachingDay(january, emptyList()) { emptyList() })
    }
    private val month = YearMonth.of(2026, 2)
    private val event = """{"date":"02.02.2026","group":"Б-2","discipline":"Анатомия"}"""

    private fun table(teacher: Boolean, updates: List<Pair<String, String>>, scope: CoroutineScope? = null): Timetable {
        val replies = updates.iterator()
        val name = if (teacher) "schedule-teacher-main" else "schedule-group-main"
        val mock = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val response = if (request.method == "GET") {
                """<div wire:initial-data='{"fingerprint":{"name":"$name"},"serverMemo":{
                  "data":{"group":"А-1","year":2026,"month":{"number":2},"events":[]}}}'></div>"""
            } else {
                assertTrue(request.url.encodedPath.endsWith(name))
                val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                val action = JsonParser.parseString(body).asJsonObject["updates"].asJsonArray[0].asJsonObject["payload"].asJsonObject
                val (method, result) = replies.next()
                assertEquals(method, (action["method"] ?: action["name"]).asString)
                if (method == "set") assertEquals(if (teacher) "abc" else "Б-2", action["params"].asJsonArray[0].asString)
                """{"serverMemo":{"data":$result}}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(response.toResponseBody()).build()
        }
        return Timetable(LkoNetworkClient(false, mock), scope)
    }

    @Test fun teacherLookupResetsSearchThenUsesPortalId() = runBlocking {
        val table = table(true, listOf("resetSearch" to "{}",
            "search" to """{"teachersList":{"abc":{"id":"abc","fio":"Иванов"}}}""",
            "set" to """{"teacher":"abc","events":[$event]}"""))
        val teacher = table.find(true, "Ива").single()
        assertEquals("Б-2", table.page(teacher, month, false).single().group)
    }

    @Test fun groupLookupSelectsExactGroupAndKeepsMonth() = runBlocking {
        val table = table(false, listOf("search" to """{"groupList":[{"group_title":"Б-2"}]}""",
            "set" to """{"group":"Б-2","events":[$event]}"""))
        val group = table.find(false, "б-2").single()
        assertEquals("Анатомия", table.page(group, month, false).single().discipline)
    }

    @Test fun refusesPreviousGroupWhenSelectionFails() = runBlocking {
        val table = table(false, listOf("search" to "{}", "set" to "{}"))
        val result = runCatching { table.page(DirectoryItem("Б-2", "Б-2"), month, false) }
        assertTrue(result.isFailure)
    }

    @Test fun marksAreScopedByDateAndCourseAndAmbiguityIsExplicit() {
        val rows = journalRows("""{"lessons":{"a":{"title":"анатомия","items":{
          "2026-02-02":[{"marks":[{"mark_value_standard":"5"}]}]}}}}""")
        val item = LkoParser.parseScheduleEvents(JsonParser.parseString("[$event]")).single()
        val lessons = listOf(item, item.copy(date = "03.02.2026"), item.copy(discipline = "Химия"))
        assertEquals(mapOf(item to ResultMark(listOf("5"), false)), matchMarks(lessons, rows))
        assertEquals(ResultMark(listOf("5"), true), matchMarks(lessons + item.copy(time = "12:00"), rows)[item])
    }

    @Test fun notificationMenuExcludesSettings() {
        val html = """<div wire:initial-data='{"name":"user-notifications-menu"}'>
            <div class="overflow-y-auto"><div>Перенос пары</div></div><a>Настройки</a></div>"""
        assertEquals(listOf("Перенос пары"), portalNotices(html))
        assertNull(portalNotices("<html></html>"))
    }

    @Test fun neighbouringMonthsAreReadyWithoutAnotherRequest() = runBlocking {
        val group = DirectoryItem("А-1", "А-1")
        fun page(number: Int) = """{"month":{"number":$number},"events":[{"date":"02.0$number.2026","group":"А-1","discipline":"Тест"}]}"""
        val table = table(false, listOf("addMonth" to page(3), "minusMonth" to page(1)), this)
        table.page(group, month, false)
        table.preloadAdjacent(group, listOf(month))
        coroutineContext.job.children.toList().joinAll()
        assertEquals("02.03.2026", table.page(group, month.plusMonths(1), false).single().date)
        assertEquals("02.01.2026", table.page(group, month.minusMonths(1), false).single().date)
        assertTrue(table.page(group, month, false).isEmpty())
    }

    @Test fun twoMarksKeepTheirOwnTopicsEvenIfResponseOrderDiffers() {
        val raw = """{"lessons":{"a":{"title":"Анатомия","items":{"2026-02-02":[
            {"id":1,"marks":[{"mark_value_standard":5}]},
            {"id":2,"marks":[{"mark_value_standard":10}]}]}}}}"""
        val subjects = mutableMapOf<JournalKey, com.google.gson.JsonObject>()
        val rows = journalRows(raw, subjects)
        val lesson = LkoParser.parseScheduleEvents(JsonParser.parseString("[$event]")).single()
        assertEquals(ResultMark(listOf("5","10"), false), matchMarks(listOf(lesson), rows)[lesson])
        val details = JsonParser.parseString("""[
            {"id":2,"subject":"Тема 13","start_date":"2026-02-02T11:10:00"},
            {"id":1,"subject":"Итоговое занятие","start_date":"2026-02-02T11:10:00"}]""").asJsonArray
        val scores = scoreDetails(subjects.values.single(), rows.keys.single().date, details)
        assertEquals(listOf("5" to "Итоговое занятие","10" to "Тема 13"), scores.map { it.value to it.topic })
    }

    @Test fun gradeEquivalentsHaveIdenticalColors() {
        val colors = listOf("3", "4", "5").map { ru.vrngmu.lko.ui.screens.gradeTint(it) }
        assertEquals(3, colors.filterNotNull().distinct().size)
        assertEquals(colors, listOf("6", "8", "10").map { ru.vrngmu.lko.ui.screens.gradeTint(it) })
        assertNull(ru.vrngmu.lko.ui.screens.gradeTint("+6"))
    }

    @Test fun repeatedScoresUseTheirOwnTimeAndSubject() {
        val row = LkoParser.parseScheduleEvents(JsonParser.parseString("[$event]")).single()
        val day = JournalDay(row.journalKey()!!, row.discipline, listOf("10", "10"))
        val scores = listOf(ScoreDetail("10", "Первая тема", "08:30"), ScoreDetail("10", "Вторая тема", "10:20"))
        val rows = listOf(row.copy(time = "10:20 - 11:55"), row.copy(time = "08:30 - 10:05"))
        val pick = selectGrade(day, 1, scores, rows)
        assertEquals("Вторая тема", pick.score.topic)
        assertEquals(rows[0], pick.lesson)
        assertNull(selectGrade(day, 0, emptyList(), rows).lesson)
        assertEquals("", selectGrade(day, 0, scores.drop(1), rows).score.topic)
    }

    @Test fun onlyAnOngoingLessonCanBeLarge() {
        val row = LkoParser.parseScheduleEvents(JsonParser.parseString("[$event]")).single()
        val rows = listOf(row.copy(time = "08:15 - 10:40"), row.copy(time = "11:00 - 12:40"), row.copy(time = ""))
        fun active(minute: Int?) = ru.vrngmu.lko.ui.screens.activeLessonIndex(rows, minute)
        assertEquals(-1, active(null))
        assertEquals(-1, active(494))
        assertEquals(0, active(495))
        assertEquals(0, active(639))
        assertEquals(-1, active(640))
        assertEquals(1, active(660))
        assertEquals(-1, active(760))
    }

    @Test fun archivedInstructorsAreMatchedByLessonEvenWithoutSchedule() {
        val raw = """{"lessons":{"a":{"title":"Анатомия","items":{"2026-02-02":[
            {"id":1,"teacher_fio":"Сидорова Е. А.","marks":[{"mark_value_standard":5}]},
            {"id":2,"marks":[{"mark_value_standard":5}]}]}}}}"""
        val names = mutableMapOf<JournalKey, com.google.gson.JsonObject>()
        val rows = journalRows(raw, names)
        val day = journalDays(month, rows, names).single()
        assertEquals("Сидорова Е. А.", day.teachers.first())
        val details = JsonParser.parseString("""[
            {"id":2,"subject":"Тема 2","teachers":[{"last_name":"Петров","first_name":"Иван"}],"start_date":"2026-02-02T11:10:00"},
            {"id":1,"subject":"Тема 1","start_date":"2026-02-02T08:30:00"}]""").asJsonArray
        val scores = scoreDetails(names.values.single(), day.key.date, details)
        assertEquals(listOf("Сидорова Е. А.", "Петров Иван"), scores.map { it.teacher })
    }

    @Test fun emptyResponseIsVerifiedBeforeSavingHistory() = runBlocking {
        var requests = 0
        val mock = OkHttpClient.Builder().addInterceptor { chain ->
            val raw = if (++requests == 1) """{"lessons":[]}""" else
                """{"lessons":{"a":{"title":"Анатомия","items":{"2026-02-02":[{"marks":[{"mark_value_standard":4}]}]}}}}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(raw.toResponseBody()).build()
        }
        val table = Timetable(LkoNetworkClient(false, mock))
        repeat(2) { assertEquals(listOf("4"), table.gradeMonth(month, false).single().values) }
        assertEquals(2, requests)
    }

    @Test fun scheduleAndJournalShareFreshMarksAndRespectExplicitRefresh() = runBlocking {
        val period = YearMonth.now(java.time.ZoneId.of("Europe/Moscow"))
        var requests = 0
        val mock = OkHttpClient.Builder().addInterceptor { chain ->
            requests++
            val score = 3 + requests
            val raw = """{"lessons":{"a":{"title":"Анатомия","items":{"${period.atDay(2)}":[{"marks":[{"mark_value_standard":$score}]}]}}}}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(raw.toResponseBody()).build()
        }
        val table = Timetable(LkoNetworkClient(false, mock))
        assertEquals(listOf("4"), table.gradeMonth(period, false).single().values)
        repeat(3) {
            assertEquals(listOf("4"), table.marks(period, false).values.single())
            assertEquals(listOf("4"), table.gradeMonth(period, false).single().values)
        }
        assertEquals(1, requests)
        assertEquals(listOf("5"), table.gradeMonth(period, true).single().values)
        assertEquals(listOf("5"), table.marks(period, false).values.single())
        assertEquals(2, requests)
        assertEquals(listOf("6"), table.marks(period, true).values.single())
        assertEquals(listOf("6"), table.gradeMonth(period, false).single().values)
        assertEquals(3, requests)
    }

    @Test fun semesterFiltersSplitAtFebruaryAndSeptember() {
        val now = YearMonth.of(2026, 12)
        fun term(n: Int) = ru.vrngmu.lko.ui.screens.journalPeriods(now, 2025, 2025, n)
        assertEquals(listOf(1, 12, 11, 10, 9), term(1).map { it.monthValue })
        assertEquals((8 downTo 2).toList(), term(2).map { it.monthValue })
        assertEquals(term(0), term(2) + term(1))
    }

    @Test fun allRealBreaksSurviveShortIntervalsButNotOverlapsOrHiddenClasses() {
        val template = LkoParser.parseScheduleEvents(JsonParser.parseString("[$event]")).single()
        val rows = listOf("08:00 - 09:00", "08:10 - 08:40", "09:05 - 10:00", "10:15 - 10:55",
            "10:55 - 11:10", "12:10 - 13:30").map { template.copy(time = it) }
        fun breaks(visible: List<ru.vrngmu.lko.data.model.ScheduleEntry>) =
            ru.vrngmu.lko.ui.screens.lessonBreaks(rows.reversed(), visible)
        assertEquals(mapOf(2 to 5, 3 to 15, 5 to 60), breaks(rows))
        assertTrue(breaks(listOf(rows.first(), rows.last())).isEmpty())
        assertEquals(mapOf(1 to 15), breaks(rows.subList(2, 4)))
    }

    @Test fun topicIdentifiersDoNotSplitOneLessonAndSemesterRatingIsNotAverage() {
        val raw = """{"lessons":{"a":{"title":"Анатомия","rating":93.40,"avg_mark":4.5,
            "items":{"2026-02-02":[
            {"id":"a","marks":[{"id":"a","mark_value_standard":5}]},
            {"id":"b","marks":[{"id":"b","mark_value_standard":5}]},
            {"id":"c","marks":[{"id":"c","mark_value_standard":8}]}]}}}}"""
        val names = mutableMapOf<JournalKey, com.google.gson.JsonObject>()
        val rows = journalRows(raw, names)
        val day = journalDays(month, rows, names).single()
        assertEquals("93,4", day.rating)
        assertEquals(listOf(0, 1, 2), day.groupFor(1))
        val data = JsonParser.parseString("""[
            {"id":"b","start_date":"2026-02-02T08:30:00","subject":"Вторая"},
            {"id":"a","start_date":"2026-02-02T08:30:00","subject":"Первая",
                "emp_last":"Петров","emp_first":"Иван","emp_middle":"Яковлевич"},
            {"id":"c","start_date":"2026-02-02T12:15:00","subject":"Третья"}]""").asJsonArray
        val scores = scoreDetails(names.values.single(), day.key.date, data)
        assertEquals("Петров Иван Яковлевич", scores.first().teacher)
        val resolved = day.copy(starts = scores.map { it.start })
        assertEquals(listOf("Первая", "Вторая"), resolved.groupFor(1).map { scores[it].topic })
        assertEquals(listOf(2), resolved.groupFor(2))
        names.values.single().addProperty("rating", 0)
        assertEquals("0", journalDays(month, rows, names).single().rating)
        names.values.single().remove("rating")
        assertEquals("", journalDays(month, rows, names).single().rating)
    }
}
