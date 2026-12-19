package com.music.laya.playback

import com.music.laya.data.innertube.InnertubeParser
import com.music.laya.data.model.ArtistRef
import com.music.laya.data.model.Song
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QueueRecordingTest {
    private val seed = Song("audio", "봄날", "방탄소년단", null, durationText = "4:34", artistId = "channel")

    @Test
    fun linkedArtistBridgesTranslationsAndVideoIntros() {
        val video = Song(
            "music-video", "BTS - 봄 날 [Official MV]", "BTS", null,
            durationText = "5:15", artists = listOf(ArtistRef("BTS", "channel")), isVideo = true,
        )
        assertTrue(QueueBuilder.isSameRecording(seed, video))
        assertTrue(QueueBuilder.isSameRecording(video, seed))
        assertFalse(QueueBuilder.isSameRecording(seed, video.copy(durationText = "15:00")))
        assertFalse(QueueBuilder.isSameRecording(seed, seed.copy(videoId = "other", artistId = "namesake")))
    }

    @Test
    fun aDifferentTakeSurvivesEvenWithAnIdenticalRuntime() {
        for (label in listOf("Live", "Remix", "cover", "Acoustic", "カバー", "어쿠스틱", "翻唱", "ремикс")) {
            val take = seed.copy(videoId = label, title = "봄날 [$label]")
            assertFalse(QueueBuilder.isSameRecording(seed, take), label)
        }
    }

    @Test
    fun allCreditedArtistsCountRegardlessOfOrderOrScript() {
        val song = Song("a", "Мне", "林、뷔", null)
        assertTrue(QueueBuilder.isSameRecording(song, song.copy(videoId = "b", artist = "뷔 - Topic")))
        assertFalse(QueueBuilder.isSameRecording(song, song.copy(videoId = "c", artist = "Я")))
        val group = listOf("A", "B", "C").map { song.copy(videoId = it, title = it, artist = "$it & 林") }
        assertEquals(group.take(2), QueueBuilder.extend(listOf(seed), group, 10))
    }

    @Test
    fun nextBatchAndLatePartyEchoCannotRepeatTheFirstBatch() {
        val first = seed.copy(videoId = "one", title = "첫눈")
        val next = seed.copy(videoId = "two", title = "밤")
        val repeated = first.copy(videoId = "upload", title = "첫눈 (Official Video)")
        val late = QueueBuilder.extend(listOf(seed), listOf(repeated, next), 10)
        val live = listOf(seed, first)
        assertEquals(listOf(next), QueueBuilder.fresh(live, late, 10))
        assertEquals(listOf(next), QueueBuilder.extend(live, listOf(repeated, next), 10))
        assertTrue(QueueBuilder.fresh(live, late, 0).isEmpty())
    }

    @Test
    fun aCappedCollaborationDoesNotReserveTheOtherArtistsRecording() {
        val first = Song("one", "One", "Guest", null)
        val second = Song("two", "Two", "Guest", null)
        val capped = Song("duet", "Night", "Guest & Singer", null)
        val eligible = capped.copy(videoId = "single", artist = "Singer")
        val station = listOf(first, second, capped, eligible)
        assertEquals(listOf(first, second, eligible), QueueBuilder.extend(listOf(seed), station, 10))
    }

    @Test
    fun theCurrentSeedDeterminesTheCapEvenWithHistoryAppended() {
        val history = Song("old", "Other", "Someone", null)
        val songs = (1..5).map { seed.copy(videoId = "song$it", title = "Song $it") }
        assertEquals(songs.take(4), QueueBuilder.extend(listOf(seed, history), songs, 10, seed = seed))
    }

    @Test
    fun watchRowsUseTheVideoTypeInEveryLocaleAndChooseTheOfficialCut() {
        val rows = listOf("UGC", "OMV", "ATV").joinToString(",") { type ->
            """{"playlistPanelVideoRenderer":{
                "videoId":"$type","title":{"runs":[{"text":"밤"}]},
                "longBylineText":{"runs":[{"text":"뷔"},{"text":" • 조회수 1만회"}]},
                "navigationEndpoint":{"watchEndpoint":{"musicVideoType":"MUSIC_VIDEO_TYPE_$type"}}
            }}"""
        }
        val station = InnertubeParser.parseWatchQueue(Json.parseToJsonElement("[$rows]"))
        assertEquals(listOf(true, true, false), station.map { it.isVideo })
        assertEquals("OMV", QueueBuilder.extend(emptyList(), station, 10, preferVideos = true).single().videoId)
        assertEquals("ATV", QueueBuilder.extend(emptyList(), station, 10).single().videoId)
    }
}
