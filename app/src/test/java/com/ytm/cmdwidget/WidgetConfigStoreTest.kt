package com.ytm.cmdwidget

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetConfigStoreTest {

    @Test
    fun knownPlayers_containsExactlySixStreamingServicesAndNoLocalPlayers() {
        val pkgs = WidgetConfigStore.KNOWN_PLAYERS.map { it.packageName }.toSet()
        assertEquals(
            setOf(
                TrackConstants.YTM_PACKAGE,
                "com.spotify.music",
                "deezer.android.app",
                "com.apple.android.music",
                "com.aspiro.tidal",
                "com.qobuz.music"
            ),
            pkgs
        )
        assertFalse(pkgs.any { it.contains("videolan", ignoreCase = true) })
        assertFalse(pkgs.any { it.contains("maxmpz", ignoreCase = true) })
    }

    @Test
    fun defaultStylesAndPresets_arePopulatedAndValid() {
        assertEquals(5, WidgetConfigStore.DEFAULT_STYLES.size)
        assertTrue(WidgetConfigStore.DEFAULT_STYLES.all { it.enabled && it.id.isNotBlank() && it.chipLabel.isNotBlank() })
        assertTrue(WidgetConfigStore.STYLE_PRESETS.isNotEmpty())
        assertTrue(WidgetConfigStore.STYLE_PRESETS.all { it.apiQuery.isNotBlank() && it.chipLabel.isNotBlank() && it.badgeLabel.isNotBlank() })
    }

    @Test
    fun enabledStyles_sortsCapsAtFiveAndNeverReturnsEmpty() {
        val seven = (0..6).map { i ->
            StyleConfig("s$i", "q$i", "C$i", "Badge $i", enabled = true, order = 6 - i)
        }
        val enabled = WidgetConfig(styles = seven).enabledStyles()
        assertEquals(WidgetConfigStore.MAX_ACTIVE_STYLES, enabled.size)
        assertEquals(listOf("s6", "s5", "s4", "s3", "s2"), enabled.map { it.id })

        val allDisabled = listOf(StyleConfig("only", "jazz", "JAZZ", "JAZZ", enabled = false, order = 0))
        val fallback = WidgetConfig(styles = allDisabled).enabledStyles()
        assertEquals(1, fallback.size)
        assertEquals("only", fallback.first().id)
    }

    @Test
    fun normalizeStyles_deduplicatesSanitizesAndGuaranteesAtLeastOneActive() {
        val raw = listOf(
            StyleConfig("", "  Café Jazz  ", "very_long_chip_name", "Badge " + "X".repeat(40), enabled = false, order = 10),
            StyleConfig("", "  Café Jazz  ", "dup", "Duplicate", enabled = false, order = 1),
            StyleConfig("second", "metal", "metal", "metal", enabled = false, order = 2)
        )
        val normalized = WidgetConfigStore.normalizeStyles(raw)
        assertEquals(3, normalized.size)
        assertEquals(3, normalized.map { it.id }.toSet().size)
        assertTrue(normalized.first().chipLabel.length <= WidgetConfigStore.MAX_CHIP_LABEL_LEN)
        assertTrue(normalized.first().badgeLabel.length <= WidgetConfigStore.MAX_BADGE_LABEL_LEN)
        assertTrue(normalized.any { it.enabled })
    }

    @Test
    fun normalizeSeeds_deduplicatesFiltersBlankAndCapsPerStyle() {
        val many = (1..15).map { i ->
            SeedTrack("k$i", "Title $i", "Artist $i", styleId = "rock", addedAt = i.toLong())
        } + listOf(
            SeedTrack("k1", "Title 1", "Artist 1", styleId = "rock", addedAt = 999L),
            SeedTrack(" ", "Blank key", "Artist", styleId = "rock"),
            SeedTrack("valid_blank_title", "   ", "Artist", styleId = "rock"),
            SeedTrack("g1", "Global 1", "Artist G", styleId = null, addedAt = 50L)
        )
        val normalized = WidgetConfigStore.normalizeSeeds(many)
        val rockSeeds = normalized.filter { it.styleId == "rock" }
        val globalSeeds = normalized.filter { it.styleId == null }
        assertEquals(WidgetConfigStore.MAX_SEEDS_PER_STYLE, rockSeeds.size)
        assertEquals(1, globalSeeds.size)
        // distinctBy keeps the first k1 (addedAt=1), then per-style cap keeps the 10 newest (k15..k6)
        assertEquals("k15", rockSeeds.first().key)
        assertFalse(rockSeeds.any { it.key == "k1" })
        assertEquals((6..15).map { "k$it" }.toSet(), rockSeeds.map { it.key }.toSet())
    }

    @Test
    fun buildSafeStyleId_stripsAccentsAndResolvesCollisions() {
        val existing = mutableSetOf<String>()
        val first = WidgetConfigStore.buildSafeStyleId("Variété Française", existing)
        existing.add(first)
        val second = WidgetConfigStore.buildSafeStyleId("Variété Française", existing)
        existing.add(second)
        val third = WidgetConfigStore.buildSafeStyleId("Variété Française", existing)

        assertEquals("variete_francaise", first)
        assertEquals("variete_francaise_2", second)
        assertEquals("variete_francaise_3", third)
    }

    @Test
    fun buildSeedKey_andLabelSanitizers_produceNormalizedOutputs() {
        assertEquals(
            "charles aznavour::la boheme",
            WidgetConfigStore.buildSeedKey("La Bohème", "Charles Aznavour")
        )
        assertEquals("FRENCH", WidgetConfigStore.sanitizeChipLabel("  french pop  ").take(6))
        assertTrue(WidgetConfigStore.sanitizeChipLabel("superlonglabel").length <= WidgetConfigStore.MAX_CHIP_LABEL_LEN)
        assertTrue(WidgetConfigStore.sanitizeBadgeLabel("a".repeat(50)).length <= WidgetConfigStore.MAX_BADGE_LABEL_LEN)
    }

    @Test
    fun packageRouting_enforcesModesAndRejectsLegacyLocalPlayers() {
        val ytmOnly = WidgetConfig(playerMode = PlayerSourceMode.YTM_ONLY)
        assertTrue(ytmOnly.isPackageAllowed(TrackConstants.YTM_PACKAGE))
        assertFalse(ytmOnly.isPackageAllowed("com.aspiro.tidal"))
        assertEquals(TrackConstants.YTM_PACKAGE, ytmOnly.effectiveLaunchPackage())

        val streaming = WidgetConfig(
            playerMode = PlayerSourceMode.ALL_MEDIA,
            preferredLaunchPackage = "com.aspiro.tidal"
        )
        assertTrue(streaming.isPackageAllowed("com.aspiro.tidal"))
        assertTrue(streaming.isPackageAllowed("com.qobuz.music"))
        assertFalse(streaming.isPackageAllowed("org.videolan.vlc"))
        assertFalse(streaming.isPackageAllowed("com.maxmpz.audioplayer"))
        assertEquals(6, streaming.availableTargetPlayers().size)
        assertEquals("com.aspiro.tidal", streaming.effectiveLaunchPackage())

        val custom = WidgetConfig(
            playerMode = PlayerSourceMode.CUSTOM,
            allowedPackages = setOf("com.qobuz.music", "org.videolan.vlc"),
            preferredLaunchPackage = "com.spotify.music"
        )
        assertTrue(custom.isPackageAllowed("com.qobuz.music"))
        assertFalse(custom.isPackageAllowed("org.videolan.vlc"))
        assertFalse(custom.isPackageAllowed("com.spotify.music"))
        assertEquals(listOf("com.qobuz.music"), custom.availableTargetPlayers().map { it.packageName })
        assertEquals("com.qobuz.music", custom.effectiveLaunchPackage())
    }

    @Test
    fun suggestStyleTags_ranksExactMatchesAndMergesCustomDeezerGenres() {
        val extraGenres = listOf(DeezerGenreTag(999L, "Afrobeat"))
        val hits = WidgetConfigStore.suggestStyleTags("afro", deezerGenres = extraGenres, limit = 5)
        assertTrue(hits.isNotEmpty())
        assertEquals("afrobeat", hits.first().apiQuery)

        val jazzHits = WidgetConfigStore.suggestStyleTags("jazz", deezerGenres = extraGenres, limit = 5)
        assertEquals("jazz", jazzHits.first().apiQuery)
    }

    @Test
    fun exportCompactQrJson_andParseConfig_roundTripAndSanitizeUntrustedFields() {
        val original = WidgetConfig(
            themePreset = ThemePreset.CRT_AMBER,
            dotDensity = DotDensity.COMPACT,
            showOffDots = false,
            preserveDotAccents = false,
            playerMode = PlayerSourceMode.CUSTOM,
            allowedPackages = setOf("com.aspiro.tidal", "com.qobuz.music"),
            preferredLaunchPackage = "com.qobuz.music"
        )
        val qrJson = WidgetConfigStore.exportCompactQrJson(original)
        val parsed = WidgetConfigStore.parseConfig(JSONObject(qrJson))
        assertEquals(ThemePreset.CRT_AMBER, parsed.themePreset)
        assertEquals(DotDensity.COMPACT, parsed.dotDensity)
        assertFalse(parsed.showOffDots)
        assertFalse(parsed.preserveDotAccents)
        assertEquals(PlayerSourceMode.CUSTOM, parsed.playerMode)
        assertEquals(setOf("com.aspiro.tidal", "com.qobuz.music"), parsed.allowedPackages)
        assertEquals("com.qobuz.music", parsed.preferredLaunchPackage)

        val untrusted = JSONObject().apply {
            put("playerMode", "custom")
            put("allowedPackages", JSONArray(listOf("org.videolan.vlc", "com.aspiro.tidal")))
            put("preferredLaunchPackage", "org.videolan.vlc")
            put("seeds", JSONArray().apply {
                put(JSONObject().apply {
                    put("key", "bad_cover")
                    put("title", "Song")
                    put("artist", "Artist")
                    put("coverUrl", "http://127.0.0.1/evil.jpg")
                })
                put(JSONObject().apply {
                    put("key", "good_cover")
                    put("title", "Song 2")
                    put("artist", "Artist 2")
                    put("coverUrl", "https://api.deezer.com/cover.jpg")
                })
            })
        }
        val safe = WidgetConfigStore.parseConfig(untrusted)
        assertEquals(setOf("com.aspiro.tidal"), safe.allowedPackages)
        assertEquals("com.aspiro.tidal", safe.preferredLaunchPackage)
        assertNull(safe.seeds.first { it.key == "bad_cover" }.coverUrl)
        assertEquals("https://api.deezer.com/cover.jpg", safe.seeds.first { it.key == "good_cover" }.coverUrl)
    }

    @Test
    fun configEnums_fallBackSafelyOnUnknownIds() {
        assertEquals(ThemePreset.CTRL_GREEN, ThemePreset.fromId("nope"))
        assertEquals(DotDensity.NORMAL, DotDensity.fromId("nope"))
        assertEquals(PlayerSourceMode.YTM_ONLY, PlayerSourceMode.fromId("nope"))
    }
}
