package ru.vrngmu.lko.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp

private val light = lightColorScheme(
    primary = Color(0xFF5845AE), onPrimary = Color.White,
    secondary = Color(0xFF51448F), onSecondary = Color.White,
    background = Color(0xFFF1F2F9), onBackground = Color(0xFF222430),
    surface = Color.White, onSurface = Color(0xFF222430),
    surfaceVariant = Color(0xFFE4E6F3), onSurfaceVariant = Color(0xFF585D74),
    outline = Color(0xFF767B95), outlineVariant = Color(0xFFD4D7E7)
)
private val dark = darkColorScheme(
    primary = Color(0xFFB4B5FF), onPrimary = Color(0xFF1B1D2D),
    secondary = Color(0xFFCFC5FF), onSecondary = Color(0xFF232534),
    background = Color(0xFF202127), onBackground = Color(0xFFF2F3FB),
    surface = Color(0xFF262832), onSurface = Color(0xFFF2F3FB),
    surfaceVariant = Color(0xFF333644), onSurfaceVariant = Color(0xFFB7BACC),
    outline = Color(0xFF8288A4), outlineVariant = Color(0xFF404352)
)

internal val selectionBrush @Composable get() = if (night) {
    Brush.horizontalGradient(listOf(Color(0xFF9EBDF9), Color(0xFFB28AFF)))
} else {
    Brush.horizontalGradient(listOf(Color(0xFF445DB7), Color(0xFF7044BC)))
}

internal val panel @Composable get() = if (night) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface
internal val rule @Composable get() = MaterialTheme.colorScheme.outlineVariant
internal val scoreColor @Composable get() = if (night) Color(0xFFA8E889) else Color(0xFF276728)

private val type = Typography().let { base ->
    base.copy(
        titleMedium = base.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
        bodyLarge = base.bodyLarge.copy(fontSize = 15.sp, lineHeight = 21.sp, letterSpacing = 0.sp),
        bodyMedium = base.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp),
        labelMedium = base.labelMedium.copy(letterSpacing = 0.sp),
        labelLarge = base.labelLarge.copy(letterSpacing = 0.sp)
    )
}

@Composable
fun VrngmuLkoTheme(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("appearance", 0) }
    var mode by remember(prefs) { mutableStateOf(prefs.getString("theme", "system")?.takeIf { it == "light" || it == "dark" } ?: "system") }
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
    ThemeSwitch(theme.mode, theme.select)
}

@Composable
private fun AppColors(dim: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dim) dark else light, typography = type, shapes = Shapes(
        small = RoundedCornerShape(6.dp), medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(10.dp), extraLarge = RoundedCornerShape(14.dp)
    )) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) { content() }
        }
    }
}
