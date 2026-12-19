package com.music.laya.desktop

import java.io.IOException
import java.nio.channels.FileChannel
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
import kotlin.concurrent.thread

/** One player per profile. The OS releases the lock even if the process exits unexpectedly. */
internal class DesktopSingleInstance private constructor(
    private val channel: FileChannel,
    private val events: WatchService?,
    private val listener: Thread,
) : AutoCloseable {
    companion object {
        /** A second launch leaves a single pending request for the existing player's window. */
        fun acquire(directory: Path, onReopen: () -> Unit): DesktopSingleInstance? =
            acquire(directory, { directory.fileSystem.newWatchService() }, onReopen)

        internal fun acquire(
            directory: Path,
            newWatcher: () -> WatchService,
            onReopen: () -> Unit,
        ): DesktopSingleInstance? {
            Files.createDirectories(directory)
            val request = directory.resolve("activate")
            val channel = FileChannel.open(directory.resolve("player.lock"), CREATE, WRITE, NOFOLLOW_LINKS)
            try {
                val lock = try {
                    channel.tryLock()
                } catch (_: OverlappingFileLockException) {
                    null
                }
                if (lock == null) {
                    channel.close()
                    try {
                        Files.createFile(request)
                    } catch (_: FileAlreadyExistsException) {
                        // The first launch has not consumed the previous request yet.
                    } catch (error: IOException) {
                        DesktopTrackLog.log("Could not request window activation: ${error.message}")
                    }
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
                                if (Files.deleteIfExists(request)) onReopen()
                                if (events == null) {
                                    Thread.sleep(1_000)
                                } else {
                                    val key = events.take()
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
