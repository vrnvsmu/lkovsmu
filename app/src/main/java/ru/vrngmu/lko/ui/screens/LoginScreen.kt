package ru.vrngmu.lko.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.vrngmu.lko.ui.theme.*
import ru.vrngmu.lko.ui.viewmodel.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    uiState: UiState,
    onOpenArchive: () -> Unit,
    onCheck: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onLoginClick: (String, String, Boolean, Boolean) -> Unit
) {
    var warn by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    if (warn) {
        AlertDialog(
            onDismissRequest = { warn = false },
            title = { Text("Вход без шифрования") },
            text = { Text("Сайт lko.vrngmu.ru использует HTTP. В сети могут перехватить пароль и сеанс, прочитать или изменить данные. Если включить автоматический вход, приложение сможет повторно передавать пароль по HTTP до выхода. Вы можете открыть HAR без передачи пароля.") },
            confirmButton = {
                TextButton(onClick = { warn = false; onCheck(true) }) { Text("Продолжить по HTTP") }
            },
            dismissButton = { TextButton(onClick = { warn = false }) { Text("Отмена") } }
        )
    }

    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        contentAlignment = Alignment.Center) {
        Glass(Modifier.widthIn(max = 460.dp).fillMaxWidth(), 32.dp) {
            Column(Modifier.fillMaxWidth().animateContentSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Orb(Icons.Outlined.Lock, size = 66.dp)
                Text("ВГМУ им. Н. Н. Бурденко", color = ink, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text("Личный кабинет студента", color = muted)
                when (uiState) {
                    UiState.Retry -> {
                        Text("Не удалось восстановить кабинет. Проверьте подключение. Данные входа сохранены.",
                            textAlign = TextAlign.Center)
                        Button(onClick = onRetry) { Text("Повторить") }
                        TextButton(onClick = onCancel) { Text("Забыть аккаунт") }
                    }
                    UiState.Loading -> {
                        CircularProgressIndicator()
                        Text("Загрузка…")
                    }
                    is UiState.Ready -> {
                        BackHandler(onBack = onCancel)
                        var password by remember { mutableStateOf("") }
                        Text(if (uiState.http) "HTTP · Пароль передаётся без шифрования" else "HTTPS · lko.vrngmu.ru",
                            color = if (uiState.http) MaterialTheme.colorScheme.error else ink,
                            textAlign = TextAlign.Center)
                        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(50),
                            label = { Text("Электронная почта") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(50),
                            label = { Text("Пароль") }, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        var keep by remember { mutableStateOf(false) }
                        var alerts by remember { mutableStateOf(true) }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(keep, { keep = it })
                            Title("Оставаться в аккаунте")
                        }
                        if (keep) {
                            Note("Почта, пароль и сеанс сохранятся на устройстве в зашифрованном виде до выхода.")
                            if (uiState.http) Text("Автовход и проверка оценок в фоне будут использовать HTTP. Пароль и оценки могут перехватить.",
                                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(alerts, { alerts = it })
                                Text("Уведомлять об оценках")
                            }
                        }
                        Button(onClick = { onLoginClick(email.trim(), password, keep, keep && alerts); password = "" },
                            enabled = email.isNotBlank() && password.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                            Text(if (uiState.http) "Войти по HTTP" else "Войти")
                        }
                        TextButton(onClick = onCancel) { Text("Выбрать другой способ") }
                    }
                    else -> {
                        if (uiState is UiState.Error) {
                            Text(uiState.message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                        }
                        Button(onClick = { onCheck(false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                            Text("Войти по HTTPS")
                        }
                        OutlinedButton(onClick = { warn = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                            Text("Войти как на сайте · HTTP")
                        }
                        Text("HTTP передаёт пароль без шифрования.", color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        Divider()
                        TextButton(onClick = onOpenArchive) { Text("Открыть HAR без входа") }
                    }
                }
            }
        }
    }
}
