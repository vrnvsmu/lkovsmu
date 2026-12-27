@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ru.vrngmu.lko.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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

val pageInsets = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp)
val gaps = Arrangement.spacedBy(12.dp)

@Composable
fun Glass(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    solid: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val dim = night
    val shape = RoundedCornerShape(radius)
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) .96f else 1f, spring(.62f, 520f), label = "press")
    val base = if (dim) Color(0xFF102441) else Color(0xFFF9FDFF)
    val fill = Brush.linearGradient(listOf(
        base.copy(if (solid) .97f else .86f),
        base.copy(if (solid) .90f else .64f),
        (if (dim) Color(0xFF183464) else Color(0xFFE2F1FF)).copy(if (solid) .96f else .83f)
    ))
    val edge = Brush.linearGradient(listOf(Color.White.copy(if (dim) .35f else .98f),
        Color.White.copy(.06f), Color.White.copy(if (dim) .18f else .8f)))
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale }
        .shadow(if (solid) 9.dp else 3.dp, shape, clip = false,
            ambientColor = Color(0x553064A1), spotColor = Color(0x66366999))
        .clip(shape).background(fill).border(1.dp, edge, shape)
        .then(if (onClick != null) Modifier.clickable(source, null, onClick = onClick) else Modifier),
        content = content)
}

@Composable
fun Heading(title: String, subtitle: String = "", action: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelLarge, color = muted)
            Text(title, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-1).sp, fontWeight = FontWeight.Bold)
        }
        action?.invoke()
    }
}

@Composable
fun Title(value: String, modifier: Modifier = Modifier) {
    Text(value, modifier, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
fun Note(value: String) {
    if (value.isNotBlank()) Text(value, style = MaterialTheme.typography.bodyMedium, color = muted)
}

@Composable
fun Orb(icon: ImageVector, tint: Color = accent, size: Dp = 44.dp) {
    Box(Modifier.size(size).background(Brush.linearGradient(listOf(tint.copy(.24f), tint.copy(.06f))), CircleShape)
        .border(1.dp, Color.White.copy(.38f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size*.54f), tint = tint)
    }
}

@Composable
fun InfoRow(title: String, detail: String = "", icon: ImageVector = Icons.Outlined.Info,
            leading: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Glass(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(15.dp), horizontalArrangement = gaps, verticalAlignment = Alignment.CenterVertically) {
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
    Glass(Modifier.fillMaxWidth(), 20.dp) {
        OutlinedTextField(value, change, Modifier.fillMaxWidth(), singleLine = true,
            shape = RoundedCornerShape(20.dp),
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Color.Transparent),
            placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(if (submit == null) Icons.Outlined.Search else Icons.Outlined.Person, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            trailingIcon = {
                if (submit != null) IconButton(onClick = search) { Icon(Icons.Outlined.Search, "Загрузить группу", tint = accent) }
                else if (value.isNotEmpty()) IconButton(onClick = { change("") }) { Icon(Icons.Outlined.Close, "Очистить") }
            })
    }
}

@Composable
fun Options(values: List<String>, current: String, select: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(values) { name ->
            val selected = name == current
            val fill by animateColorAsState(if (selected) accent else MaterialTheme.colorScheme.surface.copy(.78f), label = "choice")
            FilterChip(selected, { select(name) }, { Text(name) }, shape = CircleShape, border = null,
                colors = FilterChipDefaults.filterChipColors(containerColor = fill, selectedContainerColor = fill,
                    labelColor = ink, selectedLabelColor = MaterialTheme.colorScheme.onPrimary))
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
    val visible = LocalSheetVisible.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    DisposableEffect(visible) {
        visible.value = true
        onDispose { visible.value = false }
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = state,
        containerColor = Color.Transparent, dragHandle = null, scrimColor = Color(0x6604132B),
        windowInsets = WindowInsets.statusBars, tonalElevation = 0.dp) {
        Glass(Modifier.fillMaxWidth(), 32.dp, solid = true) {
            Column(Modifier.navigationBarsPadding().padding(horizontal = 22.dp).padding(top = 10.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).background(muted.copy(.36f), CircleShape))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("ВГМУ", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = muted)
                    IconButton(onClick = { scope.launch { state.hide(); dismiss() } }) { Icon(Icons.Outlined.Close, "Закрыть") }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 30.dp), verticalArrangement = gaps) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    body()
                }
            }
        }
    }
}
