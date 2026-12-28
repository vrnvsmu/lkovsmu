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
    primary = Color(0xFF854B32), onPrimary = Color.White,
    secondary = Color(0xFF7E4B38), onSecondary = Color.White,
    background = Color.White, onBackground = Color(0xFF201D20),
    surface = Color(0xFFF6F4F3), onSurface = Color(0xFF201D20),
    surfaceVariant = Color(0xFFFCFAF9), onSurfaceVariant = Color(0xFF655E60),
    outline = Color(0xFF8F7F77), outlineVariant = Color(0xFFE0D7D2)
)
private val dark = darkColorScheme(
    primary = Color(0xFFFFC49E), onPrimary = Color(0xFF26190F),
    secondary = Color(0xFFE9BA9F), onSecondary = Color(0xFF221912),
    background = Color(0xFF121317), onBackground = Color(0xFFF7F5F5),
    surface = Color(0xFF1B1C20), onSurface = Color(0xFFF7F5F5),
    surfaceVariant = Color(0xFF1C1D21), onSurfaceVariant = Color(0xFFB6B3B5),
    outline = Color(0xFF9B9292), outlineVariant = Color(0xFF424145)
)

internal val peachInk = Color(0xFF241C1A)
internal val selectionBrush @Composable get() = if (night) {
    Brush.linearGradient(listOf(Color(0xFFFFCEA9), Color(0xFFDCB49D), Color(0xFFAE9993)))
} else {
    Brush.linearGradient(listOf(Color(0xFFFFD1AE), Color(0xFFF1BFA2), Color(0xFFE4B59E)))
}
internal val lessonBrush @Composable get() = if (night) {
    Brush.linearGradient(listOf(Color(0xFFFFC9A2), Color(0xFFE5B79C), Color(0xFFC19F90), Color(0xFF94888D)))
} else {
    Brush.linearGradient(listOf(Color(0xFFFFDFBD), Color(0xFFFFCCAB), Color(0xFFE5BAA9), Color(0xFFCEBCC1)))
}

internal val panel @Composable get() = MaterialTheme.colorScheme.surfaceVariant
internal val rule @Composable get() = MaterialTheme.colorScheme.outlineVariant
internal val scoreColor @Composable get() = if (night) Color(0xFFACE1BE) else Color(0xFF266947)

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
        small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp)
    )) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) { content() }
        }
    }
}
