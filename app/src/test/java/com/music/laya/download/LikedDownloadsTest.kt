package com.music.laya.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertEquals
import com.music.laya.data.YtMusicRepository.SongPage
import com.music.laya.data.model.Song
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.runBlocking

class LikedDownloadsTest {
    @Test
    fun requiresAnActiveNetworkEvenWhenMeteredTransfersAreAllowed() {
        assertFalse(automaticNetworkAllowed(null, true))
        assertFalse(automaticNetworkAllowed(null, false))
        assertFalse(automaticNetworkAllowed(true, true))
        assertTrue(automaticNetworkAllowed(false, true))
        assertTrue(automaticNetworkAllowed(true, false))
        assertTrue(automaticNetworkAllowed(false, false))
    }

    @Test
    fun cancelAllAlsoStopsAPendingLikesRefreshUntilANewRequest() {
        val batches = LikedDownloadBatches()
        val downloading = batches.changes.value
        batches.request()
        val pending = batches.changes.value
        assertFalse(batches.active(downloading))
        assertTrue(batches.active(pending))
        batches.stop()
        assertFalse(batches.active(pending))
        assertFalse(batches.active(batches.changes.value))
        batches.request()
        assertTrue(batches.active(batches.changes.value))
        assertFalse(batches.active(pending))
    }

    private fun track(id: String) = Song(id, "Title", "Artist", null)

    @Test
    fun followsPagesOnceAndDoesNotDownloadDuplicateIds() = runBlocking {
        val pages = mutableListOf<String?>()
        val ids = mutableListOf<String>()
        visitLikedTracks({ true }, { token ->
            pages.add(token)
            val songs = if (token == null) listOf(track("a"), track("b")) else listOf(track("b"), track("c"))
            SongPage(songs, "next")
        }) { ids.add(it.videoId) }
        assertEquals(listOf(null, "next"), pages)
        assertEquals(listOf("a", "b", "c"), ids)
    }

    @Test
    fun ignoresPagesReturnedAfterSwitchingAccounts() = runBlocking {
        var active = true
        visitLikedTracks({ active }, {
            active = false
            SongPage(listOf(track("a")), null)
        }) { error("A stale response must not start a download") }
    }

    @Test
    fun aDeletedDownloadStaysDeletedUntilTheSongIsLikedAgain() {
        val settings = MapSettings()
        val record = LikedDownloadRecord(settings)
        assertTrue(record.wanted("me", "a"))
        record.deleted("me", "a")
        record.deleted("me", "b")
        assertFalse(LikedDownloadRecord(settings).wanted("me", "a"))
        assertTrue(record.wanted("someone else", "a"))
        record.liked("me", "a")
        assertTrue(record.wanted("me", "a"))
        assertFalse(record.wanted("me", "b"))
        record.reset("me")
        assertTrue(record.wanted("me", "b"))
    }

    @Test
    fun aVideoSavedAsItsSongIsFoundAndDeletedUnderEitherId() {
        val record = LikedDownloadRecord(MapSettings())
        assertEquals("video", record.savedId("video"))
        record.savedAs("video", "song")
        assertEquals("song", record.savedId("video"))
        // Downloads lists the file as the song, so that is the id a deletion arrives with.
        record.deleted("me", "song")
        assertFalse(record.wanted("me", "video"))
        record.liked("me", "video")
        assertTrue(record.wanted("me", "video"))
    }
}
