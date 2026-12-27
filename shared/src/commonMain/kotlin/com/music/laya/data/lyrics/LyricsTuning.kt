package com.music.laya.data.lyrics

import com.music.laya.data.settings.AppSettings
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A correction belongs to one provider's timing, independent of the displayed translation. */
data class LyricTimeline private constructor(
    internal val trackId: String,
    internal val provider: LyricsSource?,
    internal val timing: Long,
) {
    internal val key: String get() = keyFor(provider)

    /**
     * Where this sheet's correction may be stored, its own key first. A download keeps its lyrics as LRC and
     * they come back with no provider to name, so the saved copy and the provider's own sheet look under each
     * other's key: [timing] is what says they are the same sheet.
     */
    internal val keys: List<String> get() =
        listOf(key) + if (provider == null) LyricsSource.entries.map(::keyFor) else listOf(keyFor(null))

    private fun keyFor(source: LyricsSource?) = "lyrics_shift_${source?.name ?: "saved"}_$trackId"

    companion object {
        fun from(trackId: String, provider: LyricsSource?, lines: List<LyricLine>?): LyricTimeline? {
            if (trackId.isBlank() || lines.isNullOrEmpty() || lines.none { it.timeMs > 0L }) return null
            // One bounded value per track/provider. A new sheet invalidates an old correction
            // even if its first and last lines happen to start at exactly the same times.
            // Only what an LRC file carries across counts: when each sung line starts, in centiseconds.
            // Word ends, syllables and short gaps do not survive the trip through a saved download.
            var hash = 17L
            lines.filter { it.text.isNotBlank() }.map { it.timeMs / 10 }.sorted()
                .forEach { hash = hash * 1_000_003 + it }
            return LyricTimeline(trackId, provider, hash)
        }
    }
}

data class LyricsAppearance(
    val sizePercent: Int = 100,
    val weight: Int = 800,
    val showProvider: Boolean = true,
) {
    val scale: Float get() = sizePercent / 100f
}

/** Persist through the host settings store so changes survive restarts and backup imports. */
class LyricsTuning(private val settings: Settings) {
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    fun offset(timeline: LyricTimeline?): Int = timeline?.let(::stored)?.second ?: 0

    fun setOffset(timeline: LyricTimeline, value: Int) {
        // Changed where it was found, so resetting a download's lyrics also resets the provider's copy of them.
        val key = stored(timeline)?.first ?: timeline.key
        val ms = value.bounded()
        if (ms == 0) settings.remove(key)
        else settings.putString(key, "${timeline.timing}:$ms")
        _revision.value++
    }

    private fun stored(timeline: LyricTimeline): Pair<String, Int>? = timeline.keys.firstNotNullOfOrNull { key ->
        val saved = settings.getStringOrNull(key) ?: return@firstNotNullOfOrNull null
        if (saved.substringBefore(':').toLongOrNull() != timeline.timing) return@firstNotNullOfOrNull null
        saved.substringAfter(':', "").toIntOrNull()?.let { key to it.bounded() }
    }

    private val _appearance = MutableStateFlow(readAppearance())
    val appearance: StateFlow<LyricsAppearance> = _appearance

    private fun readAppearance() = LyricsAppearance(
        sizePercent = settings.getInt("lyrics_size", 100).coerceIn(75, 150),
        weight = settings.getInt("lyrics_weight", 800).coerceIn(400, 900),
        showProvider = settings.getBoolean("lyrics_show_provider", true),
    )

    fun setAppearance(value: LyricsAppearance) {
        val previous = _appearance.value
        val next = value.copy(sizePercent = value.sizePercent.coerceIn(75, 150), weight = value.weight.coerceIn(400, 900))
        if (previous.sizePercent != next.sizePercent) settings.putInt("lyrics_size", next.sizePercent)
        if (previous.weight != next.weight) settings.putInt("lyrics_weight", next.weight)
        if (previous.showProvider != next.showProvider) settings.putBoolean("lyrics_show_provider", next.showProvider)
        _appearance.value = next
    }

    internal fun reload() {
        _appearance.value = readAppearance()
        _revision.value++
    }

    private fun Int.bounded() = coerceIn(AppSettings.MIN_LYRICS_OFFSET_MS, AppSettings.MAX_LYRICS_OFFSET_MS)
}
