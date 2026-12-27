package ru.vrngmu.lko.data.api

import java.time.YearMonth
import kotlinx.coroutines.*
import ru.vrngmu.lko.data.model.ScheduleEntry
import ru.vrngmu.lko.data.parser.*

data class PageKey(val teacher: Boolean, val id: String, val month: YearMonth)

class Timetable(private val client: LkoNetworkClient) {
    // All mutable state belongs to this login and is accessed on the main dispatcher.
    private val cache = linkedMapOf<PageKey, List<ScheduleEntry>>()
    private val searchStates = mutableMapOf<Boolean, LivewireComponentState>()
    private var prepared: LivewireComponentState? = null
    private var current: LivewireComponentState? = null
    private var active: DirectoryItem? = null

    private fun month(state: LivewireComponentState): YearMonth {
        val data = state.serverMemo.getAsJsonObject("data")
        return YearMonth.of(data["year"].asInt, data.getAsJsonObject("month")["number"].asInt)
    }

    suspend fun find(teacher: Boolean, query: String): List<DirectoryItem> {
        val state = if (teacher) {
            val initial = searchStates[true] ?: client.resetTeacher(client.initScheduleTeacherComponent().getOrThrow())
            client.searchScheduleTeacher(initial, query.trim()).getOrThrow()
        } else {
            val initial = searchStates[false] ?: current?.takeIf { active?.teacher == false }
                ?: client.initScheduleGroupComponent().getOrThrow()
            client.searchScheduleGroup(initial, query.trim().uppercase()).getOrThrow()
        }
        searchStates[teacher] = state
        prepared = state
        val rows = if (teacher) client.extractTeachersListJson(state) else client.extractGroupListJson(state)
        return directory(rows, teacher).sortedBy { !it.title.startsWith(query.trim(), true) }
    }

    suspend fun page(target: DirectoryItem, period: YearMonth, refresh: Boolean): List<ScheduleEntry> {
        val key = PageKey(target.teacher, target.id, period)
        if (!refresh) cache[key]?.let { return it }
        val teacher = target.teacher
        val field = if (teacher) "teacher" else "group"
        fun matches(state: LivewireComponentState) =
            state.serverMemo.getAsJsonObject("data")[field]?.takeIf { it.isJsonPrimitive }?.asString == target.id
        val suggestion = prepared?.takeIf {
            val rows = if (teacher) client.extractTeachersListJson(it) else client.extractGroupListJson(it)
            directory(rows, teacher).any { row -> row.id == target.id }
        }
        var state = current?.takeIf { active == target && !refresh }
            ?: suggestion?.takeUnless { refresh }
            ?: if (teacher) client.initScheduleTeacherComponent().getOrThrow()
                else client.initScheduleGroupComponent().getOrThrow()
        if (!matches(state)) {
            if (teacher) {
                if (state !== suggestion) {
                    state = client.searchScheduleTeacher(client.resetTeacher(state), target.title.substringBefore(" ")).getOrThrow()
                }
                state = client.setScheduleTeacher(state, target.id).getOrThrow()
            } else {
                if (state !== suggestion) state = client.searchScheduleGroup(state, target.id).getOrThrow()
                state = client.setScheduleGroup(state, target.id).getOrThrow()
            }
        }
        var steps = 0
        while (month(state) != period) {
            currentCoroutineContext().ensureActive()
            check(++steps <= 24)
            val previous = month(state)
            state = when {
                teacher && previous < period -> client.teacherAddMonth(state)
                teacher -> client.teacherMinusMonth(state)
                previous < period -> client.scheduleAddMonth(state)
                else -> client.scheduleMinusMonth(state)
            }.getOrThrow()
            check(previous != month(state))
        }
        check(matches(state))
        val events = checkNotNull(client.extractEventsJson(state))
        val entries = withContext(Dispatchers.Default) {
            LkoParser.parseScheduleEvents(events).filter { row ->
                row.localDate()?.let { YearMonth.from(it) == period } == true &&
                    (teacher || row.group.isBlank() || row.group.split(',').any { it.trim().equals(target.id, true) })
            }
        }
        searchStates.remove(teacher)
        prepared = null
        current = state
        active = target
        cache[key] = entries
        if (cache.size > 8) cache.remove(cache.keys.first())
        return entries
    }

    private val journals = linkedMapOf<YearMonth, Pair<Long, Map<JournalKey, List<String>>>>()

    suspend fun marks(period: YearMonth, refresh: Boolean): Map<JournalKey, List<String>> {
        val cached = journals[period]
        if (!refresh && cached != null && System.nanoTime() - cached.first < 60_000_000_000L) return cached.second
        val rows = withContext(Dispatchers.IO) { journalRows(client.journal(period)) }
        journals[period] = System.nanoTime() to rows
        if (journals.size > 4) journals.remove(journals.keys.first())
        return rows
    }
}
