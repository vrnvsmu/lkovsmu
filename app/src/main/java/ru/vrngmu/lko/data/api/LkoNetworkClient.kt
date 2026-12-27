package ru.vrngmu.lko.data.api

import android.util.Log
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

private const val TAG = "LkoNetworkClient"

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

    private val cookieStore = mutableMapOf<String, List<Cookie>>()

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            cookieStore[url.host] = cookies
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            return cookieStore[url.host] ?: emptyList()
        }
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val baseUrl = "http://lko.vrngmu.ru"
    private var cachedCsrfToken: String? = null

    // -------------------- Логин --------------------

    suspend fun login(email: String, pass: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "login start for: $email")
            val getRequest = Request.Builder()
                .url("$baseUrl/login")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .build()

            val getResponse = client.newCall(getRequest).execute()
            val getBody = getResponse.body?.string() ?: ""

            val doc = Jsoup.parse(getBody)
            val token = doc.select("input[name=_token]").first()?.attr("value")
                ?: return@withContext Result.failure(IOException("Не удалось получить CSRF токен"))

            cachedCsrfToken = doc.select("meta[name=csrf-token]").attr("content").ifEmpty { token }

            val formBody = FormBody.Builder()
                .add("_token", token)
                .add("login", email)
                .add("password", pass)
                .add("remember", "on")
                .build()

            val postRequest = Request.Builder()
                .url("$baseUrl/login")
                .post(formBody)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .header("Referer", "$baseUrl/login")
                .header("Origin", baseUrl)
                .build()

            val postResponse = client.newCall(postRequest).execute()
            val postBody = postResponse.body?.string() ?: ""

            if (postBody.contains("Вход в систему") && postResponse.request.url.toString().endsWith("/login")) {
                Log.e(TAG, "login failed: invalid credentials")
                return@withContext Result.failure(IOException("Неверный логин или пароль"))
            }

            val postDoc = Jsoup.parse(postBody)
            val metaToken = postDoc.select("meta[name=csrf-token]").attr("content")
            if (metaToken.isNotEmpty()) {
                cachedCsrfToken = metaToken
            }

            Log.d(TAG, "login success")
            Result.success(true)
        } catch (e: Exception) {
            Log.e(TAG, "login exception: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun fetchPage(path: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val url = if (path.startsWith("http")) path else "$baseUrl/$path"
            Log.d(TAG, "fetchPage GET $url")
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: ""

            val doc = Jsoup.parse(body)
            val metaToken = doc.select("meta[name=csrf-token]").attr("content")
            if (metaToken.isNotEmpty()) {
                cachedCsrfToken = metaToken
            }

            Log.d(TAG, "fetchPage GET $url -> HTTP ${response.code}")
            Result.success(body)
        } catch (e: Exception) {
            Log.e(TAG, "fetchPage error ($path): ${e.message}", e)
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
                if (cachedCsrfToken.isNullOrEmpty()) {
                    fetchPage("schedule/groups")
                }
                val html = fetchPage("schedule/groups").getOrElse {
                    return@withContext Result.failure(it)
                }
                val doc: Document = Jsoup.parse(html)

                // Ищем div с wire:initial-data, где name == "schedule-group-grid".
                val candidates = doc.select("div[wire\\:initial-data]")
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

            val reqChecksum = state.serverMemo.get("checksum")?.asString ?: ""
            Log.d(TAG, "Livewire POST $componentName [checksum: ${reqChecksum.take(8)}...]")

            val response = client.newCall(request).execute()
            val bodyStr = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                Log.e(TAG, "Livewire request $componentName failed HTTP ${response.code}: $bodyStr")
                return@withContext Result.failure(
                    IOException("Livewire-запрос $componentName вернул ${response.code}: $bodyStr")
                )
            }

            val json = JsonParser.parseString(bodyStr).asJsonObject
            val newServerMemo = json.getAsJsonObject("serverMemo")
                ?: return@withContext Result.failure(IOException("Ответ $componentName без serverMemo"))
            val effects = json.getAsJsonObject("effects") ?: JsonObject()

            val mergedServerMemo = mergeServerMemo(state.serverMemo, newServerMemo)
            val newState = LivewireComponentState(state.fingerprint, mergedServerMemo)

            val newChecksum = mergedServerMemo.get("checksum")?.asString ?: ""
            val eventsCount = mergedServerMemo.getAsJsonObject("data")
                ?.getAsJsonObject("events")?.size() ?: 0

            Log.d(TAG, "Livewire $componentName success! New checksum: ${newChecksum.take(8)}..., events count: $eventsCount")

            Result.success(newState to effects)
        } catch (e: Exception) {
            Log.e(TAG, "Livewire error $componentName: ${e.message}", e)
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

                val candidates = doc.select("div[wire\\:initial-data]")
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
                Log.d(TAG, "Initialized schedule-teacher-grid component successfully")
                Result.success(LivewireComponentState(fingerprint, serverMemo))
            } catch (e: Exception) {
                Log.e(TAG, "initScheduleTeacherComponent exception: ${e.message}", e)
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
