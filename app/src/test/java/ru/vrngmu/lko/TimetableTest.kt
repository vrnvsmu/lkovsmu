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
}
