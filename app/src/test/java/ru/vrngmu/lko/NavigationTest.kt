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

    @Test fun automaticLoginRequiresExplicitChoice() {
        ui.setContent {
            VrngmuLkoTheme {
                LoginScreen(ru.vrngmu.lko.ui.viewmodel.UiState.Ready(true), {}, {}, {}, {}) { _, _, _, _ -> }
            }
        }
        val checkbox = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox)
        ui.onNode(checkbox).assertIsOff().performClick()
        ui.onNodeWithText("Уведомлять об оценках").assertExists()
        ui.onNodeWithText("Пароль и оценки могут перехватить.", substring = true).assertExists()
        ui.onAllNodes(checkbox)[0].performClick()
        ui.onNodeWithText("Уведомлять об оценках").assertDoesNotExist()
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
