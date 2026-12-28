package ru.vrngmu.lko.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import ru.vrngmu.lko.account.Accounts
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.*
import ru.vrngmu.lko.data.api.Timetable
import ru.vrngmu.lko.data.api.choosePortal
import ru.vrngmu.lko.data.parser.portalNotices
import ru.vrngmu.lko.data.parser.DirectoryItem
import java.time.YearMonth
import java.time.ZoneId
import ru.vrngmu.lko.data.api.SessionExpired
import ru.vrngmu.lko.data.api.loginMessage
import ru.vrngmu.lko.data.api.LkoNetworkClient
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.data.parser.LkoParser
import ru.vrngmu.lko.data.parser.OfflineHar
import ru.vrngmu.lko.data.parser.Snapshot

enum class SectionState { Loading, Ready, Failed }

sealed class UiState {
    object Idle : UiState()
    object Loading : UiState()
    object Retry : UiState()
    data class Checking(val message: String?) : UiState()
    object Unavailable : UiState()
    data class Ready(val http: Boolean, val message: String? = null) : UiState()
    object Success : UiState()
    data class Error(val message: String) : UiState()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    internal val account = Accounts.get(application)
    val openInbox = MutableStateFlow(false)

    var networkClient = LkoNetworkClient()
        private set
    val dashboardFailed = MutableStateFlow(false)
    val sectionStates = MutableStateFlow<Map<String, SectionState>>(emptyMap())
    var timetable = Timetable(networkClient)
        private set
    val notifications = MutableStateFlow<List<String>?>(null)

    fun refreshNotifications() {
        val session = networkClient
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                session.fetchPage("dashboard").getOrNull()?.let { portalNotices(it) }
            }
            if (networkClient === session) notifications.value = result
        }
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile.asStateFlow()

    private val _semesterGrades = MutableStateFlow<List<SemesterGrades>>(emptyList())
    val semesterGrades: StateFlow<List<SemesterGrades>> = _semesterGrades.asStateFlow()

    private val _groupMates = MutableStateFlow<List<GroupMate>>(emptyList())
    val groupMates: StateFlow<List<GroupMate>> = _groupMates.asStateFlow()

    private val _news = MutableStateFlow<List<NewsItem>>(emptyList())
    val news: StateFlow<List<NewsItem>> = _news.asStateFlow()

    private val _orders = MutableStateFlow<List<UniversityOrder>>(emptyList())
    val orders: StateFlow<List<UniversityOrder>> = _orders.asStateFlow()

    private val _services = MutableStateFlow<List<ServiceCategory>>(emptyList())
    val services: StateFlow<List<ServiceCategory>> = _services.asStateFlow()

    private val _snapshot = MutableStateFlow<Snapshot>(emptyMap())
    val snapshot = _snapshot.asStateFlow()

    init { resumeAccount() }

    fun resumeAccount() {
        _uiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val restored = withContext(Dispatchers.IO) { account.restore() }
                if (restored == null) {
                    _uiState.value = UiState.Idle
                    return@launch
                }
                networkClient = restored
                loadAllData()
                monitor()
            } catch (e: CancellationException) { throw e }
            catch (_: SessionExpired) {
                logout()
                _uiState.value = UiState.Error("ВГМУ отклонил сохранённый вход. Проверьте пароль.")
            } catch (_: Exception) {
                _uiState.value = UiState.Retry
            }
        }
    }

    fun monitor(value: Boolean? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (value != null) account.setAlerts(value)
                if (account.enabled.value) {
                    account.plan()
                    account.poll()
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { account.status.value = "Проверка недоступна. Повторите позже." }
        }
    }

    fun markRead() {
        viewModelScope.launch(Dispatchers.IO) { runCatching { account.markRead() } }
    }

    fun openArchive(open: () -> java.io.InputStream?) {
        if (_uiState.value is UiState.Loading) return
        _uiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val data = withContext(Dispatchers.IO) {
                    requireNotNull(open()).bufferedReader().use { OfflineHar.read(it) }
                }
                check(data.isNotEmpty())
                _snapshot.value = data
                _uiState.value = UiState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = UiState.Error("Не удалось прочитать выгрузку. Выберите HAR с ответами кабинета ВГМУ.")
            }
        }
    }

    fun closeArchive() {
        _snapshot.value = emptyMap()
    }

    fun logout() {
        account.clear()
        openInbox.value = false
        timetable.stopPreload()
        networkClient.client.dispatcher.cancelAll()
        networkClient = LkoNetworkClient()
        timetable = Timetable(networkClient)
        notifications.value = null
        sectionStates.value = emptyMap()
        dashboardFailed.value = false
        _userProfile.value = null
        _groupMates.value = emptyList()
        _semesterGrades.value = emptyList()
        _orders.value = emptyList()
        _services.value = emptyList()
        _news.value = emptyList()
        _uiState.value = UiState.Idle
    }

    fun prepareLogin() {
        val state = _uiState.value
        if (state !is UiState.Idle && state !is UiState.Error && state !is UiState.Unavailable) return
        val message = (state as? UiState.Error)?.message
        val checking = UiState.Checking(message)
        _uiState.value = checking
        viewModelScope.launch {
            val session = choosePortal()
            if (_uiState.value !== checking) return@launch
            if (session == null) {
                _uiState.value = UiState.Unavailable
            } else {
                networkClient = session
                _uiState.value = UiState.Ready(session.http, message)
            }
        }
    }

    fun loginAndLoadData(email: String, pass: String, keep: Boolean, alerts: Boolean) {
        if (_uiState.value !is UiState.Ready || email.isBlank() || pass.isEmpty()) return
        _uiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                networkClient.login(email, pass).getOrElse {
                    logout()
                    _uiState.value = UiState.Error(it.message ?: "Не удалось войти")
                    return@launch
                }
                loadAllData {
                    if (keep) {
                        try {
                            withContext(Dispatchers.IO) { account.save(networkClient, email, pass, alerts) }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) {
                            account.status.value = "Не удалось сохранить вход. Проверьте защиту устройства."
                        }
                    }
                }
                if (keep) monitor()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = when (e) {
                    is SessionExpired -> "Сайт вернул страницу входа. Проверьте логин и пароль."
                    is java.io.IOException -> e.loginMessage()
                    else -> "Не удалось распознать профиль ВГМУ. Проверьте доступ к кабинету."
                }
                logout()
                _uiState.value = UiState.Error(reason)
            }
        }
    }

    private suspend fun loadAllData(beforeReady: suspend () -> Unit = {}) {
        val session = networkClient
        val profile = withContext(Dispatchers.Default) {
            LkoParser.parseUserProfile(session.fetchPage("user/profile").getOrThrow())
        }
        check(profile.fullName.isNotBlank())
        _userProfile.value = profile
        val store = Timetable(session, viewModelScope)
        timetable = store
        if (profile.group.isBlank()) loadDashboard(session)
        val group = profile.group.ifBlank {
            _groupMates.value.map { it.group }.filter { it.isNotBlank() }.distinct().singleOrNull().orEmpty()
        }
        _userProfile.value = profile.copy(group = group)
        if (group.isNotBlank()) {
            try {
                store.page(DirectoryItem(group, group), YearMonth.now(ZoneId.of("Europe/Moscow")), false)
            } catch (e: CancellationException) { throw e }
            catch (e: SessionExpired) { throw e }
            catch (_: Exception) { /* ScheduleScreen retries on entry. */ }
        }
        beforeReady()
        _uiState.value = UiState.Success
        if (profile.group.isNotBlank()) refreshDashboard()
    }

    fun refreshDashboard() {
        val session = networkClient
        viewModelScope.launch { loadDashboard(session) }
    }

    private suspend fun loadDashboard(session: LkoNetworkClient) {
        try {
            val html = session.fetchPage("dashboard").getOrThrow()
            val (mates, posts, notices) = withContext(Dispatchers.Default) {
                Triple(LkoParser.parseGroupMates(html, session.http), LkoParser.parseNews(html), portalNotices(html))
            }
            if (session !== networkClient) return
            _groupMates.value = mates
            _news.value = posts
            notifications.value = notices
            dashboardFailed.value = false
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { if (session === networkClient) dashboardFailed.value = true }
    }

    fun loadSection(route: String, force: Boolean = false) {
        val status = sectionStates.value[route]
        if (status == SectionState.Loading || (!force && status == SectionState.Ready)) return
        val session = networkClient
        sectionStates.value += route to SectionState.Loading
        viewModelScope.launch {
            repeat(2) { attempt ->
                if (session !== networkClient) return@launch
                try {
                    suspend fun <T> read(path: String, parse: (String) -> T, dest: MutableStateFlow<T>) {
                        val value = withContext(Dispatchers.Default) { parse(session.fetchPage(path).getOrThrow()) }
                        if (session === networkClient) dest.value = value
                    }
                    when (route) {
                        "orders" -> read("student/orders", LkoParser::parseOrders, _orders)
                        "services" -> read("services/my/requests", LkoParser::parseServices, _services)
                        "grades" -> read("student/book/list", LkoParser::parseGrades, _semesterGrades)
                        else -> return@launch
                    }
                    if (session === networkClient) sectionStates.value += route to SectionState.Ready
                    return@launch
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (attempt == 0 && e is java.io.IOException && e !is SessionExpired) delay(1200)
                    else {
                        if (session === networkClient) sectionStates.value += route to SectionState.Failed
                        return@launch
                    }
                }
            }
        }
    }
}
