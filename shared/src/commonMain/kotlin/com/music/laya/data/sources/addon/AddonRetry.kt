package com.music.laya.data.sources.addon

/**
 * Idempotent catalogue and stream lookups share two retries across all transient responses.
 * A later search must not restart a retry loop within this call. A 404 remains a catalogue miss.
 */
fun addonRetryDelayMs(status: Int, retryAfter: String?, attempt: Int): Long? {
    if (attempt !in 0..1) return null
    if (status != 429 && status != 500 && status !in 502..504) return null
    val seconds = retryAfter?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    return (seconds?.times(1000)?.toLong() ?: (500L shl attempt)).coerceIn(500L, 8_000L)
}
