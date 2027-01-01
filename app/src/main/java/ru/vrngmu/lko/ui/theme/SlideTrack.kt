package ru.vrngmu.lko.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import android.view.HapticFeedbackConstants
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

// Positions are in cells. A drag previews the target without triggering network
// requests or persisting an intermediate theme while the finger is moving.
@Composable
internal fun SlideTrack(
    count: Int, index: Int, modifier: Modifier, compact: Boolean = false,
    select: (Int) -> Unit, valid: IntRange = 0 until count, showRipple: Boolean = true, cell: @Composable (Int, Boolean) -> Unit
) {
    val view = LocalView.current
    // Taps and compact switches tick on commit. Dates tick as the finger crosses cells.
    val pickDate by rememberUpdatedState(select)
    val commit by rememberUpdatedState<(Int) -> Unit>({ picked ->
        if (picked in valid) {
            if (picked != index) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            select(picked)
        }
    })
    var drag by remember { mutableStateOf<Float?>(null) }
    val currentIndex by rememberUpdatedState(index)
    val thumb = remember { Animatable(index.coerceAtLeast(0).toFloat()) }
    val preview by remember(index) { derivedStateOf { drag?.roundToInt() ?: index } }
    // During a drag the graphics layer follows the pointer directly.
    // Start just one settling animation on release, not a coroutine per pixel.
    val moving by remember { derivedStateOf { drag != null } }
    val released = remember { floatArrayOf(Float.NaN) }
    LaunchedEffect(index, moving) {
        if (!compact || moving || index < 0) return@LaunchedEffect
        if (released[0].isFinite()) {
            thumb.snapTo(released[0])
            released[0] = Float.NaN
        }
        thumb.animateTo(index.toFloat(), spring(.85f, 540f, .001f))
    }
    val fill = selectionBrush
    val shape = RoundedCornerShape(50)
    Box(modifier.selectableGroup().pointerInput(count, valid) {
        var lastDay = -1
        fun track(x: Float) {
            val next = (x * count / size.width - .5f).coerceIn(0f, count - 1f)
            val day = next.roundToInt()
            if (!compact && day in valid && day != lastDay) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                lastDay = day
            }
            if (compact) released[0] = next
            drag = next
        }
        detectHorizontalDragGestures(
            onDragStart = { lastDay = currentIndex; track(it.x) },
            onDragCancel = { drag = null },
            onDragEnd = {
                val picked = drag?.roundToInt()?.takeIf { it in valid }
                drag = null
                if (picked != null) {
                    if (!compact) pickDate(picked) else if (picked != currentIndex) commit(picked)
                }
            }
        ) { change, _ -> change.consume(); track(change.position.x) }
    }) {
        if (compact) {
            Box(Modifier.matchParentSize().graphicsLayer {
                translationX = (drag ?: thumb.value) * size.width / count
            }.wrapContentWidth(Alignment.Start)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(1f / count).padding(vertical = 8.dp)
                    .clip(shape).background(fill))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            repeat(count) { i ->
                if (i !in valid) {
                    Spacer(Modifier.weight(1f))
                    return@repeat
                }
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(if (compact) shape else RoundedCornerShape(10.dp))
                    .selectable(selected = preview == i, role = Role.RadioButton,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = if (showRipple) LocalIndication.current else null) { commit(i) },
                    contentAlignment = Alignment.Center) { cell(i, preview == i) }
            }
        }
    }
}

@Composable
internal fun ThemeSwitch(mode: String, select: (String) -> Unit) {
    val keys = listOf("light", "dark")
    val names = listOf("Светлая", "Тёмная")
    Box(Modifier.width(72.dp).height(48.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().height(32.dp).background(panel, RoundedCornerShape(50)))
        SlideTrack(2, if (night) 1 else 0, Modifier.fillMaxSize()
            .semantics {
                contentDescription = "Тема"
                stateDescription = if (mode == "system") "Как в системе" else names[keys.indexOf(mode)]
            }, true, { select(if (mode == keys[it]) "system" else keys[it]) }) { i, selected ->
            val tint = if (selected) inverseInk else muted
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
