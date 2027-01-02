package ru.vrngmu.lko.data.api

import java.time.YearMonth
import kotlinx.coroutines.*
import ru.vrngmu.lko.data.model.ScheduleEntry
import ru.vrngmu.lko.data.parser.*

data class PageKey(val teacher: Boolean, val id: String, val month: YearMonth)

internal data class JournalDay(val key: JournalKey, val title: String, val values: List<String>,
                               val teachers: List<String> = emptyList(),
                               val rating: String = "",
                               val starts: List<String> = emptyList(),
                               val weekSource: com.google.gson.JsonObject? = null) {
    // In journal/get two topics from one class can have *different* record IDs.
    // The detail response supplies the actual start times for this discipline/date.
    fun groups(): List<List<Int>> = values.indices.groupBy {
        starts.getOrNull(it).orEmpty().takeUnless { start -> start == "00:00" }.orEmpty()
    }.values.toList()

    fun groupFor(index: Int) = groups().first { index in it }
}

internal data class GradeLesson(val score: ScoreDetail, val lesson: ScheduleEntry?,
                                val dayScores: List<ScoreDetail> = emptyList())

internal fun selectGrade(day: JournalDay, index: Int, scores: List<ScoreDetail>,
                         entries: List<ScheduleEntry>): GradeLesson {
    // The order of marks is the journal's event order, even for equal scores.
    // Never choose a different occurrence by matching its numerical value alone.
    val score = if (scores.map { it.value } == day.values) scores[index]
        else ScoreDetail(day.values[index], "", "")
    val lessons = entries.filter { it.journalKey() == day.key }
    val start = score.start.takeUnless { it.isBlank() || it == "00:00" }
    val row = if (start == null) lessons.singleOrNull()
        else lessons.singleOrNull { it.time.substringBefore(" - ").trim().padStart(5, '0') == start }
    return GradeLesson(score, row, scores.takeIf { it.map { s -> s.value } == day.values }.orEmpty())
}

internal fun journalDays(period: YearMonth, rows: Map<JournalKey, List<String>>,
                         subjects: Map<JournalKey, com.google.gson.JsonObject>): List<JournalDay> =
    rows.mapNotNull { (key, marks) ->
        if (YearMonth.from(key.date) != period) return@mapNotNull null
        val values = marks.flatMap { it.split(", ") }.filter { it.isNotBlank() }
        if (values.isEmpty()) return@mapNotNull null
        val name = subjects[key]?.get("title")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
        val source = subjects[key]
        val records = if (source == null) emptyList() else
            scoreDetails(source, key.date, com.google.gson.JsonArray())
                .takeIf { list -> list.map { it.value } == values }.orEmpty()
        // The portal's subject rating is independent of its average mark. Keep real zeros.
        val rating = source?.get("rating")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
            ?.replace(',', '.')?.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 && it <= 100.toBigDecimal() }
            ?.stripTrailingZeros()?.toPlainString()?.replace('.', ',').orEmpty()
        JournalDay(key, name.ifBlank { key.subject.replaceFirstChar { it.uppercase() }.ifBlank { "Без названия" } },
            values, records.map { it.teacher }, rating, records.map { it.start })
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

    suspend fun details(row: ScheduleEntry): List<ScoreDetail> =
        row.journalKey()?.let { detailsFor(it) }.orEmpty()

    internal suspend fun weekDetails(day: JournalDay, group: String): List<WeekLesson> {
        val source = requireNotNull(day.weekSource)
        val details = client.lessonDetails(source, day.key.date)
        val month = YearMonth.from(day.key.date)
        val rows = cache[PageKey(false, group, month)] ?: if (group.isBlank()) emptyList() else try {
            // The journal can be opened before the corresponding timetable month.
            withTimeoutOrNull(1800L) { page(DirectoryItem(group, group), month, false) }.orEmpty()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { emptyList() }
        return weekLessons(source, day.key.date, details, rows)
    }

    internal suspend fun gradeLesson(day: JournalDay, index: Int, group: String): GradeLesson {
        val scores = day.weekSource?.let { source ->
            scoreDetails(source, day.key.date, client.lessonDetails(source, day.key.date))
        } ?: detailsFor(day.key)
        val rows = cache[PageKey(false, group, YearMonth.from(day.key.date))].orEmpty()
        val selected = selectGrade(day, index, scores, rows)
        // Keep the original grades if the portal changed its order during loading.
        return if (selected.dayScores.isNotEmpty()) selected else selected.copy(
            dayScores = day.values.map { ScoreDetail(it, "", "") })
    }

    // Only keep the last opened historical month in full, separate from the schedule's cache.
    private var archive = emptyMap<JournalKey, com.google.gson.JsonObject>()

    private suspend fun detailsFor(key: JournalKey): List<ScoreDetail> {
        topics[key]?.let { return it }
        val period = YearMonth.from(key.date)
        val subject = subjects[key] ?: archive[key] ?: withContext(Dispatchers.IO) {
            val names = mutableMapOf<JournalKey, com.google.gson.JsonObject>()
            journalRows(client.journal(period), names)
            names.filterKeys { YearMonth.from(it.date) == period }
        }.also { archive = it }[key] ?: return emptyList()
        val result = scoreDetails(subject, key.date, client.lessonDetails(subject, key.date))
        if (result.any { it.topic.isNotBlank() } && (subjects[key] === subject || archive[key] === subject)) {
            if (topics.size >= 256) topics.remove(topics.keys.first())
            topics[key] = result
        }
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

    internal suspend fun gradeWeek(monday: java.time.LocalDate): List<WeekSubject> =
        withContext(Dispatchers.IO) { parseWeek(client.journalWeek(monday), monday) }

    internal suspend fun gradeMonth(period: YearMonth, refresh: Boolean): List<JournalDay> {
        if (!refresh) {
            val now = System.nanoTime()
            val active = journals[period]
            val saved = history[period]
            if (active != null && (saved == null || active.first > saved.first) && now - active.first < 60_000_000_000L) {
                val source = subjects.toMap()
                val known = withContext(Dispatchers.Default) { journalDays(period, active.second, source) }
                if (known.isNotEmpty()) return saveHistory(period, known)
            }
            val recent = period >= YearMonth.now(java.time.ZoneId.of("Europe/Moscow")).minusMonths(1)
            val lifetime = when {
                saved?.second?.isEmpty() == true -> 15_000_000_000L
                recent -> 60_000_000_000L
                else -> 3_600_000_000_000L
            }
            if (saved != null && now - saved.first < lifetime) return saved.second
        }
        suspend fun fetchMonth() = withContext(Dispatchers.IO) {
            val names = mutableMapOf<JournalKey, com.google.gson.JsonObject>()
            val rows = journalRows(client.journal(period), names)
            // Calendar spillover is normal. An entirely unrelated response is not.
            if (rows.isNotEmpty() && rows.keys.none {
                    it.date >= period.atDay(1).minusDays(6) && it.date <= period.atEndOfMonth().plusDays(6)
                }) throw java.io.IOException("Журнал вернул другой месяц")
            Triple(journalDays(period, rows, names), rows, names)
        }
        val first = fetchMonth()
        // The portal occasionally gives a successful but empty response after a switch.
        // Confirm this once before replacing marks or caching an empty month.
        val (days, rows, names) = if (first.first.isEmpty()) {
            delay(180)
            fetchMonth()
        } else first
        currentCoroutineContext().ensureActive()
        // A trip to the journal and back should not download this month's grades twice.
        // Historical pages outside the active schedule keep only the lightweight summaries.
        val current = YearMonth.now(java.time.ZoneId.of("Europe/Moscow"))
        if (period == current || period in journals || window.any { it.month == period }) {
            storeJournal(period, rows, names)
        } else {
            invalidateDetails(period)
        }
        return saveHistory(period, days)
    }

    suspend fun marks(period: YearMonth, refresh: Boolean): Map<JournalKey, List<String>> {
        val cached = journals[period]
        if (!refresh && cached != null && System.nanoTime() - cached.first < 60_000_000_000L) return cached.second
        val loaded = mutableMapOf<JournalKey, com.google.gson.JsonObject>()
        val rows = withContext(Dispatchers.IO) { journalRows(client.journal(period), loaded) }
        currentCoroutineContext().ensureActive()
        storeJournal(period, rows, loaded)
        return rows
    }

    private fun invalidateDetails(period: YearMonth) {
        clearMonth(period)
        if (archive.keys.any { YearMonth.from(it.date) == period }) archive = emptyMap()
    }

    private fun storeJournal(period: YearMonth, rows: Map<JournalKey, List<String>>,
                             loaded: Map<JournalKey, com.google.gson.JsonObject>) {
        invalidateDetails(period)
        history.remove(period)
        journals.remove(period)
        // Adjacent months can overlap in a calendar response.
        for ((key, name) in loaded) if (YearMonth.from(key.date) == period) subjects[key] = name
        journals[period] = System.nanoTime() to rows
        if (journals.size > 4) {
            val first = journals.keys.first()
            journals.remove(first)
            clearMonth(first)
        }
    }
}
