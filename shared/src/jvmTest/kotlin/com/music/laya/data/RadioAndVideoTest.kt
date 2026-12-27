package com.music.laya.data

import com.music.laya.data.model.Song
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RadioAndVideoTest {
    private val song = Song("audio", "밤", "뷔", null, durationText = "3:00", artistId = "artist-v")
    private val upload = song.copy(videoId = "upload", videoType = "UGC", isVideo = true)
    private val official = upload.copy(videoId = "official", videoType = "OMV")

    @Test
    fun dynamicStationsStopWhileFinitePlaylistsContinue() {
        for (id in listOf("RDAMVMseed", "VLRDAMVMseed", "RDMMseed", "VLRDTMAKmix")) {
            assertNull(YtMusicRepository.songContinuation(id, "next"))
        }
        for (id in listOf("VLRDCLAKeditorial", "VLPL123", "VLLM", "MPREb456")) {
            assertEquals("next", YtMusicRepository.songContinuation(id, "next"))
        }
    }

    @Test
    fun earlierUploadsCannotHideTheOfficialVideoInTheNextQuery() = runBlocking {
        val queries = mutableListOf<String>()
        val translated = official.copy(artist = "V", durationText = "3:40")
        val match = YtMusicRepository.findVideo(song) { query ->
            queries += query
            if (queries.size == 1) listOf(upload) else listOf(translated)
        }
        assertEquals(translated, match)
        assertEquals(listOf("밤 뷔", "밤"), queries)
    }

    @Test
    fun stopAfterAnOfficialHitAndRejectIncompatibleCuts() = runBlocking {
        var requests = 0
        val match = YtMusicRepository.findVideo(song) {
            requests++
            listOf(upload, official.copy(title = "밤 [Live]"), official)
        }
        assertEquals(official, match)
        assertEquals(1, requests)
        val miss = YtMusicRepository.findVideo(song) {
            listOf(
                upload.copy(artistId = "unrelated"),
                official.copy(title = "밤 (Official Audio)"),
                official.copy(title = "밤 (Acoustic)"),
                official.copy(videoType = "ATV"),
            )
        }
        assertNull(miss)
    }

    @Test
    fun anOfficialSourceUploadRanksBetweenTheMusicVideoAndAFansCopy() = runBlocking {
        val broadcast = official.copy(videoId = "broadcast", videoType = "OFFICIAL_SOURCE_MUSIC")
        assertEquals(broadcast, YtMusicRepository.findVideo(song) { listOf(upload, broadcast) })
        val pages = listOf(listOf(broadcast), listOf(official)).iterator()
        assertEquals(official, YtMusicRepository.findVideo(song) { if (pages.hasNext()) pages.next() else emptyList() })
    }

    @Test
    fun aHistoryRowCanBeItsOwnVideoWhenConfirmedByTheVideoCatalogue() = runBlocking {
        val restored = song.copy(isVideo = false, videoType = null)
        val own = upload.copy(videoId = restored.videoId)
        assertEquals(own, YtMusicRepository.findVideo(restored) { listOf(own) })
        assertNull(YtMusicRepository.findVideo(restored) {
            listOf(restored, own.copy(videoType = "ATV"), own.copy(title = "밤 (Official Audio)"))
        })
    }

    @Test
    fun realUploadIsPreferredToAnOfficialLyricVideo() = runBlocking {
        val lyric = official.copy(title = "밤 (Lyrics)")
        assertEquals(upload, YtMusicRepository.findVideo(song) { listOf(lyric, upload) })
        assertEquals(lyric, YtMusicRepository.findVideo(song) { listOf(lyric) })
    }
}
