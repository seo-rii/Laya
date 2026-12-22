package com.music.laya.desktop

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.WatchService
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** One player per profile. The OS releases the lock even if the process exits unexpectedly. */
internal class DesktopSingleInstance private constructor(
    private val channel: FileChannel,
    private val events: WatchService?,
    private val listener: Thread,
) : AutoCloseable {
    companion object {
        private const val HANDOVER_SECONDS = 10L

        /**
         * A second launch leaves a single pending request for the existing player's window. While [answering]
         * is false that player is quitting and leaves the request alone, and the launch takes its place.
         */
        fun acquire(
            directory: Path,
            answering: () -> Boolean = { true },
            onReopen: () -> Unit,
        ): DesktopSingleInstance? =
            acquire(directory, { directory.fileSystem.newWatchService() }, answering, onReopen)

        internal fun acquire(
            directory: Path,
            newWatcher: () -> WatchService,
            answering: () -> Boolean,
            onReopen: () -> Unit,
        ): DesktopSingleInstance? {
            Files.createDirectories(directory)
            val request = directory.resolve("activate")
            val channel = FileChannel.open(directory.resolve("player.lock"), CREATE, WRITE, NOFOLLOW_LINKS)
            try {
                if (channel.lockIfFree() == null && !takeOver(channel, request)) {
                    channel.close()
                    return null
                }
                // The watch quota is shared with other programs on Linux. A failed
                // registration must not release a valid lock or disable activation.
                val events = try {
                    val watcher = newWatcher()
                    try {
                        directory.register(watcher, ENTRY_CREATE)
                        watcher
                    } catch (error: Throwable) {
                        watcher.close()
                        throw error
                    }
                } catch (_: IOException) {
                    null
                } catch (_: UnsupportedOperationException) {
                    null
                }
                try {
                    val listener = thread(name = "Laya window activation", isDaemon = true) {
                        try {
                            // Also consume requests made between taking the lock and registering.
                            while (!Thread.currentThread().isInterrupted) {
                                if (answering() && Files.deleteIfExists(request)) onReopen()
                                if (events == null) {
                                    Thread.sleep(1_000)
                                } else {
                                    // macOS compares listings every few seconds, and so misses a request
                                    // replaced in between: look again without waiting to be told.
                                    val key = events.poll(1, TimeUnit.SECONDS) ?: continue
                                    key.pollEvents()
                                    if (!key.reset()) break
                                }
                            }
                        } catch (_: ClosedWatchServiceException) {
                            // Application shutdown.
                        } catch (_: InterruptedException) {
                            // Shutdown while polling without a watch service.
                        } catch (error: IOException) {
                            DesktopTrackLog.log("Window activation unavailable: ${error.message}")
                        }
                    }
                    return DesktopSingleInstance(channel, events, listener)
                } catch (error: Throwable) {
                    events?.close()
                    throw error
                }
            } catch (error: Throwable) {
                channel.close()
                throw error
            }
        }

        private fun FileChannel.lockIfFree(): FileLock? = try {
            tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        }

        /** Asks the running player for its window; true once that player has exited without answering. */
        private fun takeOver(channel: FileChannel, request: Path): Boolean {
            try {
                Files.createFile(request)
            } catch (_: FileAlreadyExistsException) {
                // The first launch has not consumed the previous request yet.
            } catch (error: IOException) {
                DesktopTrackLog.log("Could not request window activation: ${error.message}")
                return false
            }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(HANDOVER_SECONDS)
            while (System.nanoTime() < deadline) {
                Thread.sleep(50)
                if (Files.notExists(request)) return false
                if (channel.lockIfFree() != null) {
                    Files.deleteIfExists(request)
                    return true
                }
            }
            return false
        }
    }

    override fun close() {
        try {
            listener.interrupt()
            events?.close()
            if (Thread.currentThread() !== listener) listener.join(1_500)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            channel.close()
        }
    }
}
