package com.music.laya

import com.music.laya.ui.player.LyricUpdates
import com.music.laya.ui.player.lyricUpdates
import kotlin.test.Test
import kotlin.test.assertEquals

class LyricUpdatesTest {
    @Test fun onlyVisibleMovingWordsRequestFrames() {
        for (bits in 0..31) {
            val visible = bits and 1 != 0
            val timed = bits and 2 != 0
            val words = bits and 4 != 0
            val playing = bits and 8 != 0
            val reduced = bits and 16 != 0
            val expected = when {
                bits == 15 -> LyricUpdates.SWEEP
                visible && timed -> LyricUpdates.READINGS
                else -> LyricUpdates.NONE
            }
            assertEquals(expected, lyricUpdates(visible, timed, words, playing, reduced), "flags $bits")
        }
    }
}
