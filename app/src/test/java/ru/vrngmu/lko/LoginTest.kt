package ru.vrngmu.lko

import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import ru.vrngmu.lko.data.api.*

class LoginTest {
    private val page = """<form method="post"><input name="_token" value="sample">
        <input name="login"><input name="password" type="password"></form>"""

    private fun simulated(http: Boolean, answer: (Request) -> Pair<Int, String>) =
        LkoNetworkClient(http, OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val (code, html) = answer(request)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("test").body(html.toResponseBody()).build()
        })

    @Test fun failedHttpsNeverRetriesOverHttp() = runBlocking {
        val calls = mutableListOf<String>()
        val client = simulated(false) {
            calls.add(it.method + " " + it.url)
            503 to "private error"
        }
        val error = client.checkLoginPage().orEmpty()
        assertTrue(error.contains("503"))
        assertFalse(error.contains("private error"))
        assertEquals(listOf("GET https://lko.vrngmu.ru/login"), calls)
    }

    @Test fun manualSessionUsesOnlyPortalAndMatchingCookies() {
        val url = "http://lko.vrngmu.ru/login".toHttpUrl()
        assertTrue(url.isPortal(true))
        assertFalse("http://x.lko.vrngmu.ru".toHttpUrl().isPortal(true))
        assertFalse("http://lko.vrngmu.ru:8080".toHttpUrl().isPortal(true))
        val jar = SessionCookies(true)
        jar.saveFromResponse(url, listOf(Cookie.parse(url, "test=value; Path=/")!!))
        assertEquals(1, jar.loadForRequest(url).size)
        assertTrue(jar.loadForRequest(PORTAL.toHttpUrl()).isEmpty())
    }

    @Test fun checkAndLoginUseSeparateRequestsWithExpectedFields() = runBlocking {
        for (http in listOf(false, true)) {
            val calls = mutableListOf<String>()
            val client = simulated(http) {
                assertTrue(it.url.isPortal(http))
                calls.add(it.method)
                if (it.method == "POST") {
                    val form = it.body as FormBody
                    assertEquals(listOf("_token", "login", "password"), (0 until form.size).map(form::name))
                    assertEquals("sample", form.value(0))
                    200 to "<html>Dashboard</html>"
                } else 200 to page
            }
            assertNull(client.checkLoginPage())
            assertTrue(client.login("test@example.invalid", "placeholder").isSuccess)
            assertEquals(listOf("GET", "GET", "POST"), calls)
        }
    }

    @Test fun wrongPageNeverReceivesCredentials() = runBlocking {
        val client = simulated(true) {
            assertEquals("GET", it.method)
            200 to "<input name='_token' value='unrelated'>"
        }
        assertTrue(client.login("test@example.invalid", "placeholder").isFailure)
    }

    @Test fun portalSelectionPrefersHttpsAndNeverPostsDuringProbe() = runBlocking {
        val calls = mutableListOf<Boolean>()
        val chosen = choosePortal { http ->
            simulated(http) {
                assertEquals("GET", it.method)
                calls.add(http)
                200 to page
            }
        }
        assertEquals(false, chosen?.http)
        assertEquals(listOf(false), calls)
    }

    @Test fun httpIsOfferedOnlyWithAValidFormAndNoPasswordIsSent() = runBlocking {
        for (valid in listOf(true, false)) {
            val chosen = choosePortal { http ->
                simulated(http) {
                    assertEquals("GET", it.method)
                    if (http && valid) 200 to page else 503 to "offline"
                }
            }
            if (valid) assertEquals(true, chosen?.http) else assertNull(chosen)
        }
    }
}
