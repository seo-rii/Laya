package com.music.laya.data.model

import com.music.laya.data.normalizeMusicText

enum class ReleaseKind { ALBUM, SINGLE, EP }

/** Missing fields mean the catalogue didn't tell us, especially for unbadged releases. */
data class ReleaseInfo(
    val kind: ReleaseKind?,
    /** YYYYMMDD, with zero for an unknown month or day. */
    val date: Int?,
    val explicit: Boolean?,
    val deluxe: Boolean,
) {
    val edition: String get() = listOfNotNull(
        when (explicit) {
            true -> "Explicit"
            false -> "Clean"
            null -> null
        },
        "Deluxe".takeIf { deluxe },
    ).joinToString(" · ")
}

private val datePattern = Regex("""(?<!\d)((?:19|20)\d{2})(?:[-./年년]\s*(1[0-2]|0?[1-9])(?:[-./月월]\s*(3[01]|[12]\d|0?[1-9]))?)?(?!\d)""")
// JVM word boundaries default to ASCII on recent JDKs. Match whole release labels in any script.
private fun releaseLabel(labels: String) = Regex("""(?:^|[^\p{L}\p{N}])(?:$labels)(?![\p{L}\p{N}])""")
private val album = releaseLabel(
    "albums?|álbum(?:es|ns)?|alben|albumy|albüm(?:ler)?|альбомы?|アルバム|정규|앨범|专辑|專輯|đĩa nhạc|อัลบั้ม|एल्बम|অ্যালবাম|אלבום|אלבומים",
)
private val single = releaseLabel(
    "singles?|singolo|singoli|single'lar|singl[ei]|синглы?|シングル|싱글|单曲|單曲|đĩa đơn|ซิงเกิล|सिंगल|সিঙ্গেল|סינגל|סינגלים",
)
private val ep = releaseLabel("eps?|мини-альбом|미니 앨범|迷你专辑|迷你專輯|ईपी|ইপি")
private val deluxeEdition = Regex("""\bdeluxe\b|디럭스|デラックス|豪华版|豪華版""")
private val editionSuffix = Regex(
    """\s*(?:[-–—]\s*|[(\[]\s*)(?:explicit|clean|deluxe|standard|expanded)(?:\s+(?:edition|version))?\s*[)\]]?\s*$""",
)
// A field such as "Clean Bandit" is an artist credit, not an edition label.
private fun editionLabel(name: String) = Regex(
    """(?:^|[(\[•·|–—-])\s*$name(?:\s+(?:edition|version))?\s*(?:$|[)\]•·|])""",
)
private val explicitEdition = editionLabel("explicit")
private val cleanEdition = editionLabel("clean")

/** Use the release's subtitle, never its name, for type and date ("1989" is a title). */
internal fun releaseInfo(title: String, subtitle: String, date: String? = null, explicit: Boolean? = null): ReleaseInfo {
    val text = normalizeMusicText(subtitle)
    val release = normalizeMusicText(title).trim()
    val type = when {
        ep.containsMatchIn(text) -> ReleaseKind.EP
        single.containsMatchIn(text) -> ReleaseKind.SINGLE
        album.containsMatchIn(text) -> ReleaseKind.ALBUM
        else -> null
    }
    val parts = (date?.let { datePattern.find(it) } ?: datePattern.find(text))?.groupValues
    val key = parts?.let { it[1].toInt() * 10000 + (it[2].toIntOrNull() ?: 0) * 100 + (it[3].toIntOrNull() ?: 0) }
    val label = text + " • " + release.substring(baseTitle(release).length)
    return ReleaseInfo(
        type, key,
        when {
            explicit == true || explicitEdition.containsMatchIn(label) -> true
            explicit == false || cleanEdition.containsMatchIn(label) -> false
            else -> null
        },
        deluxeEdition.containsMatchIn(release) || deluxeEdition.containsMatchIn(text),
    )
}

internal fun albumFamily(title: String): String = baseTitle(normalizeMusicText(title).trim())

/** Edition flags can be stacked in either order, e.g. "Reasons (Clean) [Deluxe Edition]". */
private fun baseTitle(normalized: String): String {
    var base = normalized
    while (true) {
        val suffix = editionSuffix.find(base) ?: return base
        base = base.substring(0, suffix.range.first).trimEnd()
    }
}

/** A preview may know the artwork while a later grid gives the date and badge. */
internal fun ShelfItem.mergeRelease(other: ShelfItem): ShelfItem {
    val a = release
    val b = other.release
    return copy(
        subtitle = subtitle.ifBlank { other.subtitle },
        thumbnailUrl = thumbnailUrl ?: other.thumbnailUrl,
        artistId = artistId ?: other.artistId,
        release = when {
            a == null -> b
            b == null -> a
            else -> ReleaseInfo(
                kind = a.kind ?: b.kind,
                date = listOfNotNull(a.date, b.date).maxOrNull(),
                explicit = a.explicit ?: b.explicit,
                deluxe = a.deluxe || b.deluxe,
            )
        },
    )
}

/** Combine release shelves for the artist view. Leave unrelated carousels in their original order. */
class Discography(sections: List<HomeShelf>) {
    val all: List<ShelfItem>
    val otherSections: List<HomeShelf>
    val kinds: List<ReleaseKind>

    init {
        val releases = linkedMapOf<String, ShelfItem>()
        val (catalogue, other) = sections.partition { shelf ->
            shelf.items.isNotEmpty() && shelf.items.all { it.browseId?.startsWith("MPRE") == true }
        }
        otherSections = other
        for (shelf in catalogue) {
            // Only an album shelf says what its cards are: the other one mixes singles and EPs, and
            // several languages head it with just one of the two.
            val fallback = releaseInfo("", shelf.title).kind?.takeIf { it == ReleaseKind.ALBUM }
            for (card in shelf.items) {
                val id = card.browseId ?: continue
                val info = card.release ?: releaseInfo(card.title, card.subtitle)
                val item = card.copy(release = info.copy(kind = info.kind ?: fallback))
                releases[id] = releases[id]?.mergeRelease(item) ?: item
            }
        }
        all = releases.values.sortedByDescending { it.release?.date }
        kinds = ReleaseKind.entries.filter { kind -> all.any { it.release?.kind == kind } }
    }

    fun items(kind: ReleaseKind?): List<ShelfItem> =
        if (kind == null) all else all.filter { it.release?.kind == kind }
}

/** Put the edition before the subtitle so it survives one-line ellipsis. */
val ShelfItem.releaseSubtitle: String get() {
    val edition = release?.edition.orEmpty()
    return if (edition.isBlank() || subtitle.contains(edition, ignoreCase = true)) subtitle
    else listOf(edition, subtitle).filter { it.isNotBlank() }.joinToString(" · ")
}
