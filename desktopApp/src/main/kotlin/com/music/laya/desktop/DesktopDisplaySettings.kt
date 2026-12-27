package com.music.laya.desktop

import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

internal object DesktopScale {
    const val MIN = 75
    const val MAX = 175
    const val STEP = 5

    fun percent(value: Float): Int =
        if (value.isFinite()) (value.coerceIn(MIN.toFloat(), MAX.toFloat()) / STEP).roundToInt() * STEP else 100

    /** Compose updates this base density when the AWT window changes monitors. */
    fun apply(base: Density, percent: Int): Density = Density(base.density * percent / 100f, base.fontScale)

    fun shortcut(key: Key, current: Int): Int? = when (key) {
        Key.Plus, Key.Equals, Key.NumPadAdd -> (current + STEP).coerceAtMost(MAX)
        Key.Minus, Key.NumPadSubtract -> (current - STEP).coerceAtLeast(MIN)
        Key.Zero, Key.NumPad0 -> 100
        else -> null
    }
}

internal class DesktopZoomKeys(private val mac: Boolean) {
    private var pressed = false

    /** Linux sends the character a shortcut types as an event of its own, and a text field would take it. */
    fun handle(event: KeyEvent, current: Int, zoom: (Int) -> Unit): Boolean {
        if (event.awtEventOrNull?.id == java.awt.event.KeyEvent.KEY_TYPED) return pressed
        pressed = false
        if (event.isAltPressed || (if (mac) !event.isMetaPressed else !event.isCtrlPressed)) return false
        val next = DesktopScale.shortcut(event.key, current) ?: return false
        if (event.type == KeyEventType.KeyDown) {
            pressed = true
            zoom(next)
        }
        return true
    }
}

internal enum class DesktopRenderer(val label: String) {
    AUTO("Auto"), DIRECT3D("Direct3D"), METAL("Metal"), OPENGL("OpenGL"), SOFTWARE("Software");

    companion object {
        fun choices(windows: Boolean, mac: Boolean, arm: Boolean): List<DesktopRenderer> = buildList {
            add(AUTO)
            if (windows) add(DIRECT3D)
            if (mac) add(METAL)
            if (!mac && !(windows && arm)) add(OPENGL)
            add(SOFTWARE)
        }

        fun describe(api: String): String =
            // Skiko tells its software renderers apart: SOFTWARE_FAST, SOFTWARE_COMPAT.
            entries.firstOrNull { api == it.name || api.startsWith("${it.name}_") }?.label ?: api
    }
}

internal object DesktopDisplaySettings {
    private const val SCALE = "desktop_ui_scale"
    private const val RENDERER = "desktop_renderer"
    private const val API = "skiko.renderApi"
    private val persistence = DesktopPersistence()
    private val _scale = MutableStateFlow(DesktopScale.percent(persistence.int(SCALE, 100).toFloat()))
    val scale: StateFlow<Int> = _scale

    fun setScale(value: Float) {
        val percent = DesktopScale.percent(value)
        if (_scale.value == percent) return
        persistence.saveInt(SCALE, percent)
        _scale.value = percent
    }

    private val zoomKeys = DesktopZoomKeys(DesktopPlatform.isMac)

    fun handleShortcut(event: KeyEvent): Boolean = zoomKeys.handle(event, _scale.value) { setScale(it.toFloat()) }

    val renderers = DesktopRenderer.choices(
        DesktopPlatform.isWindows,
        DesktopPlatform.isMac,
        System.getProperty("os.arch").lowercase() in setOf("arm64", "aarch64"),
    )
    val initialRenderer = persistence.string(RENDERER).let { saved ->
        renderers.firstOrNull { it.name == saved } ?: DesktopRenderer.AUTO
    }
    private val _selected = MutableStateFlow(initialRenderer)
    val selected: StateFlow<DesktopRenderer> = _selected
    private val _active = MutableStateFlow("…")
    val active: StateFlow<String> = _active
    val overrideSource = when {
        System.getenv("SKIKO_RENDER_API") != null -> "SKIKO_RENDER_API"
        System.getProperty(API) != null -> "-D$API"
        else -> null
    }

    /** Skiko reads this as it creates the first window. Explicit launcher options always win. */
    fun installRenderer() {
        if (overrideSource == null && initialRenderer != DesktopRenderer.AUTO) {
            System.setProperty(API, initialRenderer.name)
        }
    }

    fun select(renderer: DesktopRenderer) {
        if (renderer !in renderers || overrideSource != null) return
        persistence.saveString(RENDERER, renderer.name)
        _selected.value = renderer
    }

    fun reportRenderer(api: String) {
        _active.value = DesktopRenderer.describe(api)
    }
}
