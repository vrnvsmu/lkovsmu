package ru.vrngmu.lko.ui.screens

import androidx.compose.foundation.*
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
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
    prepare: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onLoginClick: (String, String, Boolean, Boolean) -> Unit
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var keep by rememberSaveable { mutableStateOf(true) }
    var alerts by rememberSaveable { mutableStateOf(false) }
    var confirmHttp by remember { mutableStateOf(false) }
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
    fun send() {
        if (!enabled) return
        focus.clearFocus()
        onLoginClick(email.trim(), password, keep, keep && alerts)
        password = ""
    }

    fun submit() {
        focus.clearFocus()
        if (ready?.http == true) confirmHttp = true else send()
    }
    if (uiState == UiState.Loading) {
        SignInProgress()
        return
    }
    if (confirmHttp && ready?.http == true) {
        AlertDialog(onDismissRequest = { confirmHttp = false },
            title = { Text("Войти через HTTP?") },
            text = { Text("Университет сейчас не отвечает по HTTPS. При входе через HTTP логин и пароль могут быть перехвачены.") },
            confirmButton = { TextButton(onClick = { confirmHttp = false; send() }) { Text("Продолжить") } },
            dismissButton = { TextButton(onClick = { confirmHttp = false }) { Text("Отмена") } })
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 470.dp).fillMaxHeight().verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.lko_mark), "ВГМУ",
                    Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)))
                Spacer(Modifier.weight(1f))
                ThemeMenu()
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(32.dp))
            Text("Личный кабинет", fontSize = 33.sp, lineHeight = 38.sp, letterSpacing = (-1).sp,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(5.dp))
            Text("ВГМУ им. Н. Н. Бурденко", color = muted, fontSize = 16.sp)
            Spacer(Modifier.height(25.dp))
            if (uiState == UiState.Retry) {
                Note("Не удалось восстановить кабинет. Проверьте подключение. Данные входа сохранены.")
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Повторить") }
                TextButton(onClick = onCancel) { Text("Забыть аккаунт") }
            } else {
                AccountField("E-mail или логин", email, { email = it }, false) {
                    focus.moveFocus(FocusDirection.Next)
                }
                Spacer(Modifier.height(10.dp))
                AccountField("Пароль", password, { password = it }, true) { submit() }
                Spacer(Modifier.height(18.dp))
                Glass(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                        LoginSwitch("Запомнить меня", keep) { keep = it }
                        if (keep) {
                            Divider(color = rule)
                            LoginSwitch("Уведомления об оценках", alerts) { alerts = it }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (keep) Note("Пароль сохранится на этом устройстве в зашифрованном виде.")
                if (message != null) Text(message, color = MaterialTheme.colorScheme.error)
                if (uiState == UiState.Unavailable) Note("Кабинет ВГМУ недоступен. Проверьте подключение и повторите попытку.")
                Spacer(Modifier.height(20.dp))
                Button(onClick = { if (uiState == UiState.Unavailable) prepare() else submit() },
                    enabled = enabled || uiState == UiState.Unavailable,
                    colors = ButtonDefaults.buttonColors(containerColor = actionInk, contentColor = inverseInk),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text(when(uiState) {
                        UiState.Unavailable -> "Повторить"
                        is UiState.Checking -> "Проверяем подключение…"
                        else -> "Войти"
                    }, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                }
            }
            Spacer(Modifier.weight(1.7f))
        }
    }
}

@Composable
private fun LoginSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp)
        .toggleable(checked, role = Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp), fontSize = 15.sp)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SignInProgress() {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(460, easing = FastOutSlowInEasing)) }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth * .66f, maxHeight * .54f, 340.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.lko_crest), "Герб ВГМУ",
                Modifier.size(size).graphicsLayer {
                    alpha = .5f + .5f * reveal.value
                    scaleX = .92f + .08f * reveal.value
                    scaleY = scaleX
                })
            Spacer(Modifier.height(32.dp))
            Text("Открываем кабинет", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(18.dp))
            LinearProgressIndicator(Modifier.width(136.dp).height(3.dp).clip(CircleShape),
                color = accent, trackColor = rule)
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
            unfocusedBorderColor = Color.Transparent, focusedBorderColor = accent,
            focusedTextColor = ink, unfocusedTextColor = ink),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            autoCorrect = false,
            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Email,
            imeAction = if (secret) ImeAction.Done else ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { currentAction() }, onDone = { currentAction() }))
}

