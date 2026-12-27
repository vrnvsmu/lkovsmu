package ru.vrngmu.lko.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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

    val networkClient = LkoNetworkClient()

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
    private val _currentMonthIndex = MutableStateFlow(8) // 8 = Сентябрь (0-indexed: 0..11)
    val currentMonthIndex: StateFlow<Int> = _currentMonthIndex.asStateFlow()

    private val _currentYear = MutableStateFlow(2026)
    val currentYear: StateFlow<Int> = _currentYear.asStateFlow()

    // Живое состояние Livewire-компонента "schedule-group-grid" (fingerprint+serverMemo).
    // Обязательно переиспользуется между запросами addWeek/minusWeek/set -
    // иначе сервер отклонит запрос по устаревшему checksum.
    private var scheduleComponentState: LivewireComponentState? = null
    private var scheduleComponentGroup: String? = null

    fun nextMonth(groupName: String = _userProfile.value?.group ?: "П-301") {
        if (_currentMonthIndex.value == 11) {
            _currentMonthIndex.value = 0
            _currentYear.value += 1
        } else {
            _currentMonthIndex.value += 1
        }
        loadLiveSchedule(groupName)
    }

    fun prevMonth(groupName: String = _userProfile.value?.group ?: "П-301") {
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
    fun loadLiveSchedule(groupName: String = _userProfile.value?.group ?: "П-301") {
        viewModelScope.launch {
            try {
                val targetMonth = _currentMonthIndex.value + 1
                val targetYear = _currentYear.value
                val targetYmValue = targetYear * 12 + targetMonth

                // Инициализация или переиспользование состояния компонента
                var state = scheduleComponentState
                if (state == null) {
                    val initResult = networkClient.initScheduleGroupComponent()
                    if (initResult.isFailure) return@launch
                    state = initResult.getOrNull()
                    scheduleComponentState = state
                    scheduleComponentGroup = null
                }
                if (state == null) return@launch

                // Смена группы, если требуется (первый вызов или группа изменилась)
                if (scheduleComponentGroup != groupName) {
                    val setResult = networkClient.setScheduleGroup(state, groupName)
                    if (setResult.isFailure) return@launch
                    state = setResult.getOrNull() ?: return@launch
                    scheduleComponentState = state
                    scheduleComponentGroup = groupName
                }

                // Шаг 1: Двигаемся неделями, пока не найдем неделю, соприкасающуюся с целевым месяцем
                var steps = 0
                val maxSteps = 12 // Ограничение для защиты от вечного цикла
                while (steps < maxSteps) {
                    val ymSet = getWeekYearMonths(state!!)
                    if (ymSet.isEmpty()) {
                        // Если неделя пустая и нет данных, грубо сдвигаемся вперед
                        state = networkClient.scheduleAddWeek(state).getOrNull() ?: break
                    } else {
                        val touchesTarget = ymSet.contains(targetYear to targetMonth)
                        if (touchesTarget) {
                            break
                        }
                        val minYm = ymSet.map { it.first * 12 + it.second }.minOrNull() ?: targetYmValue
                        val maxYm = ymSet.map { it.first * 12 + it.second }.maxOrNull() ?: targetYmValue

                        state = if (maxYm < targetYmValue) {
                            networkClient.scheduleAddWeek(state).getOrNull() ?: break
                        } else {
                            networkClient.scheduleMinusWeek(state).getOrNull() ?: break
                        }
                    }
                    scheduleComponentState = state
                    steps++
                }

                if (state == null) return@launch

                // Шаг 2: Прокручиваем назад, чтобы встать на САМУЮ ПЕРВУЮ неделю, соприкасающуюся с целевым месяцем
                var rewindSteps = 0
                while (rewindSteps < 6) {
                    val prevState = networkClient.scheduleMinusWeek(state!!).getOrNull() ?: break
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
                val collected = mutableMapOf<String, ScheduleEntry>()
                var collectSteps = 0
                while (collectSteps < 6) {
                    val events = networkClient.extractEventsJson(state!!)
                    val parsed = LkoParser.parseScheduleEvents(events)
                    for (entry in parsed) {
                        val parts = entry.date.split(".")
                        if (parts.size >= 3) {
                            val m = parts[1].toIntOrNull()
                            val y = parts[2].toIntOrNull()
                            if (m == targetMonth && y == targetYear) {
                                collected["${entry.date}_${entry.time}_${entry.discipline}"] = entry
                            }
                        }
                    }

                    val nextState = networkClient.scheduleAddWeek(state).getOrNull() ?: break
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

                if (collected.isNotEmpty()) {
                    _schedule.value = collected.values.sortedWith(compareBy({ it.date }, { it.time }))
                } else {
                    _schedule.value = emptyList()
                }
            } catch (e: Exception) {
                // Игнорируем сетевые ошибки, сохраняя предыдущие данные
            }
        }
    }

    /**
     * Авторизация и загрузка всех разделов личного кабинета
     */
    fun loginAndLoadData(email: String, pass: String) {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            val loginResult = networkClient.login(email, pass)

            if (loginResult.isSuccess) {
                loadAllData()
            } else {
                _uiState.value = UiState.Error(
                    loginResult.exceptionOrNull()?.message ?: "Неверный логин или пароль"
                )
            }
        }
    }

    /**
     * Загрузка всех данных с сайта
     */
    fun loadAllData() {
        viewModelScope.launch {
            try {
                // 1. Профиль
                val profileHtml = networkClient.fetchPage("user/profile").getOrDefault("")
                if (profileHtml.isNotEmpty()) {
                    _userProfile.value = LkoParser.parseUserProfile(profileHtml)
                }

                // 2. Главная: Группа и Новости
                val dashHtml = networkClient.fetchPage("dashboard").getOrDefault("")
                if (dashHtml.isNotEmpty()) {
                    _groupMates.value = LkoParser.parseGroupMates(dashHtml)
                    _news.value = LkoParser.parseNews(dashHtml)
                }

                // 3. Зачётка (все 4 семестра)
                val bookHtml = networkClient.fetchPage("student/book/list").getOrDefault("")
                if (bookHtml.isNotEmpty()) {
                    _semesterGrades.value = LkoParser.parseGrades(bookHtml)
                }

                // 4. Расписание (живая подгрузка напрямую с сервера ВГМУ)
                val userGroup = _userProfile.value?.group ?: "П-301"
                loadLiveSchedule(userGroup)

                // 5. Приказы
                val ordersHtml = networkClient.fetchPage("student/orders").getOrDefault("")
                if (ordersHtml.isNotEmpty()) {
                    _orders.value = LkoParser.parseOrders(ordersHtml)
                }

                // 6. Услуги и Заявления
                val servicesHtml = networkClient.fetchPage("services/my/requests").getOrDefault("")
                if (servicesHtml.isNotEmpty()) {
                    _services.value = LkoParser.parseServices(servicesHtml)
                }

                _uiState.value = UiState.Success
            } catch (e: Exception) {
                _uiState.value = UiState.Error("Ошибка при загрузке данных: ${e.message}")
            }
        }
    }
}
