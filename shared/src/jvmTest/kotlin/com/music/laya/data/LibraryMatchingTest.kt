package com.music.laya.data

import com.music.laya.data.model.Song
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryMatchingTest {
    @Test
    fun indexesInitialsAndAccentedNames() {
        assertEquals('ㅂ', libraryIndex("  [봄날]"))
        assertEquals('ㄲ', libraryIndex("꽃"))
        assertEquals('E', libraryIndex("Été"))
        assertEquals('#', libraryIndex("123"))
        assertTrue(libraryMatches("방탄 소년단", "ㅂㅌㅅ"))
        assertTrue(libraryMatches("Beyoncé", "ONCE"))
        assertTrue(libraryMatches("Ｌａｙａ", "Laya"))
        assertFalse(libraryMatches("서울", "ㅅㅁ"))
    }

    @Test
    fun consonantsMatchHoweverTheKeyboardWritesThem() {
        assertTrue(libraryMatches("별 속으로", "ㅄ"))
        assertTrue(libraryMatches("값진 하루 사이", "ㄱㅈㅎㄹㅅㅇ"))
        assertTrue(libraryMatches("나는 하늘", "ㄴㄶ"))
        assertFalse(libraryMatches("별 속으로", "ㄳ"))
        assertEquals('ㅋ', libraryIndex("ㅋㅋㅋ"))
        assertTrue(libraryMatches("ㅋㅋㅋ 송", "ㅋㅋㅋㅅ"))
    }

    @Test
    fun usesIdsDirectlyAndLooksUpOnlyExternalMetadata() = runBlocking {
        val account = Song("abcdef12345", "봄날", "뷔", null)
        val local = account.copy(videoId = "content://device/42")
        assertEquals(account, accountTrack(account) { error("Unexpected lookup") })
        val result = accountTrack(local) { query ->
            assertFalse("content:" in query)
            listOf(local, account.copy(artist = "솔"), account.copy(title = "봄날 (Remix)"), account)
        }
        assertEquals(account, result)
    }

    @Test
    fun doesNotSubstituteOtherRecordings() = runBlocking {
        val local = Song("external:42", "Yellow", "Coldplay", null)
        assertNull(accountTrack(local) {
            listOf(local.copy(videoId = "01234567890", title = "Yellow (Live)"),
                local.copy(videoId = "98765432100", artist = "Muse"))
        })
        assertNull(accountTrack(local.copy(artist = "")) { error("Missing artist") })
    }
}
