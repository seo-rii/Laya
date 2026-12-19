package com.music.laya.data

import com.music.laya.platform.normalizeNfkc

/** Compose combining marks and fold full-width spellings before parsing catalogue metadata. */
fun normalizeMusicText(text: String): String = normalizeNfkc(text).lowercase()

/**
 * Fold Latin accents in lowercased search keys only. Removing every combining mark
 * would also turn Japanese が into か and change names in other scripts.
 */
fun foldLatinAccents(text: String): String =
    if (text.none { it in ACCENTED }) text
    else buildString(text.length) { text.forEach { append(ACCENTED[it] ?: it) } }

private val ACCENTED: Map<Char, Char> =
    "àáâãäåāăąçćĉċčďđèéêëēĕėęěĝğġģĥħìíîïĩīĭįıĵķĺļľŀłñńņňòóôõöøōŏőŕŗřśŝşšșţťŧțùúûüũūŭůűųŵýÿŷźżž"
        .zip("aaaaaaaaacccccddeeeeeeeeegggghhiiiiiiiiijklllllnnnnooooooooorrrsssssttttuuuuuuuuuuwyyyzzz")
        .toMap()
