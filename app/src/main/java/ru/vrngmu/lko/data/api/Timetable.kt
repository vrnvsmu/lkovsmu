package ru.vrngmu.lko.data.api

import java.time.YearMonth
import kotlinx.coroutines.*
import ru.vrngmu.lko.data.model.ScheduleEntry
import ru.vrngmu.lko.data.parser.*

data class PageKey(val teacher: Boolean, val id: String, val month: YearMonth)

internal data class JournalDay(val key: JournalKey, val title: String, val values: List<String>)

internal fun journalDays(period: YearMonth, rows: Map<JournalKey, List<String>>,
                         subjects: Map<JournalKey, com.google.gson.JsonObject>): List<JournalDay> =
    rows.mapNotNull { (key, marks) ->
        if (YearMonth.from(key.date) != period) return@mapNotNull null
        val values = marks.flatMap { it.split(", ") }.filter { it.isNotBlank() }
        if (values.isEmpty()) return@mapNotNull null
        val name = subjects[key]?.get("title")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        JournalDay(key, name.ifBlank { key.subject.replaceFirstChar { it.uppercase() }.ifBlank { "Без названия" } }, values)
    }

class Timetable(private val client: LkoNetworkClient, private val scope: CoroutineScope? = null) {
    private val states = mutableMapOf<PageKey, LivewireComponentState>()
    private val warming = mutableMapOf<PageKey, Deferred<List<ScheduleEntry>?>>()
    private var preload: Job? = null
    private var window: List<PageKey> = emptyList()

    fun preloadAdjacent(target: DirectoryItem, periods: List<YearMonth>) {
        val owner = scope ?: return
        val visible = periods.map { PageKey(target.teacher, target.id, it) }
        if (window == visible && preload?.isActive == true) return
        window = visible
        preload?.cancel()
        preload = owner.launch {
            for ((source, offset) in listOf(visible.last() to 1L, visible.first() to -1L)) {
                val base = states[source] ?: continue
                val key = source.copy(month = source.month.plusMonths(offset))
                if (key in cache) continue
                val work = async(start = CoroutineStart.LAZY) {
                    try { loadPage(target, key, false, base) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
                }
                warming[key] = work
                try { work.await() } finally { warming.remove(key, work) }
            }
        }
    }

    fun stopPreload() { preload?.cancel() }

    // All mutable state belongs to this login and is accessed on the main dispatcher.
    private val cache = linkedMapOf<PageKey, List<ScheduleEntry>>()
    // Let a week crossing a month boundary show counts as soon as prefetch completes.
    // Peeking does not navigate the active Livewire component or initiate another request.
    private val changes = kotlinx.coroutines.flow.MutableStateFlow(0L)
    internal val cacheRevision: kotlinx.coroutines.flow.StateFlow<Long> = changes
    internal fun cached(target: DirectoryItem, period: YearMonth): List<ScheduleEntry> =
        cache[PageKey(target.teacher, target.id, period)].orEmpty()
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
        if (!refresh) {
            cache[key]?.let { return it }
            try { warming[key]?.await()?.let { return it } }
            catch (_: CancellationException) { currentCoroutineContext().ensureActive() }
        } else stopPreload()
        return loadPage(target, key, refresh, null)
    }

    private suspend fun loadPage(target: DirectoryItem, key: PageKey, refresh: Boolean,
                                 base: LivewireComponentState?): List<ScheduleEntry> {
        val period = key.month
        val teacher = target.teacher
        val field = if (teacher) "teacher" else "group"
        fun matches(state: LivewireComponentState) =
            state.serverMemo.getAsJsonObject("data")[field]?.takeIf { it.isJsonPrimitive }?.asString == target.id
        val suggestion = prepared?.takeIf {
            val rows = if (teacher) client.extractTeachersListJson(it) else client.extractGroupListJson(it)
            directory(rows, teacher).any { row -> row.id == target.id }
        }
        val nearest = states.keys.filter { it.teacher == teacher && it.id == target.id }
            .minByOrNull { kotlin.math.abs(it.month.until(period, java.time.temporal.ChronoUnit.MONTHS)) }
        var state = base ?: states[nearest]?.takeUnless { refresh }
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
        currentCoroutineContext().ensureActive()
        if (base == null) {
            searchStates.remove(teacher)
            prepared = null
            current = state
            active = target
        }
        states[key] = state
        cache[key] = entries
        if (cache.size > 8) {
            val oldest = cache.keys.first { it !in window && it != key }
            cache.remove(oldest)
            states.remove(oldest)
        }
        changes.value++
        return entries
    }

    private val subjects = mutableMapOf<JournalKey, com.google.gson.JsonObject>()
    private val topics = mutableMapOf<JournalKey, List<ScoreDetail>>()

    suspend fun details(row: ScheduleEntry): List<ScoreDetail> {
        val key = row.journalKey() ?: return emptyList()
        topics[key]?.let { return it }
        val subject = subjects[key] ?: return emptyList()
        val result = scoreDetails(subject, key.date, client.lessonDetails(subject, key.date))
        if (subjects[key] === subject) topics[key] = result
        return result
    }

    private fun clearMonth(month: YearMonth) {
        subjects.keys.removeAll { YearMonth.from(it.date) == month }
        topics.keys.removeAll { YearMonth.from(it.date) == month }
    }

    private val journals = linkedMapOf<YearMonth, Pair<Long, Map<JournalKey, List<String>>>>()

    // Retain just the marks for previous years. Fetching history must not evict the
    // full journal entries used by the schedule to resolve individual lesson topics.
    private val history = linkedMapOf<YearMonth, Pair<Long, List<JournalDay>>>()

    private fun saveHistory(period: YearMonth, days: List<JournalDay>): List<JournalDay> {
        history.remove(period)
        history[period] = System.nanoTime() to days
        if (history.size > 120) history.remove(history.keys.first())
        return days
    }

    internal suspend fun gradeMonth(period: YearMonth, refresh: Boolean): List<JournalDay> {
        if (!refresh) {
            val now = System.nanoTime()
            val active = journals[period]
            val saved = history[period]
            if (active != null && (saved == null || active.first > saved.first) && now - active.first < 60_000_000_000L)
                return saveHistory(period, journalDays(period, active.second, subjects))
            val recent = period >= YearMonth.now(java.time.ZoneId.of("Europe/Moscow")).minusMonths(1)
            val lifetime = if (recent) 60_000_000_000L else 3_600_000_000_000L
            if (saved != null && now - saved.first < lifetime) return saved.second
        }
        val days = withContext(Dispatchers.IO) {
            val names = mutableMapOf<JournalKey, com.google.gson.JsonObject>()
            journalDays(period, journalRows(client.journal(period), names), names)
        }
        return saveHistory(period, days)
    }

    suspend fun marks(period: YearMonth, refresh: Boolean): Map<JournalKey, List<String>> {
        val cached = journals[period]
        if (!refresh && cached != null && System.nanoTime() - cached.first < 60_000_000_000L) return cached.second
        val loaded = mutableMapOf<JournalKey, com.google.gson.JsonObject>()
        val rows = withContext(Dispatchers.IO) { journalRows(client.journal(period), loaded) }
        clearMonth(period)
        subjects.putAll(loaded)
        journals[period] = System.nanoTime() to rows
        if (journals.size > 4) {
            val first = journals.keys.first()
            journals.remove(first)
            clearMonth(first)
        }
        return rows
    }
}
