package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ru.vrngmu.lko.data.model.*
import ru.vrngmu.lko.ui.theme.*

@Composable
fun ProfileScreen(userProfile: UserProfile?, onLogoutClick: () -> Unit,
                  remembered: Boolean, alerts: Boolean, allowed: Boolean, status: String,
                  onAlerts: (Boolean) -> Unit, onPoll: () -> Unit, settings: () -> Unit) {
    var tutorial by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val preferences = LocalStudyPlan.current
    if (tutorial && preferences != null) {
        FirstRun(preferences) { tutorial = false }
        return
    }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pageInsets), verticalArrangement = gaps) {
        Heading("Профиль", "Личный кабинет")
        userProfile?.let { p ->
            Glass(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = gaps) {
                    Avatar(p.fullName, p.avatarUrl, 84.dp)
                    Text(p.fullName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Normal)
                    Divider(color = rule)
                    Facts("Факультет" to p.faculty, "Группа" to p.group,
                        "Курс" to p.course.takeIf { it > 0 }?.toString().orEmpty(), "Личный номер" to p.personalNumber)
                }
            }
        }
        Glass(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (remembered) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Title("Уведомления об оценках", Modifier.weight(1f))
                        Switch(checked = alerts, onCheckedChange = onAlerts)
                    }
                    Note("Автовход включён. Для удаления сохранённого пароля выйдите из кабинета.")
                    if (alerts) {
                        Note("Проверка примерно каждые 15 минут. Android может задерживать уведомления.")
                        if (!allowed) TextButton(onClick = settings) { Text("Разрешить уведомления в Android") }
                        TextButton(onClick = onPoll) { Text("Проверить сейчас") }
                    }
                } else {
                    Title("Автовход и оценки")
                    Note("При следующем входе выберите «Запомнить меня», чтобы включить проверку оценок в фоне.")
                }
                Note(status)
            }
        }
        InfoRow("Частота экрана", ru.vrngmu.lko.displayReading(), Icons.Outlined.Info)
        LocalStudyPlan.current?.let { plan ->
            Glass(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = gaps) {
                    Title("Управление расписанием")
                    LayoutPicker(plan)
                    Text("Как пользоваться приложением", Modifier.fillMaxWidth()
                        .clickable { tutorial = true }.padding(vertical = 10.dp), color = accent)
                }
            }
            Glass(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().toggleable(plan.showBreaks, role = androidx.compose.ui.semantics.Role.Switch,
                    onValueChange = plan::displayBreaks).padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Title("Показывать перерывы")
                        Note("Между парами в расписании")
                    }
                    Switch(checked = plan.showBreaks, onCheckedChange = null)
                }
            }
        }
        InfoRow("Выйти из кабинета", "Удалить данные сеанса с устройства", Icons.Outlined.ExitToApp) { confirm = true }
    }
    if (confirm) Detail("Выйти из кабинета?", { confirm = false }) {
        Text("Для следующего входа понадобятся почта и пароль.")
        Button(onClick = onLogoutClick, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error)) { Text("Выйти") }
        TextButton(onClick = { confirm = false }, Modifier.fillMaxWidth()) { Text("Остаться") }
    }
}
