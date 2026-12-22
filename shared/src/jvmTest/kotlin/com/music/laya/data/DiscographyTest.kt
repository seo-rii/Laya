package com.music.laya.data

import com.music.laya.data.innertube.InnertubeParser
import com.music.laya.data.model.Discography
import com.music.laya.data.model.HomeShelf
import com.music.laya.data.model.ReleaseKind
import com.music.laya.data.model.ShelfItem
import com.music.laya.data.model.releaseInfo
import com.music.laya.data.model.releaseSubtitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscographyTest {
    private fun card(
        id: String,
        title: String = id,
        subtitle: String = "Album • 2020",
        badge: Boolean = false,
        artistId: String? = null,
    ): String {
        val link = artistId?.let { ""","navigationEndpoint":{"browseEndpoint":{"browseId":"$it"}}""" }.orEmpty()
        return """{"musicTwoRowItemRenderer":{
           "title":{"runs":[{"text":"$title"}]},"subtitle":{"runs":[{"text":"$subtitle"$link}]},
           "navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}},
           "subtitleBadges":[{"iconType":"${if (badge) "MUSIC_EXPLICIT_BADGE" else "NONE"}"}]
        }}"""
    }

    private fun grid(rows: String, next: String) = Json.parseToJsonElement(
        """{"gridRenderer":{"items":[$rows],"continuations":[{"nextContinuationData":{"continuation":"$next"}}]}}""",
    ).jsonObject

    private val preview = ShelfItem("Preview", "Single • 2025", "art", null, "MPREpreview")
    private val shelf = HomeShelf("Singles & EPs", listOf(preview), moreBrowseId = "MPADartist")

    @Test
    fun moreThanTenPagesAndAnOmittedPreviewSurvive() = runBlocking {
        var calls = 0
        val result = YtMusicRepository.discographyShelf(shelf, setOf("UCartist")) { token ->
            assertEquals(if (calls == 0) null else calls.toString(), token)
            calls++
            grid(card("MPRE$calls"), calls.coerceAtMost(11).toString())
        }
        assertEquals(12, calls)
        assertEquals(13, result.items.size)
        assertTrue(preview in result.items)
    }

    @Test
    fun aLaterPreviewOverlapRecoversEarlierReleasesUnderTheSameAlias() = runBlocking {
        val page = YtMusicRepository.discographyShelf(shelf, setOf("UCpage")) { token ->
            when (token) {
                null -> grid(card("MPREearly", artistId = "UCalias"), "overlap")
                "overlap" -> grid(card("MPREpreview", artistId = "UCalias"), "more")
                else -> grid(listOf(
                    card("MPRElate", artistId = "UCalias"),
                    card("MPREcompilation", artistId = "UClabel"),
                ).joinToString(","), "")
            }
        }
        assertEquals(setOf("MPREpreview", "MPREearly", "MPRElate"), page.items.map { it.browseId }.toSet())
        assertEquals("art", page.items.single { it.browseId == "MPREpreview" }.thumbnailUrl)
    }

    @Test
    fun anAliasIsRecognisedWhenTheCarouselAlsoShowsACollaboration() = runBlocking {
        val carousel = shelf.copy(items = listOf(
            preview.copy(browseId = "MPREown", artistId = "UCalias"),
            preview.copy(browseId = "MPREcollab", artistId = "UCfriend"),
        ))
        val page = YtMusicRepository.discographyShelf(carousel, setOf("UCpage")) {
            grid(((1..4).map { card("MPRE$it", artistId = "UCalias") } +
                card("MPREcompilation", artistId = "UClabel") + card("MPREuncredited")).joinToString(","), "")
        }
        assertEquals(
            setOf("MPREown", "MPRE1", "MPRE2", "MPRE3", "MPRE4", "MPREuncredited"),
            page.items.map { it.browseId }.toSet(),
        )
    }

    @Test
    fun compilationsUnderSomeoneElsesNameAreLeftOutEvenFromTheCarousel() = runBlocking {
        val carousel = shelf.copy(items = listOf(preview, preview.copy(browseId = "MPREhits", artistId = "UClabel")))
        var calls = 0
        val page = YtMusicRepository.discographyShelf(carousel, setOf("UCpage")) {
            // Whole pages of compilations come before the last of the artist's own releases.
            when (++calls) {
                1 -> grid(card("MPREown", artistId = "UCpage"), "2")
                2, 3 -> grid(card("MPREother$calls", artistId = "UClabel"), "${calls + 1}")
                else -> grid(card("MPRElast", artistId = "UCpage"), "")
            }
        }
        assertEquals(setOf("MPREpreview", "MPREown", "MPRElast"), page.items.map { it.browseId }.toSet())
    }

    @Test
    fun malformedAndFailedContinuationsPreserveAllKnownReleases() = runBlocking {
        for (fail in listOf(false, true)) {
            val page = YtMusicRepository.discographyShelf(shelf, emptySet()) { token ->
                when {
                    token == null -> grid(card("MPREnew"), "more")
                    fail -> error("connection lost")
                    else -> grid(card("UCunrelated"), "junk")
                }
            }
            assertEquals(setOf("MPREpreview", "MPREnew"), page.items.map { it.browseId }.toSet())
        }
        assertFailsWith<CancellationException> {
            YtMusicRepository.discographyShelf(shelf, emptySet()) { throw CancellationException() }
        }
        Unit
    }

    @Test
    fun endlessDuplicatePagesStopAndRetainRicherPreviewMetadata() = runBlocking {
        var requests = 0
        val page = YtMusicRepository.discographyShelf(shelf, emptySet()) {
            requests++
            check(requests < 5)
            grid(card("MPREpreview", badge = true), "next$requests")
        }
        assertEquals(3, requests)
        assertEquals("art", page.items.single().thumbnailUrl)
        assertTrue(page.items.single().releaseSubtitle.startsWith("Explicit"))
    }

    @Test
    fun catalogueMergesOnlyTheSameIdAndSortsByDate() {
        val same = preview.copy(browseId = "MPREclean", subtitle = "EP • 2025-02-17 • Clean")
        val newer = preview.copy(browseId = "MPREdeluxe", title = "Preview (Deluxe)", subtitle = "Album • 2025-11-03")
        val unknown = preview.copy(browseId = "MPREunknown", subtitle = "")
        val related = HomeShelf("Related artists", listOf(preview.copy(browseId = "UCother")))
        val catalogue = Discography(listOf(shelf, shelf.copy(items = listOf(preview, same, newer, unknown)), related))
        assertEquals(listOf("MPREdeluxe", "MPREclean", "MPREpreview", "MPREunknown"), catalogue.all.map { it.browseId })
        assertEquals("Clean", catalogue.items(ReleaseKind.EP).single().release?.edition)
        assertEquals("Deluxe", catalogue.items(ReleaseKind.ALBUM).single().release?.edition)
        assertEquals("MPREpreview", catalogue.items(ReleaseKind.SINGLE).single().browseId)
        assertEquals(listOf(related), catalogue.otherSections)
        assertNull(catalogue.all.last().release?.kind)
        assertNull(releaseInfo("1989", "앨범").date)
        assertNull(releaseInfo("Album", "앨범").explicit)
        assertEquals(ReleaseKind.SINGLE, releaseInfo("봄날", "싱글 • 2026").kind)
    }

    @Test
    fun onlyAnAlbumShelfNamesTheKindOfItsUnlabelledCards() {
        fun kind(heading: String) = Discography(listOf(
            HomeShelf(heading, listOf(preview.copy(subtitle = "2024"))),
        )).all.single().release?.kind
        assertEquals(ReleaseKind.ALBUM, kind("앨범"))
        // Each covers singles and EPs alike, whichever of them it names.
        for (heading in listOf("Singles & EPs", "Singles", "싱글", "EP")) assertNull(kind(heading))
    }

    @Test
    fun releaseLabelsUseUnicodeWordBoundaries() {
        for (label in listOf("シングル", "单曲", "單曲", "Синглы", "싱글")) {
            assertEquals(ReleaseKind.SINGLE, releaseInfo("Track", "2024 · $label").kind)
        }
        for (label in listOf("Álbum", "앨범", "アルバム", "专辑", "Альбомы")) {
            assertEquals(ReleaseKind.ALBUM, releaseInfo("Track", "$label • 2025").kind)
        }
        assertEquals(ReleaseKind.EP, releaseInfo("Track", "미니 앨범").kind)
        for (label in listOf("Singolo", "Đĩa đơn", "ซิงเกิล", "सिंगल", "সিঙ্গেল", "סינגל")) {
            assertEquals(ReleaseKind.SINGLE, releaseInfo("Track", "$label • 2024").kind)
        }
        for (label in listOf("Albüm", "Đĩa nhạc", "อัลบั้ม", "एल्बम", "অ্যালবাম", "אלבום")) {
            assertEquals(ReleaseKind.ALBUM, releaseInfo("Track", "$label • 2024").kind)
        }
        assertNull(releaseInfo("Track", "싱글벙글").kind)
        assertNull(releaseInfo("Track", "SinglesClub").kind)
    }

    @Test
    fun editionFlagsDoNotComeFromAnArtistNameAndSurviveStackedLabels() {
        assertNull(releaseInfo("Reasons", "Album • Clean Bandit • 2024").explicit)
        assertEquals("Clean · Deluxe", releaseInfo("Reasons (Clean) [Deluxe Edition]", "Album").edition)
        assertEquals("Explicit · Deluxe", releaseInfo("Reasons (Deluxe) - Explicit", "Album").edition)
    }

    @Test
    fun albumVersionsExcludeTheCurrentAlbumAndOtherRecommendations() {
        val response = Json.parseToJsonElement(
            """{"header":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"봄날"}]}}},
                 "contents":[{"musicCarouselShelfRenderer":{"contents":[
                    ${card("MPREcurrent", "봄날")},${card("MPREother", "봄날 (Deluxe) [Clean]")},${card("MPREunrelated", "밤")}
                 ]}}]}""",
        ).jsonObject
        val versions = InnertubeParser.parseAlbumVersions(response, "MPREcurrent")
        assertEquals("MPREother", versions?.items?.single()?.browseId)
    }
}
