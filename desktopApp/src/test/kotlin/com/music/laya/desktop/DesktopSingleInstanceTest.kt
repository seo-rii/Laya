package com.music.laya.desktop

import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopSingleInstanceTest {
    @Test
    fun aFullWatchQuotaKeepsTheLockAndStillActivatesTheExistingWindow() {
        val dir = Files.createTempDirectory("laya-instance-poll")
        try {
            val activated = CountDownLatch(1)
            val owner = DesktopSingleInstance.acquire(dir, { throw IOException("watch quota") }, { true }, activated::countDown)
            assertNotNull(owner).use {
                assertNull(DesktopSingleInstance.acquire(dir) { error("Second owner") })
                assertTrue(activated.await(15, TimeUnit.SECONDS))
            }
            assertNotNull(DesktopSingleInstance.acquire(dir) {}).close()
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun aLaunchDuringAQuitWaitsForThePlayerToGoAndTakesItsPlace() {
        val dir = Files.createTempDirectory("laya-instance-quit")
        try {
            val quitting = assertNotNull(
                DesktopSingleInstance.acquire(dir, answering = { false }) { error("Already quitting") },
            )
            val next = CompletableFuture.supplyAsync { DesktopSingleInstance.acquire(dir) {} }
            assertFailsWith<TimeoutException> { next.get(1_500, TimeUnit.MILLISECONDS) }
            quitting.close()
            assertNotNull(next.get(5, TimeUnit.SECONDS)).close()
            assertFalse(Files.exists(dir.resolve("activate")))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun secondLaunchRequestsActivationAndShutdownAllowsANewOwner() {
        val dir = Files.createTempDirectory("laya-instance")
        try {
            val activated = CountDownLatch(1)
            assertNotNull(DesktopSingleInstance.acquire(dir, onReopen = activated::countDown)).use {
                assertNull(DesktopSingleInstance.acquire(dir) { error("Second owner") })
                assertTrue(activated.await(15, TimeUnit.SECONDS))
            }
            assertNotNull(DesktopSingleInstance.acquire(dir) {}).close()
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
