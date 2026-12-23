package com.ytm.cmdwidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class TrackUtilsTest {

    @Test
    fun cleanTrackQuery_addsSpaceBetweenArtistAndTitle() {
        assertEquals(
            "Metallica Master of Puppets",
            TrackUtils.cleanTrackQuery("Master of Puppets (Remastered)", "Metallica")
        )
    }

    @Test
    fun cleanTrackQuery_keepsArtistForHyphenatedTitle() {
        assertEquals(
            "The Offspring Self-Esteem",
            TrackUtils.cleanTrackQuery("Self-Esteem", "The Offspring")
        )
    }

    @Test
    fun cleanTrackQuery_removesNoiseAndTopicSuffix() {
        assertEquals(
            "Indila Dernière Danse",
            TrackUtils.cleanTrackQuery("Dernière Danse (Clip Officiel)", "Indila - Topic")
        )
    }

    @Test
    fun normalizeTrackKey_matchesYtmAndRssFormats() {
        val fromYtm = TrackUtils.normalizeTrackKey("Sweet Child O' Mine", "Guns N' Roses")
        val fromRss = TrackUtils.normalizeTrackKey(
            "Guns N' Roses - Sweet Child O' Mine (Official Music Video)",
            "GunsNRosesVEVO"
        )
        assertEquals(fromYtm, fromRss)
    }

    @Test
    fun normalizeTrackKey_stripsFrenchAccents() {
        assertEquals(
            "charles aznavour la boheme",
            TrackUtils.normalizeTrackKey("La Bohème", "Charles Aznavour")
        )
    }

    @Test
    fun splitArtistAndTitle_splitsOnlyOnSpacedDash() {
        assertEquals(
            "Guns N' Roses" to "Sweet Child O' Mine",
            TrackUtils.splitArtistAndTitle("Guns N' Roses - Sweet Child O' Mine")
        )
        assertNull(TrackUtils.splitArtistAndTitle("Self-Esteem"))
    }

    @Test
    fun isValidRssTitle_rejectsDeletedAndPrivateEntries() {
        assertFalse(TrackUtils.isValidRssTitle("Deleted video"))
        assertFalse(TrackUtils.isValidRssTitle("[Private video]"))
        assertFalse(TrackUtils.isValidRssTitle("   "))
        assertTrue(TrackUtils.isValidRssTitle("Take Five"))
    }

    @Test
    fun selectSuggestions_filtersDislikesAndExcludesCurrentlyDisplayed() {
        val pool = (1..6).map { i ->
            TrackSuggestion("id$i", "Track $i", "Artist $i", "Metal")
        }
        val disliked = setOf(TrackUtils.normalizeTrackKey("Track 1", "Artist 1"))
        val excluded = setOf("id2", "id3")

        val picked = TrackUtils.selectSuggestions(
            pool = pool,
            likedKeys = emptySet(),
            dislikedKeys = disliked,
            excludeVideoIds = excluded,
            count = 3,
            randomSeed = Random(42L)
        )
        val pickedIds = picked.map { it.videoId }.toSet()
        assertEquals(3, picked.size)
        assertFalse("id1" in pickedIds)
        assertTrue(pickedIds.containsAll(setOf("id4", "id5", "id6")))
    }

    @Test
    fun selectSuggestions_prioritizesLikedAndHandlesEmptyOrAllDislikedPools() {
        assertTrue(
            TrackUtils.selectSuggestions(
                pool = emptyList(),
                likedKeys = emptySet(),
                dislikedKeys = emptySet(),
                excludeVideoIds = emptySet(),
                count = 4,
                randomSeed = Random(7L)
            ).isEmpty()
        )

        val pool = (1..15).map { i ->
            TrackSuggestion("id$i", "Song $i", "Band $i", "rock")
        }
        val liked = setOf(TrackUtils.normalizeTrackKey("Song 15", "Band 15"))
        val picked = TrackUtils.selectSuggestions(
            pool = pool,
            likedKeys = liked,
            dislikedKeys = emptySet(),
            excludeVideoIds = emptySet(),
            count = 12,
            randomSeed = Random(99L)
        )
        assertEquals(12, picked.size)
        assertTrue(picked.any { it.videoId == "id15" })

        val allDisliked = pool.map { TrackUtils.normalizeTrackKey(it.title, it.artist) }.toSet()
        assertTrue(
            TrackUtils.selectSuggestions(
                pool = pool,
                likedKeys = emptySet(),
                dislikedKeys = allDisliked,
                excludeVideoIds = emptySet(),
                count = 4,
                randomSeed = Random(99L)
            ).isEmpty()
        )
    }

    @Test
    fun trackConstants_providesPlaylistsAndFourFallbacksForDefaultStyles() {
        val defaultStyles = listOf("metal", "rock", "jazz", "electro", "fr")
        defaultStyles.forEach { style ->
            assertNotNull("Missing playlistId for $style", TrackConstants.optionalPlaylistIdFor(style))
            assertTrue("Blank playlistId for $style", TrackConstants.playlistIdFor(style).isNotBlank())
            val fallbacks = TrackConstants.fallbackTracksFor(style)
            assertEquals("Expected 4 fallbacks for $style", TrackConstants.SLOTS_COUNT, fallbacks.size)
            assertTrue(fallbacks.all { it.title.isNotBlank() && it.artist.isNotBlank() })
        }
        assertNull(TrackConstants.optionalPlaylistIdFor("unknown_custom_style"))
    }

    @Test
    fun formatDurationMs_formatsMinutesAndHours() {
        assertEquals("0:00", TrackUtils.formatDurationMs(-500L))
        assertEquals("0:05", TrackUtils.formatDurationMs(5_000L))
        assertEquals("3:42", TrackUtils.formatDurationMs(222_000L))
        assertEquals("1:05:09", TrackUtils.formatDurationMs(3_909_000L))
    }

    @Test
    fun computeLivePositionMs_interpolatesAndClamps() {
        assertEquals(0L, TrackUtils.computeLivePositionMs(10_000L, 0L, 1_000L, true, 5_000L))
        assertEquals(10_000L, TrackUtils.computeLivePositionMs(10_000L, 100_000L, 1_000L, false, 5_000L))
        assertEquals(14_000L, TrackUtils.computeLivePositionMs(10_000L, 100_000L, 1_000L, true, 5_000L))
        assertEquals(100_000L, TrackUtils.computeLivePositionMs(98_000L, 100_000L, 1_000L, true, 10_000L))
    }

    @Test
    fun shortSourceLabel_mapsAllSixStreamingServicesAndFallback() {
        assertEquals("YTM", TrackUtils.shortSourceLabel(TrackConstants.YTM_PACKAGE))
        assertEquals("SPOTIFY", TrackUtils.shortSourceLabel("com.spotify.music"))
        assertEquals("DEEZER", TrackUtils.shortSourceLabel("deezer.android.app"))
        assertEquals("APPLE", TrackUtils.shortSourceLabel("com.apple.android.music"))
        assertEquals("TIDAL", TrackUtils.shortSourceLabel("com.aspiro.tidal"))
        assertEquals("QOBUZ", TrackUtils.shortSourceLabel("com.qobuz.music"))
        assertEquals("MYPLAYER", TrackUtils.shortSourceLabel("org.example.myplayer"))
    }
}
