package ru.vrngmu.lko

import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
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
        for ((label, result) in listOf("Тёмная" to "night", "Светлая" to "day", "Как в системе" to "day")) {
            ui.onNodeWithText("Тема").performClick()
            ui.onNodeWithText(label).performClick()
            ui.onNodeWithText(result).assertExists()
        }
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
                Cabinet(emptyList(), emptyList(), {}) { route, open ->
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
