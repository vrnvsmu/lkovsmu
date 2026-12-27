package ru.vrngmu.lko

import com.google.gson.JsonParser
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test
import ru.vrngmu.lko.data.api.*
import ru.vrngmu.lko.data.parser.LkoParser

class PortalTest {
    @Test fun onlyPortalHttpsIsAllowed() {
        assertTrue(PORTAL.toHttpUrl().isPortal())
        assertFalse("http://lko.vrngmu.ru".toHttpUrl().isPortal())
        assertFalse("$PORTAL.example.org".toHttpUrl().isPortal())
        assertFalse("$PORTAL:8443".toHttpUrl().isPortal())
    }

    @Test fun cookiesSurvivePartialUpdatesAndRespectPathAndExpiry() {
        val jar = SessionCookies()
        val url = "$PORTAL/dashboard".toHttpUrl()
        fun store(value: String) = jar.saveFromResponse(url, listOf(Cookie.parse(url, value)!!))
        store("session=abc; Path=/")
        store("token=xyz; Path=/student")
        assertEquals(listOf("abc"), jar.loadForRequest(url).map { it.value })
        assertEquals(2, jar.loadForRequest("$PORTAL/student/book".toHttpUrl()).size)
        store("session=; Path=/; Max-Age=0")
        assertTrue(jar.loadForRequest(url).isEmpty())
    }

    @Test fun ordersKeepDateAndNumberSeparate() {
        val order = LkoParser.parseOrders("""
            <table><tr><td>12.01.2025</td><td>42</td><td>Приказ</td></tr></table>
        """).single()
        assertEquals("12.01.2025", order.date)
        assertEquals("42", order.number)
    }

    @Test fun emptyPagesNeverInventStudentOrServices() {
        assertTrue(LkoParser.parseUserProfile("<html></html>").group.isEmpty())
        assertTrue(LkoParser.parseServices("<div class=text-indigo-900>Меню</div>").isEmpty())
    }

    @Test fun servicesUseActualTitles() {
        val service = LkoParser.parseServices("""
            <div class="py-5 border-b" x-data="{}">
              <div class="cursor-pointer"><div class="font-semibold">Справка</div></div>
              <div>Отв. подразделение: Деканат</div>
            </div>
        """).single()
        assertEquals("Деканат", service.title)
        assertEquals("Справка", service.items.single().title)
    }

    @Test fun scheduleAllowsMissingRoom() {
        val events = JsonParser.parseString("""
            {"Пн":[[{"discipline":"Анатомия","date":"01.09.2025","classroom":null}]]}
        """)
        assertEquals("Анатомия", LkoParser.parseScheduleEvents(events).single().discipline)
    }

    @Test fun gradeInSecondCourseUsesAbsoluteSemester() {
        val semester = LkoParser.parseGrades("""
            <div x-show="2-course"><div x-data="open">
            <div class="cursor-pointer">1 семестр</div>
            <table><tr><td>Анатомия</td><td>Экзамен</td><td>100</td><td>3</td>
              <td>01.02.2025</td><td>Хорошо</td></tr></table></div></div>
        """).single()
        assertEquals(3, semester.semesterNum)
        assertEquals("Хорошо", semester.grades.single().gradeValue)
    }

    @Test fun livewireUpdatePreservesUnchangedFields() {
        val old = JsonParser.parseString("""{"data":{"group":"A","week":1},"checksum":"one"}""").asJsonObject
        val update = JsonParser.parseString("""{"data":{"week":2},"checksum":"two"}""").asJsonObject
        val merged = LkoNetworkClient().mergeServerMemo(old, update)
        assertEquals("A", merged.getAsJsonObject("data")["group"].asString)
        assertEquals(2, merged.getAsJsonObject("data")["week"].asInt)
        assertEquals("two", merged["checksum"].asString)
        assertEquals(1, old.getAsJsonObject("data")["week"].asInt)
    }
}
