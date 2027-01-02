package ru.vrngmu.lko.data.api

import kotlinx.coroutines.CancellationException
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.util.concurrent.TimeUnit

internal const val PORTAL = "https://lko.vrngmu.ru"

internal fun HttpUrl.isPortal(http: Boolean = false): Boolean =
    host == "lko.vrngmu.ru" && username.isEmpty() && password.isEmpty() &&
        if (http) !isHttps && port == 80 else isHttps && port == 443

internal class SessionExpired : IOException("Сеанс истёк. Войдите снова.")

internal class SessionCookies(private val http: Boolean = false) : CookieJar {
    private val values = mutableListOf<Cookie>()
    @Volatile var changed: ((List<String>) -> Unit)? = null

    @Synchronized fun snapshot() = values.filter { it.expiresAt > System.currentTimeMillis() }.map { it.toString() }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!url.isPortal(http)) return
        val before = snapshot()
        for (cookie in cookies) {
            values.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
            if (cookie.expiresAt > System.currentTimeMillis()) values.add(cookie)
        }
        val after = snapshot()
        if (after != before) changed?.invoke(after)
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        values.removeAll { it.expiresAt <= System.currentTimeMillis() }
        return if (url.isPortal(http)) values.filter { it.matches(url) }.sortedByDescending { it.path.length }
        else emptyList()
    }
}

/**
 * Состояние одного "живого" Livewire-компонента: fingerprint + serverMemo.
 * Оба поля нужно сохранять между запросами и подставлять в следующий -
 * иначе сервер откажет по checksum.
 */
data class LivewireComponentState(
    val fingerprint: JsonObject,
    val serverMemo: JsonObject
)

class LkoNetworkClient internal constructor(val http: Boolean, builder: OkHttpClient.Builder) {
    constructor(http: Boolean = false) : this(http, OkHttpClient.Builder())


    internal val cookies = SessionCookies(http)
    @Volatile internal var savedLogin: (() -> Pair<String, String>?)? = null
    private val renewalLock = Any()
    @Volatile private var generation = 0

    internal fun restoreCookies(lines: List<String>) {
        val url = baseUrl.toHttpUrl()
        cookies.saveFromResponse(url, lines.mapNotNull { Cookie.parse(url, it) })
    }

    val client: OkHttpClient = builder
        .cookieJar(cookies)
        .addInterceptor { chain ->
            if (!chain.request().url.isPortal(http)) throw IOException("Недопустимый адрес")
            chain.proceed(chain.request())
        }
        .addNetworkInterceptor { chain ->
            if (!chain.request().url.isPortal(http)) throw IOException("Недопустимый адрес")
            chain.proceed(chain.request())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    private val baseUrl = if (http) "http://lko.vrngmu.ru" else PORTAL
    @Volatile private var cachedCsrfToken: String? = null

    private fun execute(request: Request, authenticated: Boolean = true): String {
        if (!authenticated) return send(request, false)
        val seen = generation
        try {
            return send(request, true)
        } catch (expired: SessionExpired) {
            synchronized(renewalLock) {
                if (seen == generation) {
                    // A stale CSRF token alone does not require submitting a password.
                    val profile = try {
                        send(Request.Builder().url("$baseUrl/user/profile").build(), true)
                    } catch (_: SessionExpired) { null }
                    if (profile != null) {
                        cachedCsrfToken = Jsoup.parse(profile).select("meta[name=csrf-token]").attr("content")
                    } else {
                        val (email, password) = savedLogin?.invoke() ?: throw expired
                        if (!signIn(email, password)) throw expired
                    }
                    generation++
                }
            }
            // Only read operations use this helper. Never loop on a rejected retry.
            val retry = if (request.header("X-CSRF-TOKEN") == null) request else
                request.newBuilder().header("X-CSRF-TOKEN", cachedCsrfToken.orEmpty()).build()
            return try { send(retry, true) } catch (_: SessionExpired) {
                throw IOException("Не удалось обновить страницу")
            }
        }
    }

    private fun send(request: Request, authenticated: Boolean): String {
        if (!request.url.isPortal(http)) throw IOException("Недопустимый адрес")
        return client.newCall(request).execute().use { response ->
            if (authenticated && (response.code in listOf(401, 419) ||
                    response.request.url.encodedPath.trimEnd('/') == "/login")) throw SessionExpired()
            if (!response.isSuccessful) throw PortalStatus(response.code)
            val text = response.body?.string()?.takeIf { it.isNotBlank() } ?: throw IOException("Пустой ответ")
            if (authenticated && text.contains("password", true) && text.trimStart().startsWith("<") &&
                Jsoup.parse(text).selectFirst("form:has(input[name=password]):has(input[name=login])") != null) {
                throw SessionExpired()
            }
            text
        }
    }

    private fun getLoginToken(): String {
        val request = Request.Builder().url("$baseUrl/login").build()
        return loginToken(execute(request, authenticated = false))
    }

    suspend fun checkLoginPage(): String? = withContext(Dispatchers.IO) {
        try {
            getLoginToken()
            null
        } catch (e: IOException) {
            e.loginMessage() + " Пароль не отправлялся."
        }
    }

    private fun signIn(email: String, pass: String): Boolean {
        val url = "$baseUrl/login"
        val token = getLoginToken()
        val form = FormBody.Builder().add("_token", token).add("login", email.trim()).add("password", pass).build()
        val request = Request.Builder().url(url).post(form)
            .header("Referer", url).header("Origin", baseUrl).build()
        val doc = try {
            Jsoup.parse(execute(request, authenticated = false))
        } catch (e: PortalStatus) {
            if (e.status == 401 || e.status == 422) return false
            throw e
        }
        if (doc.selectFirst("input[type=password]") != null) return false
        cachedCsrfToken = doc.select("meta[name=csrf-token]").attr("content")
        return true
    }

    suspend fun login(email: String, pass: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            if (signIn(email, pass)) Result.success(true)
            else Result.failure(IOException("Проверьте логин и пароль"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(IOException(e.loginMessage(), e))
        }
    }

    suspend fun fetchPage(path: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val body = execute(Request.Builder().url("$baseUrl/$path").build())
            val doc = Jsoup.parse(body)
            val token = doc.select("meta[name=csrf-token]").attr("content")
            if (token.isNotBlank()) cachedCsrfToken = token
            Result.success(body)
        } catch (e: IOException) {
            Result.failure(e)
        }
    }

    // -------------------- Livewire State Merging --------------------

    /**
     * Корректно объединяет новое (частичное) состояние `newMemo` из ответа сервера
     * с базовым состоянием `oldMemo`.
     */
    fun mergeServerMemo(oldMemo: JsonObject, newMemo: JsonObject): JsonObject {
        val merged = oldMemo.deepCopy()

        for ((key, value) in newMemo.entrySet()) {
            if (key != "data") {
                merged.add(key, value.deepCopy())
            }
        }

        val oldData = merged.getAsJsonObject("data") ?: JsonObject()
        val newData = newMemo.getAsJsonObject("data")
        if (newData != null) {
            for ((key, value) in newData.entrySet()) {
                oldData.add(key, value.deepCopy())
            }
        }
        merged.add("data", oldData)

        return merged
    }


    // -------------------- Livewire: расписание группы --------------------

    /**
     * Загружает страницу /schedule/groups и вытаскивает fingerprint+serverMemo
     * дочернего Livewire-компонента "schedule-group-main" из его wire:initial-data.
     * Это ОБЯЗАТЕЛЬНЫЙ первый шаг перед любыми вызовами addMonth/minusMonth/set -
     * без свежего fingerprint/serverMemo сервер отклонит запрос (устаревший checksum).
     */
    suspend fun initScheduleGroupComponent(): Result<LivewireComponentState> =
        withContext(Dispatchers.IO) {
            try {
                val html = fetchPage("schedule/groups/list").getOrElse {
                    return@withContext Result.failure(it)
                }
                val doc: Document = Jsoup.parse(html)

                // Ищем div с wire:initial-data, где name == "schedule-group-main".
                val candidates = doc.select("div[wire:initial-data]")
                var target: JsonObject? = null
                for (el in candidates) {
                    val raw = el.attr("wire:initial-data")
                    val json = try {
                        JsonParser.parseString(raw).asJsonObject
                    } catch (e: Exception) {
                        continue
                    }
                    val name = json.getAsJsonObject("fingerprint")
                        ?.get("name")?.asString
                    if (name == "schedule-group-main") {
                        target = json
                        break
                    }
                }

                val json = target
                    ?: return@withContext Result.failure(
                        IOException("Компонент schedule-group-main не найден на странице")
                    )

                val fingerprint = json.getAsJsonObject("fingerprint")
                val serverMemo = json.getAsJsonObject("serverMemo")
                Result.success(LivewireComponentState(fingerprint, serverMemo))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Отправляет один Livewire-запрос компоненту [componentName].
     */
    private suspend fun sendLivewireUpdate(
        state: LivewireComponentState,
        update: JsonObject,
        componentName: String,
        refererPath: String
    ): Result<Pair<LivewireComponentState, JsonObject>> = withContext(Dispatchers.IO) {
        try {
            val updates = JsonArray().apply { add(update) }
            val payload = JsonObject().apply {
                add("fingerprint", state.fingerprint)
                add("serverMemo", state.serverMemo)
                add("updates", updates)
            }

            val requestUrl = "$baseUrl/livewire/message/$componentName"
            val refererUrl = "$baseUrl/$refererPath"

            val jsonMediaType = "application/json".toMediaType()
            val request = Request.Builder()
                .url(requestUrl)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .header("X-CSRF-TOKEN", cachedCsrfToken ?: "")
                .header("X-Livewire", "true")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", refererUrl)
                .header("Origin", baseUrl)
                .header("Accept", "application/json")
                .build()

            val bodyStr = execute(request)
            val json = JsonParser.parseString(bodyStr).asJsonObject
            val newServerMemo = json.getAsJsonObject("serverMemo")
                ?: return@withContext Result.failure(IOException("Ответ $componentName без serverMemo"))
            val effects = json.getAsJsonObject("effects") ?: JsonObject()

            val mergedServerMemo = mergeServerMemo(state.serverMemo, newServerMemo)
            val newState = LivewireComponentState(state.fingerprint, mergedServerMemo)

            Result.success(newState to effects)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun searchScheduleGroup(
        state: LivewireComponentState,
        query: String
    ): Result<LivewireComponentState> {
        val id = java.util.UUID.randomUUID().toString().take(4)
        val update = JsonObject().apply {
            addProperty("type", "syncInput")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("name", "search")
                addProperty("value", query)
            })
        }
        return sendLivewireUpdate(state, update, "schedule-group-main", "schedule/groups/list").map { it.first }
    }

    suspend fun setScheduleGroup(
        state: LivewireComponentState,
        groupName: String
    ): Result<LivewireComponentState> {
        val id = java.util.UUID.randomUUID().toString().take(4)
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "set")
                add("params", JsonArray().apply { add(groupName) })
            })
        }
        return sendLivewireUpdate(state, update, "schedule-group-main", "schedule/groups/list").map { it.first }
    }

    suspend fun scheduleAddMonth(state: LivewireComponentState): Result<LivewireComponentState> {
        val id = java.util.UUID.randomUUID().toString().take(4)
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "addMonth")
                add("params", JsonArray())
            })
        }
        return sendLivewireUpdate(state, update, "schedule-group-main", "schedule/groups/list").map { it.first }
    }

    suspend fun scheduleMinusMonth(state: LivewireComponentState): Result<LivewireComponentState> {
        val id = java.util.UUID.randomUUID().toString().take(4)
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "minusMonth")
                add("params", JsonArray())
            })
        }
        return sendLivewireUpdate(state, update, "schedule-group-main", "schedule/groups/list").map { it.first }
    }
    // -------------------- Livewire: расписание преподавателя --------------------

    suspend fun initScheduleTeacherComponent(): Result<LivewireComponentState> =
        withContext(Dispatchers.IO) {
            try {
                val html = fetchPage("schedule/teachers/list").getOrElse {
                    return@withContext Result.failure(it)
                }
                val doc: Document = Jsoup.parse(html)

                val candidates = doc.select("div[wire:initial-data]")
                var target: JsonObject? = null
                for (el in candidates) {
                    val raw = el.attr("wire:initial-data")
                    val json = try {
                        JsonParser.parseString(raw).asJsonObject
                    } catch (e: Exception) {
                        continue
                    }
                    val name = json.getAsJsonObject("fingerprint")
                        ?.get("name")?.asString
                    if (name == "schedule-teacher-main") {
                        target = json
                        break
                    }
                }

                val json = target
                    ?: return@withContext Result.failure(
                        IOException("Компонент schedule-teacher-main не найден на странице")
                    )

                val fingerprint = json.getAsJsonObject("fingerprint")
                val serverMemo = json.getAsJsonObject("serverMemo")
                Result.success(LivewireComponentState(fingerprint, serverMemo))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun resetTeacher(state: LivewireComponentState): LivewireComponentState {
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", java.util.UUID.randomUUID().toString().take(4))
                addProperty("method", "resetSearch")
                add("params", JsonArray())
            })
        }
        return sendLivewireUpdate(state, update, "schedule-teacher-main", "schedule/teachers/list").getOrThrow().first
    }

    internal suspend fun lessonDetails(subject: JsonObject, date: java.time.LocalDate): JsonArray =
        withContext(Dispatchers.IO) {
            val page = Jsoup.parse(fetchPage("journal").getOrThrow())
            val component = page.select("[wire:initial-data]").asSequence()
                .map { it.attr("wire:initial-data") }.filter { it.contains("journal-grid") }
                .map { JsonParser.parseString(it).asJsonObject }
                .first { it.getAsJsonObject("fingerprint")?.get("name")?.asString == "journal-grid" }
            val state = LivewireComponentState(component.getAsJsonObject("fingerprint"), component.getAsJsonObject("serverMemo"))
            val update = JsonObject().apply {
                addProperty("type", "callMethod")
                add("payload", JsonObject().apply {
                    addProperty("id", java.util.UUID.randomUUID().toString().take(4))
                    addProperty("method", "showDayLessons")
                    add("params", JsonArray().apply { add(subject); add(date.toString()) })
                })
            }
            sendLivewireUpdate(state, update, "journal-grid", "journal").getOrThrow().first
                .serverMemo.getAsJsonObject("data").getAsJsonArray("itemElement")
        }

    suspend fun journal(month: java.time.YearMonth): String = journalRequest(month.atDay(1), false)

    internal suspend fun journalWeek(date: java.time.LocalDate): String = journalRequest(date, true)

    private suspend fun journalRequest(date: java.time.LocalDate, weekly: Boolean): String = withContext(Dispatchers.IO) {
        val today = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Moscow"))
        val monday = today.with(java.time.DayOfWeek.MONDAY)
        // The portal evaluates the unquoted yyyy-MM-dd literals as subtraction.
        fun period(date: java.time.LocalDate) = date.year - date.monthValue - date.dayOfMonth
        val payload = JsonObject().apply {
            addProperty("startPeriod", period(monday))
            addProperty("endPeriod", period(monday.plusDays(6)))
            addProperty("numPeriod", if (weekly)
                monday.until(date.with(java.time.DayOfWeek.MONDAY), java.time.temporal.ChronoUnit.WEEKS)
                else java.time.YearMonth.from(today).until(java.time.YearMonth.from(date), java.time.temporal.ChronoUnit.MONTHS))
            addProperty("interval", if (weekly) "week" else "month")
            addProperty("col", 7)
            addProperty("search", "")
            for (key in listOf("lectures", "seminars", "practices", "laboratories")) addProperty(key, false)
        }
        execute(Request.Builder().url("$baseUrl/journal/get")
            .header("X-CSRF-TOKEN", cachedCsrfToken.orEmpty())
            .header("Origin", baseUrl).header("Referer", "$baseUrl/journal")
            .post(payload.toString().toRequestBody("application/json".toMediaType())).build())
    }

    suspend fun searchScheduleTeacher(
        state: LivewireComponentState,
        query: String
    ): Result<LivewireComponentState> {
        val id = java.util.UUID.randomUUID().toString().take(4)
        val update = JsonObject().apply {
            addProperty("type", "syncInput")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("name", "search")
                addProperty("value", query)
            })
        }
        return sendLivewireUpdate(state, update, "schedule-teacher-main", "schedule/teachers/list").map { it.first }
    }

    suspend fun setScheduleTeacher(
        state: LivewireComponentState,
        teacherId: String
    ): Result<LivewireComponentState> {
        val id = java.util.UUID.randomUUID().toString().take(4)
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "set")
                add("params", JsonArray().apply { add(teacherId) })
            })
        }
        return sendLivewireUpdate(state, update, "schedule-teacher-main", "schedule/teachers/list").map { it.first }
    }

    suspend fun teacherAddMonth(state: LivewireComponentState): Result<LivewireComponentState> {
        val id = java.util.UUID.randomUUID().toString().take(4)
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "addMonth")
                add("params", JsonArray())
            })
        }
        return sendLivewireUpdate(state, update, "schedule-teacher-main", "schedule/teachers/list").map { it.first }
    }

    suspend fun teacherMinusMonth(state: LivewireComponentState): Result<LivewireComponentState> {
        val id = java.util.UUID.randomUUID().toString().take(4)
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "minusMonth")
                add("params", JsonArray())
            })
        }
        return sendLivewireUpdate(state, update, "schedule-teacher-main", "schedule/teachers/list").map { it.first }
    }

    fun extractTeachersListJson(state: LivewireComponentState): JsonElement? {
        return state.serverMemo.getAsJsonObject("data")?.get("teachersList")
    }

    fun extractGroupListJson(state: LivewireComponentState): JsonElement? {
        return state.serverMemo.getAsJsonObject("data")?.get("groupList")
    }


    /**
     * Извлекает "сырой" JSON events из текущего состояния (serverMemo.data.events),
     * готовый для передачи в LkoParser.parseScheduleEvents().
     */
    fun extractEventsJson(state: LivewireComponentState): JsonElement? {
        return state.serverMemo.getAsJsonObject("data")?.get("events")
    }

    private fun <T, R> Result<T>.map(transform: (T) -> R): Result<R> =
        this.fold({ Result.success(transform(it)) }, { Result.failure(it) })
}
