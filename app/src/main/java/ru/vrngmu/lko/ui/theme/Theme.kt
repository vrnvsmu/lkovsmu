package ru.vrngmu.lko.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp

private val light = lightColorScheme(
    primary = Color(0xFF1256A1), background = Color(0xFFEBF2F6),
    surface = Color(0xFFF4FAFF), onSurface = Color(0xFF181D25),
    onSurfaceVariant = Color(0xFF515E70), outline = Color(0xFF607693)
)
private val dark = darkColorScheme(
    primary = Color(0xFFAACFFF), background = Color(0xFF09121E),
    surface = Color(0xFF182639), onSurface = Color(0xFFF3F8FF),
    onPrimary = Color(0xFF072646), surfaceVariant = Color(0xFF263B53),
    onSurfaceVariant = Color(0xFFBFD2E9), outline = Color(0xFF819DC3)
)

// Paint once per size/theme change. Translucent controls reveal different
// parts of this surface as they move, without capturing the screen each frame.
private fun Modifier.atmosphere(dim: Boolean) = drawWithCache {
    val width = size.width
    val height = size.height
    fun glow(x: Float, y: Float, radius: Float, color: Color) =
        Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), Offset(width*x, height*y),
            (width + height) * radius)
    val sky = glow(.13f, .08f, .47f, if (dim) Color(0xFF102E40) else Color(0xFFA9DFEF))
    val iris = glow(1f, .39f, .36f, if (dim) Color(0xFF1C294A) else Color(0xFFB7C9F4))
    val mist = glow(.24f, 1.1f, .38f, if (dim) Color(0xFF0F2B34) else Color(0xFFABDAD9))
    onDrawBehind {
        drawRect(sky)
        drawRect(iris)
        drawRect(mist)
    }
}

@Composable
fun VrngmuLkoTheme(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("appearance", 0) }
    var mode by remember(prefs) { mutableStateOf(prefs.getString("theme", "system") ?: "system") }
    val dim = when (mode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val window = (context as? android.app.Activity)?.window
    SideEffect {
        if (window != null) {
            val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            bars.isAppearanceLightStatusBars = !dim
            bars.isAppearanceLightNavigationBars = !dim
        }
    }
    CompositionLocalProvider(LocalAppearance provides Appearance(mode) {
        mode = it
        prefs.edit().putString("theme", it).apply()
    }) { AppColors(dim, content) }
}

private data class Appearance(val mode: String, val select: (String) -> Unit)
private val LocalAppearance = compositionLocalOf { Appearance("system") {} }

@Composable
fun ThemeMenu() {
    val theme = LocalAppearance.current
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text("Тема") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((key, title) in listOf("system" to "Как в системе", "light" to "Светлая", "dark" to "Тёмная")) {
                DropdownMenuItem(text = { Text(title) },
                    trailingIcon = { if (key == theme.mode) Text("✓") },
                    onClick = { open = false; theme.select(key) })
            }
        }
    }
}

@Composable
private fun AppColors(dim: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dim) dark else light, shapes = Shapes(
        small = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    )) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface) {
            Box(Modifier.fillMaxSize().atmosphere(dim).safeDrawingPadding()) { content() }
        }
    }
}
