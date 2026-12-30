package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.*
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vrngmu.lko.R
import ru.vrngmu.lko.ui.theme.*
import ru.vrngmu.lko.ui.viewmodel.UiState

@Composable
fun LoginScreen(
    uiState: UiState,
    onOpenArchive: () -> Unit,
    prepare: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onLoginClick: (String, String, Boolean, Boolean) -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var keep by rememberSaveable { mutableStateOf(true) }
    var alerts by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LaunchedEffect(uiState) {
        if (uiState == UiState.Idle || uiState is UiState.Error) prepare()
    }
    val ready = uiState as? UiState.Ready
    val enabled = ready != null && email.isNotBlank() && password.isNotEmpty()
    val message = when (uiState) {
        is UiState.Error -> uiState.message
        is UiState.Checking -> uiState.message
        is UiState.Ready -> uiState.message
        else -> null
    }
    fun submit() {
        if (!enabled) return
        focus.clearFocus()
        onLoginClick(email.trim(), password, keep, keep && alerts)
        password = ""
    }

    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 436.dp).fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 68.dp, bottom = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(86.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.vgmu), null,
                        Modifier.requiredSize(126.dp, 147.dp).offset(y = (-10).dp))
                }
                Spacer(Modifier.height(16.dp))
                Text("Личный кабинет", style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                Text("ВГМУ им. Н. Н. Бурденко", color = muted, textAlign = TextAlign.Center)
                Spacer(Modifier.height(24.dp))
                when (uiState) {
                    UiState.Retry -> {
                        Text("Не удалось восстановить кабинет. Проверьте подключение. Данные входа сохранены.",
                            textAlign = TextAlign.Center)
                        Button(onClick = onRetry) { Text("Повторить") }
                        TextButton(onClick = onCancel) { Text("Забыть аккаунт") }
                    }
                    UiState.Loading -> CircularProgressIndicator()
                    else -> {
                        AccountField("E-mail или логин", email, { email = it }, false) {
                            focus.moveFocus(FocusDirection.Next)
                        }
                        Spacer(Modifier.height(14.dp))
                        AccountField("Пароль", password, { password = it }, true) { submit() }
                        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp)
                            .toggleable(keep, role = Role.Checkbox, onValueChange = { keep = it }),
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(keep, onCheckedChange = null)
                            Spacer(Modifier.width(10.dp))
                            Text("Запомнить меня", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (keep) {
                            Note("Пароль сохранится на этом устройстве в зашифрованном виде.")
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(alerts, role = Role.Checkbox, onValueChange = { alerts = it }),
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(alerts, onCheckedChange = null)
                                Spacer(Modifier.width(10.dp))
                                Text("Уведомления об оценках", style = MaterialTheme.typography.bodyMedium)
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        if (ready?.http == true) {
                            Note("Портал доступен по HTTP. Соединение не защищено.")
                            Spacer(Modifier.height(12.dp))
                        }
                        if (message != null) {
                            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                        }
                        if (uiState == UiState.Unavailable) {
                            Note("Кабинет ВГМУ недоступен. Проверьте подключение и повторите попытку.")
                            Button(onClick = prepare, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Text("Повторить")
                            }
                        } else {
                            val shape = CircleShape
                            Button(onClick = { submit() }, enabled = enabled, shape = shape,
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent,
                                    contentColor = if (night) headerInk else Color.White),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                    .then(if (enabled) Modifier.background(if (night) mint else headerInk, shape) else Modifier)) {
                                if (uiState is UiState.Checking) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text("Войти", fontSize = 16.sp)
                            }
                        }
                    }
                }
            }
            if (uiState != UiState.Loading && uiState != UiState.Retry) {
                Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { ThemeMenu() }
                Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Ещё", tint = muted) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Открыть архив HAR") }, onClick = {
                            menu = false
                            password = ""
                            onOpenArchive()
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountField(label: String, value: String, change: (String) -> Unit, secret: Boolean, action: () -> Unit) {
    val currentAction by rememberUpdatedState(action)
    val fill = panel
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(label) }, shape = RoundedCornerShape(20.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = fill, focusedContainerColor = fill,
            unfocusedBorderColor = rule, focusedBorderColor = accent,
            focusedTextColor = ink, unfocusedTextColor = ink),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            autoCorrect = false,
            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Email,
            imeAction = if (secret) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { currentAction() }, onDone = { currentAction() }))
}
