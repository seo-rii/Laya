package com.music.laya.widget

/** A dark RGB tint for white transport controls. Vivid pixels outweigh pale borders and text. */
internal fun widgetTint(samples: IntArray): Int {
    var r = 0L
    var g = 0L
    var b = 0L
    for (pixel in samples) {
        if (pixel ushr 24 < 128) continue
        val red = pixel ushr 16 and 255
        val green = pixel ushr 8 and 255
        val blue = pixel and 255
        val chroma = maxOf(red, green, blue) - minOf(red, green, blue)
        r += red * chroma
        g += green * chroma
        b += blue * chroma
    }
    val peak = maxOf(r, g, b)
    if (peak == 0L) return 0
    fun channel(value: Long) = (value * 76 / peak).toInt()
    return (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
}
