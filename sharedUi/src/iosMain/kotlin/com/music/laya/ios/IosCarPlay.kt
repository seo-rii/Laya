package com.music.laya.ios

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import com.music.laya.data.listentogether.ListenTogether
import com.music.laya.data.model.Song
import com.music.laya.sharedui.resources.Res
import com.music.laya.sharedui.resources.downloads
import com.music.laya.sharedui.resources.listen_together_nothing_playing
import com.music.laya.sharedui.resources.queue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString

private const val SECTION_LIMIT = 40

class CarPlayTrack internal constructor(
    internal val song: Song,
    internal val queueIndex: Int?,
    val playing: Boolean,
) {
    val title: String get() = song.title
    val artist: String get() = song.artist
}

interface CarPlayHost {
    fun publish(
        queueTitle: String,
        downloadsTitle: String,
        emptyTitle: String,
        queue: List<CarPlayTrack>,
        downloads: List<CarPlayTrack>,
    )
}

/** The car owns only an observer. Transport, queue restoration and Now Playing belong to the app's player. */
class IosCarPlaySession(engine: AudioEngine, cast: CastNative, host: CarPlayHost) {
    private val scope = MainScope()
    private val player: IosPlayer
    private var downloads = emptyList<Song>()

    // A car-only cold launch has no Compose window to dispatch pending snapshot changes.
    private val observer = Snapshot.registerGlobalWriteObserver {
        if (!IosWidgets.ready) scope.launch { Snapshot.sendApplyNotifications() }
    }

    init {
        prepareIosPlayback(engine, cast)
        player = IosPlayer.shared(engine)
        scope.launch {
            val queueTitle = getString(Res.string.queue)
            val downloadsTitle = getString(Res.string.downloads)
            val emptyTitle = getString(Res.string.listen_together_nothing_playing)
            val saved = IosDownloads.savedIds.map {
                withContext(Dispatchers.Default) { IosDownloads.songs(SECTION_LIMIT) }
            }
            snapshotFlow { Triple(player.queue, player.index, player.isPlaying) }
                .combine(saved) { state, songs -> state to songs }
                .collect { (state, songs) ->
                    val (queue, index, playing) = state
                    downloads = songs
                    val upcoming = (index.coerceAtLeast(0) until queue.size).take(SECTION_LIMIT).map { i ->
                        CarPlayTrack(queue[i], i, playing && i == index)
                    }
                    host.publish(queueTitle, downloadsTitle, emptyTitle, upcoming, songs.map { CarPlayTrack(it, null, false) })
                }
        }
    }

    fun select(track: CarPlayTrack): Boolean {
        if (ListenTogether.state.value.controlsLocked) return false
        val index = track.queueIndex
        if (index != null) {
            // A stale row after a queue edit must never play its replacement.
            if (player.queue.getOrNull(index) !== track.song) return false
            if (index != player.index) player.jumpTo(index)
            else if (!player.isPlaying && !player.isLoading) player.setPlaying(true)
        } else {
            val at = downloads.indexOfFirst { it.videoId == track.song.videoId }
            if (at < 0 || IosDownloads.fileUrl(track.song.videoId) != downloads[at].localUri) return false
            player.play(downloads, at)
        }
        return true
    }

    fun disconnect() {
        observer.dispose()
        scope.cancel()
    }
}
