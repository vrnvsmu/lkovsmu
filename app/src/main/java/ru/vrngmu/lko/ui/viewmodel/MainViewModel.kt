package ru.vrngmu.lko.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.*
import java.time.YearMonth
import ru.vrngmu.lko.data.api.SessionExpired
import ru.vrngmu.lko.data.api.loginMessage
import ru.vrngmu.lko.data.api.LivewireComponentState
import ru.vrngmu.lko.data.api.LkoNetworkClient
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.data.parser.LkoParser
import ru.vrngmu.lko.data.parser.OfflineHar
import ru.vrngmu.lko.data.parser.Snapshot

sealed class UiState {
    object Idle : UiState()
    object Loading : UiState()
    data class Ready(val http: Boolean) : UiState()
    object Success : UiState()
    data class Error(val message: String) : UiState()
}

class MainViewModel : ViewModel() {

    var networkClient = LkoNetworkClient()
        private set
    private val _failedSections = MutableStateFlow<List<String>>(emptyList())
    val failedSections = _failedSections.asStateFlow()
    private var scheduleJob: Job? = null
    private val _scheduleMessage = MutableStateFlow<String?>(null)
    val scheduleMessage = _scheduleMessage.asStateFlow()
    private val _selectedGroup = MutableStateFlow("")
    val selectedGroup = _selectedGroup.asStateFlow()
    private val today get() = YearMonth.now(java.time.ZoneId.of("Europe/Moscow"))

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _userProfile = MutableStateFlow<UserProfile?>(null)
    val userProfile: StateFlow<UserProfile?> = _userProfile.asStateFlow()

    private val _semesterGrades = MutableStateFlow<List<SemesterGrades>>(emptyList())
    val semesterGrades: StateFlow<List<SemesterGrades>> = _semesterGrades.asStateFlow()

    private val _schedule = MutableStateFlow<List<ScheduleEntry>>(emptyList())
    val schedule: StateFlow<List<ScheduleEntry>> = _schedule.asStateFlow()

    private val _groupMates = MutableStateFlow<List<GroupMate>>(emptyList())
    val groupMates: StateFlow<List<GroupMate>> = _groupMates.asStateFlow()

    private val _news = MutableStateFlow<List<NewsItem>>(emptyList())
    val news: StateFlow<List<NewsItem>> = _news.asStateFlow()

    private val _orders = MutableStateFlow<List<UniversityOrder>>(emptyList())
    val orders: StateFlow<List<UniversityOrder>> = _orders.asStateFlow()

    private val _services = MutableStateFlow<List<ServiceCategory>>(emptyList())
    val services: StateFlow<List<ServiceCategory>> = _services.asStateFlow()

    // Для расписания: выбранный месяц и год
    private val _currentMonthIndex = MutableStateFlow(today.monthValue - 1)
    val currentMonthIndex: StateFlow<Int> = _currentMonthIndex.asStateFlow()

    private val _currentYear = MutableStateFlow(today.year)
    val currentYear: StateFlow<Int> = _currentYear.asStateFlow()

    // Живое состояние Livewire-компонента "schedule-group-main" (fingerprint+serverMemo).
    // Обязательно переиспользуется между запросами addMonth/minusMonth/set -
    // иначе сервер отклонит запрос по устаревшему checksum.
    private var scheduleComponentState: LivewireComponentState? = null

    fun nextMonth(groupName: String) {
        if (_currentMonthIndex.value == 11) {
            _currentMonthIndex.value = 0
            _currentYear.value += 1
        } else {
            _currentMonthIndex.value += 1
        }
        loadLiveSchedule(groupName)
    }

    fun prevMonth(groupName: String) {
        if (_currentMonthIndex.value == 0) {
            _currentMonthIndex.value = 11
            _currentYear.value -= 1
        } else {
            _currentMonthIndex.value -= 1
        }
        loadLiveSchedule(groupName)
    }

    private fun monthOf(state: LivewireComponentState): YearMonth {
        val data = state.serverMemo.getAsJsonObject("data")
        return YearMonth.of(data["year"].asInt, data.getAsJsonObject("month")["number"].asInt)
    }

    fun loadLiveSchedule(groupName: String) {
        scheduleJob?.cancel()
        _schedule.value = emptyList()
        _selectedGroup.value = groupName.trim().uppercase()
        if (groupName.isBlank()) {
            _scheduleMessage.value = "Введите номер группы"
            return
        }
        _scheduleMessage.value = "Загружаем расписание…"
        scheduleJob = viewModelScope.launch {
            try {
                val target = YearMonth.of(_currentYear.value, _currentMonthIndex.value + 1)
                val session = networkClient
                val selected = _selectedGroup.value
                var state = scheduleComponentState ?: session.initScheduleGroupComponent().getOrThrow()
                if (state.serverMemo.getAsJsonObject("data")["group"]?.asString != selected) {
                    state = session.setScheduleGroup(state, selected).getOrThrow()
                }
                check(state.serverMemo.getAsJsonObject("data")["group"]?.asString == selected)
                var steps = 0
                while (monthOf(state) != target) {
                    ensureActive()
                    check(++steps <= 12)
                    val previous = monthOf(state)
                    state = if (previous < target) session.scheduleAddMonth(state).getOrThrow()
                            else session.scheduleMinusMonth(state).getOrThrow()
                    check(monthOf(state) != previous)
                }
                val events = checkNotNull(session.extractEventsJson(state))
                check(events.isJsonArray || events.isJsonObject)
                val lessons = withContext(Dispatchers.Default) { LkoParser.parseScheduleEvents(events) }
                scheduleComponentState = state
                _schedule.value = lessons
                _scheduleMessage.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpired) {
                logout()
                _uiState.value = UiState.Error("Сеанс истёк. Войдите снова.")
            } catch (e: Exception) {
                scheduleComponentState = null
                _scheduleMessage.value = "Не удалось загрузить расписание. Повторите поиск."
            }
        }
    }

    private val _snapshot = MutableStateFlow<Snapshot>(emptyMap())
    val snapshot = _snapshot.asStateFlow()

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
        scheduleJob?.cancel()
        networkClient.client.dispatcher.cancelAll()
        networkClient = LkoNetworkClient()
        scheduleComponentState = null
        _schedule.value = emptyList()
        _scheduleMessage.value = null
        _selectedGroup.value = ""
        _currentMonthIndex.value = today.monthValue - 1
        _currentYear.value = today.year
        _failedSections.value = emptyList()
        _userProfile.value = null
        _groupMates.value = emptyList()
        _semesterGrades.value = emptyList()
        _orders.value = emptyList()
        _services.value = emptyList()
        _news.value = emptyList()
        _uiState.value = UiState.Idle
    }

    fun checkConnection(http: Boolean) {
        if (_uiState.value is UiState.Loading || _uiState.value is UiState.Success) return
        val session = LkoNetworkClient(http)
        networkClient = session
        _uiState.value = UiState.Loading
        viewModelScope.launch {
            val error = session.checkLoginPage()
            if (session !== networkClient) return@launch
            if (error == null) {
                _uiState.value = UiState.Ready(http)
            } else {
                logout()
                _uiState.value = UiState.Error(error)
            }
        }
    }

    fun loginAndLoadData(email: String, pass: String) {
        if (_uiState.value !is UiState.Ready || email.isBlank() || pass.isEmpty()) return
        _uiState.value = UiState.Loading
        viewModelScope.launch {
            try {
                networkClient.login(email, pass).getOrElse {
                    logout()
                    _uiState.value = UiState.Error(it.message ?: "Не удалось войти")
                    return@launch
                }
                loadAllData()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = when (e) {
                    is SessionExpired -> "Сайт вернул страницу входа. Проверьте логин и пароль."
                    is java.io.IOException -> e.loginMessage(if (networkClient.http) "HTTP" else "HTTPS")
                    else -> "Не удалось распознать профиль ВГМУ. Проверьте доступ к кабинету."
                }
                logout()
                _uiState.value = UiState.Error(reason)
            }
        }
    }

    private suspend fun loadAllData() {
        val session = networkClient
        val profile = withContext(Dispatchers.Default) {
            LkoParser.parseUserProfile(session.fetchPage("user/profile").getOrThrow())
        }
        check(profile.fullName.isNotBlank())
        _userProfile.value = profile
        val failed = mutableListOf<String>()
        suspend fun <T> section(name: String, path: String, parse: (String) -> T): T? {
            return try {
                withContext(Dispatchers.Default) { parse(session.fetchPage(path).getOrThrow()) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpired) {
                throw e
            } catch (e: Exception) {
                failed.add(name)
                null
            }
        }

        section("Главная", "dashboard") { LkoParser.parseGroupMates(it) to LkoParser.parseNews(it) }
            ?.let { (mates, news) ->
                _groupMates.value = mates
                _news.value = news
            }
        _semesterGrades.value = section("Зачётка", "student/book/list", LkoParser::parseGrades).orEmpty()
        _orders.value = section("Приказы", "student/orders", LkoParser::parseOrders).orEmpty()
        _services.value = section("Услуги", "services/my/requests", LkoParser::parseServices).orEmpty()
        _failedSections.value = failed
        _uiState.value = UiState.Success
        loadLiveSchedule(profile.group)
    }
}
