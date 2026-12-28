@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import ru.vrngmu.lko.ui.theme.*

val pageInsets = PaddingValues(start = 20.dp, end = 20.dp, top = 5.dp, bottom = 24.dp)
val gaps = Arrangement.spacedBy(12.dp)

@Composable
fun Glass(
    modifier: Modifier = Modifier,
    radius: Dp = 23.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) .98f else 1f, spring(.62f, 520f), label = "press")
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale }
        .clip(shape).background(panel)
        .border(1.dp, Brush.linearGradient(listOf(
            if (night) Color(0xFF736B68) else Color(0xFFE2CCC0), rule.copy(.55f), rule)), shape)
        .then(if (onClick != null) Modifier.clickable(source, null, onClick = onClick) else Modifier),
        content = content)
}

@Composable
fun Heading(title: String, subtitle: String = "", action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelLarge, color = muted)
            Text(title, fontSize = 27.sp, lineHeight = 33.sp, letterSpacing = (-.6).sp, fontWeight = FontWeight.Normal)
        }
        action?.invoke()
    }
}

@Composable
fun Title(value: String, modifier: Modifier = Modifier) {
    Text(value, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
}

@Composable
fun Note(value: String) {
    if (value.isNotBlank()) Text(value, style = MaterialTheme.typography.bodyMedium, color = muted)
}

@Composable
fun Orb(icon: ImageVector, tint: Color = accent, size: Dp = 38.dp) {
    Box(Modifier.size(size).background(tint.copy(.08f), CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size*.54f), tint = tint)
    }
}

@Composable
fun InfoRow(title: String, detail: String = "", icon: ImageVector = Icons.Outlined.Info,
            leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Glass(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(16.dp), horizontalArrangement = gaps, verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) leading() else Orb(icon)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Title(title)
                Note(detail)
            }
            if (onClick != null) Icon(Icons.Outlined.KeyboardArrowRight, null, tint = muted)
        }
    }
}

@Composable
fun Field(value: String, hint: String, change: (String) -> Unit, submit: (() -> Unit)? = null) {
    val focus = LocalFocusManager.current
    val search = { focus.clearFocus(); submit?.invoke(); Unit }
    Glass(Modifier.fillMaxWidth()) {
        OutlinedTextField(value, change, Modifier.fillMaxWidth(), singleLine = true,
            shape = RoundedCornerShape(23.dp),
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Color.Transparent),
            placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(if (submit == null) Icons.Outlined.Search else Icons.Outlined.Person, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            trailingIcon = {
                if (submit != null) IconButton(onClick = search) { Icon(Icons.Outlined.Search, "Найти", tint = accent) }
                else if (value.isNotEmpty()) IconButton(onClick = { change("") }) { Icon(Icons.Outlined.Close, "Очистить") }
            })
    }
}

@Composable
fun Options(values: List<String>, current: String, select: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(values) { name ->
            val selected = name == current
            val shape = CircleShape
            val fill = if (selected) Modifier.background(selectionBrush) else Modifier.border(1.dp, rule, shape)
            Box(Modifier.clip(shape).then(fill).selectable(selected, onClick = { select(name) })
                .heightIn(min = 44.dp).padding(horizontal = 15.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center) {
                Text(name, style = MaterialTheme.typography.labelLarge,
                    color = if (selected) peachInk else ink)
            }
        }
    }
}

@Composable
fun Facts(vararg pairs: Pair<String, String>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = gaps) {
        for ((key, value) in pairs) if (value.isNotBlank()) {
            Column {
                Note(key)
                Title(value)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Detail(title: String, dismiss: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = state,
        containerColor = MaterialTheme.colorScheme.background, dragHandle = null,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp), scrimColor = Color.Black.copy(.55f),
        windowInsets = WindowInsets.statusBars, tonalElevation = 0.dp) {
        Column(Modifier.imePadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).padding(vertical = 12.dp),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium,
                    maxLines = 4, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { scope.launch { state.hide(); dismiss() } }) {
                    Icon(Icons.Outlined.Close, "Закрыть", tint = muted)
                }
            }
            Divider(color = rule)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                body()
            }
        }
    }
}
