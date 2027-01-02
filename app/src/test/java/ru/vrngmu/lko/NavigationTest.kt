package ru.vrngmu.lko

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.LocalDate
import java.time.ZoneId
import ru.vrngmu.lko.data.api.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.vrngmu.lko.ui.screens.*
import ru.vrngmu.lko.ui.theme.VrngmuLkoTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class NavigationTest {
    @get:Rule val ui = createComposeRule()

    private fun tab(name: String) = ui.onNode(hasText(name) and
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    @Test fun themeMenuChangesPaletteAndRestoresSystemMode() {
        ui.setContent {
            VrngmuLkoTheme {
                ru.vrngmu.lko.ui.theme.ThemeMenu()
                Text(if (ru.vrngmu.lko.ui.theme.night) "night" else "day")
            }
        }
        ui.onNodeWithContentDescription("Как в системе").assertDoesNotExist()
        for ((label, result) in listOf("Тёмная" to "night", "Светлая" to "day", "Светлая" to "day")) {
            ui.onNodeWithContentDescription(label).performClick().assertIsSelected()
            ui.onNodeWithText(result).assertExists()
        }
    }

    @Test fun failedSectionCanRetryInPlace() {
        var tried = false
        ui.setContent { VrngmuLkoTheme {
            SectionContent(ru.vrngmu.lko.ui.viewmodel.SectionState.Failed, "Приказы", { tried = true }) {
                Text("Приказов нет")
            }
        } }
        ui.onNodeWithText("Приказов нет").assertDoesNotExist()
        ui.onNodeWithText("Повторить").performClick()
        ui.runOnIdle { org.junit.Assert.assertTrue(tried) }
    }

    @Test fun emptyScheduleViewportSwipesByCurrentPeriod() {
        val table = Timetable(LkoNetworkClient())
        val clock = java.time.Clock.fixed(java.time.Instant.parse("2026-06-10T09:00:00Z"), ZoneId.of("Europe/Moscow"))
        ui.setContent { VrngmuLkoTheme { ScheduleScreen(table, "", {}, clock) } }
        fun slide(left: Boolean) {
            ui.onNodeWithTag("scheduleList").performTouchInput {
                val a = percentOffset(.82f, .94f)
                val b = percentOffset(.18f, .94f)
                if (left) swipe(a, b, 300) else swipe(b, a, 300)
            }
        }
        slide(true)
        ui.onNodeWithText("11").assertIsSelected()
        tab("7д").performClick()
        slide(false)
        ui.onNodeWithText("4").assertIsSelected()
        tab("30д").performClick()
        slide(true)
        ui.onNodeWithText("Июль 2026").assertExists()
        slide(false)
        ui.onNodeWithText("Июнь 2026").assertExists()
    }

    @Test fun dragAlongDatesCommitsOnceOnRelease() {
        val day = LocalDate.of(2026, 6, 1)
        val choices = mutableListOf<LocalDate>()
        ui.setContent {
            VrngmuLkoTheme {
                CalendarGrid(day, day, false, emptySet(), emptySet()) { choices.add(it) }
            }
        }
        val start = ui.onNodeWithText("1")
        val end = ui.onNodeWithText("5")
        val delta = end.fetchSemanticsNode().boundsInRoot.center - start.fetchSemanticsNode().boundsInRoot.center
        start.performTouchInput { swipe(center, center + delta, 360) }
        ui.runOnIdle { org.junit.Assert.assertEquals(listOf(day.plusDays(4)), choices) }
    }

    @Test fun scheduleReselectReturnsTodayButTabSwitchPreservesDateAndMode() {
        val table = Timetable(LkoNetworkClient())
        val today = LocalDate.now(ZoneId.of("Europe/Moscow"))
        ui.setContent {
            VrngmuLkoTheme {
                Cabinet(emptyList(), {}) { route, _ ->
                    if (route == "schedule") ScheduleScreen(table, "", {}) else Text("Профиль")
                }
            }
        }
        ui.onNodeWithContentDescription("Вперёд").performClick()
        tab("7д").performClick()
        tab("Личный кабинет").performClick()
        ui.onNodeWithText("Профиль").assertIsDisplayed()
        tab("Расписание").performClick()
        tab("7д").assertIsSelected()
        ui.onNodeWithText(today.plusDays(1).dayOfMonth.toString()).assertIsSelected()
        tab("Расписание").performTouchInput { click() }
        tab("1д").assertIsSelected()
        ui.onNodeWithText(today.dayOfMonth.toString()).assertIsSelected()
    }

    @Test fun singleLoginFormAndExplicitRememberChoice() {
        var submitted: List<Any>? = null
        ui.setContent {
            VrngmuLkoTheme {
                LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Ready(true), {}, {}, {}) { email, pass, keep, alerts ->
                    submitted = listOf(email, pass, keep, alerts)
                }
            }
        }
        ui.onNodeWithText("Войти по HTTPS").assertDoesNotExist()
        ui.onNodeWithText("Открыть архив HAR").assertDoesNotExist()
        ui.onNodeWithText("Войти").assertIsNotEnabled()
        ui.onNodeWithText("E-mail или логин").performTextInput("student")
        ui.onNodeWithText("Пароль").performTextInput("sample")
        ui.onNodeWithText("Запомнить меня").assertIsOn()
        ui.onNodeWithText("Уведомления об оценках").assertIsOff().performClick()
        ui.onNodeWithText("Сайт без шифрования", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Войти").assertIsEnabled().performClick()
        ui.onNodeWithText("Продолжить").assertDoesNotExist()
        ui.onNodeWithText("Войти через HTTP?").assertDoesNotExist()
        org.junit.Assert.assertEquals(listOf("student", "sample", true, true), submitted)
    }

    @Test fun keyboardNextAndDoneSubmitWithoutRemembering() {
        var submitted = false
        ui.setContent {
            VrngmuLkoTheme {
                LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Ready(false), {}, {}, {}) { _, _, keep, alerts ->
                    submitted = !keep && !alerts
                }
            }
        }
        ui.onNodeWithText("E-mail или логин").performTextInput("student")
        ui.onNodeWithText("Запомнить меня").assertIsOn().performClick()
        ui.onNodeWithText("Уведомления об оценках").assertDoesNotExist()
        ui.onNodeWithText("E-mail или логин").performImeAction()
        ui.onNodeWithText("Пароль").assertIsFocused().performTextInput("test")
        ui.onNodeWithText("Войти").assertIsEnabled()
        ui.onNodeWithText("Пароль").performImeAction()
        ui.runOnIdle { org.junit.Assert.assertTrue(submitted) }
    }

    @Test fun loginHasNoOverflowMenu() {
        ui.setContent { VrngmuLkoTheme {
            LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Ready(true), {}, {}, {}) { _, _, _, _ -> }
        } }
        ui.onNodeWithContentDescription("Ещё").assertDoesNotExist()
        ui.onNodeWithText("Открыть архив HAR").assertDoesNotExist()
        ui.onNodeWithText("Соединение не защищено", substring = true).assertDoesNotExist()
    }

    @Test fun firstUseDefaultsToTopAndPersistsSelection() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val p = StudyPlan(ctx,"first")
        org.junit.Assert.assertFalse(p.bottomControls)
        org.junit.Assert.assertFalse(p.guideDone)
        val table = Timetable(LkoNetworkClient())
        ui.setContent { VrngmuLkoTheme {
            Cabinet(emptyList(), {}, introduce = true, studentId = "first") { _, _ ->
                ScheduleScreen(table, "", {})
            }
        } }
        ui.onNodeWithTag("weekArea").assertIsDisplayed()
        tab("1д").assertIsSelected()
        ui.onNodeWithText("Внизу").performClick()
        ui.onNodeWithText("Далее").performClick()
        ui.onNodeWithContentDescription("Свернуть подсказку").performClick()
        ui.onNodeWithContentDescription("Раскрыть подсказку").performClick()
        ui.onNodeWithText("Далее").performClick()
        tab("30д").assertIsSelected()
        ui.onNodeWithContentDescription("Отметить дни").assertIsDisplayed()
        repeat(2) { ui.onNodeWithText("Далее").performClick() }
        ui.onNodeWithText("Готово").performClick()
        tab("1д").assertIsSelected()
        ui.onNodeWithText("Пропустить").assertDoesNotExist()
        val restored = StudyPlan(ctx,"first")
        org.junit.Assert.assertTrue(restored.bottomControls && restored.guideDone)
    }

    @Test fun directoryFieldDoesNotMoveOnTyping() {
        val table = Timetable(LkoNetworkClient())
        ui.setContent { VrngmuLkoTheme { Directory(table, "301", false, {}, {}) {} } }
        val field = ui.onNode(hasSetTextAction())
        val y = field.fetchSemanticsNode().boundsInRoot.top
        field.performTextInput("А")
        ui.onNodeWithText("Введите хотя бы два символа").assertDoesNotExist()
        org.junit.Assert.assertEquals(y, field.fetchSemanticsNode().boundsInRoot.top, 1f)
        ui.onNodeWithText("Преподаватель").performClick()
        field.performTextInput("И")
        org.junit.Assert.assertEquals(y, field.fetchSemanticsNode().boundsInRoot.top, 1f)
    }

    @Test fun tabsWorkOnFirstTapAndFromNestedScreen() {
        ui.setContent {
            VrngmuLkoTheme {
                Cabinet(emptyList(), {}) { route, open ->
                    when (route) {
                        "dashboard" -> DashboardScreen(null, emptyList(), emptyList(),
                            { open("services") }, {}, {}, { open("book") })
                        "book" -> Text("Итоги семестров")
                        "progress" -> Text("Мои оценки")
                        "services" -> Text("Заявления")
                        else -> Text("Календарь")
                    }
                }
            }
        }
        ui.onNodeWithText("Календарь").assertIsDisplayed()
        tab("Успеваемость").performClick().assertIsSelected()
        ui.onNodeWithText("Мои оценки").assertIsDisplayed()
        tab("Личный кабинет").performTouchInput { click() }
        ui.onNodeWithText("Зачётка").performClick()
        ui.onNodeWithText("Итоги семестров").assertIsDisplayed()
        ui.onNodeWithContentDescription("В кабинет").performClick()
        ui.onNodeWithText("Услуги").assertIsDisplayed().performClick()
        ui.onNodeWithText("Заявления").assertIsDisplayed()
        tab("Личный кабинет").performTouchInput { click() }
        ui.onNodeWithText("Услуги").assertIsDisplayed()
        tab("Расписание").performTouchInput { click() }
        ui.onNodeWithText("Календарь").assertIsDisplayed()
        tab("Личный кабинет").performClick().assertIsSelected()
        ui.onNodeWithText("Услуги").assertIsDisplayed()
    }

    @Test fun loginPersistsByDefaultWithoutEnablingAlerts() {
        var saved = false
        ui.setContent { VrngmuLkoTheme {
            LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Ready(false), {}, {}, {}) { _, _, keep, alerts ->
                saved = keep && !alerts
            }
        } }
        ui.onNodeWithText("E-mail или логин").performTextInput("student")
        ui.onNodeWithText("Пароль").performTextInput("sample")
        ui.onNodeWithText("Войти").performClick()
        ui.runOnIdle { org.junit.Assert.assertTrue(saved) }
    }

    @Test fun onlyDatesOfThisMonthAreSelectable() {
        val date = androidx.compose.runtime.mutableStateOf(LocalDate.of(2026, 2, 1))
        ui.setContent { VrngmuLkoTheme {
            CalendarGrid(date.value, date.value, true, emptySet(), emptySet()) { date.value = it }
        } }
        for (start in listOf(LocalDate.of(2026, 2, 1), LocalDate.of(2028, 2, 1),
                             LocalDate.of(2026, 4, 1), LocalDate.of(2026, 8, 1))) {
            ui.runOnIdle { date.value = start }
            ui.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
                .assertCountEquals(start.lengthOfMonth())
            ui.onNodeWithText(start.lengthOfMonth().toString()).performClick().assertIsSelected()
            ui.runOnIdle { org.junit.Assert.assertEquals(start.withDayOfMonth(start.lengthOfMonth()), date.value) }
        }
    }

    @Test fun monthStaysOpenAndRemembersDayWhenSwitchingTabs() {
        val table = Timetable(LkoNetworkClient())
        ui.setContent { VrngmuLkoTheme {
            Cabinet(emptyList(), {}) { route, _ ->
                if (route == "schedule") ScheduleScreen(table, "", {}) else Text("Оценки")
            }
        } }
        tab("30д").performClick()
        ui.onNodeWithText("12").performClick().assertIsSelected()
        tab("30д").assertIsSelected()
        tab("Успеваемость").performClick()
        tab("Расписание").performClick()
        tab("30д").assertIsSelected()
        ui.onNodeWithText("12").assertIsSelected()
        ui.onNodeWithText("28").performClick().assertIsSelected()
        ui.onNodeWithText("Весь месяц").performClick()
        ui.onNodeWithText("Убрать фильтры").assertDoesNotExist()
        ui.onNodeWithContentDescription("Настройки расписания").assertDoesNotExist()
    }

    @Test fun gradeHistoryFromMultipleYearsSurvivesWeekNavigation() {
        val now = java.time.YearMonth.now(ZoneId.of("Europe/Moscow"))
        ui.setContent { VrngmuLkoTheme {
            ProgressScreen(2, { month, _ ->
                if (month == now || month == now.minusYears(1)) {
                    val key = ru.vrngmu.lko.data.parser.JournalKey(month.atDay(1), "хирургия")
                    listOf(JournalDay(key, "Хирургия", listOf("5", "4")))
                } else emptyList()
            }, { _, _ -> error("No grade selected") }, loadWeek = { emptyList() })
        } }
        ui.onAllNodesWithText("5", useUnmergedTree = true).assertCountEquals(1)
        ui.onNodeWithText("Все годы").performClick()
        ui.onAllNodesWithText("5", useUnmergedTree = true).assertCountEquals(2)
        ui.onNodeWithText("Хирургия").performClick()
        ui.onNodeWithContentDescription("Свернуть").assertExists()
        ui.onNodeWithText("Зачётка").assertDoesNotExist()
        tab("За неделю").performClick()
        ui.onNodeWithContentDescription("Следующая неделя").assertExists()
        tab("По предметам").performClick()
        ui.onNodeWithContentDescription("Свернуть").assertExists()
        ui.onAllNodesWithText("5", useUnmergedTree = true).assertCountEquals(2)
    }

    @Test fun calendarChevronRestoresWeekOrChosenDay() {
        val table = Timetable(LkoNetworkClient())
        ui.setContent { VrngmuLkoTheme { ScheduleScreen(table, "", {}) } }
        tab("7д").performClick()
        ui.onNodeWithContentDescription("Развернуть календарь").performClick()
        tab("30д").assertIsSelected()
        ui.onNodeWithContentDescription("Свернуть календарь").performClick()
        tab("7д").assertIsSelected()
        ui.onNodeWithContentDescription("Развернуть календарь").performClick()
        ui.onNodeWithText("17").performClick()
        tab("30д").assertIsSelected()
        ui.onNodeWithContentDescription("Свернуть календарь").performClick()
        tab("1д").assertIsSelected()
        ui.onNodeWithText("17").assertIsSelected()
    }

    @Test fun journalOpensTheTappedGradeAndHandlesRetry() {
        val now = java.time.YearMonth.now(ZoneId.of("Europe/Moscow"))
        val key = ru.vrngmu.lko.data.parser.JournalKey(now.atDay(1), "хирургия")
        val day = JournalDay(key, "Хирургия", listOf("8", "8"))
        var requests = 0
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        ui.setContent { VrngmuLkoTheme {
            ProgressScreen(1, { p, _ -> if (p == now) listOf(day) else emptyList() },
                { item, i ->
                    gate.await()
                    if (++requests == 1) throw java.io.IOException()
                    GradeLesson(ru.vrngmu.lko.data.parser.ScoreDetail(item.values[i], "Тема " + (i + 1), "12:15"), null)
                })
        } }
        ui.onNodeWithContentDescription("запись 2", substring = true).performClick()
        ui.onNodeWithText("Оценка").assertExists()
        ui.onNodeWithText("Тема").assertExists()
        ui.onNodeWithContentDescription("Загрузка темы").assertExists()
        ui.runOnIdle { gate.complete(Unit) }
        ui.onNodeWithText("Повторить").performClick()
        ui.onNodeWithText("Тема 2").assertExists()
        ui.onNodeWithText("Тема 1").assertExists()
        ui.onNodeWithText("12:15").assertExists()
        ui.onNodeWithContentDescription("Загрузка темы").assertDoesNotExist()
        ui.onNodeWithText("Подробнее").assertDoesNotExist()
        ui.onNodeWithContentDescription("Закрыть").performClick()
        ui.onNodeWithText("Хирургия").performClick()
        ui.onNodeWithContentDescription("запись 1", substring = true).performClick()
        ui.onNodeWithText("Тема 1").assertExists()
        ui.onNodeWithText("Тема 2").assertExists()
    }

    @Test fun existingStudyTaskCanBeEditedAndRemoved() {
        val table = Timetable(LkoNetworkClient())
        StudyPlan(org.robolectric.RuntimeEnvironment.getApplication(), "test-student").put(
            StudyTask("saved", java.time.LocalDate.now(campusZone).toEpochDay(), 540, 45, "Практикум", "", false))
        ui.setContent { VrngmuLkoTheme {
            Cabinet(emptyList(), {}, studentId = "test-student") { _, _ ->
                ScheduleScreen(table, "", {})
            }
        } }
        ui.onNodeWithContentDescription("Добавить дело").assertDoesNotExist()
        ui.onNodeWithText("Практикум").assertExists().performClick()
        ui.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("Коллоквиум")
        ui.onNodeWithText("Сохранить").performClick()
        ui.onNodeWithText("Коллоквиум").assertExists()
        ui.onNodeWithContentDescription("Выполнить").performClick()
        ui.onNodeWithContentDescription("Вернуть в работу").assertExists()
        ui.onNodeWithText("Коллоквиум").performClick()
        ui.onNodeWithContentDescription("Удалить дело").performClick()
        ui.onNodeWithText("Удалить").performClick()
        ui.onNodeWithText("Моё дело").assertDoesNotExist()
        ui.onNodeWithText("Мои дела").assertDoesNotExist()
        ui.onNodeWithText("Коллоквиум").assertDoesNotExist()
    }

    @Test fun tasksPersistSeparatelyForEachProfile() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val first = StudyPlan(ctx, "one")
        val example = StudyTask("id", 1L, 540, 30, "Репетиция", "Прочитать текст", false)
        first.put(example)
        org.junit.Assert.assertEquals(listOf(example), StudyPlan(ctx, "one").tasks)
        org.junit.Assert.assertTrue(StudyPlan(ctx, "two").tasks.isEmpty())
        first.put(example, remove = true)
        org.junit.Assert.assertTrue(StudyPlan(ctx, "one").tasks.isEmpty())
    }

    @Test fun scheduleFilterPanelOpensAndPreservesSearch() {
        val table = Timetable(LkoNetworkClient())
        ui.setContent { VrngmuLkoTheme { ScheduleScreen(table, "", {}) } }
        ui.onNodeWithContentDescription("Поиск и фильтры").performClick()
        ui.onNodeWithContentDescription("Группа или преподаватель").assertExists()
        ui.onNodeWithContentDescription("Обновить").assertExists()
        ui.onNodeWithText("Все").assertExists()
        ui.onNode(hasSetTextAction()).performTextInput("Гистология")
        ui.onNodeWithContentDescription("Поиск и фильтры").performClick()
        ui.onNodeWithText("Гистология").assertExists()
        ui.onNodeWithContentDescription("Поиск и фильтры").performClick()
        ui.onNodeWithContentDescription("Очистить").performClick()
        ui.onNodeWithText("Гистология").assertDoesNotExist()
    }

    @Test fun previousYearRetriesAndSemesterRowsShowTheirTeacher() {
        val now = java.time.YearMonth.now(ZoneId.of("Europe/Moscow"))
        val year = (if (now.monthValue >= 9) now.year else now.year - 1) - 1
        val autumn = java.time.YearMonth.of(year, 10)
        val spring = java.time.YearMonth.of(year + 1, 3)
        var calls = 0
        ui.setContent { VrngmuLkoTheme {
            ProgressScreen(3, { month, force ->
                if (month == autumn && ++calls == 1) throw java.io.IOException()
                if (month == autumn || month == spring) {
                    val subject = if (month == autumn) "Биохимия" else "Физиология"
                    listOf(JournalDay(ru.vrngmu.lko.data.parser.JournalKey(month.atDay(4), subject.lowercase()),
                        subject, listOf("5"), listOf("Петров А. В.")))
                } else emptyList()
            }, { _, _ -> GradeLesson(ru.vrngmu.lko.data.parser.ScoreDetail("5", "Липиды", "08:30"), null) })
        } }
        ui.onNodeWithContentDescription("Выбор учебного года").performClick()
        ui.onNodeWithText("$year/${year + 1}").performClick()
        ui.mainClock.advanceTimeBy(600)
        ui.onNodeWithText("Физиология").assertExists()
        ui.onNodeWithText("Биохимия").assertExists()
        ui.runOnIdle { org.junit.Assert.assertEquals(2, calls) }
        ui.onNodeWithText("Семестр").performClick()
        ui.onNodeWithText("3 семестр").performClick()
        ui.onNodeWithText("Физиология").assertDoesNotExist()
        ui.onNodeWithText("Биохимия").performClick()
        ui.onNodeWithContentDescription("запись 1", substring = true).performTouchInput {
            click(androidx.compose.ui.geometry.Offset(42f, center.y))
        }
        ui.onNodeWithText("Липиды").assertExists()
        ui.onNodeWithText("Петров А. В.").assertExists()
        ui.onNodeWithContentDescription("Закрыть").performClick()
        ui.onNodeWithContentDescription("Выбор семестра").performClick()
        ui.onNodeWithText("4 семестр").performClick()
        ui.onNodeWithText("Биохимия").assertDoesNotExist()
        ui.onNodeWithText("Физиология").assertExists()
    }

    @Test fun bottomDragSelectsOneTabAndCanReturnWithoutMovingTheDock() {
        ui.setContent { VrngmuLkoTheme {
            Cabinet(emptyList(), {}) { route, _ -> Text(route) }
        } }
        fun slide(from: String, to: String) {
            val a = tab(from).fetchSemanticsNode().boundsInRoot
            val b = tab(to).fetchSemanticsNode().boundsInRoot
            tab(from).performTouchInput { swipe(center, center + (b.center - a.center), 360) }
            tab(to).assertIsSelected()
            org.junit.Assert.assertEquals(a.center.y, tab(to).fetchSemanticsNode().boundsInRoot.center.y, 1f)
        }
        slide("Расписание", "Успеваемость")
        ui.onNodeWithText("progress").assertIsDisplayed()
        slide("Успеваемость", "Личный кабинет")
        ui.onNodeWithText("dashboard").assertIsDisplayed()
        slide("Личный кабинет", "Расписание")
        ui.onNodeWithText("schedule").assertIsDisplayed()
    }

    @Test fun calendarControlsMoveGraduallyForBothEntrypoints() {
        val table = Timetable(LkoNetworkClient())
        ui.setContent { VrngmuLkoTheme { ScheduleScreen(table, "", {}) } }
        fun top() = ui.onNodeWithTag("monthArea").fetchSemanticsNode().boundsInRoot.height
        val week = ui.onNodeWithTag("weekArea").fetchSemanticsNode().boundsInRoot
        val title = ui.onNodeWithContentDescription("Развернуть календарь").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(week.top > title.bottom)
        val anchor = tab("1д").fetchSemanticsNode().boundsInRoot.top
        val collapsed = top()
        ui.mainClock.autoAdvance = false
        tab("30д").performClick()
        ui.mainClock.advanceTimeBy(145)
        val opening = top()
        ui.mainClock.advanceTimeBy(480)
        val expanded = top()
        org.junit.Assert.assertTrue(anchor < tab("1д").fetchSemanticsNode().boundsInRoot.top)
        org.junit.Assert.assertTrue(collapsed < opening && opening < expanded)
        ui.onNodeWithContentDescription("Свернуть календарь").performClick()
        ui.mainClock.advanceTimeBy(145)
        val closing = top()
        org.junit.Assert.assertTrue(collapsed < closing && closing < expanded)
        ui.mainClock.autoAdvance = true
        tab("1д").assertIsSelected()
    }

    @Test fun calendarDraftContainsTheNoteAndExactMoscowSlot() {
        val row = ru.vrngmu.lko.data.model.ScheduleEntry(date = "23.04.2026", dayOfWeek = "",
            time = "08:15 - 10:40", type = "Практика", discipline = "Анатомия", address = "Корпус 1",
            room = "223", teacher = "Орлова А. А.", department = "", group = "")
        val event = checkNotNull(lessonEvent(row, "Взять халат"))
        org.junit.Assert.assertEquals(android.content.Intent.ACTION_INSERT, event.action)
        org.junit.Assert.assertEquals(android.provider.CalendarContract.Events.CONTENT_URI, event.data)
        fun checkTime(key: String, hh: Int, mm: Int) = org.junit.Assert.assertEquals(
            LocalDate.of(2026, 4, 23).atTime(hh, mm).atZone(campusZone).toInstant().toEpochMilli(),
            event.getLongExtra(key, -1))
        checkTime(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, 8, 15)
        checkTime(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, 10, 40)
        org.junit.Assert.assertEquals("Анатомия", event.getStringExtra(android.provider.CalendarContract.Events.TITLE))
        org.junit.Assert.assertEquals("223, Корпус 1", event.getStringExtra(android.provider.CalendarContract.Events.EVENT_LOCATION))
        org.junit.Assert.assertTrue(event.getStringExtra(android.provider.CalendarContract.Events.DESCRIPTION)!!
            .contains("Взять халат"))
        org.junit.Assert.assertNull(lessonEvent(row.copy(time = ""), ""))
        var opened = false
        ui.setContent { VrngmuLkoTheme {
            var reminder by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            Lesson(row, null, false, { reminder = true }) { opened = true }
            if (reminder) ReminderSheet(row) { reminder = false }
        } }
        ui.onNodeWithContentDescription("Напоминание о паре · Анатомия").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("Заметка")
        ui.onNodeWithText("Открыть календарь").assertExists()
        ui.onNodeWithContentDescription("Закрыть").performClick()
        ui.runOnIdle { org.junit.Assert.assertFalse(opened) }
    }

    @Test fun displayPreferencesArePerAccountAndSurviveRestart() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val plan = StudyPlan(ctx, "profile-1")
        org.junit.Assert.assertTrue(plan.showBreaks)
        org.junit.Assert.assertFalse(plan.showRatings)
        ui.setContent { VrngmuLkoTheme {
            androidx.compose.runtime.CompositionLocalProvider(LocalStudyPlan provides plan) {
                ProfileScreen(null, {}, false, false, false, "", {}, {}, {})
            }
        } }
        ui.onNodeWithText("Показывать перерывы").performScrollTo().performClick()
        ui.runOnIdle {
            plan.displayRatings(true)
            val restored = StudyPlan(ctx, "profile-1")
            org.junit.Assert.assertFalse(restored.showBreaks)
            org.junit.Assert.assertTrue(restored.showRatings)
            val other = StudyPlan(ctx, "profile-2")
            org.junit.Assert.assertTrue(other.showBreaks)
            org.junit.Assert.assertFalse(other.showRatings)
        }
    }

    @Test fun journalSeparatesDifferentClassTimesAndKeepsEachSemesterRating() {
        val today = java.time.YearMonth.now(campusZone)
        val start = today.year - if (today.monthValue < 9) 2 else 1
        val autumn = java.time.YearMonth.of(start, 11)
        val spring = java.time.YearMonth.of(start + 1, 3)
        val scores = listOf("08:30", "08:30", "11:10").mapIndexed { i, time ->
            ru.vrngmu.lko.data.parser.ScoreDetail("5", "Тема " + (i + 1), time)
        }
        var requests = 0
        ui.setContent { VrngmuLkoTheme {
            ProgressScreen(2, { month, _ ->
                if (month == autumn || month == spring) {
                    val key = ru.vrngmu.lko.data.parser.JournalKey(month.atDay(8), "физика")
                    listOf(JournalDay(key, "Физика", scores.map { it.value },
                        rating = if (month == spring) "95,3" else "78,1"))
                } else emptyList()
            }, { _, index ->
                requests++
                GradeLesson(scores[index], null, scores)
            })
        } }
        ui.onNodeWithText("Все годы").performClick()
        ui.onNodeWithText("95,3").assertDoesNotExist()
        ui.onNodeWithText("Рейтинг").performClick()
        ui.onAllNodesWithText("Физика").assertCountEquals(2)
        ui.onNodeWithText("78,1").assertExists()
        ui.onNodeWithText("95,3").performClick()
        ui.onNode(hasContentDescription("запись 1", substring = true) and
            hasContentDescription("запись 2", substring = true)).performClick()
        ui.onNodeWithText("Тема 1").assertExists()
        ui.onNodeWithText("Тема 2").assertExists()
        ui.onNodeWithText("Тема 3").assertDoesNotExist()
        ui.onNodeWithContentDescription("Закрыть").performClick()
        ui.onNodeWithText("11:10").performClick()
        ui.onNodeWithText("Тема 3").assertExists()
        ui.onNodeWithText("Тема 1").assertDoesNotExist()
        ui.runOnIdle { org.junit.Assert.assertEquals(2, requests) }
    }

    @Test fun assessmentsIncludeSpellingVariantsAndExcludeConsultations() {
        for (kind in listOf("Зачет", "Зачёт", "Дифференцированный зачёт", "Экзамен", "ЭКЗАМЕНЫ")) {
            org.junit.Assert.assertTrue(kind, isAssessment(kind))
        }
        org.junit.Assert.assertFalse(isAssessment("Консультация перед экзаменом"))
        org.junit.Assert.assertFalse(isAssessment("Практические занятия"))
    }

    @Test fun cardsKeepHeightAcrossDatesAndWhileLive() {
        val subject = "Практика по получению профессиональных умений и навыков диагностического профиля"
        val row = ru.vrngmu.lko.data.model.ScheduleEntry(date = "23.04.2026", dayOfWeek = "",
            time = "08:15 - 10:40", type = "Групповые консультации", discipline = subject, address = "",
            room = "223", teacher = "Орлова Анна Александровна, Петрова Елена Константиновна", department = "", group = "")
        ui.setContent { VrngmuLkoTheme {
            androidx.compose.foundation.layout.Column {
                Lesson(row, ru.vrngmu.lko.data.parser.ResultMark(listOf("5", "10"), false), false, {}) {}
                Lesson(row.copy(discipline = "Физика", date = "25.04.2026", teacher = ""), null, false, {}) {}
                Lesson(row.copy(discipline = "Анатомия", type = "Экзамен"), null, false, {}, 30) {}
            }
        } }
        for (title in listOf(subject, "Физика", "Анатомия")) {
            ui.onNodeWithText(title).assertHeightIsEqualTo(androidx.compose.ui.unit.Dp(136f))
        }
        ui.onNodeWithText("10").assertIsDisplayed()
        ui.onNodeWithText("Сейчас").assertIsDisplayed()
    }

    @Test fun datesSlideAcrossWeekBoundary() {
        val table = Timetable(LkoNetworkClient())
        val clock = java.time.Clock.fixed(LocalDate.of(2026, 6, 7).atStartOfDay(campusZone).toInstant(), campusZone)
        ui.setContent { VrngmuLkoTheme { ScheduleScreen(table, "", {}, clock) } }
        ui.onNodeWithText("7").assertIsSelected()
        ui.mainClock.autoAdvance = false
        ui.onNodeWithContentDescription("Вперёд").performClick()
        ui.mainClock.advanceTimeBy(145)
        val middle = ui.onNodeWithText("8").fetchSemanticsNode().positionInRoot.x
        ui.mainClock.advanceTimeBy(430)
        val end = ui.onNodeWithText("8").assertIsSelected().fetchSemanticsNode().positionInRoot.x
        org.junit.Assert.assertTrue(middle > end)
        ui.mainClock.autoAdvance = true
        ui.onNodeWithText("7").assertDoesNotExist()
    }

    @Test fun fourMarksAreStackedToTheRightWithoutChangingCardHeight() {
        val row = ru.vrngmu.lko.data.model.ScheduleEntry(date = "23.04.2026", dayOfWeek = "",
            time = "08:15 - 10:40", type = "Практика", discipline = "Анатомия", address = "",
            room = "223", teacher = "Орлова Анна Александровна", department = "", group = "")
        val values = listOf("10", "8", "6", "5")
        ui.setContent { VrngmuLkoTheme {
            Lesson(row, ru.vrngmu.lko.data.parser.ResultMark(values, false), false, {}) {}
        } }
        ui.onNodeWithText(row.discipline).assertHeightIsEqualTo(androidx.compose.ui.unit.Dp(136f))
        val title = ui.onNodeWithText(row.discipline, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val rects = values.map {
            ui.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        org.junit.Assert.assertTrue(rects.all { it.left > title.right })
        org.junit.Assert.assertTrue(rects.zipWithNext().all { (a, b) ->
            a.bottom < b.top && kotlin.math.abs(a.center.x - b.center.x) <= 1f
        })
    }

    @Test fun redDatesAreSavedByProfileWithoutMovingScheduleSelection() {
        val ctx = org.robolectric.RuntimeEnvironment.getApplication()
        val plan = StudyPlan(ctx, "red-days")
        val today = LocalDate.of(2026, 6, 7)
        val table = Timetable(LkoNetworkClient())
        val clock = java.time.Clock.fixed(today.atStartOfDay(campusZone).toInstant(), campusZone)
        ui.setContent { VrngmuLkoTheme {
            androidx.compose.runtime.CompositionLocalProvider(LocalStudyPlan provides plan) {
                ScheduleScreen(table, "", {}, clock)
            }
        } }
        ui.onNodeWithContentDescription("Отметить дни").assertDoesNotExist()
        tab("30д").performClick()
        ui.onNodeWithContentDescription("Отметить дни").performClick()
        ui.onNodeWithText("8").performClick()
        ui.onNodeWithText("14").performClick()
        ui.onNodeWithText("8").performClick()
        ui.onNodeWithText("7").assertIsSelected()
        ui.onNodeWithContentDescription("Готово").performClick()
        ui.runOnIdle {
            org.junit.Assert.assertEquals(setOf(today.plusDays(7)), StudyPlan(ctx, "red-days").redDates)
            org.junit.Assert.assertTrue(StudyPlan(ctx, "other-account").redDates.isEmpty())
        }
        ui.onNodeWithText("14").performClick().assertIsSelected()
        ui.onNodeWithContentDescription("Свернуть календарь").performClick()
        ui.onNodeWithText("14").assertIsSelected()
        ui.runOnIdle { org.junit.Assert.assertTrue(today.plusDays(7) in plan.redDates) }
    }

    @Test fun anyAssessmentChangesTheCounterIncludingAcrossMonths() {
        val first = ru.vrngmu.lko.data.model.ScheduleEntry(date = "31.12.2026", dayOfWeek = "",
            time = "08:15 - 10:40", type = "Лекция", discipline = "Физика", address = "",
            room = "223", teacher = "", department = "", group = "")
        val result = assessmentDates(listOf(first, first.copy(type = "Зачёт"),
            first.copy(date = "01.01.2027", type = "Экзамен"), first.copy(date = "02.01.2027"),
            first.copy(date = "03.01.2027", type = "Консультация перед экзаменом")))
        org.junit.Assert.assertEquals(setOf(LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1)), result)
    }
}

