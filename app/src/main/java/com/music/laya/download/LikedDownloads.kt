package com.music.laya.download

import android.content.Context
import com.music.laya.data.LikeState
import com.music.laya.data.YtMusicRepository
import com.music.laya.data.model.LikeStatus
import com.music.laya.data.settings.AppSettings
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal fun automaticNetworkAllowed(metered: Boolean?, unmeteredOnly: Boolean) =
    metered != null && (!unmeteredOnly || !metered)

/** Only the active profile may opt in. Completed files live in the usual device downloads folder. */
object LikedDownloads {
    private val enabled = MutableStateFlow<Boolean?>(null)
    val setting = enabled.asStateFlow()
    private val revision = MutableStateFlow(0L)
    private var change: ((Boolean) -> Unit)? = null

    fun setEnabled(value: Boolean) { change?.invoke(value) }
    fun likesChanged() { revision.update { it + 1 } }

    suspend fun observe(context: Context, identities: Flow<String?>, currentListener: () -> String?) {
        val prefs = context.getSharedPreferences("liked_downloads", Context.MODE_PRIVATE)
        identities.distinctUntilChanged().collectLatest { owner ->
            change = null
            enabled.value = null
            if (owner == null) return@collectLatest
            enabled.value = prefs.getBoolean(owner, false)
            val setter: (Boolean) -> Unit = { value ->
                if (owner == currentListener()) {
                    prefs.edit().putBoolean(owner, value).apply()
                    enabled.value = value
                }
            }
            change = setter
            try {
                combine(enabled, AppSettings.meteredConnection, AppSettings.wifiOnlyDownloads) { on, metered, wifi ->
                    on == true && automaticNetworkAllowed(metered, wifi)
                }.distinctUntilChanged().collectLatest { allowed ->
                    if (allowed) revision.collect { generation ->
                        synchronize(context) {
                            currentListener() == owner && enabled.value == true && generation == revision.value &&
                                automaticNetworkAllowed(AppSettings.meteredConnection.value, AppSettings.wifiOnlyDownloads.value)
                        }
                    }
                }
            } finally {
                if (change === setter) {
                    change = null
                    enabled.value = null
                }
            }
        }
    }

    /** Re-read after a confirmed like, finishing the current track before switching snapshots. */
    private suspend fun synchronize(context: Context, valid: () -> Boolean) {
        if (!valid()) return
        val seen = hashSetOf<String>()
        val tokens = hashSetOf<String>()
        var page = YtMusicRepository.browseSongs(YtMusicRepository.LIKED_MUSIC).getOrNull() ?: return
        while (valid()) {
            for (song in page.songs) {
                currentCoroutineContext().ensureActive()
                if (!valid()) return
                val id = song.videoId
                if (id.isBlank() || !seen.add(id) || id in Downloads.saved.value) continue
                if ((LikeState.overrides.value[id] ?: LikeStatus.LIKE) != LikeStatus.LIKE) continue
                // Keep only one automatic transfer in flight; never own a pre-existing manual job.
                val ticket = Any()
                if (!Downloads.enqueueAutomatic(context, song, ticket)) continue
                try {
                    Downloads.active.map { it[id] }.first { it !is DownloadState.Queued && it !is DownloadState.Running }
                } finally {
                    Downloads.cancelAutomatic(id, ticket)
                }
            }
            val token = page.continuation?.takeIf { it.isNotBlank() && tokens.add(it) } ?: return
            if (!valid()) return
            page = YtMusicRepository.moreSongs(token).getOrNull() ?: return
        }
    }
}
