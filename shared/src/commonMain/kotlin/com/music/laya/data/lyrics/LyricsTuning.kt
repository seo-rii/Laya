package com.music.laya.data.lyrics

import com.music.laya.data.settings.AppSettings
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A correction belongs to one provider's timing, independent of the displayed translation. */
data class LyricTimeline private constructor(internal val key: String, internal val timing: Long) {
    companion object {
        fun from(trackId: String, provider: LyricsSource?, lines: List<LyricLine>?): LyricTimeline? {
            if (trackId.isBlank() || lines.isNullOrEmpty() || lines.none { it.timeMs > 0L }) return null
            // One bounded value per track/provider. A new sheet invalidates an old correction
            // even if its first and last lines happen to start at exactly the same times.
            var hash = 17L
            fun add(time: Long) { hash = hash * 1_000_003 + time }
            fun addLine(line: LyricLine) {
                add(line.timeMs)
                add(line.sungUntilMs ?: -1L)
                add(line.words.size.toLong())
                for (word in line.words) {
                    add(word.startMs)
                    add(word.endMs)
                    add(word.syllables.size.toLong())
                    for (part in word.syllables) {
                        add(part.startMs)
                        add(part.endMs)
                    }
                }
            }
            for (line in lines) {
                addLine(line)
                add(if (line.background == null) 0L else 1L)
                line.background?.let(::addLine)
            }
            return LyricTimeline("lyrics_shift_${provider?.name ?: "saved"}_$trackId", hash)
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

    fun offset(timeline: LyricTimeline?): Int {
        if (timeline == null) return 0
        val saved = settings.getStringOrNull(timeline.key) ?: return 0
        if (saved.substringBefore(':').toLongOrNull() != timeline.timing) return 0
        return saved.substringAfter(':', "").toIntOrNull()?.bounded() ?: 0
    }

    fun setOffset(timeline: LyricTimeline, value: Int) {
        val ms = value.bounded()
        if (ms == 0) settings.remove(timeline.key)
        else settings.putString(timeline.key, "${timeline.timing}:$ms")
        _revision.value++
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
