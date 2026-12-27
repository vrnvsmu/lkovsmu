package ru.vrngmu.lko

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import ru.vrngmu.lko.data.parser.OfflineHar

class OfflineHarTest {
    private fun read(path: String, text: String, status: Int = 200, host: String = "lko.vrngmu.ru"): List<String> {
        val record = """
            {"request":{"url":"http://$host/$path?secret=hidden","postData":{"text":"hidden"}},
             "response":{"status":$status,"content":{"text":${Gson().toJson(text)}}}}
        """
        val input = """{"log":{"entries":[$record,$record]}}"""
        return OfflineHar.read(input.reader()).values.flatten().map { it.toString() }
    }

    private val group = "livewire/message/schedule-group-main"
    private val events = """{"serverMemo":{"data":{"events":[
        {"discipline":"Физиология","group":"А","date":"01.01.2026","chat_link":"hidden"},
        {"discipline":"Биология","group":"Б","date":"31.12.2025"}
    ]}}}"""

    @Test fun monthlyEventsSortAcrossYearsAndIgnoreDuplicateResponses() {
        val rows = read(group, events)
        assertEquals(2, rows.size)
        assertTrue(rows.first().contains("Биология"))
        assertTrue(rows.last().contains("Физиология"))
        assertFalse(rows.any { it.contains("hidden") })
    }

    @Test fun unrelatedTrafficAndFailuresAreIgnored() {
        assertTrue(read(group, events, host = "example.org").isEmpty())
        assertTrue(read(group, events, status = 403).isEmpty())
        assertTrue(read("chats", events).isEmpty())
        assertTrue(read(group, "no data").isEmpty())
    }

    @Test fun distinctLessonsOnOneDayRemainSeparate() {
        val rows = read("journal/get", """{"lessons":{"x":{"title":"Анатомия",
          "items":{"2026-01-01":[{"marks":[]},{"marks":[]}]}}}}""")
        assertEquals(2, rows.size)
    }
}
