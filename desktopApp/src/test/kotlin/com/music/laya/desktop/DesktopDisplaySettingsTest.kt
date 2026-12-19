package com.music.laya.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
    fun rendererChoicesOnlyOfferSupportedBackends() {
        fun choices(windows: Boolean = false, mac: Boolean = false, arm: Boolean = false) =
            DesktopRenderer.choices(windows, mac, arm).map { it.name }

        assertEquals(listOf("AUTO", "METAL", "SOFTWARE"), choices(mac = true))
        assertEquals(listOf("AUTO", "OPENGL", "SOFTWARE"), choices())
        assertEquals(listOf("AUTO", "DIRECT3D", "OPENGL", "SOFTWARE"), choices(windows = true))
        assertEquals(listOf("AUTO", "DIRECT3D", "SOFTWARE"), choices(windows = true, arm = true))
    }
}
