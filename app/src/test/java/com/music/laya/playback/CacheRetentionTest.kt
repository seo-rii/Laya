package com.music.laya.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class CacheRetentionTest {
    @Test
    fun protectsTheCurrentFamilyAndUncertainAgesWhileRemovingTheOldestFirst() {
        val touches = listOf("id" to 1L, "id#alt#watch" to 2L, "id2" to 8L, "unknown" to -1L,
            "cold" to 4L, "boundary" to 10L, "fresh" to 11L)
        assertEquals(listOf("cold", "id2"), expiredAudio(touches, 10L, "id"))
        assertEquals(listOf("id", "id#alt#watch", "cold", "id2"), expiredAudio(touches, 10L, null))
    }
}
