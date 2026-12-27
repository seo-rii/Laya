package com.music.laya.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetPaletteTest {
    @Test
    fun usesCoverHueWithoutLettingWhiteBordersOrTransparencyWashItOut() {
        val warm = intArrayOf(0xffff0000.toInt(), 0xffffffff.toInt(), 0x0000ff00)
        assertEquals(0x4c0000, widgetTint(warm))
        assertEquals(0x004c00, widgetTint(intArrayOf(0xff00ff00.toInt())))
    }

    @Test
    fun neutralOrAbsentArtKeepsTheBlackScrim() {
        assertEquals(0, widgetTint(intArrayOf(0xffcccccc.toInt(), 0xff000000.toInt())))
        assertEquals(0, widgetTint(intArrayOf()))
    }
}
