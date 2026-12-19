package com.music.laya.data

import com.music.laya.platform.normalizeNfd
import com.music.laya.platform.normalizeNfkc

/** Compose combining marks and fold full-width spellings before parsing catalogue metadata. */
fun normalizeMusicText(text: String): String =
    normalizeNfkc(text).lowercase()
        // Emoji presentation selectors are marks too. Once their symbols are stripped, they
        // must not become a shared title or artist key for otherwise unrelated emoji.
        .replace("\uFE0E", "")
        .replace("\uFE0F", "")

/**
 * Fold Latin accents in lowercased search keys only. Removing every combining mark
 * would also turn Japanese が into か and change names in other scripts.
 */
internal fun foldLatinAccents(text: String): String {
    if (text.all { it.code < 128 }) return text
    val folded = LATIN_ACCENTS.replace(normalizeNfd(text)) { match ->
        // These stroked letters and the dotless i do not decompose under NFD.
        when (val base = match.value.first()) {
            'đ' -> "d"
            'ħ' -> "h"
            'ı' -> "i"
            'ł' -> "l"
            'ø' -> "o"
            'ŧ' -> "t"
            else -> base.toString()
        }
    }
    // Recompose the other scripts, including Hangul syllables and kana with dakuten.
    return normalizeNfkc(folded)
}

private val LATIN_ACCENTS = Regex("""[a-z][\u0300-\u036f]+|[đħıłøŧ]""")
