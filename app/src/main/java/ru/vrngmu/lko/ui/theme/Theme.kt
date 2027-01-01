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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.*

internal val headerInk = Color(0xFF161617)
internal val mint = Color(0xFF92C7B3)
internal val honey = Color(0xFFF9D796)
internal val tagInk = Color(0xFF211F19)

private val light = lightColorScheme(
    primary = Color(0xFF1768E8), onPrimary = Color.White,
    secondary = Color(0xFF25406F), onSecondary = Color.White,
    background = Color(0xFFF0F0F2), onBackground = Color(0xFF171719),
    surface = Color.White, onSurface = Color(0xFF171719),
    surfaceVariant = Color(0xFFF3F3F5), onSurfaceVariant = Color(0xFF66686E),
    outline = Color(0xFF93969E), outlineVariant = Color(0xFFDFE0E5)
)
private val dark = darkColorScheme(
    primary = Color(0xFF8CBBFF), onPrimary = headerInk, secondary = Color(0xFFA8C9FB), onSecondary = headerInk,
    background = Color(0xFF101114), onBackground = Color(0xFFF5F6F9),
    surface = Color(0xFF1E2025), onSurface = Color(0xFFF5F6F9),
    surfaceVariant = Color(0xFF2C2F36), onSurfaceVariant = Color(0xFFB7BAC2),
    outline = Color(0xFF8F96A4), outlineVariant = Color(0xFF343740)
)

internal val actionInk @Composable get() = MaterialTheme.colorScheme.onBackground
internal val inverseInk @Composable get() = MaterialTheme.colorScheme.background
internal val selectionBrush @Composable get() = SolidColor(actionInk)
internal val lessonBrush @Composable get() = if (night)
    Brush.linearGradient(listOf(Color(0xFF1B335D), Color(0xFF213451)))
    else Brush.linearGradient(listOf(Color(0xFFE2EAFF), Color(0xFFDCEBFF)))
internal val panel @Composable get() = MaterialTheme.colorScheme.surface
internal val tile @Composable get() = MaterialTheme.colorScheme.surfaceVariant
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
    val systemDark = isSystemInDarkTheme()
    val dim = when (mode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    val window = (context as? android.app.Activity)?.window
    LaunchedEffect(window, dim) {
        if (window != null) {
            val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            bars.isAppearanceLightStatusBars = !dim
            bars.isAppearanceLightNavigationBars = !dim
        }
    }
    // Fade a single colour on the draw pass. Do not copy the full window to a CPU bitmap.
    val veil = remember { Animatable(0f) }
    var previous by remember { mutableStateOf(dim) }
    LaunchedEffect(dim) {
        if (previous != dim) {
            previous = dim
            veil.snapTo(.38f)
            veil.animateTo(0f, tween(210))
        }
    }
    val tint = if (dim) light.background else dark.background
    val appearance = remember(mode) {
        Appearance(mode) { next ->
            mode = next
            prefs.edit().putString("theme", next).apply()
        }
    }
    CompositionLocalProvider(LocalAppearance provides appearance) {
        Box(Modifier.fillMaxSize().drawWithContent {
            drawContent()
            if (veil.value > 0f) drawRect(tint, alpha = veil.value)
        }) { AppColors(dim, content) }
    }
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
