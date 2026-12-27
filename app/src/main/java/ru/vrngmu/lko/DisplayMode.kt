package ru.vrngmu.lko

import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToInt

internal fun Activity.requestFastDisplay() {
    @Suppress("DEPRECATION")
    val screen = if (Build.VERSION.SDK_INT >= 30) display ?: return else windowManager.defaultDisplay
    val current = screen.mode
    val fastest = screen.supportedModes.filter {
        it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
    }.maxByOrNull { it.refreshRate } ?: return
    val params = window.attributes
    if (params.preferredDisplayModeId != fastest.modeId || params.preferredRefreshRate != fastest.refreshRate) {
        params.preferredDisplayModeId = fastest.modeId
        params.preferredRefreshRate = fastest.refreshRate
        window.attributes = params
    }
}

@Composable
internal fun displayReading(): String {
    val view = LocalView.current
    fun reading(): String {
        val d = view.display ?: return "Нет данных"
        val m = d.mode
        val max = d.supportedModes.filter {
            it.physicalWidth == m.physicalWidth && it.physicalHeight == m.physicalHeight
        }.maxOfOrNull { it.refreshRate } ?: d.refreshRate
        return "${d.refreshRate.roundToInt()} Гц  ·  максимум ${max.roundToInt()} Гц"
    }
    var text by remember(view) { mutableStateOf(reading()) }
    DisposableEffect(view) {
        val manager = view.context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = Unit
            override fun onDisplayRemoved(id: Int) = Unit
            override fun onDisplayChanged(id: Int) {
                if (id == view.display?.displayId) text = reading()
            }
        }
        manager.registerDisplayListener(listener, null)
        text = reading()
        onDispose { manager.unregisterDisplayListener(listener) }
    }
    return text
}
