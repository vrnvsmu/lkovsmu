package ru.vrngmu.lko.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

// Positions are in cells. A drag previews the target without triggering network
// requests or persisting an intermediate theme while the finger is moving.
@Composable
internal fun SlideTrack(
    count: Int, index: Int, modifier: Modifier, compact: Boolean = false,
    select: (Int) -> Unit, cell: @Composable (Int, Boolean) -> Unit
) {
    val commit by rememberUpdatedState(select)
    val haptic = LocalHapticFeedback.current
    var drag by remember { mutableStateOf<Float?>(null) }
    val thumb = remember { Animatable(index.coerceAtLeast(0).toFloat()) }
    val preview by remember(index) { derivedStateOf { drag?.roundToInt() ?: index } }
    val currentPreview by rememberUpdatedState(preview)
    val pressed = drag != null
    val scale = animateFloatAsState(if (pressed) 1.09f else 1f, spring(.74f, 600f), label = "lift")
    LaunchedEffect(index, drag) {
        val x = drag
        if (x != null) thumb.snapTo(x)
        else if (index >= 0) thumb.animateTo(index.toFloat(), spring(.82f, 520f, .001f))
    }
    val blue = accent
    val surface = MaterialTheme.colorScheme.surface
    val dim = night
    Box(modifier.selectableGroup().pointerInput(count) {
        fun track(x: Float) {
            val next = (x * count / size.width - .5f).coerceIn(0f, count - 1f)
            if (next.roundToInt() != currentPreview) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            drag = next
        }
        detectHorizontalDragGestures(
            onDragStart = { track(it.x) },
            onDragCancel = { drag = null },
            onDragEnd = {
                val picked = drag?.roundToInt()
                drag = null
                if (picked != null) commit(picked)
            }
        ) { change, _ -> change.consume(); track(change.position.x) }
    }) {
        Canvas(Modifier.matchParentSize()) {
            if (index < 0 && !pressed) return@Canvas
            val step = size.width / count
            val radius = minOf(step - 3.dp.toPx(), size.height - 8.dp.toPx()) * .5f * scale.value
            val center = Offset(((drag ?: thumb.value) + .5f) * step, size.height / 2)
            val color = if (compact) surface else androidx.compose.ui.graphics.lerp(surface, blue, if (dim) .22f else .20f)
            drawCircle(Color.Black.copy(.11f), radius, center + Offset(0f, 1.5.dp.toPx()))
            drawCircle(color, radius, center)
            drawCircle(Brush.linearGradient(listOf(Color.White.copy(if (dim) .18f else .26f),
                Color.Transparent), center - Offset(0f, radius), center), radius, center)
            drawCircle(Color.White.copy(if (dim) .24f else .52f), radius, center, style = Stroke(1.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth()) {
            repeat(count) { i ->
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                    .selectable(preview == i, role = Role.RadioButton) { commit(i) },
                    contentAlignment = Alignment.Center) { cell(i, preview == i) }
            }
        }
    }
}

@Composable
internal fun ThemeSwitch(mode: String, select: (String) -> Unit) {
    val keys = listOf("light", "system", "dark")
    val names = listOf("Светлая", "Как в системе", "Тёмная")
    Box(Modifier.width(114.dp).height(48.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(38.dp).clip(CircleShape)
            .background(ink.copy(.075f)).border(1.dp, Color.White.copy(.34f), CircleShape))
        SlideTrack(3, keys.indexOf(mode).coerceAtLeast(0), Modifier.fillMaxSize()
            .semantics { contentDescription = "Тема" }, true, { select(keys[it]) }) { i, selected ->
            val tint = if (selected) accent else muted
            Canvas(Modifier.size(18.dp).semantics { contentDescription = names[i] }) {
                val w = size.width
                val stroke = w * .09f
                when (i) {
                    0 -> {
                        drawCircle(tint, .21f*w, style = Stroke(stroke))
                        repeat(8) {
                            val angle = it * PI / 4
                            val ray = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                            drawLine(tint, center + ray*(w*.36f), center + ray*(w*.46f), stroke, StrokeCap.Round)
                        }
                    }
                    1 -> {
                        drawRoundRect(tint, Offset(.21f*w,.055f*w), Size(.58f*w,.89f*w),
                            CornerRadius(.12f*w), style = Stroke(stroke))
                        drawLine(tint, Offset(.44f*w,.79f*w), Offset(.56f*w,.79f*w), stroke, StrokeCap.Round)
                    }
                    else -> drawPath(Path().apply {
                        moveTo(w*.44f, w*.08f)
                        cubicTo(w*.28f,w*.52f,w*.65f,w*.76f,w*.92f,w*.60f)
                        cubicTo(w*.77f,w*1.14f,w*.08f,w*.96f,w*.08f,w*.51f)
                        cubicTo(w*.08f,w*.29f,w*.22f,w*.14f,w*.44f,w*.08f)
                    }, tint, style = Stroke(stroke, join = StrokeJoin.Round))
                }
            }
        }
    }
}
