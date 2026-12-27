package ru.vrngmu.lko.account

import android.app.NotificationManager
import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.vrngmu.lko.data.api.*
import ru.vrngmu.lko.data.parser.LkoParser
import ru.vrngmu.lko.data.parser.journalRows
import java.time.*
import java.time.format.DateTimeFormatter

/** One portal client for both the UI and JobScheduler, scoped to a single login. */
internal class Accounts private constructor(private val context: Context) {
    companion object {
        @Volatile private var instance: Accounts? = null
        fun get(context: Context): Accounts = instance ?: synchronized(this) {
            instance ?: Accounts(context.applicationContext).also { instance = it }
        }
    }

    private val vault = Vault(context)
    private var active: LkoNetworkClient? = null
    private val polling = Mutex()
    val remembered = MutableStateFlow(false)
    val enabled = MutableStateFlow(false)
    val status = MutableStateFlow("")
    val history = MutableStateFlow<List<String>>(emptyList())
    val unread = MutableStateFlow(false)
    private val zone = ZoneId.of("Europe/Moscow")

    private fun read(key: String) = vault.read(key)?.let { JsonParser.parseString(it).asJsonObject }

    @Synchronized private fun credentials(session: LkoNetworkClient): Pair<String, String>? {
        if (active !== session) return null
        val data = read("login") ?: return null
        return data["email"].asString to data["password"].asString
    }

    @Synchronized private fun saveCookies(session: LkoNetworkClient, cookies: List<String>) {
        if (active !== session) return
        try {
            vault.write("cookies", JsonArray().apply { cookies.forEach { add(it) } }.toString())
        } catch (_: Exception) {
            status.value = "Не удалось обновить сохранённый сеанс"
        }
    }

    private fun attach(session: LkoNetworkClient) {
        active = session
        session.savedLogin = { credentials(session) }
        session.cookies.changed = { saveCookies(session, it) }
        remembered.value = true
    }

    @Synchronized fun restore(): LkoNetworkClient? {
        active?.let { return it }
        val account = read("login") ?: return null
        val session = LkoNetworkClient(account["http"].asBoolean)
        vault.read("cookies")?.let { raw ->
            session.restoreCookies(JsonParser.parseString(raw).asJsonArray.map { it.asString })
        }
        val state = read("marks")
        history.value = state?.getAsJsonArray("history")?.map { it.asString }.orEmpty()
        unread.value = state?.get("unread")?.asBoolean ?: false
        enabled.value = account["alerts"].asBoolean
        attach(session)
        return session
    }

    fun save(session: LkoNetworkClient, email: String, password: String, alerts: Boolean) {
        val cookies = session.cookies.snapshot()
        synchronized(this) {
            clear()
            val login = JsonObject().apply {
                addProperty("email", email)
                addProperty("password", password)
                addProperty("http", session.http)
                addProperty("alerts", alerts)
            }
            vault.write("login", login.toString())
            attach(session)
            saveCookies(session, cookies)
            enabled.value = alerts
        }
    }

    @Synchronized fun clear() {
        active?.let {
            it.savedLogin = null
            it.cookies.changed = null
            it.client.dispatcher.cancelAll()
        }
        active = null
        remembered.value = false
        enabled.value = false
        unread.value = false
        history.value = emptyList()
        status.value = ""
        vault.clear()
        scheduleChecks(context, false)
        context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    @Synchronized fun setAlerts(value: Boolean) {
        val account = read("login") ?: return
        account.addProperty("alerts", value)
        vault.write("login", account.toString())
        enabled.value = value
        status.value = ""
        if (!value) {
            scheduleChecks(context, false)
            context.getSystemService(NotificationManager::class.java).cancelAll()
        }
    }

    @Synchronized fun markRead() {
        if (!unread.value) return
        val state = read("marks") ?: return
        state.addProperty("unread", false)
        vault.write("marks", state.toString())
        unread.value = false
    }

    @Synchronized fun plan() {
        if (enabled.value) scheduleChecks(context, true)
    }

    suspend fun poll() = polling.withLock {
        val session = restore() ?: return@withLock
        if (!enabled.value) return@withLock
        status.value = "Проверяем оценки…"
        val month = YearMonth.now(zone)
        val results = linkedMapOf<String, List<GradeLine>>()
        var failed = false
        suspend fun collect(key: String, block: suspend () -> List<GradeLine>) {
            try {
                results[key] = block()
            } catch (e: CancellationException) { throw e }
            catch (e: SessionExpired) { throw e }
            catch (_: Exception) { failed = true }
        }
        try {
            // Refresh the session and CSRF token before POSTing to the journal.
            session.fetchPage("user/profile").getOrThrow()
            collect("book") { bookLines(LkoParser.parseGrades(session.fetchPage("student/book/list").getOrThrow())) }
            for (period in listOf(month, month.minusMonths(1))) {
                collect(period.toString()) {
                    val rows = journalRows(session.journal(period))
                    check(rows.keys.all { YearMonth.from(it.date) == period })
                    journalLines(rows)
                }
            }
            currentCoroutineContext().ensureActive()
            synchronized(this) {
                if (active !== session || !enabled.value) return@withLock
                val state = read("marks") ?: JsonObject()
                val changes = mutableListOf<String>()
                for ((key, lines) in results) {
                    val newMonth = key == month.toString() &&
                        state["lastMonth"]?.asString == month.minusMonths(1).toString()
                    changes += recordChanges(state, key, lines, !state.has(key) && !newMonth)
                    if (key == month.toString()) state.addProperty("lastMonth", key)
                }
                state.keySet().toList().filter { it.matches(Regex("[0-9]{4}-[0-9]{2}")) &&
                    it != month.toString() && it != month.minusMonths(1).toString() }.forEach { state.remove(it) }
                val time = LocalDateTime.now(zone).format(DateTimeFormatter.ofPattern("dd.MM HH:mm"))
                val updated = (changes.map { "$time   $it" } + history.value).take(40)
                state.add("history", JsonArray().apply { updated.forEach { add(it) } })
                state.addProperty("unread", unread.value || changes.isNotEmpty())
                vault.write("marks", state.toString())
                history.value = updated
                unread.value = state["unread"].asBoolean
                status.value = when {
                    failed -> "Часть данных недоступна · $time"
                    !scheduleChecks(context, true) -> "Android не разрешил фоновую проверку"
                    else -> "Проверено · $time"
                }
                notifyChanges(context, changes)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: SessionExpired) {
            synchronized(this) {
                if (active === session) {
                    clear()
                    notifyChanges(context, listOf("Откройте приложение и войдите снова"))
                }
            }
        } catch (_: Exception) {
            synchronized(this) {
                if (active === session) status.value = "Не удалось проверить оценки. Повторим позже."
            }
        }
    }
}
