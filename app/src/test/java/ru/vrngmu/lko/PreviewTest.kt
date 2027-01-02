package ru.vrngmu.lko

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.vrngmu.lko.data.api.*
import ru.vrngmu.lko.data.parser.*
import ru.vrngmu.lko.ui.screens.*
import ru.vrngmu.lko.ui.theme.VrngmuLkoTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewTest {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun capture(name: String) {
        ui.waitForIdle()
        val image = ui.runOnIdle {
            val view = ui.activity.findViewById<android.view.View>(android.R.id.content)
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                view.draw(android.graphics.Canvas(it))
            }
        }
        val dir = File("build/preview").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "w800dp-h1100dp-port-mdpi")
    fun portrait() = exercise("portrait")
    @Test @Config(qualifiers = "w1180dp-h820dp-land-mdpi")
    fun landscape() = exercise("landscape")
    @Test fun schedule() {
        StudyPlan(ui.activity, "preview").placeControls(true)
        exercise("")
    }
    @Test fun topLayout() = exercise("", upper = true)
    @Test fun guide() = exercise("", tour = true)
    @Test fun monthScrollTop() = exercise("", scrollTest = true)
    @Test fun monthScrollBottom() {
        StudyPlan(ui.activity, "preview").placeControls(true)
        exercise("", scrollTest = true)
    }
    @Test fun phoneWeek() {
        ui.setContent { VrngmuLkoTheme {
            ProgressScreen(3, { _,_ -> emptyList() }, { _,_ -> error("No grade required") },
                loadWeek = { monday ->
                    listOf("Патологическая анатомия", "Фармакология", "Общая хирургия",
                        "Клиническая лабораторная диагностика", "Гигиена").mapIndexed { i, name ->
                        val d = monday.plusDays(i.toLong())
                        val marks = listOf(emptyList(), listOf("Н","4"), listOf("8","10","4","5"),
                            listOf("5"), listOf("4"))[i]
                        WeekSubject(name, mapOf(d to JournalDay(JournalKey(d,name),name,marks)), listOf("Рейтинг 84"))
                    }
                }, loadWeekDetails = {
                    listOf(WeekLesson(emptyList(),"Тема лекции","Иванова","","Присутствовал","84","",""))
                })
        } }
        ui.onNodeWithText("За неделю").performClick()
        ui.mainClock.advanceTimeBy(800)
        ui.onNodeWithText("—").assertDoesNotExist()
        ui.onNodeWithContentDescription("без оценки", substring = true).assertIsDisplayed()
        capture("phoneWeek")
        ui.onNodeWithText("Сводка").performClick()
        ui.onAllNodesWithText("Рейтинг 84").onFirst().assertIsDisplayed()
        ui.onNodeWithContentDescription("без оценки", substring = true).performClick()
        ui.mainClock.advanceTimeBy(800)
        ui.onNodeWithText("Тема лекции").assertIsDisplayed()
    }
    @Test fun signIn() {
        ui.setContent { VrngmuLkoTheme {
            LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Ready(false), {}, {}, {}) { _,_,_,_ -> }
        } }
        capture("login")
    }
    @Test fun opening() {
        ui.setContent { VrngmuLkoTheme {
            LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Loading, {}, {}, {}) { _,_,_,_ -> }
        } }
        capture("opening")
    }

    @Test @Config(qualifiers = "w800dp-h1100dp-port-mdpi")
    fun portraitProfile() = exercise("portrait", true)
    @Test @Config(qualifiers = "w1180dp-h820dp-land-mdpi")
    fun landscapeProfile() = exercise("landscape", true)
    private fun exercise(tablet: String, profilePhoto: Boolean = false, upper: Boolean = false,
                         tour: Boolean = false, scrollTest: Boolean = false) {
        // Keep the scroll fixture away from the month boundary so all seven
        // days are cached and the list really overflows on every test date.
        val date = if (scrollTest || tour) LocalDate.of(2026, 11, 17) else LocalDate.now(ZoneId.of("Europe/Moscow"))
        val month = YearMonth.from(date)
        val group = "Лечебное дело · 301"
        val table = Timetable(LkoNetworkClient())
        val rows = JsonArray()
        val grades = mutableMapOf<JournalKey, List<String>>()
        for (day in 1..month.lengthOfMonth()) {
            val d = month.atDay(day)
            if (d != date && d.dayOfWeek.value >= 6) continue
            listOf("Патологическая анатомия", "Фармакология", "Общая хирургия").take(
                if (d == date) 3 else 1 + day % 3
            ).forEachIndexed { i, subject ->
                rows.add(JsonObject().apply {
                    addProperty("date", d.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")))
                    addProperty("group", group)
                    addProperty("discipline", if (i == 0 && d != date && day % 3 == 2)
                        "Практика по получению профессиональных умений и навыков диагностического профиля" else subject)
                    addProperty("startTime", listOf("08:30","10:20","13:00")[i])
                    addProperty("endTime", listOf("10:05","11:55","14:35")[i])
                    addProperty("classroom", listOf("Ауд. 205","Лекционный зал","Корпус 2, ауд. 14")[i])
                    addProperty("groupType", when {
                        i == 1 -> "Зачет"
                        i == 2 -> "Экзамен"
                        d == date -> "Практические занятия"
                        else -> "Групповые консультации"
                    })
                    add("teachers", JsonArray().apply { add(listOf("Иванова-Воскресенская Екатерина Александровна","Петров И. Б.","Смирнова Е. А.")[i]) })
                })
                if ((d == date || d < date && day % 3 != 1) && i == 0) {
                    val name = if (d != date && day % 3 == 2)
                        "Практика по получению профессиональных умений и навыков диагностического профиля" else subject
                    grades[JournalKey(d,name.lowercase())] = if (d == date) listOf("10", "8") else listOf("10", "8", "6", "5")
                }
            }
        }
        grades[JournalKey(date, "фармакология")] = listOf("Н")
        grades[JournalKey(date, "общая хирургия")] = listOf("8", "4", "5", "10")
        fun seed(name: String, data: Map<*, *>) {
            val field = Timetable::class.java.getDeclaredField(name).apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            (field.get(table) as MutableMap<Any?, Any?>).putAll(data)
        }
        seed("cache", mapOf(PageKey(false, group, month) to LkoParser.parseScheduleEvents(rows)))
        seed("journals", mapOf(month to (System.nanoTime() to grades)))
        val show = mutableStateOf(false)
        val exam = mutableStateOf(false)
        val sample = LkoParser.parseScheduleEvents(rows).first { it.localDate() == date }
        ui.setContent { VrngmuLkoTheme {
            Cabinet(emptyList(), {}, introduce = tour, studentName = "Анна Морозова", studentGroup = "301") { page, open ->
                if (page == "schedule") ScheduleScreen(table, group, {},
                    Clock.fixed(date.atTime(9, 15).atZone(campusZone).toInstant(), campusZone))
                else if (page == "progress") ProgressScreen(3, { p, _ ->
                    if (p != month) emptyList() else listOf(
                        "Патологическая анатомия" to listOf("10","8","6","5","3","4","5","5"),
                        "Фармакология" to listOf("4","5","4","5"),
                        "Общая хирургия" to listOf("5","5","4","4","5","5"),
                        "Патологическая физиология" to listOf("5","4","3","5"),
                        "Лучевая диагностика" to listOf("4","5","5")
                    ).flatMapIndexed { index, (name, values) ->
                        values.chunked(2).mapIndexed { i, marks ->
                            JournalDay(JournalKey(date.minusDays((i * 3 + index).toLong()), name.lowercase()), name, marks, rating = listOf("91,4", "72", "89", "84,25", "100")[index])
                        }
                    }
                }, { day, i ->
                    GradeLesson(ScoreDetail(day.values[i], "Воспаление", "08:30"), sample)
                }, loadWeek = { monday ->
                    listOf("Патологическая анатомия", "Фармакология", "Общая хирургия",
                        "Патологическая физиология", "Лучевая диагностика", "Биохимия").mapIndexed { i, name ->
                        val d = monday.plusDays(i.toLong())
                        val marks = listOf(listOf("Н","4"), listOf("5"), listOf("8","10","4","5"), listOf("Н"),
                            listOf("3"), emptyList())[i]
                        WeekSubject(name, mapOf(d to JournalDay(JournalKey(d, name.lowercase()), name, marks)))
                    }
                })
                else if (page == "book") {
                    fun grade(subject: String, value: String) = ru.vrngmu.lko.data.model.Grade(
                        disciplineName = subject, gradeValue = value, type = "Экзамен", date = "22.06.2026",
                        hours = "108", credits = "3", teacher = "Иванова А. В."
                    )
                    GradesScreen(listOf(
                        ru.vrngmu.lko.data.model.SemesterGrades(semesterNum = 4, courseNum = 2,
                            grades = listOf(grade("Биохимия", "Отлично"), grade("Нормальная физиология", "Хорошо"))),
                        ru.vrngmu.lko.data.model.SemesterGrades(semesterNum = 3, courseNum = 2,
                            grades = listOf(grade("Анатомия", "Отлично").copy(date = "23.01.2026")))
                    ), true, {})
                }
                else DashboardScreen(null, emptyList(), emptyList(), {}, {}, {}, { open("book") })
            }
            if (exam.value) Box(Modifier.fillMaxSize().background(Color(0xB2293036)), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))) {
                    ExamPanel(ru.vrngmu.lko.data.model.Grade(
                        disciplineName = "Биохимия", gradeValue = "Отлично", type = "Экзамен", date = "22.06.2026",
                        hours = "108", credits = "3", teacher = "Иванова А. В.")) {}
                }
            }
            if (show.value) Box(Modifier.fillMaxSize().background(Color(0xB2293036)), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface,
                    RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))) {
                    LessonPanel(sample, ResultMark(listOf("10", "8"), false), listOf(
                        ScoreDetail("10", "Острое воспаление. Экссудативные реакции", "08:30"),
                        ScoreDetail("8", "Хроническое воспаление", "08:30"))) {}
                }
            }
        } }
        ui.onAllNodesWithText("Патологическая анатомия").onFirst().assertIsDisplayed()
        val themeBounds = ui.onNodeWithContentDescription("Светлая").fetchSemanticsNode().boundsInRoot
        val findBounds = ui.onNodeWithContentDescription("Поиск и фильтры").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(themeBounds.right <= findBounds.left &&
            themeBounds.center.y in findBounds.top..findBounds.bottom)
        if (tour) {
            ui.onNodeWithText("7д").assertIsSelected()
            capture("intro")
            ui.onNodeWithText("Внизу").performClick()
            ui.onNodeWithText("Далее").performClick()
            capture("legend")
            ui.onNodeWithText("Далее").performClick()
            capture("pencil")
            ui.onNodeWithText("Далее").performClick()
            capture("notes")
            ui.onNodeWithText("Пропустить").performClick()
            return
        }
        if (scrollTest) {
            val bottom = StudyPlan(ui.activity, "preview").bottomControls
            val list = ui.onNodeWithTag("scheduleList")
            ui.onNodeWithText("30д").performClick()
            ui.onNodeWithTag("monthArea").assertIsDisplayed()
            list.performTouchInput { swipe(center.copy(y = height * .78f), center.copy(y = height * .10f), 250L) }
            ui.waitForIdle()
            org.junit.Assert.assertTrue(ui.onAllNodesWithTag("monthArea").fetchSemanticsNodes()
                .none { it.boundsInRoot.height > 0 })
            if (bottom) ui.onNodeWithText("30д").assertIsDisplayed().assertIsSelected()
            capture(if (bottom) "scrollBottom" else "scrollTop")
            list.performScrollToIndex(0)
            ui.onNodeWithTag("monthArea").assertIsDisplayed()
            ui.onNodeWithText("30д").assertIsSelected()
            if (bottom) {
                ui.onNodeWithText("7д").performClick()
                ui.onNodeWithTag("weekArea").assertIsDisplayed()
                ui.onNodeWithContentDescription("Развернуть календарь").assertIsDisplayed()
                list.performTouchInput { swipe(center.copy(y = height * .78f), center.copy(y = height * .10f), 250L) }
                ui.waitForIdle()
                capture("scrolledWeek")
                // LazyColumn can keep a previously visible header composed for reuse.
                // Its bounds must be outside the viewport in either case.
                org.junit.Assert.assertTrue(ui.onAllNodesWithContentDescription("Развернуть календарь")
                    .fetchSemanticsNodes().all { it.boundsInRoot.bottom <= 0f || it.boundsInRoot.height == 0f })
                ui.onNodeWithTag("weekArea").assertDoesNotExist()
                ui.onNodeWithText("7д").assertIsDisplayed()
                // Reach the last card, wait through the whole dock animation and
                // verify that resizing did not look like a reverse gesture.
                list.performTouchInput { swipe(center.copy(y = height * .78f), center.copy(y = height * .10f), 250L) }
                ui.mainClock.advanceTimeBy(900)
                ui.waitForIdle()
                ui.onNodeWithTag("weekArea").assertDoesNotExist()
                capture("weekEnd")
                list.performTouchInput { swipe(center.copy(y = height * .10f), center.copy(y = height * .78f), 250L) }
                ui.waitForIdle()
                ui.onNodeWithTag("weekArea").assertIsDisplayed()
            }
            return
        }
        if (upper) {
            val top = ui.onNodeWithText("1д").fetchSemanticsNode().boundsInRoot.bottom
            val lesson = ui.onNodeWithText("Патологическая анатомия").fetchSemanticsNode().boundsInRoot.top
            org.junit.Assert.assertTrue(top < lesson)
            capture("top")
            return
        }
        if (tablet.isNotEmpty()) {
            ui.onNodeWithContentDescription("Добавить дело").assertDoesNotExist()
            ui.onNodeWithText("30д").performClick()
            ui.onNode(hasText(date.dayOfMonth.toString()) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton)).performClick()
            val calendar = ui.onNodeWithText("30д").fetchSemanticsNode().boundsInRoot
            val lesson = ui.onAllNodesWithText("Патологическая анатомия").onFirst().fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertTrue(calendar.right < lesson.left)
            if (profilePhoto) {
                ui.onAllNodesWithText("Личный кабинет").onFirst().performClick()
                ui.onNodeWithText("Услуги").assertIsDisplayed()
                capture(tablet+"Profile")
                return
            }
            capture(tablet)
            // Changing the selected day must also retire the old badge in the other pane.
            fun pickDay(day: Int) = ui.onNode(hasText(day.toString()) and SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton)).performClick()
            val alternate = (1..month.lengthOfMonth()).first {
                it % 3 == 2 && month.atDay(it).dayOfWeek.value < 6 && month.atDay(it) != date
            }
            ui.onNodeWithText("Сейчас").assertIsDisplayed()
            pickDay(alternate)
            ui.onNodeWithText("Сейчас").assertDoesNotExist()
            ui.onNodeWithText("Весь месяц").performClick()
            val pane = ui.onNodeWithTag("scheduleList")
            pane.performScrollToIndex(18)
            ui.onNodeWithText("30д").assertIsSelected()
            pickDay(date.dayOfMonth)
            ui.onNodeWithText("Сейчас").assertIsDisplayed()
            ui.onAllNodesWithText("Успеваемость").onFirst().performClick()
            ui.mainClock.advanceTimeBy(800)
            ui.onNodeWithText("По предметам").assertIsDisplayed()
            ui.mainClock.advanceTimeBy(100)
            ui.onAllNodesWithText("Личный кабинет").onFirst().performClick()
            ui.mainClock.advanceTimeBy(800)
            ui.onNodeWithText("Услуги").assertIsDisplayed()
            ui.onAllNodesWithText("Успеваемость").onFirst().performClick()
            ui.onNodeWithText("По предметам").assertIsDisplayed()
            capture(tablet+"Journal")
            ui.onNodeWithText("За неделю").performClick()
            ui.mainClock.advanceTimeBy(800)
            ui.onNodeWithText("Дисциплина").assertIsDisplayed()
            ui.onAllNodesWithText("Н").onFirst().assertIsDisplayed()
            val fourth = ui.onAllNodesWithText("5").onLast().assertIsDisplayed().fetchSemanticsNode()
            val nextRow = ui.onNodeWithText("Патологическая физиология").fetchSemanticsNode()
            check(fourth.boundsInRoot.bottom <= nextRow.boundsInRoot.top)
            capture(tablet+"Week")
            ui.onNodeWithContentDescription("Предыдущая неделя").performClick()
            ui.onNodeWithText("Сегодня").performClick()
            ui.onNodeWithText("По предметам").performClick()
            return
        }
        capture("day")
        ui.onNodeWithText("30д").performClick()
        ui.onNode(hasText(date.dayOfMonth.toString()) and SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton)).performClick()
        ui.onNodeWithText("30д").assertIsSelected()
        ui.onNodeWithContentDescription("Отметить дни").performClick()
        fun dateCell(n: Int) = ui.onNode(hasText(n.toString()) and SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton))
        dateCell(12).performClick()
        dateCell(16).performClick()
        dateCell(17).performClick()
        capture("editing")
        ui.onNodeWithContentDescription("Готово").performClick()
        capture("month")
        ui.onNodeWithContentDescription("Свернуть календарь").performClick()
        ui.onNodeWithText("1д").assertIsSelected()
        ui.waitForIdle()
        ui.mainClock.autoAdvance = false
        ui.onNodeWithContentDescription("Светлая").performClick()
        ui.mainClock.advanceTimeBy(235)
        capture("wave")
        ui.mainClock.autoAdvance = true
        ui.onNodeWithContentDescription("Светлая").assertIsSelected()
        capture("light")
        val tools = ui.onNodeWithText("1д").fetchSemanticsNode().boundsInRoot
        val week = ui.onNodeWithTag("weekArea").fetchSemanticsNode().boundsInRoot
        val search = ui.onNodeWithContentDescription("Поиск и фильтры").fetchSemanticsNode().boundsInRoot
        val lessonBounds = ui.onNodeWithText("Патологическая анатомия").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(search.bottom <= lessonBounds.top && lessonBounds.bottom < week.top && week.bottom <= tools.top)
        ui.onNodeWithTag("weekArea").performTouchInput { swipeLeft() }
        ui.onNodeWithText("Расписание").performClick()
        ui.onNodeWithContentDescription("Поиск и фильтры").performClick()
        capture("search")
        ui.onNodeWithContentDescription("Поиск и фильтры").performClick()
        ui.onNodeWithText("7д").performClick()
        val bottom = ui.onNodeWithText("7д").fetchSemanticsNode().boundsInRoot.top
        ui.onRoot().performTouchInput { swipe(androidx.compose.ui.geometry.Offset(200f, 550f), androidx.compose.ui.geometry.Offset(200f, 70f), 400L) }
        ui.waitForIdle()
        org.junit.Assert.assertEquals(bottom, ui.onNodeWithText("7д").fetchSemanticsNode().boundsInRoot.top, 1f)
        ui.onNodeWithText("Расписание").performClick()
        ui.onNodeWithContentDescription("Развернуть календарь").performClick()
        ui.onNode(hasText(date.dayOfMonth.toString()) and SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton)).performClick()
        capture("monthLight")
        val past = (1..month.lengthOfMonth()).first { it % 3 == 2 && month.atDay(it).dayOfWeek.value < 6 && month.atDay(it) != date }
        dateCell(past).performClick()
        ui.onNodeWithText("Сейчас", substring = true).assertDoesNotExist()
        ui.onNodeWithContentDescription("Свернуть календарь").performClick()
        capture("usual")
        ui.onNodeWithText("Перерыв · 15 мин").assertExists()
        ui.onNodeWithText("Перерыв · 1 ч 5 мин").assertExists()
        val sizes = listOf("Практика по получению профессиональных умений и навыков диагностического профиля", "Фармакология", "Общая хирургия").map {
            ui.onNodeWithText(it).fetchSemanticsNode().size.height
        }
        org.junit.Assert.assertEquals(1, sizes.distinct().size)
        ui.onNodeWithText("Расписание").performClick()
        ui.onNodeWithContentDescription("Развернуть календарь").performClick()
        ui.onNodeWithContentDescription("Свернуть календарь").performClick()
        ui.onNodeWithContentDescription("Добавить дело").assertDoesNotExist()
        ui.runOnIdle { show.value = true }
        ui.onNodeWithText("Подробнее").assertDoesNotExist()
        ui.onNodeWithText("ПРЕПОДАВАТЕЛЬ").assertDoesNotExist()
        ui.onNodeWithContentDescription("Преподаватель").assertExists()
        capture("details")
        ui.runOnIdle { show.value = false }
        ui.onAllNodesWithText("Успеваемость").onFirst().performClick()
        ui.onNodeWithText("Патологическая анатомия").assertIsDisplayed()
        capture("grades")
        ui.onNodeWithText("Рейтинг").performClick()
        ui.onNodeWithText("91,4").assertExists()
        capture("ratings")
        ui.onNodeWithText("Патологическая анатомия").performClick()
        ui.onNodeWithContentDescription("Свернуть").assertExists()
        capture("expanded")
        ui.onNodeWithText("Зачётка").assertDoesNotExist()
        ui.onAllNodesWithText("Личный кабинет").onFirst().performClick()
        ui.onNodeWithText("Зачётка").performClick()
        ui.onNodeWithText("Биохимия").assertIsDisplayed()
        capture("book")
        ui.runOnIdle { exam.value = true }
        capture("exam")
        ui.runOnIdle { exam.value = false }
        ui.onNodeWithText("Биохимия").performClick()
        ui.onNodeWithText("Иванова А. В.").assertExists()
        ui.onNodeWithContentDescription("Закрыть").performClick()
        ui.onNode(hasText("3 семестр") and hasClickAction()).performClick()
        ui.onNodeWithText("Биохимия").assertDoesNotExist()
        ui.onNodeWithText("Анатомия").assertIsDisplayed()
        ui.onAllNodesWithText("Успеваемость").onFirst().performClick()
        ui.onNodeWithContentDescription("Тёмная").performClick()
        capture("gradesDark")
        ui.onNodeWithContentDescription("Светлая").performClick()
        ui.onNode(hasText("Личный кабинет") and SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role,
            androidx.compose.ui.semantics.Role.Tab)).performClick()
        ui.onNodeWithText("Зачётка").assertIsDisplayed()
        ui.onNodeWithText("Услуги").assertIsDisplayed()
        capture("cabinetLight")
        ui.onNodeWithContentDescription("Тёмная").performClick()
        capture("cabinetDark")
        ui.onNode(hasText("Расписание") and SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role,
            androidx.compose.ui.semantics.Role.Tab)).performClick()
        ui.onNodeWithText("Фармакология").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Закрыть").assertExists()
        ui.onNodeWithContentDescription("Закрыть").performClick()
        ui.onNodeWithText("Стопкой").assertDoesNotExist()
        ui.onNodeWithText("Дальше").assertDoesNotExist()
    }
}

