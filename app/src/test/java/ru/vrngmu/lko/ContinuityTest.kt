package ru.vrngmu.lko

import com.google.gson.JsonObject
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import ru.vrngmu.lko.account.*
import ru.vrngmu.lko.data.api.*
import ru.vrngmu.lko.data.parser.journalRows
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicInteger

class ContinuityTest {
    private val login = """<form><input name="_token" value="new">
        <input name="login"><input type="password" name="password"></form>"""

    private fun client(answer: (Request) -> Pair<Int, String>) =
        LkoNetworkClient(false, OkHttpClient.Builder().addInterceptor { c ->
            val request = c.request()
            val (code, data) = answer(request)
            Response.Builder().request(request).code(code).protocol(Protocol.HTTP_1_1)
                .message("test").body(data.toResponseBody()).build()
        })

    @Test fun expiredSessionRenewsOnceForConcurrentReads() = runBlocking {
        val posts = AtomicInteger()
        val session = client {
            when {
                it.method == "POST" -> {
                    assertEquals("$PORTAL/login", it.url.toString())
                    posts.incrementAndGet()
                    200 to "welcome"
                }
                it.url.encodedPath == "/login" -> 200 to login
                posts.get() == 0 -> 200 to login
                else -> 200 to "profile"
            }
        }
        session.savedLogin = { "example" to "test" }
        val results = List(4) { async { session.fetchPage("user/profile").getOrThrow() } }.awaitAll()
        assertTrue(results.all { it == "profile" })
        assertEquals(1, posts.get())
    }

    @Test fun noConsentDoesNotSendCredentials() = runBlocking {
        val session = client {
            assertEquals("GET", it.method)
            401 to "no"
        }
        assertTrue(session.fetchPage("dashboard").exceptionOrNull() is SessionExpired)
    }

    @Test fun staleCsrfRefreshesWithoutLogin() = runBlocking {
        var attempts = 0
        val session = client {
            if (it.url.encodedPath == "/user/profile") {
                200 to """<meta name="csrf-token" content="fresh">"""
            } else {
                assertEquals("/journal/get", it.url.encodedPath)
                attempts++
                if (it.header("X-CSRF-TOKEN") == "fresh") 200 to "success" else 419 to "expired"
            }
        }
        session.savedLogin = { error("must not access password") }
        assertEquals("success", session.journal(YearMonth.now()))
        assertEquals(2, attempts)
    }

    @Test fun rejectedPasswordDoesNotLoop() = runBlocking {
        var posts = 0
        val session = client {
            if (it.method == "POST") posts++
            200 to login
        }
        session.savedLogin = { "example" to "wrong" }
        assertTrue(session.fetchPage("dashboard").exceptionOrNull() is SessionExpired)
        assertEquals(1, posts)
    }

    @Test fun transientFailureDoesNotTriggerLogin() = runBlocking {
        val session = client { 503 to "offline" }
        session.savedLogin = { error("must not access password") }
        assertTrue(session.fetchPage("dashboard").exceptionOrNull() is PortalStatus)
    }

    @Test fun restoredCookiesRespectSecureAndPath() {
        val first = LkoNetworkClient()
        val url = "$PORTAL/student/book".toHttpUrl()
        first.cookies.saveFromResponse(url, listOf(Cookie.parse(url, "sample=demo; Path=/student; Secure; HttpOnly")!!))
        val copy = LkoNetworkClient()
        copy.restoreCookies(first.cookies.snapshot())
        assertEquals("demo", copy.cookies.loadForRequest(url).single().value)
        assertTrue(copy.cookies.loadForRequest(PORTAL.toHttpUrl()).isEmpty())
        val insecure = LkoNetworkClient(true)
        insecure.restoreCookies(first.cookies.snapshot())
        assertTrue(insecure.cookies.loadForRequest("http://lko.vrngmu.ru/student/book".toHttpUrl()).isEmpty())
    }

    @Test fun firstSyncSilentThenOneAlertPerChange() {
        val state = JsonObject()
        fun sync(grade: String): List<String> {
            val rows = journalRows("""{"lessons":{"A":{"title":"Химия","items":{
                "2026-03-09":[{"marks":[{"mark_value_standard":"$grade"}]}]}}}}""")
            return recordChanges(state, "2026-03", journalLines(rows))
        }
        assertTrue(sync("4").isEmpty())
        assertTrue(sync("4").isEmpty())
        assertTrue(sync("5").single().contains("4 → 5"))
        assertTrue(sync("").isEmpty())
        assertTrue(sync("5").isEmpty())
        assertEquals(1, recordChanges(state, "2026-03", listOf(GradeLine("new", "Физика", "5"))).size)
    }
}
