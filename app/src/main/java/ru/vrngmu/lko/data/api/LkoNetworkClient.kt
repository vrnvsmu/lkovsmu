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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.util.concurrent.TimeUnit

internal const val PORTAL = "https://lko.vrngmu.ru"

internal fun HttpUrl.isPortal() = isHttps && host == "lko.vrngmu.ru" && port == 443

internal class SessionExpired : IOException("Сеанс истёк. Войдите снова.")

internal class SessionCookies : CookieJar {
    private val values = mutableListOf<Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!url.isPortal()) return
        for (cookie in cookies) {
            values.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
            if (cookie.expiresAt > System.currentTimeMillis()) values.add(cookie)
        }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        values.removeAll { it.expiresAt <= System.currentTimeMillis() }
        return if (url.isPortal()) values.filter { it.matches(url) }.sortedByDescending { it.path.length }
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

class LkoNetworkClient {

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(SessionCookies())
        .addNetworkInterceptor { chain ->
            if (!chain.request().url.isPortal()) throw IOException("Недопустимый адрес")
            chain.proceed(chain.request())
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()

    private val baseUrl = PORTAL
    @Volatile private var cachedCsrfToken: String? = null

    private fun execute(request: Request, authenticated: Boolean = true): String {
        if (!request.url.isPortal()) throw IOException("Недопустимый адрес")
        return client.newCall(request).execute().use { response ->
            if (authenticated && (response.code in listOf(401, 419) ||
                    response.request.url.encodedPath.trimEnd('/') == "/login")) throw SessionExpired()
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body?.string()?.takeIf { it.isNotBlank() } ?: throw IOException("Пустой ответ")
        }
    }

    suspend fun login(email: String, pass: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val url = "$baseUrl/login"
            val page = execute(Request.Builder().url(url).build(), authenticated = false)
            val token = Jsoup.parse(page).select("input[name=_token]").attr("value")
            if (token.isBlank()) throw IOException("Форма входа не найдена")
            val form = FormBody.Builder()
                .add("_token", token)
                .add("login", email.trim())
                .add("password", pass)
                .build()
            val request = Request.Builder().url(url).post(form)
                .header("Referer", url).header("Origin", baseUrl).build()
            val doc = Jsoup.parse(execute(request, authenticated = false))
            if (doc.selectFirst("input[type=password]") != null) {
                return@withContext Result.failure(IOException("Проверьте логин и пароль"))
            }
            cachedCsrfToken = doc.select("meta[name=csrf-token]").attr("content")
            Result.success(true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(IOException("Не удалось войти по HTTPS. Проверьте доступность кабинета ВГМУ.", e))
        }
    }

    suspend fun fetchPage(path: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val body = execute(Request.Builder().url("$baseUrl/$path").build())
            val doc = Jsoup.parse(body)
            if (doc.selectFirst("form[action$=/login] input[type=password]") != null) throw SessionExpired()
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
     * дочернего Livewire-компонента "schedule-group-grid" из его wire:initial-data.
     * Это ОБЯЗАТЕЛЬНЫЙ первый шаг перед любыми вызовами addWeek/minusWeek/set -
     * без свежего fingerprint/serverMemo сервер отклонит запрос (устаревший checksum).
     */
    suspend fun initScheduleGroupComponent(): Result<LivewireComponentState> =
        withContext(Dispatchers.IO) {
            try {
                val html = fetchPage("schedule/groups").getOrElse {
                    return@withContext Result.failure(it)
                }
                val doc: Document = Jsoup.parse(html)

                // Ищем div с wire:initial-data, где name == "schedule-group-grid".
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
                    if (name == "schedule-group-grid") {
                        target = json
                        break
                    }
                }

                val json = target
                    ?: return@withContext Result.failure(
                        IOException("Компонент schedule-group-grid не найден на странице")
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
        val id = state.serverMemo.get("htmlHash")?.asString ?: ""
        val update = JsonObject().apply {
            addProperty("type", "syncInput")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("name", "search")
                addProperty("value", query)
            })
        }
        return sendLivewireUpdate(state, update, "schedule-group-grid", "schedule/groups").map { it.first }
    }

    suspend fun setScheduleGroup(
        state: LivewireComponentState,
        groupName: String
    ): Result<LivewireComponentState> {
        val id = state.serverMemo.get("htmlHash")?.asString ?: ""
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "set")
                add("params", JsonArray().apply { add(groupName) })
            })
        }
        return sendLivewireUpdate(state, update, "schedule-group-grid", "schedule/groups").map { it.first }
    }

    suspend fun scheduleAddWeek(state: LivewireComponentState): Result<LivewireComponentState> {
        val id = state.serverMemo.get("htmlHash")?.asString ?: ""
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "addWeek")
                add("params", JsonArray())
            })
        }
        return sendLivewireUpdate(state, update, "schedule-group-grid", "schedule/groups").map { it.first }
    }

    suspend fun scheduleMinusWeek(state: LivewireComponentState): Result<LivewireComponentState> {
        val id = state.serverMemo.get("htmlHash")?.asString ?: ""
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "minusWeek")
                add("params", JsonArray())
            })
        }
        return sendLivewireUpdate(state, update, "schedule-group-grid", "schedule/groups").map { it.first }
    }
    // -------------------- Livewire: расписание преподавателя --------------------

    suspend fun initScheduleTeacherComponent(): Result<LivewireComponentState> =
        withContext(Dispatchers.IO) {
            try {
                val html = fetchPage("schedule/teachers/list").getOrElse {
                    fetchPage("schedule/teachers").getOrElse {
                        return@withContext Result.failure(it)
                    }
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
                    if (name == "schedule-teacher-grid") {
                        target = json
                        break
                    }
                }

                val json = target
                    ?: return@withContext Result.failure(
                        IOException("Компонент schedule-teacher-grid не найден на странице")
                    )

                val fingerprint = json.getAsJsonObject("fingerprint")
                val serverMemo = json.getAsJsonObject("serverMemo")
                Result.success(LivewireComponentState(fingerprint, serverMemo))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun searchScheduleTeacher(
        state: LivewireComponentState,
        query: String
    ): Result<LivewireComponentState> {
        val id = state.serverMemo.get("htmlHash")?.asString ?: ""
        val update = JsonObject().apply {
            addProperty("type", "syncInput")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("name", "search")
                addProperty("value", query)
            })
        }
        return sendLivewireUpdate(state, update, "schedule-teacher-grid", "schedule/teachers").map { it.first }
    }

    suspend fun setScheduleTeacher(
        state: LivewireComponentState,
        teacherId: String
    ): Result<LivewireComponentState> {
        val id = state.serverMemo.get("htmlHash")?.asString ?: ""
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "set")
                add("params", JsonArray().apply { add(teacherId) })
            })
        }
        return sendLivewireUpdate(state, update, "schedule-teacher-grid", "schedule/teachers").map { it.first }
    }

    suspend fun teacherAddWeek(state: LivewireComponentState): Result<LivewireComponentState> {
        val id = state.serverMemo.get("htmlHash")?.asString ?: ""
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "addWeek")
                add("params", JsonArray())
            })
        }
        return sendLivewireUpdate(state, update, "schedule-teacher-grid", "schedule/teachers").map { it.first }
    }

    suspend fun teacherMinusWeek(state: LivewireComponentState): Result<LivewireComponentState> {
        val id = state.serverMemo.get("htmlHash")?.asString ?: ""
        val update = JsonObject().apply {
            addProperty("type", "callMethod")
            add("payload", JsonObject().apply {
                addProperty("id", id)
                addProperty("method", "minusWeek")
                add("params", JsonArray())
            })
        }
        return sendLivewireUpdate(state, update, "schedule-teacher-grid", "schedule/teachers").map { it.first }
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
