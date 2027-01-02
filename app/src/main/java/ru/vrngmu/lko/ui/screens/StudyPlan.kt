package ru.vrngmu.lko.ui.screens

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import com.google.gson.Gson
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.format.DateTimeFormatter
import java.util.*
import ru.vrngmu.lko.ui.theme.*

internal val LocalStudyPlan = compositionLocalOf<StudyPlan?> { null }
internal val campusZone: ZoneId = ZoneId.of("Europe/Moscow")
internal fun timeLabel(minute: Int) = "%02d:%02d".format(Locale.ROOT, minute / 60 % 24, minute % 60)

internal data class StudyTask(val id: String, val day: Long, val start: Int, val duration: Int,
                              val title: String, val notes: String, val done: Boolean)

internal class StudyPlan(context: Context, owner: String) {
    private val prefs = context.applicationContext.getSharedPreferences("study_plan", Context.MODE_PRIVATE)
    private val account = UUID.nameUUIDFromBytes(owner.toByteArray()).toString()
    private val gson = Gson()
    var tasks by mutableStateOf(runCatching {
        gson.fromJson(prefs.getString(account, "[]"), Array<StudyTask>::class.java).toList()
    }.getOrDefault(emptyList()))
        private set
    var showBreaks by mutableStateOf(prefs.getBoolean("breaks:$account", true))
        private set
    var showRatings by mutableStateOf(prefs.getBoolean("ratings:$account", false))
        private set

    var bottomControls by mutableStateOf(prefs.getBoolean("bottom_controls", false))
        private set
    var guideDone by mutableStateOf(prefs.getBoolean("guide_done", false))
        private set
    fun placeControls(bottom: Boolean) {
        bottomControls = bottom
        prefs.edit().putBoolean("bottom_controls", bottom).apply()
    }
    fun completeGuide() {
        guideDone = true
        prefs.edit().putBoolean("guide_done", true).apply()
    }

    private val datesKey = "red_dates:$account"
    var redDates by mutableStateOf(prefs.getStringSet(datesKey, emptySet()).orEmpty()
        .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet())
        private set

    private val resolver = context.applicationContext.contentResolver
    private val syncLock = Mutex()
    var redCalendar by mutableStateOf(prefs.getString("calendar:$account", null)?.let {
        runCatching { gson.fromJson(it, RedCalendar::class.java) }.getOrNull()
    })
        private set
    var calendarIssue by mutableStateOf(false)
    var pendingDates by mutableStateOf(prefs.getStringSet("pending:$account", emptySet()).orEmpty()
        .associate { LocalDate.parse(it.drop(1)) to it.startsWith("+") })
        private set

    private fun saveDates() {
        prefs.edit().putStringSet(datesKey, redDates.map { it.toString() }.toSet())
            .putString("calendar:$account", redCalendar?.let { gson.toJson(it) })
            .putStringSet("pending:$account", pendingDates.map { (day, on) -> (if (on) "+" else "-") + day }.toSet())
            .apply()
    }

    fun connectCalendar(value: RedCalendar?) {
        redCalendar = value
        pendingDates = if (value == null) emptyMap() else redDates.associateWith { true }
        calendarIssue = false
        saveDates()
    }

    fun toggleRedDate(day: LocalDate) {
        redDates = if (day in redDates) redDates - day else redDates + day
        if (redCalendar != null) pendingDates = pendingDates + (day to (day in redDates))
        saveDates()
    }

    suspend fun syncRedDates(calendar: RedCalendar, number: String) = syncLock.withLock {
        val changes = pendingDates
        try {
            val result = withContext(Dispatchers.IO) { syncCalendar(resolver, calendar, number, changes) }
            if (redCalendar == calendar && changes == pendingDates) {
                calendarIssue = false
                if (redDates != result || changes.isNotEmpty()) {
                    redDates = result
                    pendingDates = emptyMap()
                    saveDates()
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { calendarIssue = true }
    }

    fun displayBreaks(enabled: Boolean) {
        showBreaks = enabled
        prefs.edit().putBoolean("breaks:$account", enabled).apply()
    }

    fun displayRatings(enabled: Boolean) {
        showRatings = enabled
        prefs.edit().putBoolean("ratings:$account", enabled).apply()
    }

    var date by mutableStateOf(LocalDate.now(campusZone).toEpochDay())
    var draft by mutableStateOf<StudyTask?>(null)
    var jump by mutableStateOf<Long?>(null)

    fun put(task: StudyTask, remove: Boolean = false) {
        val other = tasks.filterNot { it.id == task.id }
        tasks = (if (remove) other else other + task).sortedBy { it.start }
        prefs.edit().putString(account, gson.toJson(tasks)).apply()
    }
}

@Composable
internal fun TaskRow(task: StudyTask, plan: StudyPlan) {
    Glass(Modifier.fillMaxWidth(), onClick = { plan.draft = task }) {
        Row(Modifier.fillMaxWidth().padding(start = 11.dp, end = 5.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TimeTile(timeLabel(task.start), timeLabel(task.start + task.duration))
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(task.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 20.sp,
                    color = if (task.done) muted else ink,
                    textDecoration = if (task.done) TextDecoration.LineThrough else null)
                Note(minutesLabel(task.duration) + " · Личное")
            }
            IconButton(onClick = { plan.put(task.copy(done = !task.done)) }) {
                if (task.done) Icon(Icons.Outlined.CheckCircle, "Вернуть в работу", tint = accent)
                else Box(Modifier.size(23.dp).border(1.6.dp, muted.copy(.38f), CircleShape)
                    .then(Modifier.semantics { contentDescription = "Выполнить" }))
            }
        }
    }
}

@Composable
internal fun TaskEditor(task: StudyTask, plan: StudyPlan, onClose: () -> Unit, onSave: (StudyTask) -> Unit) {
    val context = LocalContext.current
    if (plan.tasks.none { it.id == task.id }) return
    var title by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var notes by rememberSaveable(task.id) { mutableStateOf(task.notes) }
    var start by rememberSaveable(task.id) { mutableStateOf(task.start) }
    var duration by rememberSaveable(task.id) { mutableStateOf(task.duration) }
    var day by rememberSaveable(task.id) { mutableStateOf(task.day) }
    var confirm by remember { mutableStateOf(false) }
    val date = LocalDate.ofEpochDay(day)
    val dayText = date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru")))
        .replaceFirstChar { it.uppercase() }
    val other = plan.tasks.filter { it.day == day && it.id != task.id && !it.done }
    val conflict = other.any { it.start < start + duration && start < it.start + it.duration }
    BackHandler { onClose() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = ink) {
        Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleAction(Icons.Outlined.Close, "Закрыть дело", action = onClose)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text("Моё дело", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                CircleAction(Icons.Outlined.Delete, "Удалить дело") { confirm = true }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                Row(Modifier.clip(CircleShape).clickable(role = Role.Button) {
                    android.app.DatePickerDialog(context, { _, y, m, d ->
                        day = LocalDate.of(y, m + 1, d).toEpochDay()
                    }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Note(dayText + " " + date.year)
                    Icon(Icons.Outlined.KeyboardArrowDown, "Выбрать дату", Modifier.size(18.dp), tint = muted)
                }
                BasicTextField(title, { title = it.take(160) }, Modifier.fillMaxWidth().padding(bottom = 20.dp),
                    textStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold,
                        color = ink, letterSpacing = (-.8).sp), singleLine = false, maxLines = 4,
                    cursorBrush = SolidColor(accent), decorationBox = { input ->
                        Box {
                            if (title.isEmpty()) Text("Название дела", style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold, color = muted)
                            input()
                        }
                    })
                Glass(Modifier.fillMaxWidth(), radius = 26.dp) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) {
                            android.app.TimePickerDialog(context, { _, h, m -> start = h * 60 + m },
                                start / 60, start % 60, true).show()
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Text(timeLabel(start), fontSize = 42.sp, lineHeight = 51.sp,
                                fontWeight = FontWeight.Bold, letterSpacing = (-1.6).sp)
                            Text("  до " + timeLabel(start + duration) + if (start + duration >= 1440) " +1" else "",
                                color = muted, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.weight(1f))
                            Icon(Icons.Outlined.Create, "Выбрать время", tint = muted, modifier = Modifier.size(19.dp))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (period in listOf(15, 30, 45, 60)) {
                                val active = period == duration
                                val fill by animateColorAsState(if (active) actionInk else tile, tween(190), label = "duration")
                                val textColor by animateColorAsState(if (active) inverseInk else ink, tween(190), label = "durationText")
                                Box(Modifier.weight(1f).clip(CircleShape).background(fill)
                                    .clickable { duration = period }.heightIn(min = 42.dp)
                                    .padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
                                    Text(minutesLabel(period), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                        color = textColor)
                                }
                            }
                        }
                        Divider(color = rule)
                        val here = StudyTask(task.id, day, start, duration, title.ifBlank { "Моё дело" }, "", false)
                        val before = other.lastOrNull { it.start <= start }
                        val after = other.firstOrNull { it.start > start }
                        listOfNotNull(before, here, after).forEach { line ->
                            val active = line.id == task.id
                            val tint = if (active) accent else muted
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(20.dp).background(tint.copy(.12f), CircleShape),
                                    contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(7.dp).background(tint, CircleShape))
                                }
                                Text(line.title, Modifier.weight(1f).padding(horizontal = 10.dp), fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium, color = if (active) ink else muted)
                                Text(if (active) minutesLabel(duration) else timeLabel(line.start),
                                    fontSize = 13.sp, color = tint, fontWeight = FontWeight.Medium)
                            }
                        }
                        if (conflict) Note("В это время есть другое личное дело")
                    }
                }
                Spacer(Modifier.height(13.dp))
                Glass(Modifier.fillMaxWidth()) {
                    BasicTextField(notes, { notes = it.take(2000) }, Modifier.fillMaxWidth().padding(18.dp)
                        .heightIn(min = 74.dp), textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink),
                        cursorBrush = SolidColor(accent), decorationBox = { input ->
                            Box { if (notes.isEmpty()) Note("Добавить заметку"); input() }
                        })
                }
                Spacer(Modifier.height(12.dp))
                Note("Личные дела хранятся только на этом устройстве.")
            }
            Button(onClick = {
                val saved = task.copy(title = title.trim(), notes = notes.trim(), start = start, duration = duration, day = day)
                plan.put(saved)
                onSave(saved)
            }, enabled = title.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = actionInk,
                contentColor = inverseInk), modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 54.dp)) {
                Text("Сохранить",
                    fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Удалить дело?") }, text = { Text(task.title) },
        confirmButton = { TextButton(onClick = { plan.put(task, remove = true); onClose() }) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Отмена") } })
}
