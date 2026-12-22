package com.music.laya.data

import com.music.laya.data.model.SearchFilter
import com.music.laya.data.model.SearchResult
import com.music.laya.data.model.Song
import com.music.laya.data.sources.TrackMatcher

private const val INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"

/** Pairs a Korean keyboard joins as they are typed, so that ㅂㅅ arrives as ㅄ. */
private val JOINED_INITIALS = mapOf(
    'ㄳ' to "ㄱㅅ", 'ㄵ' to "ㄴㅈ", 'ㄶ' to "ㄴㅎ", 'ㄺ' to "ㄹㄱ", 'ㄻ' to "ㄹㅁ", 'ㄼ' to "ㄹㅂ",
    'ㄽ' to "ㄹㅅ", 'ㄾ' to "ㄹㅌ", 'ㄿ' to "ㄹㅍ", 'ㅀ' to "ㄹㅎ", 'ㅄ' to "ㅂㅅ",
)

private fun Char.initial(): Char = when (this) {
    // What normalizing leaves of a consonant written on its own, as in "ㅋㅋㅋ".
    in '\u1100'..'\u1112' -> INITIALS[code - 0x1100]
    in '가'..'힣' -> INITIALS[(code - '가'.code) / 588]
    in 'a'..'z', in 'A'..'Z' -> uppercaseChar()
    else -> this
}

fun libraryIndex(title: String): Char {
    val first = foldLatinAccents(normalizeMusicText(title)).firstOrNull { it.isLetterOrDigit() }?.initial()
    return first?.takeIf { it in INITIALS || it in 'A'..'Z' } ?: '#'
}

fun libraryMatches(name: String, query: String): Boolean {
    if (query.isBlank()) return true
    val key = foldLatinAccents(normalizeMusicText(name))
    if (key.contains(foldLatinAccents(normalizeMusicText(query.trim())))) return true
    val initials = query.filterNot(Char::isWhitespace).map { JOINED_INITIALS[it] ?: it.toString() }.joinToString("")
    return initials.all { it in INITIALS } && key.filterNot(Char::isWhitespace)
        .map { it.initial() }.joinToString("").contains(initials)
}

private val videoId = Regex("""[a-zA-Z0-9_-]{11}""")

/** Resolve external rows only when the user explicitly picks an account playlist. Never send a file URI. */
suspend fun accountTrack(
    song: Song,
    search: suspend (String) -> List<Song> = { query ->
        YtMusicRepository.search(query, SearchFilter.SONGS).getOrThrow()
            .filterIsInstance<SearchResult.Track>().map { it.song }
    },
): Song? {
    if (videoId.matches(song.videoId)) return song
    if (song.title.isBlank() || song.artist.isBlank()) return null
    val target = TrackMatcher.targetOf(song)
    for (query in TrackMatcher.queries(target)) {
        val candidates = search(query).filter {
            videoId.matches(it.videoId) && TrackMatcher.sharesArtist(song.artist, it.artist) &&
                TrackMatcher.sameTitleAndVersion(song, it)
        }
        TrackMatcher.best(candidates, target)?.let { return it }
    }
    return null
}
