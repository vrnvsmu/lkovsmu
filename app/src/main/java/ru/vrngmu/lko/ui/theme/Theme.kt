package ru.vrngmu.lko.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp

private val light = lightColorScheme(
    primary = Color(0xFF1658B8), background = Color(0xFFF2F4F7),
    surface = Color(0xFFF4FAFF), onSurface = Color(0xFF181D25),
    onSurfaceVariant = Color(0xFF515E70), outline = Color(0xFF607693)
)
private val dark = darkColorScheme(
    primary = Color(0xFFAACFFF), background = Color(0xFF101215),
    surface = Color(0xFF1D2026), onSurface = Color(0xFFF3F8FF),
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
