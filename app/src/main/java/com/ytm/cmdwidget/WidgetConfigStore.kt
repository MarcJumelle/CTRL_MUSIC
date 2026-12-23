package com.ytm.cmdwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

data class StyleConfig(
    val id: String,
    val apiQuery: String,
    val chipLabel: String,
    val badgeLabel: String,
    val enabled: Boolean = true,
    val order: Int = 0
)

data class StylePreset(
    val apiQuery: String,
    val chipLabel: String,
    val badgeLabel: String
)

data class DeezerGenreTag(
    val id: Long,
    val name: String
)

data class SeedTrack(
    val key: String,
    val title: String,
    val artist: String,
    val deezerArtistId: Long = 0L,
    val coverUrl: String? = null,
    val styleId: String? = null,
    val addedAt: Long = System.currentTimeMillis()
)

data class DeezerTrackHit(
    val title: String,
    val artist: String,
    val deezerArtistId: Long,
    val coverUrl: String?
)

enum class ThemePreset(
    val id: String,
    val label: String,
    val accentArgb: Int,
    val accentTextArgb: Int
) {
    CTRL_GREEN("ctrl_green", "CTRL VERT", 0xFF38B05A.toInt(), 0xFF46C96B.toInt()),
    CRT_AMBER("crt_amber", "AMBRE CRT", 0xFFE69A19.toInt(), 0xFFFBBF24.toInt()),
    NOTHING_WHITE("nothing_white", "NOTHING", 0xFFDADADA.toInt(), 0xFFF5F5F5.toInt()),
    MATRIX_CYAN("matrix_cyan", "CYAN", 0xFF06B6D4.toInt(), 0xFF22D3EE.toInt()),
    CRIMSON_RED("crimson_red", "CRAMOISI", 0xFFDC4C58.toInt(), 0xFFF87171.toInt());

    companion object {
        fun fromId(raw: String?): ThemePreset =
            values().firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: CTRL_GREEN
    }
}

enum class DotDensity(
    val id: String,
    val label: String,
    val dotScale: Float,
    val gapScale: Float
) {
    COMPACT("compact", "DENSE", 1.05f, 0.38f),
    NORMAL("normal", "NORMAL", 1.18f, 0.55f),
    SPACED("spaced", "AÉRÉ", 1.24f, 0.80f);

    companion object {
        fun fromId(raw: String?): DotDensity =
            values().firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: NORMAL
    }
}

enum class PlayerSourceMode(val id: String, val label: String) {
    YTM_ONLY("ytm_only", "YTM SEUL"),
    ALL_MEDIA("all_media", "STREAMING"),
    CUSTOM("custom", "SÉLECTION");

    companion object {
        fun fromId(raw: String?): PlayerSourceMode =
            values().firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: YTM_ONLY
    }
}

data class KnownPlayer(
    val packageName: String,
    val label: String
)

data class WidgetConfig(
    val styles: List<StyleConfig> = WidgetConfigStore.DEFAULT_STYLES,
    val seeds: List<SeedTrack> = emptyList(),
    val preserveDotAccents: Boolean = true,
    val dynamicAppTint: Boolean = false,
    val themePreset: ThemePreset = ThemePreset.CTRL_GREEN,
    val dotDensity: DotDensity = DotDensity.NORMAL,
    val showOffDots: Boolean = true,
    val playerMode: PlayerSourceMode = PlayerSourceMode.YTM_ONLY,
    val allowedPackages: Set<String> = setOf(TrackConstants.YTM_PACKAGE),
    val preferredLaunchPackage: String = TrackConstants.YTM_PACKAGE
) {
    fun enabledStyles(): List<StyleConfig> =
        styles.filter { it.enabled }
            .sortedBy { it.order }
            .take(WidgetConfigStore.MAX_ACTIVE_STYLES)
            .ifEmpty { listOf(styles.firstOrNull() ?: WidgetConfigStore.DEFAULT_STYLES.first()) }

    fun findStyle(id: String?): StyleConfig? =
        if (id.isNullOrBlank()) null else styles.firstOrNull { it.id == id }

    fun seedsForStyle(styleId: String?): List<SeedTrack> {
        val target = styleId?.takeIf { it.isNotBlank() }
        return seeds.filter { it.styleId?.takeIf { s -> s.isNotBlank() } == target }
            .sortedByDescending { it.addedAt }
    }

    fun isPackageAllowed(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return when (playerMode) {
            PlayerSourceMode.YTM_ONLY -> packageName == TrackConstants.YTM_PACKAGE
            PlayerSourceMode.ALL_MEDIA -> packageName in WidgetConfigStore.KNOWN_PLAYER_PACKAGES
            PlayerSourceMode.CUSTOM -> {
                val streamingSelection = allowedPackages
                    .filter { it in WidgetConfigStore.KNOWN_PLAYER_PACKAGES }
                    .toSet()
                    .ifEmpty { setOf(TrackConstants.YTM_PACKAGE) }
                packageName in streamingSelection
            }
        }
    }

    /** Retourne les services de streaming autorisés parmi lesquels l'utilisateur peut lancer la lecture. */
    fun availableTargetPlayers(): List<KnownPlayer> = when (playerMode) {
        PlayerSourceMode.YTM_ONLY -> WidgetConfigStore.KNOWN_PLAYERS.filter { it.packageName == TrackConstants.YTM_PACKAGE }
        PlayerSourceMode.ALL_MEDIA -> WidgetConfigStore.KNOWN_PLAYERS
        PlayerSourceMode.CUSTOM -> {
            val picked = WidgetConfigStore.KNOWN_PLAYERS.filter { it.packageName in allowedPackages }
            picked.ifEmpty { WidgetConfigStore.KNOWN_PLAYERS.filter { it.packageName == TrackConstants.YTM_PACKAGE } }
        }
    }

    /** Retourne le package exact sur lequel lancer les recommandations (toujours dans [availableTargetPlayers]). */
    fun effectiveLaunchPackage(): String {
        val available = availableTargetPlayers()
        return available.firstOrNull { it.packageName == preferredLaunchPackage }?.packageName
            ?: available.firstOrNull()?.packageName
            ?: TrackConstants.YTM_PACKAGE
    }
}

/**
 * Magasin central de configuration persisté en JSON (`widget_config.json`) avec exposition réactive
 * via [StateFlow]. Gère les styles (1 à 5 actifs), les graines (seeds) Deezer, les thèmes visuels,
 * la densité dot-matrix, le mode multi-lecteurs et l'import/export JSON (complet ou compact QR).
 */
object WidgetConfigStore {

    const val MAX_ACTIVE_STYLES = 5
    const val MIN_ACTIVE_STYLES = 1
    const val MAX_CHIP_LABEL_LEN = 7
    const val MAX_BADGE_LABEL_LEN = 24
    const val MAX_SEEDS_PER_STYLE = 10
    const val DEFAULT_SEEDS_PER_STYLE = 3
    // Conservé temporairement pour ne pas casser MainActivity avant mise à jour
    const val MAX_SEEDS = 80

    private const val GLOBAL_SEED_BUCKET = "__global__"
    private const val CONFIG_FILE = "widget_config.json"
    private const val SEED_META_PREFS = "ytm_cmd_seed_meta"
    private const val KEY_AUTO_SEED_KEYS = "auto_seed_keys"
    private const val MAX_HTTP_BYTES = 512 * 1024
    private const val MAX_IMG_BYTES = 1024 * 1024
    private const val GENRES_CACHE_TTL_MS = 24L * 60L * 60L * 1000L

    val KNOWN_PLAYERS: List<KnownPlayer> = listOf(
        KnownPlayer(TrackConstants.YTM_PACKAGE, "YouTube Music"),
        KnownPlayer("com.spotify.music", "Spotify"),
        KnownPlayer("deezer.android.app", "Deezer"),
        KnownPlayer("com.apple.android.music", "Apple Music"),
        KnownPlayer("com.aspiro.tidal", "Tidal"),
        KnownPlayer("com.qobuz.music", "Qobuz")
    )

    val KNOWN_PLAYER_PACKAGES: Set<String> = KNOWN_PLAYERS.map { it.packageName }.toSet()

    val DEFAULT_STYLES: List<StyleConfig> = listOf(
        StyleConfig("metal", "metal", "METAL", "METAL", true, 0),
        StyleConfig("rock", "classic rock", "ROCK", "ROCK CLASSIQUE", true, 1),
        StyleConfig("jazz", "jazz", "JAZZ", "JAZZ", true, 2),
        StyleConfig("electro", "electronic", "ELECTRO", "ELECTRO", true, 3),
        StyleConfig("fr", "french pop", "FR", "VARIÉTÉ FRANÇAISE", true, 4)
    )

    val STYLE_PRESETS: List<StylePreset> = listOf(
        StylePreset("metal", "METAL", "METAL"),
        StylePreset("classic rock", "ROCK", "ROCK CLASSIQUE"),
        StylePreset("rock", "ROCK", "ROCK"),
        StylePreset("indie rock", "INDIE", "INDIE ROCK"),
        StylePreset("punk rock", "PUNK", "PUNK"),
        StylePreset("jazz", "JAZZ", "JAZZ"),
        StylePreset("electronic", "ELECTRO", "ELECTRO"),
        StylePreset("house", "HOUSE", "HOUSE"),
        StylePreset("techno", "TECHNO", "TECHNO"),
        StylePreset("synthwave", "SYNTH", "SYNTHWAVE"),
        StylePreset("french pop", "FR", "VARIÉTÉ FRANÇAISE"),
        StylePreset("french rap", "RAP FR", "RAP FRANÇAIS"),
        StylePreset("hip hop", "HIPHOP", "HIP-HOP"),
        StylePreset("soul funk", "FUNK", "SOUL & FUNK"),
        StylePreset("blues", "BLUES", "BLUES"),
        StylePreset("reggae", "REGGAE", "REGGAE"),
        StylePreset("pop", "POP", "POP"),
        StylePreset("lo-fi", "LO-FI", "LO-FI CHILL"),
        StylePreset("classical", "CLASS.", "CLASSIQUE")
    )

    // Synonymes EN/FR vers les noms officiels retournés par /genre (aucun ID figé)
    private val CHART_GENRE_ALIASES: Map<String, List<String>> = mapOf(
        "metal" to listOf("metal"),
        "rock" to listOf("rock"),
        "jazz" to listOf("jazz"),
        "electro" to listOf("electro", "electronic", "dance"),
        "electronic" to listOf("electro", "electronic", "dance"),
        "pop" to listOf("pop"),
        "hip hop" to listOf("rap hip hop", "hip hop", "rap"),
        "rap" to listOf("rap hip hop", "rap", "hip hop"),
        "french pop" to listOf("chanson francaise", "variete francaise", "french chanson"),
        "chanson francaise" to listOf("chanson francaise", "variete francaise", "french chanson"),
        "variete francaise" to listOf("chanson francaise", "variete francaise", "french chanson"),
        "classical" to listOf("classique", "classical"),
        "classique" to listOf("classique", "classical"),
        "reggae" to listOf("reggae"),
        "blues" to listOf("blues"),
        "soul funk" to listOf("soul funk", "funk", "soul"),
        "funk" to listOf("soul funk", "funk"),
        "soul" to listOf("soul funk", "soul")
    )

    // Requêtes où /search?order=RANKING trié par rank donne des titres plus fidèles qu'un chart parent trop large
    private val PREFER_RANKED_SEARCH_QUERIES: Set<String> = setOf(
        "classic rock",
        "indie",
        "indie rock",
        "punk rock",
        "lofi",
        "lo fi",
        "ambient",
        "acoustic",
        "house",
        "techno",
        "synthwave",
        "disco",
        "drum and bass",
        "rap francais",
        "french rap",
        "pop francaise",
        "rock francais",
        "french touch"
    )

    private val lock = Any()

    @Volatile
    private var loaded = false
    private val stateFlow = MutableStateFlow(WidgetConfig())

    @Volatile
    private var cachedDeezerGenres: List<DeezerGenreTag> = emptyList()
    @Volatile
    private var cachedGenresAtMs: Long = 0L

    fun observe(context: Context): StateFlow<WidgetConfig> {
        ensureLoaded(context.applicationContext)
        return stateFlow.asStateFlow()
    }

    fun get(context: Context): WidgetConfig {
        ensureLoaded(context.applicationContext)
        return stateFlow.value
    }

    fun getEnabledStyles(context: Context): List<StyleConfig> =
        get(context).enabledStyles()

    fun resolveChipLabel(context: Context, styleId: String, fallback: String): String =
        get(context).findStyle(styleId)?.chipLabel ?: fallback

    fun resolveBadgeLabel(context: Context, styleId: String, fallback: String): String =
        get(context).findStyle(styleId)?.badgeLabel ?: fallback

    fun seedCountForStyle(config: WidgetConfig, styleId: String?): Int =
        config.seedsForStyle(styleId).size

    fun canAddSeedForStyle(config: WidgetConfig, styleId: String?): Boolean =
        seedCountForStyle(config, styleId) < MAX_SEEDS_PER_STYLE

    fun sanitizeChipLabel(raw: String): String =
        raw.trim()
            .replace(Regex("\\s+"), " ")
            .uppercase(Locale.FRENCH)
            .take(MAX_CHIP_LABEL_LEN)

    fun sanitizeBadgeLabel(raw: String): String =
        raw.trim()
            .replace(Regex("\\s+"), " ")
            .uppercase(Locale.FRENCH)
            .take(MAX_BADGE_LABEL_LEN)

    fun buildSafeStyleId(rawSeed: String, existingIds: Set<String>): String {
        val base = Normalizer.normalize(rawSeed.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(20)
            .ifBlank { "style" }
        if (base !in existingIds) return base
        var idx = 2
        while ("${base}_$idx" in existingIds) idx++
        return "${base}_$idx"
    }

    fun buildSeedKey(title: String, artist: String): String {
        return "${normalizeForMatch(artist)}::${normalizeForMatch(title)}"
    }

    private fun normalizeForMatch(raw: String): String =
        Normalizer.normalize(raw.lowercase(Locale.ROOT).trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()

    fun markSeedAsManual(context: Context, key: String) {
        if (key.isBlank()) return
        val current = getAutoSeedKeys(context)
        if (key in current) {
            setAutoSeedKeys(context, current - key)
        }
    }

    fun forgetAutoSeedKey(context: Context, key: String) {
        markSeedAsManual(context, key)
    }

    fun normalizeStyles(styles: List<StyleConfig>): List<StyleConfig> {
        if (styles.isEmpty()) return DEFAULT_STYLES
        val seenIds = mutableSetOf<String>()
        var enabledCount = 0
        val cleaned = styles.sortedBy { it.order }.mapIndexed { idx, s ->
            val safeId = if (s.id.isBlank() || s.id in seenIds) {
                buildSafeStyleId(s.chipLabel.ifBlank { s.apiQuery }, seenIds)
            } else {
                s.id
            }
            seenIds.add(safeId)
            val safeQuery = s.apiQuery.trim().ifBlank { "pop" }
            val safeChip = sanitizeChipLabel(s.chipLabel.ifBlank { safeQuery }).ifBlank { "STYLE" }
            val safeBadge = sanitizeBadgeLabel(s.badgeLabel.ifBlank { safeQuery }).ifBlank { safeChip }
            val allowEnabled = if (s.enabled && enabledCount < MAX_ACTIVE_STYLES) {
                enabledCount++
                true
            } else {
                false
            }
            StyleConfig(
                id = safeId,
                apiQuery = safeQuery,
                chipLabel = safeChip,
                badgeLabel = safeBadge,
                enabled = allowEnabled,
                order = idx
            )
        }
        return if (cleaned.none { it.enabled }) {
            cleaned.mapIndexed { idx, s -> if (idx == 0) s.copy(enabled = true) else s }
        } else {
            cleaned
        }
    }

    fun normalizeSeeds(seeds: List<SeedTrack>): List<SeedTrack> {
        val cleaned = seeds
            .filter { it.key.isNotBlank() && it.title.isNotBlank() }
            .distinctBy { it.key }
        return cleaned
            .groupBy { it.styleId?.takeIf { id -> id.isNotBlank() } ?: GLOBAL_SEED_BUCKET }
            .values
            .flatMap { bucket ->
                bucket.sortedByDescending { it.addedAt }.take(MAX_SEEDS_PER_STYLE)
            }
            .sortedByDescending { it.addedAt }
    }

    fun save(context: Context, config: WidgetConfig): WidgetConfig {
        val appCtx = context.applicationContext
        val normalized = config.copy(
            styles = normalizeStyles(config.styles),
            seeds = normalizeSeeds(config.seeds)
        )
        synchronized(lock) {
            writeConfigLocked(appCtx, normalized)
            loaded = true
            stateFlow.value = normalized
        }
        runCatching { BackupSyncManager.scheduleAutoSync(appCtx) }
        return normalized
    }

    fun resetToDefaults(context: Context): WidgetConfig {
        setAutoSeedKeys(context, emptySet())
        return save(context, WidgetConfig())
    }

    fun exportToJsonString(context: Context): String =
        serializeConfig(get(context)).toString(2)

    fun importFromJsonString(context: Context, rawJson: String): Result<WidgetConfig> =
        runCatching {
            val parsed = parseConfig(JSONObject(rawJson))
            setAutoSeedKeys(context, emptySet())
            save(context, parsed)
        }

    suspend fun fetchDeezerGenres(forceRefresh: Boolean = false): List<DeezerGenreTag> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cached = cachedDeezerGenres
            if (!forceRefresh && cached.isNotEmpty() && (now - cachedGenresAtMs) < GENRES_CACHE_TTL_MS) {
                return@withContext cached
            }
            val json = httpGetString("https://api.deezer.com/genre")
                ?: return@withContext cached
            val parsed = try {
                val arr = JSONObject(json).optJSONArray("data") ?: return@withContext cached
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optLong("id", 0L)
                        val name = obj.optString("name").trim()
                        if (id > 0L && name.isNotBlank()) {
                            add(DeezerGenreTag(id = id, name = name))
                        }
                    }
                }.distinctBy { normalizeForMatch(it.name) }
                    .sortedBy { it.name.lowercase(Locale.FRENCH) }
            } catch (_: Exception) {
                cached
            }
            if (parsed.isNotEmpty()) {
                cachedDeezerGenres = parsed
                cachedGenresAtMs = now
            }
            parsed
        }

    fun suggestStyleTags(
        query: String,
        deezerGenres: List<DeezerGenreTag> = cachedDeezerGenres,
        limit: Int = 8
    ): List<StylePreset> {
        val normQuery = normalizeForMatch(query)
        val seen = mutableSetOf<String>()
        val all = buildList {
            STYLE_PRESETS.forEach { preset ->
                val key = normalizeForMatch(preset.apiQuery)
                if (key.isNotBlank() && seen.add(key)) add(preset)
            }
            deezerGenres.forEach { genre ->
                val key = normalizeForMatch(genre.name)
                if (key.isNotBlank() && seen.add(key)) {
                    add(
                        StylePreset(
                            apiQuery = genre.name.lowercase(Locale.ROOT),
                            chipLabel = sanitizeChipLabel(genre.name).ifBlank { "STYLE" },
                            badgeLabel = sanitizeBadgeLabel(genre.name).ifBlank { "STYLE" }
                        )
                    )
                }
            }
        }
        if (normQuery.isBlank()) return all.take(limit)

        return all
            .mapNotNull { preset ->
                val q = normalizeForMatch(preset.apiQuery)
                val b = normalizeForMatch(preset.badgeLabel)
                val c = normalizeForMatch(preset.chipLabel)
                val rank = when {
                    q == normQuery || b == normQuery -> 0
                    q.startsWith(normQuery) || b.startsWith(normQuery) || c.startsWith(normQuery) -> 1
                    q.contains(normQuery) || b.contains(normQuery) || c.contains(normQuery) -> 2
                    else -> return@mapNotNull null
                }
                rank to preset
            }
            .sortedWith(compareBy<Pair<Int, StylePreset>> { it.first }.thenBy { it.second.badgeLabel })
            .map { it.second }
            .take(limit)
    }

    suspend fun searchDeezerTracks(
        query: String,
        limit: Int = 10,
        order: String? = null
    ): List<DeezerTrackHit> = withContext(Dispatchers.IO) {
        fetchRankedDeezerTracks(query, limit, order)
            .map { (_, track) ->
                DeezerTrackHit(
                    title = track.title,
                    artist = track.artist,
                    deezerArtistId = track.deezerArtistId,
                    coverUrl = track.coverUrl
                )
            }
    }

    suspend fun fetchTopTracksForGenre(
        genreId: Long,
        styleId: String,
        limit: Int = DEFAULT_SEEDS_PER_STYLE
    ): List<SeedTrack> = withContext(Dispatchers.IO) {
        val fetchCount = (limit * 5).coerceIn(10, 25)
        val json = httpGetString("https://api.deezer.com/chart/$genreId/tracks?limit=$fetchCount")
            ?: return@withContext emptyList()
        val parsed = parseTrackArray(json, styleId)
        pickDiverseTopSeeds(parsed, limit)
    }

    suspend fun fetchTopTracksForStyle(
        style: StyleConfig,
        genres: List<DeezerGenreTag>,
        limit: Int = DEFAULT_SEEDS_PER_STYLE
    ): List<SeedTrack> = withContext(Dispatchers.IO) {
        val normQuery = normalizeForMatch(style.apiQuery)
        val preferSearch = normQuery in PREFER_RANKED_SEARCH_QUERIES

        val fromChart = if (!preferSearch) {
            val matchedGenre = resolveGenreForQuery(normQuery, genres)
            if (matchedGenre != null) {
                fetchTopTracksForGenre(matchedGenre.id, style.id, limit)
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        if (fromChart.isNotEmpty()) return@withContext fromChart

        // Pour les sous-genres (house, techno, synthwave, lo-fi…), /search/track?q=house cherche
        // le mot dans les TITRES de chansons ("Housewife", "House of Memories"). On passe donc
        // par une playlist qualifiée ("house music essentials") avant tout repli.
        val fromPlaylist = fetchSeedsFromQualifiedPlaylist(style.apiQuery, style.id, limit)
        if (fromPlaylist.isNotEmpty()) return@withContext fromPlaylist

        // Repli sur le chart parent filtré par genre si disponible
        val fallbackGenre = resolveGenreForQuery(normQuery, genres)
        if (fallbackGenre != null) {
            val chartFallback = fetchTopTracksForGenre(fallbackGenre.id, style.id, limit)
            if (chartFallback.isNotEmpty()) return@withContext chartFallback
        }

        emptyList()
    }

    private fun fetchSeedsFromQualifiedPlaylist(
        apiQuery: String,
        styleId: String,
        limit: Int
    ): List<SeedTrack> {
        val q = apiQuery.trim()
        val normQ = normalizeForMatch(q)
        if (normQ.isBlank()) return emptyList()
        val queries = when (normQ) {
            "french pop" -> listOf("chanson francaise classics", "variete francaise essentials")
            "french rap", "rap francais" -> listOf("rap francais essentials", "french rap essentials")
            "house" -> listOf("house music essentials", "deep house essentials")
            else -> listOf("$q music essentials", "$q essentials", "best $q playlist")
        }
        val tokens = normQ.split(" ").filter { it.length >= 2 }
        val blocked = listOf("tiktok", "top 50", "top 100", "pop hits", "rap hits", "rnb", "r&b")

        for (searchQ in queries) {
            val encoded = URLEncoder.encode(searchQ, "UTF-8")
            val json = httpGetString("https://api.deezer.com/search/playlist?q=$encoded&limit=8")
                ?: continue
            val playlistId = runCatching {
                val arr = JSONObject(json).optJSONArray("data") ?: return@runCatching 0L
                var bestId = 0L
                var bestScore = -1
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", 0L)
                    val nb = obj.optInt("nb_tracks", 0)
                    val title = normalizeForMatch(obj.optString("title"))
                    val owner = normalizeForMatch(obj.optJSONObject("user")?.optString("name").orEmpty())
                    if (id <= 0L || nb < 20 || title == normQ) continue
                    if (tokens.any { tok -> !Regex("\\b${Regex.escape(tok)}\\b").containsMatchIn(title) }) continue
                    if (blocked.any { bad -> bad in title && bad !in normQ }) continue
                    var score = 0
                    if (owner.startsWith("deezer")) score += 4
                    if ("essential" in title || "classic" in title || "selection" in title) score += 2
                    if ("music" in title || "mix" in title) score += 1
                    if (score > bestScore) {
                        bestScore = score
                        bestId = id
                    }
                }
                bestId
            }.getOrDefault(0L)

            if (playlistId > 0L) {
                val tracksJson = httpGetString("https://api.deezer.com/playlist/$playlistId/tracks?limit=25")
                    ?: continue
                val parsed = parseTrackArray(tracksJson, styleId)
                if (parsed.isNotEmpty()) return pickDiverseTopSeeds(parsed, limit)
            }
        }
        return emptyList()
    }

    suspend fun populateDefaultSeedsForMissingStyles(
        context: Context,
        perStyleLimit: Int = DEFAULT_SEEDS_PER_STYLE,
        targetStyles: List<StyleConfig>? = null,
        replacePreviousAutoSeeds: Boolean = false
    ): WidgetConfig = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val current = get(appCtx)
        val stylesToCover = (targetStyles ?: current.enabledStyles())
            .take(MAX_ACTIVE_STYLES)
        if (stylesToCover.isEmpty()) return@withContext current

        val oldAutoKeys = getAutoSeedKeys(appCtx)
        val keptSeeds = if (replacePreviousAutoSeeds) {
            current.seeds.filterNot { it.key in oldAutoKeys }
        } else {
            current.seeds
        }

        val missingStyles = stylesToCover.filter { st ->
            keptSeeds.none { it.styleId == st.id }
        }
        if (missingStyles.isEmpty()) {
            return@withContext if (replacePreviousAutoSeeds && keptSeeds.size != current.seeds.size) {
                setAutoSeedKeys(appCtx, emptySet())
                val updated = save(appCtx, current.copy(seeds = keptSeeds))
                DeezerRecommendationEngine.applyConfigSeeds(appCtx, updated.seeds)
                updated
            } else {
                current
            }
        }

        val genres = fetchDeezerGenres()
        val fetchedByStyle = coroutineScope {
            missingStyles.map { style ->
                async {
                    style.id to fetchTopTracksForStyle(style, genres, limit = perStyleLimit)
                }
            }.awaitAll()
        }

        val usedKeys = keptSeeds.map { it.key }.toMutableSet()
        val addedSeeds = mutableListOf<SeedTrack>()
        val newAutoKeys = if (replacePreviousAutoSeeds) mutableSetOf() else oldAutoKeys.toMutableSet()
        val now = System.currentTimeMillis()
        var orderOffset = 0L

        fetchedByStyle.forEach { (styleId, candidates) ->
            val maxAllowed = (MAX_SEEDS_PER_STYLE - keptSeeds.count { it.styleId == styleId })
                .coerceAtLeast(0)
                .coerceAtMost(perStyleLimit)
            var count = 0
            for (seed in candidates) {
                if (count >= maxAllowed) break
                if (usedKeys.add(seed.key)) {
                    addedSeeds.add(seed.copy(styleId = styleId, addedAt = now - orderOffset))
                    newAutoKeys.add(seed.key)
                    orderOffset++
                    count++
                }
            }
        }

        if (addedSeeds.isEmpty()) {
            return@withContext if (replacePreviousAutoSeeds && keptSeeds.size != current.seeds.size) {
                setAutoSeedKeys(appCtx, emptySet())
                val updated = save(appCtx, current.copy(seeds = keptSeeds))
                DeezerRecommendationEngine.applyConfigSeeds(appCtx, updated.seeds)
                updated
            } else {
                current
            }
        }

        val mergedSeeds = keptSeeds + addedSeeds
        setAutoSeedKeys(appCtx, newAutoKeys)
        val updated = save(appCtx, current.copy(seeds = mergedSeeds))
        DeezerRecommendationEngine.applyConfigSeeds(appCtx, updated.seeds)
        updated
    }

    suspend fun populateDefaultSeedsIfEmpty(
        context: Context,
        perStyleLimit: Int = DEFAULT_SEEDS_PER_STYLE
    ): WidgetConfig = withContext(Dispatchers.IO) {
        val current = get(context)
        if (current.seeds.isNotEmpty()) return@withContext current
        populateDefaultSeedsForMissingStyles(
            context = context,
            perStyleLimit = perStyleLimit,
            targetStyles = current.enabledStyles(),
            replacePreviousAutoSeeds = false
        )
    }

    suspend fun downloadCoverBitmap(urlString: String): Bitmap? =
        withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = SecurityUtils.openSafeHttpsConnection(
                    urlString = urlString,
                    timeoutMs = 4000,
                    headers = mapOf("User-Agent" to "CTRL_MUSIC/2.1 (Android)")
                ) ?: return@withContext null
                if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                    val bytes = conn.inputStream.use { SecurityUtils.readBytesWithLimit(it, MAX_IMG_BYTES) }
                        ?: return@withContext null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                    var sample = 1
                    val minSide = minOf(bounds.outWidth, bounds.outHeight)
                    while ((minSide / 2) / sample >= 160) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            } finally {
                conn?.disconnect()
            }
        }

    private fun resolveGenreForQuery(
        normQuery: String,
        genres: List<DeezerGenreTag>
    ): DeezerGenreTag? {
        if (genres.isEmpty() || normQuery.isBlank()) return null
        val normalizedGenres = genres.map { it to normalizeForMatch(it.name) }
        val aliases = CHART_GENRE_ALIASES[normQuery].orEmpty()

        for (alias in aliases) {
            normalizedGenres.firstOrNull { it.second == alias }?.let { return it.first }
        }
        normalizedGenres.firstOrNull { it.second == normQuery }?.let { return it.first }
        for (alias in aliases) {
            normalizedGenres.firstOrNull { it.second.contains(alias) }?.let { return it.first }
        }
        return null
    }

    private fun fetchRankedDeezerTracks(
        query: String,
        limit: Int,
        order: String?
    ): List<Pair<Long, SeedTrack>> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val orderParam = if (!order.isNullOrBlank()) "&order=$order" else ""
        val json = httpGetString("https://api.deezer.com/search?q=$encoded&limit=$limit$orderParam")
            ?: return emptyList()
        return try {
            val arr = JSONObject(json).optJSONArray("data") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    val artistObj = obj.optJSONObject("artist")
                    val artist = artistObj?.optString("name")?.trim().orEmpty()
                    val artistId = artistObj?.optLong("id", 0L) ?: 0L
                    val albumObj = obj.optJSONObject("album")
                    val coverUrl = albumObj?.optString("cover_medium")
                        ?.takeIf { it.isNotBlank() }
                        ?: albumObj?.optString("cover_small")?.takeIf { it.isNotBlank() }
                    val rank = obj.optLong("rank", 0L)
                    if (title.isNotBlank() && artist.isNotBlank()) {
                        add(
                            rank to SeedTrack(
                                key = buildSeedKey(title, artist),
                                title = title,
                                artist = artist,
                                deezerArtistId = artistId,
                                coverUrl = coverUrl,
                                styleId = null
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseTrackArray(json: String, styleId: String): List<SeedTrack> {
        return try {
            val arr = JSONObject(json).optJSONArray("data") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    val artistObj = obj.optJSONObject("artist")
                    val artist = artistObj?.optString("name")?.trim().orEmpty()
                    val artistId = artistObj?.optLong("id", 0L) ?: 0L
                    val albumObj = obj.optJSONObject("album")
                    val coverUrl = albumObj?.optString("cover_medium")
                        ?.takeIf { it.isNotBlank() }
                        ?: albumObj?.optString("cover_small")?.takeIf { it.isNotBlank() }
                    if (title.isNotBlank() && artist.isNotBlank()) {
                        add(
                            SeedTrack(
                                key = buildSeedKey(title, artist),
                                title = title,
                                artist = artist,
                                deezerArtistId = artistId,
                                coverUrl = coverUrl,
                                styleId = styleId
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun pickDiverseTopSeeds(candidates: List<SeedTrack>, limit: Int): List<SeedTrack> {
        val unique = candidates.distinctBy { it.key }
        val result = mutableListOf<SeedTrack>()
        val usedArtists = mutableSetOf<String>()
        val overflow = mutableListOf<SeedTrack>()

        for (track in unique) {
            val normArtist = normalizeForMatch(track.artist)
            if (normArtist.isNotBlank() && usedArtists.add(normArtist)) {
                result.add(track)
                if (result.size >= limit) return result
            } else {
                overflow.add(track)
            }
        }
        for (track in overflow) {
            result.add(track)
            if (result.size >= limit) break
        }
        return result
    }

    private fun getAutoSeedKeys(context: Context): Set<String> {
        val prefs = context.applicationContext.getSharedPreferences(SEED_META_PREFS, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_AUTO_SEED_KEYS, emptySet())?.toSet().orEmpty()
    }

    private fun setAutoSeedKeys(context: Context, keys: Set<String>) {
        val prefs = context.applicationContext.getSharedPreferences(SEED_META_PREFS, Context.MODE_PRIVATE)
        prefs.edit().putStringSet(KEY_AUTO_SEED_KEYS, keys.toSet()).apply()
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val file = configFile(context)
            val parsed = if (file.exists()) {
                try {
                    parseConfig(JSONObject(file.readText()))
                } catch (_: Exception) {
                    WidgetConfig()
                }
            } else {
                WidgetConfig()
            }
            stateFlow.value = parsed.copy(styles = normalizeStyles(parsed.styles))
            loaded = true
        }
    }

    private fun configFile(context: Context): File = File(context.filesDir, CONFIG_FILE)

    private fun writeConfigLocked(context: Context, config: WidgetConfig) {
        var tempFile: File? = null
        try {
            val target = configFile(context)
            tempFile = File.createTempFile("ytm_cfg_", ".tmp", context.filesDir)
            tempFile.writeText(serializeConfig(config).toString())
            if (!tempFile.renameTo(target)) {
                tempFile.copyTo(target, overwrite = true)
            }
        } catch (_: Exception) {
        } finally {
            try {
                if (tempFile != null && tempFile.exists()) tempFile.delete()
            } catch (_: Exception) { }
        }
    }

    fun exportCompactQrJson(config: WidgetConfig): String = JSONObject().apply {
        put("preserveDotAccents", config.preserveDotAccents)
        put("dynamicAppTint", config.dynamicAppTint)
        put("themePreset", config.themePreset.id)
        put("dotDensity", config.dotDensity.id)
        put("showOffDots", config.showOffDots)
        put("playerMode", config.playerMode.id)
        put("allowedPackages", JSONArray(config.allowedPackages.sorted()))
        put("preferredLaunchPackage", config.effectiveLaunchPackage())
        put("styles", JSONArray().apply {
            config.styles.forEach { s ->
                put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("apiQuery", s.apiQuery)
                        put("chipLabel", s.chipLabel)
                        put("badgeLabel", s.badgeLabel)
                        put("enabled", s.enabled)
                        put("order", s.order)
                    }
                )
            }
        })
    }.toString()

    private fun serializeConfig(config: WidgetConfig): JSONObject = JSONObject().apply {
        put("preserveDotAccents", config.preserveDotAccents)
        put("dynamicAppTint", config.dynamicAppTint)
        put("themePreset", config.themePreset.id)
        put("dotDensity", config.dotDensity.id)
        put("showOffDots", config.showOffDots)
        put("playerMode", config.playerMode.id)
        put("allowedPackages", JSONArray(config.allowedPackages.sorted()))
        put("preferredLaunchPackage", config.effectiveLaunchPackage())
        put("styles", JSONArray().apply {
            config.styles.forEach { s ->
                put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("apiQuery", s.apiQuery)
                        put("chipLabel", s.chipLabel)
                        put("badgeLabel", s.badgeLabel)
                        put("enabled", s.enabled)
                        put("order", s.order)
                    }
                )
            }
        })
        put("seeds", JSONArray().apply {
            config.seeds.forEach { seed ->
                put(
                    JSONObject().apply {
                        put("key", seed.key)
                        put("title", seed.title)
                        put("artist", seed.artist)
                        put("deezerArtistId", seed.deezerArtistId)
                        put("coverUrl", seed.coverUrl ?: JSONObject.NULL)
                        put("styleId", seed.styleId ?: JSONObject.NULL)
                        put("addedAt", seed.addedAt)
                    }
                )
            }
        })
    }

    internal fun parseConfig(obj: JSONObject): WidgetConfig {
        val stylesArr = obj.optJSONArray("styles")
        val styles = if (stylesArr != null && stylesArr.length() > 0) {
            buildList {
                for (i in 0 until stylesArr.length()) {
                    val s = stylesArr.optJSONObject(i) ?: continue
                    val id = s.optString("id")
                    val apiQuery = s.optString("apiQuery")
                    val chip = s.optString("chipLabel")
                    val badge = s.optString("badgeLabel")
                    if (apiQuery.isBlank() && chip.isBlank()) continue
                    add(
                        StyleConfig(
                            id = id,
                            apiQuery = apiQuery.ifBlank { chip.lowercase(Locale.ROOT) },
                            chipLabel = chip.ifBlank { apiQuery },
                            badgeLabel = badge.ifBlank { chip.ifBlank { apiQuery } },
                            enabled = s.optBoolean("enabled", true),
                            order = s.optInt("order", i)
                        )
                    )
                }
            }
        } else {
            DEFAULT_STYLES
        }

        val seedsArr = obj.optJSONArray("seeds")
        val seeds = if (seedsArr != null) {
            buildList {
                for (i in 0 until seedsArr.length()) {
                    val sd = seedsArr.optJSONObject(i) ?: continue
                    val key = sd.optString("key")
                    val title = sd.optString("title")
                    val artist = sd.optString("artist")
                    if (key.isBlank() || title.isBlank()) continue
                    val rawCover = if (sd.isNull("coverUrl")) null else sd.optString("coverUrl")
                        .takeIf { SecurityUtils.isSafeHttpsUrlSyntax(it) }
                    val rawStyleId = if (sd.isNull("styleId")) null else sd.optString("styleId").takeIf { it.isNotBlank() }
                    add(
                        SeedTrack(
                            key = key,
                            title = title,
                            artist = artist,
                            deezerArtistId = sd.optLong("deezerArtistId", 0L),
                            coverUrl = rawCover,
                            styleId = rawStyleId,
                            addedAt = sd.optLong("addedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        } else {
            emptyList()
        }

        val allowedArr = obj.optJSONArray("allowedPackages")
        val allowedSet = if (allowedArr != null && allowedArr.length() > 0) {
            buildSet {
                for (i in 0 until allowedArr.length()) {
                    val pkg = allowedArr.optString(i).trim()
                    if (pkg in KNOWN_PLAYER_PACKAGES) {
                        add(pkg)
                    }
                }
            }.ifEmpty { setOf(TrackConstants.YTM_PACKAGE) }
        } else {
            setOf(TrackConstants.YTM_PACKAGE)
        }

        val playerMode = PlayerSourceMode.fromId(obj.optString("playerMode", PlayerSourceMode.YTM_ONLY.id))
        val rawPreferred = obj.optString("preferredLaunchPackage", TrackConstants.YTM_PACKAGE).trim()
        val parsed = WidgetConfig(
            styles = normalizeStyles(styles),
            seeds = seeds,
            preserveDotAccents = obj.optBoolean("preserveDotAccents", true),
            dynamicAppTint = obj.optBoolean("dynamicAppTint", false),
            themePreset = ThemePreset.fromId(obj.optString("themePreset", ThemePreset.CTRL_GREEN.id)),
            dotDensity = DotDensity.fromId(obj.optString("dotDensity", DotDensity.NORMAL.id)),
            showOffDots = obj.optBoolean("showOffDots", true),
            playerMode = playerMode,
            allowedPackages = allowedSet,
            preferredLaunchPackage = rawPreferred.takeIf { it in KNOWN_PLAYER_PACKAGES } ?: TrackConstants.YTM_PACKAGE
        )
        return parsed.copy(preferredLaunchPackage = parsed.effectiveLaunchPackage())
    }

    /** Met à jour le service cible utilisé pour lancer les recommandations depuis le widget. */
    fun setPreferredLaunchPackage(context: Context, packageName: String): WidgetConfig {
        val current = get(context)
        val allowed = current.availableTargetPlayers().map { it.packageName }
        val nextPkg = if (packageName in allowed) packageName else current.effectiveLaunchPackage()
        return save(context, current.copy(preferredLaunchPackage = nextPkg))
    }

    private fun httpGetString(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = SecurityUtils.openSafeHttpsConnection(
                urlString = urlString,
                timeoutMs = 5000,
                headers = mapOf(
                    "User-Agent" to "CTRL_MUSIC/2.1 (Android)",
                    "Accept" to "application/json"
                )
            ) ?: return null
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.use { SecurityUtils.readBytesWithLimit(it, MAX_HTTP_BYTES)?.toString(Charsets.UTF_8) }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
