package com.music.laya.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
