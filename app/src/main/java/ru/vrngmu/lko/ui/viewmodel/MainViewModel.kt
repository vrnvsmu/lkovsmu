package ru.vrngmu.lko.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.*
import java.time.YearMonth
import ru.vrngmu.lko.data.api.SessionExpired
import ru.vrngmu.lko.data.api.LivewireComponentState
import ru.vrngmu.lko.data.api.LkoNetworkClient
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.data.parser.LkoParser

sealed class UiState {
    object Idle : UiState()
    object Loading : UiState()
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

    // Живое состояние Livewire-компонента "schedule-group-grid" (fingerprint+serverMemo).
    // Обязательно переиспользуется между запросами addWeek/minusWeek/set -
    // иначе сервер отклонит запрос по устаревшему checksum.
    private var scheduleComponentState: LivewireComponentState? = null
    private var scheduleComponentGroup: String? = null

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

    /**
     * Возвращает все уникальные пары (Год, Месяц) для текущей недели.
     * Извлекает из serverMemo.data.month/year, а также из дат всех занятий на этой неделе.
     */
    private fun getWeekYearMonths(state: LivewireComponentState): Set<Pair<Int, Int>> {
        val result = mutableSetOf<Pair<Int, Int>>()
        
        // 1. Попытка получить из serverMemo.data.month и year
        try {
            val data = state.serverMemo.getAsJsonObject("data")
            if (data != null) {
                val yearVal = data.get("year")?.asString?.toIntOrNull()
                val monthJson = data.get("month")
                val monthVal = when {
                    monthJson == null -> null
                    monthJson.isJsonObject -> monthJson.asJsonObject.get("number")?.asString?.toIntOrNull()
                    monthJson.isJsonPrimitive -> monthJson.asString.toIntOrNull()
                    else -> null
                }
                if (yearVal != null && monthVal != null) {
                    result.add(yearVal to monthVal)
                }
            }
        } catch (e: Exception) {
            // игнорируем
        }

        // 2. Также извлекаем из дат реальных занятий на этой неделе
        try {
            val events = networkClient.extractEventsJson(state)
            if (events != null) {
                val parsed = LkoParser.parseScheduleEvents(events)
                for (entry in parsed) {
                    val parts = entry.date.split(".")
                    if (parts.size >= 3) {
                        val m = parts[1].toIntOrNull()
                        val y = parts[2].toIntOrNull()
                        if (m != null && y != null) {
                            result.add(y to m)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // игнорируем
        }
        
        return result
    }

    /**
     * Динамическая загрузка расписания напрямую с сервера lko.vrngmu.ru через
     * настоящий Livewire-компонент "schedule-group-grid" (см. /schedule/groups).
     *
     * Компонент листает НЕДЕЛИ (методы addWeek/minusWeek), а не месяцы целиком -
     * поэтому для отображения выбранного месяца мы:
     *  1) инициализируем/переиспользуем состояние компонента;
     *  2) при необходимости выбираем группу через callMethod "set";
     *  3) листаем неделя за неделей (addWeek/minusWeek), определяя текущий
     *     месяц/год по датам реальных занятий в ответе (поле "date" вида ДД.ММ.ГГГГ);
     *  4) собираем занятия всех недель, попадающих в целевой месяц.
     */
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
                val targetMonth = _currentMonthIndex.value + 1
                val targetYear = _currentYear.value
                val targetYmValue = targetYear * 12 + targetMonth

                // Инициализация или переиспользование состояния компонента
                var state = scheduleComponentState ?: networkClient.initScheduleGroupComponent().getOrThrow()
                if (scheduleComponentGroup != _selectedGroup.value) {
                    state = networkClient.setScheduleGroup(state, _selectedGroup.value).getOrThrow()
                    scheduleComponentState = state
                    scheduleComponentGroup = _selectedGroup.value
                }

                // Шаг 1: Двигаемся неделями, пока не найдем неделю, соприкасающуюся с целевым месяцем
                var steps = 0
                val maxSteps = 12 // Ограничение для защиты от вечного цикла
                while (steps < maxSteps) {
                    val ymSet = getWeekYearMonths(state)
                    if (ymSet.isEmpty()) {
                        // Если неделя пустая и нет данных, грубо сдвигаемся вперед
                        state = networkClient.scheduleAddWeek(state).getOrThrow()
                    } else {
                        val touchesTarget = ymSet.contains(targetYear to targetMonth)
                        if (touchesTarget) {
                            break
                        }
                        val maxYm = ymSet.map { it.first * 12 + it.second }.maxOrNull() ?: targetYmValue

                        state = if (maxYm < targetYmValue) {
                            networkClient.scheduleAddWeek(state).getOrThrow()
                        } else {
                            networkClient.scheduleMinusWeek(state).getOrThrow()
                        }
                    }
                    scheduleComponentState = state
                    steps++
                }

                check((targetYear to targetMonth) in getWeekYearMonths(state))

                // Шаг 2: Прокручиваем назад, чтобы встать на САМУЮ ПЕРВУЮ неделю, соприкасающуюся с целевым месяцем
                var rewindSteps = 0
                while (rewindSteps < 6) {
                    val prevState = networkClient.scheduleMinusWeek(state).getOrThrow()
                    val prevYmSet = getWeekYearMonths(prevState)
                    if (prevYmSet.contains(targetYear to targetMonth)) {
                        state = prevState
                        scheduleComponentState = state
                    } else {
                        break
                    }
                    rewindSteps++
                }

                // Шаг 3: Собираем занятия для всех недель целевого месяца, двигаясь вперед
                val collected = linkedSetOf<ScheduleEntry>()
                var collectSteps = 0
                while (collectSteps < 6) {
                    val events = networkClient.extractEventsJson(state)
                    val parsed = LkoParser.parseScheduleEvents(events)
                    for (entry in parsed) {
                        val parts = entry.date.split(".")
                        if (parts.size >= 3) {
                            val m = parts[1].toIntOrNull()
                            val y = parts[2].toIntOrNull()
                            if (m == targetMonth && y == targetYear) {
                                collected.add(entry)
                            }
                        }
                    }

                    val nextState = networkClient.scheduleAddWeek(state).getOrThrow()
                    val nextYmSet = getWeekYearMonths(nextState)
                    if (nextYmSet.contains(targetYear to targetMonth)) {
                        state = nextState
                        scheduleComponentState = state
                    } else {
                        // Следующая неделя уже не относится к целевому месяцу
                        break
                    }
                    collectSteps++
                }

                _schedule.value = collected.sortedWith(compareBy({ it.date }, { it.time }))
                _scheduleMessage.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: SessionExpired) {
                logout()
                _uiState.value = UiState.Error("Сеанс истёк. Войдите снова.")
            } catch (e: Exception) {
                scheduleComponentState = null
                scheduleComponentGroup = null
                _scheduleMessage.value = "Не удалось загрузить расписание. Повторите поиск."
            }
        }
    }

    fun logout() {
        scheduleJob?.cancel()
        networkClient.client.dispatcher.cancelAll()
        networkClient = LkoNetworkClient()
        scheduleComponentState = null
        scheduleComponentGroup = null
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

    fun loginAndLoadData(email: String, pass: String) {
        if (_uiState.value is UiState.Loading || email.isBlank() || pass.isEmpty()) return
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
                logout()
                _uiState.value = UiState.Error("Не удалось загрузить кабинет. Повторите вход.")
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
