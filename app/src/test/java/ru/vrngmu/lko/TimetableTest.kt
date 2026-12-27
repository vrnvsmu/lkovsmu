package ru.vrngmu.lko

import com.google.gson.JsonParser
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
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

    private fun table(teacher: Boolean, updates: List<Pair<String, String>>): Timetable {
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
        return Timetable(LkoNetworkClient(false, mock))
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
        assertEquals(mapOf(item to ResultMark("5", false)), matchMarks(lessons, rows))
        assertEquals(ResultMark("5", true), matchMarks(lessons + item.copy(time = "12:00"), rows)[item])
    }

    @Test fun notificationMenuExcludesSettings() {
        val html = """<div wire:initial-data='{"name":"user-notifications-menu"}'>
            <div class="overflow-y-auto"><div>Перенос пары</div></div><a>Настройки</a></div>"""
        assertEquals(listOf("Перенос пары"), portalNotices(html))
        assertNull(portalNotices("<html></html>"))
    }
}
