package ru.vrngmu.lko.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    onLoginClick: (String, String) -> Unit
) {
    var warn by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    if (warn) {
        AlertDialog(
            onDismissRequest = { warn = false },
            title = { Text("Вход без шифрования") },
            text = { Text("Сайт lko.vrngmu.ru использует HTTP. В сети могут перехватить пароль и сеанс, прочитать или изменить данные. Разрешение действует до выхода или ошибки входа. Вы можете открыть HAR без передачи пароля.") },
            confirmButton = {
                TextButton(onClick = { warn = false; onCheck(true) }) { Text("Разрешить HTTP на один сеанс") }
            },
            dismissButton = { TextButton(onClick = { warn = false }) { Text("Отмена") } }
        )
    }

    Box(Modifier.fillMaxSize().background(SlateLight).imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        contentAlignment = Alignment.Center) {
        Card(Modifier.widthIn(max = 460.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("ВГМУ им. Н. Н. Бурденко", color = IndigoPrimary, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text("Личный кабинет студента", color = SlateMedium)
                when (uiState) {
                    UiState.Loading -> {
                        CircularProgressIndicator()
                        Text("Загрузка…")
                    }
                    is UiState.Ready -> {
                        BackHandler(onBack = onCancel)
                        var password by remember { mutableStateOf("") }
                        Text(if (uiState.http) "HTTP · Пароль передаётся без шифрования" else "HTTPS · lko.vrngmu.ru",
                            color = if (uiState.http) MaterialTheme.colorScheme.error else SlateDark,
                            textAlign = TextAlign.Center)
                        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Электронная почта") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("Пароль") }, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                        Button(onClick = { onLoginClick(email.trim(), password); password = "" },
                            enabled = email.isNotBlank() && password.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                            Text(if (uiState.http) "Войти по HTTP" else "Войти")
                        }
                        TextButton(onClick = onCancel) { Text("Выбрать другой способ") }
                    }
                    else -> {
                        if (uiState is UiState.Error) {
                            Text(uiState.message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                        }
                        Button(onClick = { onCheck(false) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Войти по HTTPS")
                        }
                        OutlinedButton(onClick = { warn = true }, modifier = Modifier.fillMaxWidth()) {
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
