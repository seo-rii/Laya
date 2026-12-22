package com.music.laya.playback

internal fun playingEntry(key: String, playing: String?) =
    !playing.isNullOrBlank() && (key == playing || key.startsWith("$playing#"))

internal fun expiredAudio(lastTouches: List<Pair<String, Long>>, cutoff: Long, playing: String?): List<String> =
    lastTouches.filter { (key, time) -> time in 1L until cutoff && !playingEntry(key, playing) }
        .sortedBy { it.second }
        .map { it.first }
