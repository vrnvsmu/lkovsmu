package ru.vrngmu.lko.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp

private val light = lightColorScheme(
    primary = Color(0xFF104BBD), background = Color(0xFFD8EAFF),
    surface = Color(0xFFF4FAFF), onSurface = Color(0xFF0A203C),
    onSurfaceVariant = Color(0xFF384F6B), outline = Color(0xFF607693)
)
private val dark = darkColorScheme(
    primary = Color(0xFFAACFFF), background = Color(0xFF07162E),
    surface = Color(0xFF10213D), onSurface = Color(0xFFF3F8FF),
    onSurfaceVariant = Color(0xFFB7CCE6), outline = Color(0xFF819DC3)
)

internal val LocalSheetVisible = staticCompositionLocalOf { mutableStateOf(false) }

@Composable
fun VrngmuLkoTheme(content: @Composable () -> Unit) {
    val dim = isSystemInDarkTheme()
    MaterialTheme(colorScheme = if (dim) dark else light, shapes = Shapes(
        small = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    )) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface) {
            Box {
                Canvas(Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    val glow = if (dim) Color(0xFF104A85) else Color(0xFF9AEAFF)
                    drawRect(Brush.radialGradient(listOf(glow, glow.copy(alpha = 0f)), Offset(w*.1f, 0f), w*.92f))
                    val peach = if (dim) Color(0xFF503B69) else Color(0xFFFFCFBA)
                    drawRect(Brush.radialGradient(listOf(peach, peach.copy(alpha = 0f)), Offset(w, h*.35f), w*.55f))
                    repeat(3) { i ->
                        val y = h*(.76f + i*.075f)
                        val wave = Path().apply {
                            moveTo(0f, y)
                            cubicTo(w*.37f, y-h*.035f, w*.85f, y-h*.08f, w, y-h*.43f)
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                        val crest = if (dim) Color(0xFF2065CC) else Color(0xFF91CEFF)
                        val deep = if (dim) Color(0xFF040F2E) else Color(0xFF7995F6)
                        drawPath(wave, Brush.linearGradient(listOf(crest, deep, crest),
                            Offset(w*.25f, y-h*.16f), Offset(w*.44f, y+h*.14f)))
                        drawPath(wave, Color.White.copy(if (dim) .18f else .52f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    }
                }
                val sheet = remember { mutableStateOf(false) }
                val radius by animateFloatAsState(
                    if (sheet.value && android.os.Build.VERSION.SDK_INT >= 31) 9f else 0f,
                    tween(220), label = "frost"
                )
                CompositionLocalProvider(LocalSheetVisible provides sheet) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding().graphicsLayer {
                        val px = radius.dp.toPx()
                        renderEffect = if (px > 0f) BlurEffect(px, px, TileMode.Clamp) else null
                    }) { content() }
                }
            }
        }
    }
}
