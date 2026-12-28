package ru.vrngmu.lko.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp

internal val headerInk = Color(0xFF161617)
internal val mint = Color(0xFF92C7B3)
internal val honey = Color(0xFFF9D796)
internal val tagInk = Color(0xFF211F19)

private val light = lightColorScheme(
    primary = Color(0xFF296B56), onPrimary = Color.White,
    secondary = Color(0xFF276554), onSecondary = Color.White,
    background = Color(0xFFF6F7F9), onBackground = Color(0xFF171819),
    surface = Color.White, onSurface = Color(0xFF171819),
    surfaceVariant = Color(0xFFEBEEF2), onSurfaceVariant = Color(0xFF5F6772),
    outline = Color(0xFF858D98), outlineVariant = Color(0xFFE4E7EA)
)
private val dark = darkColorScheme(
    primary = mint, onPrimary = headerInk, secondary = honey, onSecondary = headerInk,
    background = Color(0xFF0F1012), onBackground = Color(0xFFF7F8F9),
    surface = Color(0xFF1E2024), onSurface = Color(0xFFF7F8F9),
    surfaceVariant = Color(0xFF282B30), onSurfaceVariant = Color(0xFFB7BEC6),
    outline = Color(0xFF90989E), outlineVariant = Color(0xFF31343A)
)

internal val selectionBrush = SolidColor(mint)
internal val lessonBrush = Brush.linearGradient(listOf(Color(0xFFD8F1E7), mint))
internal val panel @Composable get() = MaterialTheme.colorScheme.surface
internal val rule @Composable get() = MaterialTheme.colorScheme.outlineVariant
internal val scoreColor @Composable get() = MaterialTheme.colorScheme.primary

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
            bars.isAppearanceLightStatusBars = false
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
            Box(Modifier.fillMaxSize().background(headerInk)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()) { content() }
        }
    }
}
