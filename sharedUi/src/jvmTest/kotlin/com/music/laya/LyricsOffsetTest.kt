package com.music.laya

import androidx.compose.runtime.mutableStateOf
import com.music.laya.playback.PlaybackPosition
import com.music.laya.ui.player.LyricPlayhead
import com.music.laya.ui.player.adjustedLyricsPosition
import com.music.laya.ui.player.adjustedLyricsSeekTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsOffsetTest {
    @Test
    fun `highlight and tap use the same live correction`() {
        val position = PlaybackPosition().apply { report(10_000L) }
        val offset = mutableStateOf(1_500)
        val playhead = LyricPlayhead(position, offset)
        assertEquals(8_500L, playhead.positionMs)
        assertEquals(10_000L, playhead.seekTarget(playhead.positionMs))
        offset.value = -500
        assertEquals(10_500L, playhead.positionMs)
        assertEquals(10_000L, playhead.seekTarget(playhead.positionMs))
    }

    @Test
    fun `positive offset delays lyrics`() {
        assertEquals(8_500L, adjustedLyricsPosition(positionMs = 10_000L, offsetMs = 1_500))
    }

    @Test
    fun `negative offset advances lyrics`() {
        assertEquals(11_500L, adjustedLyricsPosition(positionMs = 10_000L, offsetMs = -1_500))
    }

    @Test
    fun `offset never produces a negative lyric clock`() {
        assertEquals(0L, adjustedLyricsPosition(positionMs = 500L, offsetMs = 1_500))
    }

    @Test
    fun `seeking a lyric includes its offset`() {
        assertEquals(11_500L, adjustedLyricsSeekTarget(lineTimeMs = 10_000L, offsetMs = 1_500))
        assertEquals(8_500L, adjustedLyricsSeekTarget(lineTimeMs = 10_000L, offsetMs = -1_500))
    }
}
