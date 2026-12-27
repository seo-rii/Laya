package com.music.laya.data.lyrics

import com.music.laya.data.settings.AppSettings
import com.music.laya.data.settings.AppSettingsHost
import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LyricsTuningTest {
    private val original = listOf(
        LyricLine(1_000, "Intro"),
        LyricLine(2_000, "가사", listOf(LyricWord(2_100, 2_900, "가사"))),
        LyricLine(4_000, "End"),
    )

    private fun sheet(
        song: String = "track",
        source: LyricsSource? = LyricsSource.LRC_RED,
        lines: List<LyricLine> = original,
    ) = assertNotNull(LyricTimeline.from(song, source, lines))

    @Test
    fun shiftsSurviveRestartAndStaySeparateByTrackAndProvider() {
        val settings = MapSettings()
        val first = LyricsTuning(settings)
        val other = sheet(source = LyricsSource.BINI_LYRICS)
        first.setOffset(sheet(), 300)
        first.setOffset(other, -600)
        val reopened = LyricsTuning(settings)
        assertEquals(300, reopened.offset(sheet()))
        assertEquals(-600, reopened.offset(other))
        assertEquals(0, reopened.offset(sheet(song = "other")))
        assertEquals(0, reopened.offset(sheet(source = LyricsSource.LRCLIB)))
        reopened.setOffset(sheet(), 0)
        assertEquals(0, reopened.offset(sheet()))
        assertEquals(-600, reopened.offset(other))
    }

    @Test
    fun globalShiftAndTrackCorrectionSurviveRestartIndependently() {
        val settings = MapSettings()
        AppSettings.init(settings, AppSettingsHost())
        AppSettings.setLyricsOffsetMs(300)
        AppSettings.lyricsTuning.setOffset(sheet(), -125)
        AppSettings.init(settings, AppSettingsHost())
        assertEquals(300, AppSettings.lyricsOffsetMs.value)
        assertEquals(-125, AppSettings.lyricsTuning.offset(sheet()))
        AppSettings.lyricsTuning.setOffset(sheet(), 0)
        assertEquals(300, AppSettings.lyricsOffsetMs.value)
        AppSettings.setLyricsOffsetMs(0)
    }

    @Test
    fun changedTimingInvalidatesShiftButTextCorrectionsDoNot() {
        val tuning = LyricsTuning(MapSettings())
        tuning.setOffset(sheet(), 250)
        fun revised(line: LyricLine) = sheet(lines = listOf(original.first(), line, original.last()))
        assertEquals(250, tuning.offset(revised(original[1].copy(text = "수정"))))
        assertEquals(0, tuning.offset(revised(original[1].copy(timeMs = 2_010))))
    }

    @Test
    fun aDownloadsSavedLyricsShareTheProvidersCorrection() {
        val streamed = listOf(
            LyricLine(0, ""),
            LyricLine(
                12_345, "Hello there",
                listOf(LyricWord(12_345, 12_801, "Hello"), LyricWord(12_907, 13_456, "there")),
                sungUntilMs = 13_456,
                background = LyricLine(13_501, "(there)", listOf(LyricWord(13_501, 13_999, "(there)"))),
            ),
            LyricLine(14_001, ""),
            LyricLine(15_678, "Goodbye", listOf(LyricWord(15_678, 16_789, "Goodbye"))),
        )
        val tuning = LyricsTuning(MapSettings())
        for (text in listOf(streamed.toLrc(), streamed.toEnhancedLrc())) {
            val provider = sheet(lines = streamed)
            val saved = sheet(source = null, lines = assertNotNull(TagLyrics.linesOf(text)).withBackgroundVocals())
            tuning.setOffset(provider, 500)
            assertEquals(500, tuning.offset(saved))
            tuning.setOffset(saved, -250)
            assertEquals(-250, tuning.offset(provider))
            tuning.setOffset(saved, 0)
            assertEquals(0, tuning.offset(saved))
            assertEquals(0, tuning.offset(provider))
            tuning.setOffset(saved, 125)
            assertEquals(125, tuning.offset(provider))
            tuning.setOffset(provider, 0)
        }
    }

    @Test
    fun typographyAndProviderVisibilitySurviveRestartWithinReadableBounds() {
        val settings = MapSettings()
        val tuning = LyricsTuning(settings)
        assertEquals(LyricsAppearance(), tuning.appearance.value)
        tuning.setAppearance(LyricsAppearance(300, 20, false))
        assertEquals(LyricsAppearance(150, 400, false), LyricsTuning(settings).appearance.value)
        settings.putInt("lyrics_size", 125)
        tuning.reload()
        assertEquals(1.25f, tuning.appearance.value.scale)
    }

    @Test
    fun plainLyricsAndMissingSheetsCannotAcquireCorrections() {
        assertNull(LyricTimeline.from("track", null, null))
        assertNull(LyricTimeline.from("track", null, listOf(LyricLine(0, "Not timed"))))
        assertNull(LyricTimeline.from("", null, original))
        val tuning = LyricsTuning(MapSettings())
        tuning.setOffset(sheet(), Int.MAX_VALUE)
        assertEquals(5_000, tuning.offset(sheet()))
    }
}
