package com.music.laya.desktop

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.Density
import java.awt.event.InputEvent
import javax.swing.JPanel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.awt.event.KeyEvent as AwtKeyEvent

@OptIn(InternalComposeUiApi::class)
class DesktopDisplaySettingsTest {
    @Test
    fun scaleFollowsTheCurrentDisplayWithoutCompoundingItsPreviousDensity() {
        val laptop = DesktopScale.apply(Density(1f, 1.1f), 150)
        val external = DesktopScale.apply(Density(2f, 1.1f), 150)
        assertEquals(1.5f, laptop.density)
        assertEquals(3f, external.density)
        assertEquals(1.1f, external.fontScale)
    }

    @Test
    fun settingsAndShortcutsStayWithinTheSameRange() {
        assertEquals(75, DesktopScale.percent(-1f))
        assertEquals(175, DesktopScale.percent(200f))
        assertEquals(125, DesktopScale.percent(124f))
        assertEquals(105, DesktopScale.shortcut(Key.Equals, 100))
        assertEquals(75, DesktopScale.shortcut(Key.Minus, 75))
        assertEquals(175, DesktopScale.shortcut(Key.NumPadAdd, 175))
        assertEquals(100, DesktopScale.shortcut(Key.Zero, 140))
        assertNull(DesktopScale.shortcut(Key.F, 100))
    }

    @Test
    fun aZoomShortcutAlsoTakesTheCharacterItTypes() {
        val source = JPanel()
        fun event(id: Int, code: Int, char: Char, key: Key, type: KeyEventType, ctrl: Boolean) = KeyEvent(
            key = key,
            type = type,
            isCtrlPressed = ctrl,
            nativeEvent = AwtKeyEvent(source, id, 0L, if (ctrl) InputEvent.CTRL_DOWN_MASK else 0, code, char),
        )
        val keys = DesktopZoomKeys(mac = false)
        var zoom = 140
        fun handle(event: KeyEvent) = keys.handle(event, zoom) { zoom = it }
        fun press(ctrl: Boolean) =
            handle(event(AwtKeyEvent.KEY_PRESSED, AwtKeyEvent.VK_0, '0', Key.Zero, KeyEventType.KeyDown, ctrl))
        fun typed(ctrl: Boolean) = handle(
            event(AwtKeyEvent.KEY_TYPED, AwtKeyEvent.VK_UNDEFINED, '0', Key.Unknown, KeyEventType.Unknown, ctrl),
        )

        assertTrue(press(ctrl = true))
        assertEquals(100, zoom)
        assertTrue(typed(ctrl = true))
        assertTrue(handle(event(AwtKeyEvent.KEY_RELEASED, AwtKeyEvent.VK_0, '0', Key.Zero, KeyEventType.KeyUp, true)))
        assertFalse(press(ctrl = false))
        assertFalse(typed(ctrl = false))
    }

    @Test
    fun theRendererInUseIsNamedLikeItsSetting() {
        assertEquals("Software", DesktopRenderer.describe("SOFTWARE_FAST"))
        assertEquals("OpenGL", DesktopRenderer.describe("OPENGL"))
        assertEquals("ANGLE", DesktopRenderer.describe("ANGLE"))
    }

    @Test
    fun rendererChoicesOnlyOfferSupportedBackends() {
        fun choices(windows: Boolean = false, mac: Boolean = false, arm: Boolean = false) =
            DesktopRenderer.choices(windows, mac, arm).map { it.name }

        assertEquals(listOf("AUTO", "METAL", "SOFTWARE"), choices(mac = true))
        assertEquals(listOf("AUTO", "OPENGL", "SOFTWARE"), choices())
        assertEquals(listOf("AUTO", "DIRECT3D", "OPENGL", "SOFTWARE"), choices(windows = true))
        assertEquals(listOf("AUTO", "DIRECT3D", "SOFTWARE"), choices(windows = true, arm = true))
    }
}
