package com.music.laya.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniPlayerGesturesTest {
    @Test
    fun flicksWorkInBothDirectionsWithoutSkippingForJitter() {
        assertTrue(skipOnRelease(-42f, 540f, -950f))
        assertTrue(skipOnRelease(42f, 540f, 950f))
        assertFalse(skipOnRelease(12f, 320f, 1_500f))
        assertFalse(skipOnRelease(70f, 320f, 250f))
    }

    @Test
    fun longSwipeCommitsUnlessTheListenerFlicksBack() {
        assertTrue(skipOnRelease(90f, 320f, 0f))
        assertFalse(skipOnRelease(90f, 320f, -800f))
        assertFalse(skipOnRelease(-90f, 320f, 800f))
    }
}
