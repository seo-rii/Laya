package com.music.laya.download

import android.content.Context
import com.music.laya.data.LikeState
import com.music.laya.data.YtMusicRepository
import com.music.laya.data.model.LikeStatus
import com.music.laya.data.model.Song
import com.music.laya.data.settings.AppSettings
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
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

/** A like may have scheduled another pass while the current song was downloading.
 * Cancel All covers that pending pass too, even if connectivity changes afterwards.
 */
internal class LikedDownloadBatches {
    private val revision = MutableStateFlow(0L)
    val changes = revision.asStateFlow()
    private var cancelled: Long? = null

    fun request() = revision.update { it + 1 }
    fun stop() { cancelled = revision.value }
    fun active(generation: Long) = generation == revision.value && generation != cancelled
}

/**
 * What later passes have to know about a like already dealt with, kept across restarts.
 *
 * A music video is saved as its catalogue song, so the liked id alone never reads as downloaded; and a
 * download the listener deleted is not one to fetch again just because the heart is still on.
 */
internal class LikedDownloadRecord(private val settings: Settings) {
    fun savedId(liked: String): String = settings.getString("saved_as:$liked", liked)

    fun savedAs(liked: String, saved: String) {
        if (saved == liked) settings.remove("saved_as:$liked") else settings.putString("saved_as:$liked", saved)
    }

    fun wanted(owner: String, liked: String): Boolean =
        deletions(owner).let { liked !in it && savedId(liked) !in it }

    fun deleted(owner: String, saved: String) = setDeletions(owner, deletions(owner) + saved)

    /** Liked again: the listener wants it after all. */
    fun liked(owner: String, id: String) = setDeletions(owner, deletions(owner) - id - savedId(id))

    /** Switched on again, which asks for every like there is. */
    fun reset(owner: String) = setDeletions(owner, emptySet())

    private fun deletions(owner: String): Set<String> =
        settings.getString("deleted:$owner", "").split(',').filterTo(linkedSetOf()) { it.isNotEmpty() }

    private fun setDeletions(owner: String, ids: Set<String>) {
        if (ids.isEmpty()) settings.remove("deleted:$owner")
        else settings.putString("deleted:$owner", ids.joinToString(","))
    }
}

/** Only the active profile may opt in. Completed files live in the usual device downloads folder. */
object LikedDownloads {
    private val enabled = MutableStateFlow<Boolean?>(null)
    val setting = enabled.asStateFlow()
    private val batches = LikedDownloadBatches()
    private var retryOnResume = false
    @Volatile private var owner: String? = null
    private val recordLock = Any()

    private fun prefs(context: Context) = context.getSharedPreferences("liked_downloads", Context.MODE_PRIVATE)
    private inline fun <T> record(context: Context, block: LikedDownloadRecord.() -> T): T =
        synchronized(recordLock) { LikedDownloadRecord(SharedPreferencesSettings(prefs(context))).block() }

    fun stopBatch() {
        retryOnResume = false
        batches.stop()
    }

    /** The system took the download service away: carry on the next time the app is opened. */
    fun pause() {
        batches.stop()
        retryOnResume = true
    }

    /** The listener deleted this download. Left alone while automatic downloads are off: nothing would undo it. */
    fun deleted(context: Context, videoId: String) {
        val owner = owner?.takeIf { enabled.value == true } ?: return
        record(context) { deleted(owner, videoId) }
    }

    fun liked(context: Context, videoId: String) {
        owner?.let { record(context) { liked(it, videoId) } }
    }

    internal fun savedAs(context: Context, liked: String, saved: String) = record(context) { savedAs(liked, saved) }

    fun foreground() {
        if (retryOnResume) {
            retryOnResume = false
            likesChanged()
        }
    }

    private var change: ((Boolean) -> Unit)? = null

    fun setEnabled(value: Boolean) { change?.invoke(value) }
    fun likesChanged() = batches.request()

    suspend fun observe(context: Context, identities: Flow<String?>, currentListener: () -> String?) {
        val prefs = prefs(context)
        identities.distinctUntilChanged().collectLatest { owner ->
            change = null
            enabled.value = null
            retryOnResume = false
            this.owner = owner
            if (owner == null) return@collectLatest
            batches.request()
            enabled.value = prefs.getBoolean(owner, false)
            val setter: (Boolean) -> Unit = { value ->
                if (owner == currentListener()) {
                    prefs.edit().putBoolean(owner, value).apply()
                    if (value && enabled.value != true) {
                        record(context) { reset(owner) }
                        batches.request()
                    }
                    enabled.value = value
                }
            }
            change = setter
            try {
                combine(enabled, AppSettings.meteredConnection, AppSettings.wifiOnlyDownloads) { on, metered, wifi ->
                    on == true && automaticNetworkAllowed(metered, wifi)
                }.distinctUntilChanged().collectLatest { allowed ->
                    if (allowed) batches.changes.collect { generation ->
                        synchronize(context, owner) {
                            batches.active(generation) && currentListener() == owner && enabled.value == true &&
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
    private suspend fun synchronize(context: Context, owner: String, valid: () -> Boolean) {
        visitLikedTracks(
            valid = valid,
            load = { token ->
                if (token == null) YtMusicRepository.browseSongs(YtMusicRepository.LIKED_MUSIC).getOrNull()
                else YtMusicRepository.moreSongs(token).getOrNull()
            },
        ) { song ->
            val id = song.videoId
            val savedId = record(context) { if (wanted(owner, id)) savedId(id) else null } ?: return@visitLikedTracks
            if (savedId in Downloads.saved.value && Downloads.savedUri(context, savedId) != null) return@visitLikedTracks
            if (!valid()) return@visitLikedTracks
            if ((LikeState.overrides.value[id] ?: LikeStatus.LIKE) != LikeStatus.LIKE) return@visitLikedTracks
            // Keep only one automatic transfer in flight. Never own a pre-existing manual job.
            val ticket = Any()
            when (Downloads.enqueueAutomatic(context, song, ticket)) {
                Downloads.EnqueueResult.SKIPPED -> return@visitLikedTracks
                Downloads.EnqueueResult.SERVICE_UNAVAILABLE -> {
                    pause()
                    return@visitLikedTracks
                }
                Downloads.EnqueueResult.STARTED -> retryOnResume = false
            }
            try {
                Downloads.active.map { it[id] }.first { it !is DownloadState.Queued && it !is DownloadState.Running }
            } finally {
                Downloads.cancelAutomatic(id, ticket)
            }
        }
    }
}

internal suspend fun visitLikedTracks(
    valid: () -> Boolean,
    load: suspend (String?) -> YtMusicRepository.SongPage?,
    download: suspend (Song) -> Unit,
) {
    val seen = hashSetOf<String>()
    val tokens = hashSetOf<String>()
    var token: String? = null
    while (valid()) {
        currentCoroutineContext().ensureActive()
        val page = load(token) ?: return
        for (song in page.songs) {
            currentCoroutineContext().ensureActive()
            if (!valid()) return
            if (song.videoId.isNotBlank() && seen.add(song.videoId)) download(song)
        }
        token = page.continuation?.takeIf { it.isNotBlank() && tokens.add(it) } ?: return
    }
}
