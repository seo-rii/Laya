package com.music.laya.desktop

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopSingleInstanceTest {
    @Test
    fun secondLaunchRequestsActivationAndShutdownAllowsANewOwner() {
        val dir = Files.createTempDirectory("laya-instance")
        try {
            val activated = CountDownLatch(1)
            assertNotNull(DesktopSingleInstance.acquire(dir, activated::countDown)).use {
                assertNull(DesktopSingleInstance.acquire(dir) { error("Second owner") })
                assertTrue(activated.await(15, TimeUnit.SECONDS))
            }
            assertNotNull(DesktopSingleInstance.acquire(dir) {}).close()
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
