package com.music.laya.playback

import com.music.laya.data.lyrics.LyricLine
import com.music.laya.data.lyrics.LyricsSource
import com.music.laya.data.lyrics.LyricsTuning
import com.russhwolf.settings.MapSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ServiceLyricsTest {
    private val lines = listOf(LyricLine(1_000L, "Line"))
    private val picked = ServiceLyrics.Shown("one", lines, LyricsSource.LRC_RED)
    private val fetched = ServiceLyrics.Shown("one", lines, LyricsSource.LRCLIB)

    @Test
    fun lockScreenFollowsTheSelectedProviderEvenForIdenticalLines() {
        val tuning = LyricsTuning(MapSettings())
        tuning.setOffset(requireNotNull(picked.timeline), 500)
        tuning.setOffset(requireNotNull(fetched.timeline), -200)
        assertEquals(500, tuning.offset(ServiceLyrics.forTrack("one", picked, fetched)?.timeline))
        assertEquals(-200, tuning.offset(ServiceLyrics.forTrack("one", null, fetched)?.timeline))
    }

    @Test
    fun switchingTracksNeverAppliesAStaleSheetOrOverridesAnExplicitMiss() {
        val missing = ServiceLyrics.Shown("one", null, null)
        assertSame(missing, ServiceLyrics.forTrack("one", missing, fetched))
        assertNull(ServiceLyrics.forTrack("two", picked, fetched))
        assertSame(fetched, ServiceLyrics.forTrack("one", picked.copy(videoId = "two"), fetched))
    }
}
