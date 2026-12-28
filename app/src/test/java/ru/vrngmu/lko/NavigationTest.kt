package ru.vrngmu.lko

import androidx.compose.material3.Text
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
        tab("Неделя").performClick()
        tab("Личный кабинет").performClick()
        ui.onNodeWithText("Профиль").assertIsDisplayed()
        tab("Расписание").performClick()
        tab("Неделя").assertIsSelected()
        ui.onNodeWithText(today.plusDays(1).dayOfMonth.toString()).assertIsSelected()
        tab("Расписание").performTouchInput { click() }
        tab("День").assertIsSelected()
        ui.onNodeWithText(today.dayOfMonth.toString()).assertIsSelected()
    }

    @Test fun singleLoginFormAndExplicitRememberChoice() {
        var submitted: List<Any>? = null
        ui.setContent {
            VrngmuLkoTheme {
                LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Ready(true), {}, {}, {}, {}) { email, pass, keep, alerts ->
                    submitted = listOf(email, pass, keep, alerts)
                }
            }
        }
        ui.onNodeWithText("Войти по HTTPS").assertDoesNotExist()
        ui.onNodeWithText("Открыть архив HAR").assertDoesNotExist()
        ui.onNodeWithText("Войти").assertIsNotEnabled()
        ui.onNodeWithText("E-mail или логин").performTextInput("student")
        ui.onNodeWithText("Пароль").performTextInput("sample")
        ui.onNodeWithText("Запомнить меня").assertIsOff().performClick()
        ui.onNodeWithText("Сайт без шифрования", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Войти").assertIsEnabled().performClick()
        org.junit.Assert.assertEquals(listOf("student", "sample", true, true), submitted)
    }

    @Test fun keyboardNextAndDoneSubmitWithoutRemembering() {
        var submitted = false
        ui.setContent {
            VrngmuLkoTheme {
                LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Ready(false), {}, {}, {}, {}) { _, _, keep, alerts ->
                    submitted = !keep && !alerts
                }
            }
        }
        ui.onNodeWithText("E-mail или логин").performTextInput("student")
        ui.onNodeWithText("E-mail или логин").performImeAction()
        ui.onNodeWithText("Пароль").assertIsFocused().performTextInput("test")
        ui.onNodeWithText("Войти").assertIsEnabled()
        ui.onNodeWithText("Пароль").performImeAction()
        ui.runOnIdle { org.junit.Assert.assertTrue(submitted) }
    }

    @Test fun archiveIsAvailableInOverflowMenu() {
        var opened = false
        ui.setContent {
            VrngmuLkoTheme {
                LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Ready(false), { opened = true }, {}, {}, {}) { _, _, _, _ -> }
            }
        }
        ui.onNodeWithText("Сайт без шифрования", substring = true).assertDoesNotExist()
        ui.onNodeWithContentDescription("Ещё").performClick()
        ui.onNodeWithText("Открыть архив HAR").performClick()
        org.junit.Assert.assertTrue(opened)
    }

    @Test fun tabsWorkOnFirstTapAndFromNestedScreen() {
        ui.setContent {
            VrngmuLkoTheme {
                Cabinet(emptyList(), {}) { route, open ->
                    when (route) {
                        "dashboard" -> DashboardScreen(null, emptyList(), emptyList(),
                            { open("grades") }, {}, {}, {})
                        "grades" -> GradesScreen(emptyList())
                        else -> Text("Календарь")
                    }
                }
            }
        }
        ui.onNodeWithText("Календарь").assertIsDisplayed()
        tab("Личный кабинет").performTouchInput { click() }
        ui.onNodeWithText("Зачётная книжка").assertIsDisplayed().performClick()
        ui.onNodeWithText("Оценок пока нет").assertIsDisplayed()
        tab("Личный кабинет").performTouchInput { click() }
        ui.onNodeWithText("Услуги").assertIsDisplayed()
        tab("Расписание").performTouchInput { click() }
        ui.onNodeWithText("Календарь").assertIsDisplayed()
        tab("Личный кабинет").performClick().assertIsSelected()
        ui.onNodeWithText("Услуги").assertIsDisplayed()
    }
}
