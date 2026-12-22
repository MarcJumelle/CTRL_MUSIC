package com.ytm.cmdwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.LruCache
import android.util.Xml
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

val Context.dataStore by preferencesDataStore(name = "ytm_cmd_prefs")

sealed class CoverUpdate {
    object Keep : CoverUpdate()
    object Clear : CoverUpdate()
    data class Provided(val bitmap: Bitmap) : CoverUpdate()
}

data class PlaybackSnapshot(
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val ambientColor: Int,
    val borderColor: Int,
    val pillColor: Int,
    val trackKey: String,
    val videoId: String?,
    val cover: Bitmap?,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val positionUpdatedAtMs: Long = 0L,
    val sourcePackage: String = TrackConstants.YTM_PACKAGE
)

data class WidgetUiState(
    val playback: PlaybackSnapshot,
    val dotTitleBitmap: Bitmap? = null,
    val activeStyle: String,
    val isLiked: Boolean,
    val pendingDislike: PendingDislike?,
    val suggestions: List<Pair<TrackSuggestion, Bitmap?>>,
    val isRefreshing: Boolean,
    val radioLabel: String? = null
)

/**
 * Source de vérité unique pour l'état de lecture, les 4 slots de suggestions, les likes/dislikes
 * et le cache de pochettes (mémoire LRU + disque). S'appuie sur Jetpack DataStore et protège
 * les écritures concurrentes via un `Mutex`.
 */
object MusicRepository {
    // 5 genres × (1 set affiché + 5 en avance) × 4 pochettes = 120 (+ marge pour la Radio similaire ≈)
    private const val MAX_CACHE_FILES = 180
    private const val MAX_NP_CACHE_FILES = 60
    private const val POOL_MAX_AGE_MS = 6L * 60L * 60L * 1000L
    private const val MAX_DOWNLOAD_BYTES = 4 * 1024 * 1024
    private const val MAX_HTTP_BYTES = 2 * 1024 * 1024
    private const val MAX_RSS_ENTRIES = 100
    private const val AMBIENT_ALGO_VERSION = 2
    private const val LAUNCH_MATCH_WINDOW_MS = 15_000L
    private const val MAX_RECENT_SLOT_IDS = 40
    const val TARGET_CACHED_SETS = 5

    private const val COVER_SOURCE_NONE = "none"
    private const val COVER_SOURCE_YTM = "ytm"
    private const val COVER_SOURCE_SUGGESTION = "suggestion"
    private const val COVER_SOURCE_ITUNES = "itunes"

    private val KEY_ACTIVE_STYLE = stringPreferencesKey("active_style")
    private val KEY_LIKED_KEYS = stringSetPreferencesKey("liked_keys")
    private val KEY_DISLIKED_KEYS = stringSetPreferencesKey("disliked_keys")

    private val KEY_PENDING_DISLIKE_KEY = stringPreferencesKey("pending_dislike_key")
    private val KEY_PENDING_DISLIKE_TITLE = stringPreferencesKey("pending_dislike_title")
    private val KEY_PENDING_DISLIKE_VIDEO_ID = stringPreferencesKey("pending_dislike_video_id")
    private val KEY_PENDING_DISLIKE_ARTIST = stringPreferencesKey("pending_dislike_artist")

    private val KEY_CURRENT_SLOTS_JSON = stringPreferencesKey("current_slots_json")
    private val KEY_SLOTS_VERSION = longPreferencesKey("slots_version")
    private val KEY_IS_REFRESHING = booleanPreferencesKey("is_refreshing")

    private val KEY_NOW_TITLE = stringPreferencesKey("now_title")
    private val KEY_NOW_ARTIST = stringPreferencesKey("now_artist")
    private val KEY_NOW_PLAYING = booleanPreferencesKey("now_playing")
    private val KEY_NOW_AMBIENT = intPreferencesKey("now_ambient")
    private val KEY_AMBIENT_VERSION = intPreferencesKey("ambient_algo_version")
    private val KEY_NOW_TRACK_KEY = stringPreferencesKey("now_track_key")
    private val KEY_NOW_VIDEO_ID = stringPreferencesKey("now_video_id")
    private val KEY_NOW_COVER_VERSION = longPreferencesKey("now_cover_version")
    private val KEY_NOW_COVER_SOURCE = stringPreferencesKey("now_cover_source")
    private val KEY_NOW_ITUNES_ATTEMPTED_KEY = stringPreferencesKey("now_itunes_attempted_key")
    private val KEY_NOW_POSITION_MS = longPreferencesKey("now_position_ms")
    private val KEY_NOW_DURATION_MS = longPreferencesKey("now_duration_ms")
    private val KEY_NOW_POSITION_UPDATED_AT = longPreferencesKey("now_position_updated_at")
    private val KEY_NOW_SOURCE_PACKAGE = stringPreferencesKey("now_source_package")
    private val KEY_RADIO_SEED_LABEL = stringPreferencesKey("radio_seed_label")

    private val KEY_LAUNCHED_KEY = stringPreferencesKey("launched_track_key")
    private val KEY_LAUNCHED_VIDEO_ID = stringPreferencesKey("launched_video_id")
    private val KEY_LAUNCHED_AT = longPreferencesKey("launched_at_ms")
    private val KEY_RECENT_SLOT_IDS = stringPreferencesKey("recent_slot_ids")

    private val ioMutex = Mutex()
    private val _progressTickMs = MutableStateFlow(0L)
    /** Horodatage en mémoire émis pendant la lecture pour forcer le rafraîchissement visuel de la barre du widget sans écrire sur disque. */
    val progressTickMs: StateFlow<Long> = _progressTickMs.asStateFlow()

    fun emitProgressTick() {
        _progressTickMs.value = System.currentTimeMillis()
    }

    private val _servicePickerOpen = MutableStateFlow(false)
    val servicePickerOpen: StateFlow<Boolean> = _servicePickerOpen.asStateFlow()

    fun toggleServicePicker() {
        _servicePickerOpen.value = !_servicePickerOpen.value
    }

    fun closeServicePicker() {
        _servicePickerOpen.value = false
    }
    private val coverMemoryCache = LruCache<String, Bitmap>(24)

    private data class RawWidgetPrefs(
        val title: String,
        val artist: String,
        val isPlaying: Boolean,
        val ambientColor: Int,
        val ambientVersion: Int,
        val trackKey: String,
        val videoId: String?,
        val coverVersion: Long,
        val activeStyle: String,
        val likedKeys: Set<String>,
        val pendingDislike: PendingDislike?,
        val slotsJson: String?,
        val slotsVersion: Long,
        val isRefreshing: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val positionUpdatedAtMs: Long,
        val sourcePackage: String,
        val radioLabel: String?
    )

    private sealed class ItunesSearchResult {
        data class Found(val artUrl: String) : ItunesSearchResult()
        object NotFound : ItunesSearchResult()
        object NetworkError : ItunesSearchResult()
    }

    private fun appContext(context: Context): Context = context.applicationContext

    private fun stylePoolCacheFile(context: Context, style: String): File {
        val safeName = style.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "_")
        return File(context.cacheDir, "pool_v3_$safeName.json")
    }

    private fun styleLastSlotsFile(context: Context, style: String): File {
        val safeName = style.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "_")
        return File(context.cacheDir, "slots_$safeName.json")
    }

    private fun styleCachedSetsFile(context: Context, style: String): File {
        val safeName = style.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "_")
        return File(context.cacheDir, "sets_v1_$safeName.json")
    }

    private fun artCacheFile(context: Context, videoId: String): File =
        SecurityUtils.safeCacheFile(context.cacheDir, "art_", videoId, ".jpg")

    private fun currentCoverFile(context: Context): File =
        File(context.cacheDir, "current_cover.jpg")

    private fun nowPlayingArtFile(context: Context, normKey: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normKey.toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { String.format(Locale.ROOT, "%02x", it) }
        return File(context.cacheDir, "np_art_$hex.jpg")
    }

    fun observeWidgetUiState(context: Context): Flow<WidgetUiState> {
        val ctx = appContext(context)
        return ctx.dataStore.data
            .map { prefs ->
                val title = prefs[KEY_NOW_TITLE] ?: TrackConstants.DEFAULT_TITLE
                val artist = prefs[KEY_NOW_ARTIST] ?: TrackConstants.DEFAULT_ARTIST
                val pendingKey = prefs[KEY_PENDING_DISLIKE_KEY]
                val pendingTitle = prefs[KEY_PENDING_DISLIKE_TITLE]
                val pending = if (!pendingKey.isNullOrBlank()) {
                    PendingDislike(
                        key = pendingKey,
                        title = pendingTitle?.ifBlank { title } ?: title,
                        videoId = prefs[KEY_PENDING_DISLIKE_VIDEO_ID]
                    )
                } else null

                RawWidgetPrefs(
                    title = title,
                    artist = artist,
                    isPlaying = prefs[KEY_NOW_PLAYING] ?: false,
                    ambientColor = prefs[KEY_NOW_AMBIENT] ?: TrackConstants.DEFAULT_AMBIENT_COLOR,
                    ambientVersion = prefs[KEY_AMBIENT_VERSION] ?: 0,
                    trackKey = prefs[KEY_NOW_TRACK_KEY] ?: TrackUtils.normalizeTrackKey(title, artist),
                    videoId = prefs[KEY_NOW_VIDEO_ID],
                    coverVersion = prefs[KEY_NOW_COVER_VERSION] ?: 0L,
                    activeStyle = prefs[KEY_ACTIVE_STYLE] ?: TrackConstants.DEFAULT_STYLE,
                    likedKeys = prefs[KEY_LIKED_KEYS] ?: emptySet(),
                    pendingDislike = pending,
                    slotsJson = prefs[KEY_CURRENT_SLOTS_JSON],
                    slotsVersion = prefs[KEY_SLOTS_VERSION] ?: 0L,
                    isRefreshing = prefs[KEY_IS_REFRESHING] ?: false,
                    positionMs = prefs[KEY_NOW_POSITION_MS] ?: 0L,
                    durationMs = prefs[KEY_NOW_DURATION_MS] ?: 0L,
                    positionUpdatedAtMs = prefs[KEY_NOW_POSITION_UPDATED_AT] ?: 0L,
                    sourcePackage = prefs[KEY_NOW_SOURCE_PACKAGE] ?: TrackConstants.YTM_PACKAGE,
                    radioLabel = prefs[KEY_RADIO_SEED_LABEL]?.takeIf { it.isNotBlank() }
                )
            }
            .distinctUntilChanged()
            .map { raw -> buildWidgetUiState(ctx, raw) }
            .flowOn(Dispatchers.IO)
    }

    suspend fun loadWidgetUiState(context: Context): WidgetUiState =
        observeWidgetUiState(context).first()

    private suspend fun buildWidgetUiState(context: Context, raw: RawWidgetPrefs): WidgetUiState {
        val cover = if (raw.coverVersion > 0L) {
            loadCurrentCover(context, raw.coverVersion)
        } else null

        val resolvedAmbient = if (cover != null && raw.ambientVersion != AMBIENT_ALGO_VERSION) {
            extractAmbientColor(cover)
        } else {
            raw.ambientColor
        }

        val isLiked = raw.title != TrackConstants.DEFAULT_TITLE && (
            raw.trackKey in raw.likedKeys || (raw.videoId != null && raw.videoId in raw.likedKeys)
            )

        val parsedSlots = parseTracksFromJson(raw.slotsJson)
            .filter { it.style == raw.activeStyle }
            .ifEmpty { loadSavedStyleSlots(context, raw.activeStyle) }
            .ifEmpty { TrackConstants.fallbackTracksFor(raw.activeStyle) }
            .take(TrackConstants.SLOTS_COUNT)

        val suggestionsWithArt = parsedSlots.map { track ->
            track to loadCachedCover(context, track.videoId)
        }

        val snapshot = PlaybackSnapshot(
            title = raw.title,
            artist = raw.artist,
            isPlaying = raw.isPlaying,
            ambientColor = resolvedAmbient,
            borderColor = deriveBorderColor(resolvedAmbient),
            pillColor = derivePillColor(resolvedAmbient),
            trackKey = raw.trackKey,
            videoId = raw.videoId,
            cover = cover,
            positionMs = raw.positionMs,
            durationMs = raw.durationMs,
            positionUpdatedAtMs = raw.positionUpdatedAtMs,
            sourcePackage = raw.sourcePackage
        )

        return WidgetUiState(
            playback = snapshot,
            dotTitleBitmap = null,
            activeStyle = raw.activeStyle,
            isLiked = isLiked,
            pendingDislike = raw.pendingDislike,
            suggestions = suggestionsWithArt,
            isRefreshing = raw.isRefreshing,
            radioLabel = raw.radioLabel
        )
    }

    suspend fun savePlaybackState(
        context: Context,
        title: String,
        artist: String,
        playing: Boolean,
        coverUpdate: CoverUpdate = CoverUpdate.Keep,
        positionMs: Long = 0L,
        durationMs: Long = 0L,
        sourcePackage: String = TrackConstants.YTM_PACKAGE
    ): Boolean = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        val safeTitle = title.ifBlank { TrackConstants.DEFAULT_TITLE }
        val safeArtist = artist.ifBlank {
            if (safeTitle == TrackConstants.DEFAULT_TITLE) TrackConstants.DEFAULT_ARTIST else TrackConstants.UNKNOWN_ARTIST
        }
        val normKey = TrackUtils.normalizeTrackKey(safeTitle, safeArtist)

        val stateChanged = ioMutex.withLock {
            val prefs = ctx.dataStore.data.first()
            val prevKey = prefs[KEY_NOW_TRACK_KEY]
            val prevVideoId = prefs[KEY_NOW_VIDEO_ID]
            val prevCoverVersion = prefs[KEY_NOW_COVER_VERSION] ?: 0L
            val prevAmbientVersion = prefs[KEY_AMBIENT_VERSION] ?: 0
            val prevCoverSource = prefs[KEY_NOW_COVER_SOURCE] ?: COVER_SOURCE_NONE
            val prevAttemptedKey = prefs[KEY_NOW_ITUNES_ATTEMPTED_KEY]

            val launchedKey = prefs[KEY_LAUNCHED_KEY]
            val launchedVideoId = prefs[KEY_LAUNCHED_VIDEO_ID]
            val launchedAt = prefs[KEY_LAUNCHED_AT] ?: 0L

            val nowMs = System.currentTimeMillis()
            val withinLaunchWindow = launchedAt > 0L && (nowMs - launchedAt) in 0L..LAUNCH_MATCH_WINDOW_MS
            val trackChanged = prevKey != normKey

            val launchExactMatch = !launchedVideoId.isNullOrBlank() && launchedKey == normKey
            val launchWindowMatch = !launchedVideoId.isNullOrBlank() && trackChanged && withinLaunchWindow
            val consumedLaunch = launchExactMatch || launchWindowMatch

            val resolvedVideoId = when {
                consumedLaunch -> launchedVideoId
                !trackChanged -> prevVideoId
                else -> null
            }

            var newAmbient = prefs[KEY_NOW_AMBIENT] ?: TrackConstants.DEFAULT_AMBIENT_COLOR
            var newAmbientVersion = prevAmbientVersion
            var newCoverVersion = prevCoverVersion
            var newCoverSource = prevCoverSource
            var newAttemptedKey = if (trackChanged) null else prevAttemptedKey
            val coverFile = currentCoverFile(ctx)

            // 1. Priorité : jaquette carrée en cache de la suggestion lancée
            val suggestionCoverFile = resolvedVideoId?.let { artCacheFile(ctx, it) }
            val hasSuggestionCover = suggestionCoverFile != null && suggestionCoverFile.exists()
            val shouldApplySuggestionCover = hasSuggestionCover && (
                trackChanged ||
                    prevVideoId != resolvedVideoId ||
                    prevCoverSource != COVER_SOURCE_SUGGESTION ||
                    prevCoverVersion == 0L ||
                    !coverFile.exists()
                )

            // 2. Priorité : pochette carrée iTunes déjà en cache pour ce morceau
            val npArtFile = if (safeTitle != TrackConstants.DEFAULT_TITLE && normKey.isNotBlank()) {
                nowPlayingArtFile(ctx, normKey)
            } else null
            val hasItunesArt = npArtFile != null && npArtFile.exists()
            val shouldApplyItunesCover = !hasSuggestionCover && hasItunesArt && (
                trackChanged ||
                    prevCoverSource != COVER_SOURCE_ITUNES ||
                    prevCoverVersion == 0L ||
                    !coverFile.exists()
                )

            var appliedCleanCover = false
            if (shouldApplySuggestionCover && suggestionCoverFile != null) {
                val suggestionBmp = decodeSquareBitmapFromFile(suggestionCoverFile)
                if (suggestionBmp != null) {
                    newAmbient = extractAmbientColor(suggestionBmp)
                    newAmbientVersion = AMBIENT_ALGO_VERSION
                    if (saveBitmapAtomically(coverFile, suggestionBmp)) {
                        newCoverVersion = if (nowMs > prevCoverVersion) nowMs else prevCoverVersion + 1L
                        newCoverSource = COVER_SOURCE_SUGGESTION
                        newAttemptedKey = normKey
                        coverMemoryCache.put("__current__@$newCoverVersion", suggestionBmp)
                    }
                    appliedCleanCover = true
                }
            } else if (shouldApplyItunesCover && npArtFile != null) {
                val itunesBmp = decodeSquareBitmapFromFile(npArtFile)
                if (itunesBmp != null) {
                    touchFile(npArtFile)
                    newAmbient = extractAmbientColor(itunesBmp)
                    newAmbientVersion = AMBIENT_ALGO_VERSION
                    if (saveBitmapAtomically(coverFile, itunesBmp)) {
                        newCoverVersion = if (nowMs > prevCoverVersion) nowMs else prevCoverVersion + 1L
                        newCoverSource = COVER_SOURCE_ITUNES
                        newAttemptedKey = normKey
                        coverMemoryCache.put("__current__@$newCoverVersion", itunesBmp)
                    }
                    appliedCleanCover = true
                }
            }

            // 3. Fallback temporaire YTM (protège les pochettes carrées déjà en place)
            val protectExistingCleanCover = !trackChanged &&
                (prevCoverSource == COVER_SOURCE_SUGGESTION || prevCoverSource == COVER_SOURCE_ITUNES) &&
                coverFile.exists()

            if (!appliedCleanCover && !protectExistingCleanCover) {
                when (coverUpdate) {
                    is CoverUpdate.Provided -> {
                        val rawBmp = coverUpdate.bitmap
                        if (!rawBmp.isRecycled) {
                            val square = cropAndScaleToSquare(rawBmp, TrackConstants.COVER_SIZE_PX)
                            newAmbient = extractAmbientColor(square)
                            newAmbientVersion = AMBIENT_ALGO_VERSION
                            if (saveBitmapAtomically(coverFile, square)) {
                                newCoverVersion = if (nowMs > prevCoverVersion) nowMs else prevCoverVersion + 1L
                                newCoverSource = COVER_SOURCE_YTM
                                coverMemoryCache.put("__current__@$newCoverVersion", square)
                            }
                        }
                    }
                    CoverUpdate.Clear -> {
                        if (coverFile.exists()) coverFile.delete()
                        newAmbient = TrackConstants.DEFAULT_AMBIENT_COLOR
                        newAmbientVersion = AMBIENT_ALGO_VERSION
                        newCoverVersion = 0L
                        newCoverSource = COVER_SOURCE_NONE
                    }
                    CoverUpdate.Keep -> {
                        if (trackChanged && !coverFile.exists()) {
                            newAmbient = TrackConstants.DEFAULT_AMBIENT_COLOR
                            newAmbientVersion = AMBIENT_ALGO_VERSION
                            newCoverVersion = 0L
                            newCoverSource = COVER_SOURCE_NONE
                        } else if (prevAmbientVersion != AMBIENT_ALGO_VERSION && coverFile.exists()) {
                            decodeSquareBitmapFromFile(coverFile)?.let { cachedBmp ->
                                newAmbient = extractAmbientColor(cachedBmp)
                                newAmbientVersion = AMBIENT_ALGO_VERSION
                            }
                        }
                    }
                }
            }

            val safeDuration = durationMs.coerceAtLeast(0L)
            val safePosition = if (safeDuration > 0L) positionMs.coerceIn(0L, safeDuration) else positionMs.coerceAtLeast(0L)
            val safeSource = sourcePackage.ifBlank { TrackConstants.YTM_PACKAGE }
            val prevDuration = prefs[KEY_NOW_DURATION_MS] ?: 0L
            val prevPosition = prefs[KEY_NOW_POSITION_MS] ?: 0L
            val prevUpdatedAt = prefs[KEY_NOW_POSITION_UPDATED_AT] ?: 0L
            val prevPlaying = prefs[KEY_NOW_PLAYING] ?: false
            val prevSource = prefs[KEY_NOW_SOURCE_PACKAGE] ?: TrackConstants.YTM_PACKAGE
            val estimatedPrevPos = TrackUtils.computeLivePositionMs(
                positionMs = prevPosition,
                durationMs = prevDuration,
                updatedAtMs = prevUpdatedAt,
                isPlaying = prevPlaying,
                nowMs = nowMs
            )
            val positionJumped = safeDuration > 0L && kotlin.math.abs(estimatedPrevPos - safePosition) >= 1_500L
            val timingChanged = prevDuration != safeDuration || prevSource != safeSource || positionJumped || prevPlaying != playing || trackChanged

            val changed = prevKey != normKey ||
                prevVideoId != resolvedVideoId ||
                prevCoverSource != newCoverSource ||
                prefs[KEY_NOW_TITLE] != safeTitle ||
                prefs[KEY_NOW_ARTIST] != safeArtist ||
                prevPlaying != playing ||
                prefs[KEY_NOW_AMBIENT] != newAmbient ||
                prevAmbientVersion != newAmbientVersion ||
                prefs[KEY_NOW_COVER_VERSION] != newCoverVersion ||
                timingChanged

            if (changed || prevAttemptedKey != newAttemptedKey || consumedLaunch) {
                ctx.dataStore.edit { editPrefs ->
                    if (changed) {
                        editPrefs[KEY_NOW_TITLE] = safeTitle
                        editPrefs[KEY_NOW_ARTIST] = safeArtist
                        editPrefs[KEY_NOW_PLAYING] = playing
                        editPrefs[KEY_NOW_AMBIENT] = newAmbient
                        editPrefs[KEY_AMBIENT_VERSION] = newAmbientVersion
                        editPrefs[KEY_NOW_TRACK_KEY] = normKey
                        editPrefs[KEY_NOW_COVER_VERSION] = newCoverVersion
                        editPrefs[KEY_NOW_COVER_SOURCE] = newCoverSource
                        editPrefs[KEY_NOW_POSITION_MS] = safePosition
                        editPrefs[KEY_NOW_DURATION_MS] = safeDuration
                        editPrefs[KEY_NOW_POSITION_UPDATED_AT] = nowMs
                        editPrefs[KEY_NOW_SOURCE_PACKAGE] = safeSource
                        if (resolvedVideoId != null) {
                            editPrefs[KEY_NOW_VIDEO_ID] = resolvedVideoId
                        } else {
                            editPrefs.remove(KEY_NOW_VIDEO_ID)
                        }
                    }
                    if (newAttemptedKey != null) {
                        editPrefs[KEY_NOW_ITUNES_ATTEMPTED_KEY] = newAttemptedKey
                    } else {
                        editPrefs.remove(KEY_NOW_ITUNES_ATTEMPTED_KEY)
                    }
                    if (consumedLaunch) {
                        editPrefs.remove(KEY_LAUNCHED_KEY)
                        editPrefs.remove(KEY_LAUNCHED_VIDEO_ID)
                        editPrefs.remove(KEY_LAUNCHED_AT)
                    }
                }
            }
            changed
        }

        if (safeTitle != TrackConstants.DEFAULT_TITLE) {
            DeezerRecommendationEngine.onPlaybackObserved(ctx, safeTitle, safeArtist, playing)
        }
        stateChanged
    }

    suspend fun updatePlayingFlag(context: Context, playing: Boolean) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        ioMutex.withLock {
            ctx.dataStore.edit { prefs ->
                prefs[KEY_NOW_PLAYING] = playing
            }
        }
    }

    suspend fun getCurrentTrackKeyAndCoverStatus(context: Context): Triple<String?, Boolean, Long> =
        withContext(Dispatchers.IO) {
            val prefs = appContext(context).dataStore.data.first()
            val key = prefs[KEY_NOW_TRACK_KEY]
            val version = prefs[KEY_NOW_COVER_VERSION] ?: 0L
            Triple(key, version > 0L, version)
        }

    suspend fun getCurrentTitle(context: Context): String =
        appContext(context).dataStore.data.first()[KEY_NOW_TITLE] ?: TrackConstants.DEFAULT_TITLE

    suspend fun recordLaunchedTrack(context: Context, track: TrackSuggestion) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        val normKey = TrackUtils.normalizeTrackKey(track.title, track.artist)
        ioMutex.withLock {
            val cachedFile = artCacheFile(ctx, track.videoId)
            if (cachedFile.exists()) {
                touchFile(cachedFile)
            }
            ctx.dataStore.edit { prefs ->
                prefs[KEY_LAUNCHED_KEY] = normKey
                prefs[KEY_LAUNCHED_VIDEO_ID] = track.videoId
                prefs[KEY_LAUNCHED_AT] = System.currentTimeMillis()
            }
        }
    }

    suspend fun replaceSlotWithNewTrack(
        context: Context,
        slotIndex: Int,
        launchedVideoId: String
    ): Pair<String, Boolean>? = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        ioMutex.withLock {
            val prefs = ctx.dataStore.data.first()
            val activeStyle = prefs[KEY_ACTIVE_STYLE] ?: TrackConstants.DEFAULT_STYLE
            val disliked = prefs[KEY_DISLIKED_KEYS] ?: emptySet()
            val liked = prefs[KEY_LIKED_KEYS] ?: emptySet()

            val currentSlots = parseTracksFromJson(prefs[KEY_CURRENT_SLOTS_JSON])
                .filter { it.style == activeStyle }
                .ifEmpty { loadSavedStyleSlots(ctx, activeStyle) }
                .ifEmpty { TrackConstants.fallbackTracksFor(activeStyle) }
                .take(TrackConstants.SLOTS_COUNT)
                .toMutableList()

            val target = currentSlots.getOrNull(slotIndex) ?: return@withLock null
            if (target.videoId != launchedVideoId) return@withLock null

            val recentIds = prefs[KEY_RECENT_SLOT_IDS]
                ?.split(",")
                ?.filter { it.isNotBlank() }
                ?.toMutableList()
                ?: mutableListOf()
            recentIds.remove(launchedVideoId)
            recentIds.add(launchedVideoId)
            while (recentIds.size > MAX_RECENT_SLOT_IDS) {
                recentIds.removeAt(0)
            }

            val currentIds = currentSlots.map { it.videoId }.toSet()
            val otherIds = currentSlots
                .filterIndexed { idx, _ -> idx != slotIndex }
                .map { it.videoId }
                .toSet()
            val otherArtists = currentSlots
                .filterIndexed { idx, _ -> idx != slotIndex }
                .map { DeezerRecommendationEngine.normalizeSimple(it.artist) }
                .toSet()

            val diskPool = loadPoolFromDisk(ctx, activeStyle)
            val pool = if (diskPool.isNotEmpty()) diskPool else TrackConstants.fallbackTracksFor(activeStyle)

            val allowed = pool.filter { track ->
                val key = TrackUtils.normalizeTrackKey(track.title, track.artist)
                track.videoId !in disliked && key !in disliked && track.videoId !in currentIds
            }

            val freshCandidates = allowed.filterNot { it.videoId in recentIds }
            val online = isOnline(ctx)
            val candidatePool = when {
                freshCandidates.isNotEmpty() -> {
                    if (!online) freshCandidates.filter { artCacheFile(ctx, it.videoId).exists() }.ifEmpty { freshCandidates }
                    else freshCandidates
                }
                allowed.isNotEmpty() -> {
                    if (!online) allowed.filter { artCacheFile(ctx, it.videoId).exists() }.ifEmpty { allowed }
                    else allowed
                }
                else -> emptyList()
            }

            val replacement = candidatePool
                .sortedByDescending { track ->
                    val key = TrackUtils.normalizeTrackKey(track.title, track.artist)
                    track.videoId in liked || key in liked
                }
                .take(16)
                .shuffled()
                .firstOrNull {
                    it.videoId !in otherIds &&
                        it.videoId != launchedVideoId &&
                        DeezerRecommendationEngine.normalizeSimple(it.artist) !in otherArtists
                }
                ?: candidatePool.firstOrNull { it.videoId !in otherIds && it.videoId != launchedVideoId }

            val updatedRecentStr = recentIds.joinToString(",")
            if (replacement == null) {
                ctx.dataStore.edit { it[KEY_RECENT_SLOT_IDS] = updatedRecentStr }
                return@withLock null
            }

            currentSlots[slotIndex] = replacement
            val json = serializeTracksToJson(currentSlots)
            writeTextSafely(styleLastSlotsFile(ctx, activeStyle), json)

            val needsArt = !artCacheFile(ctx, replacement.videoId).exists()
            val needsYtId = online && DeezerRecommendationEngine.needsYoutubeIdPrefetch(ctx, replacement.videoId)
            val needsWork = needsArt || needsYtId
            ctx.dataStore.edit { editPrefs ->
                editPrefs[KEY_CURRENT_SLOTS_JSON] = json
                editPrefs[KEY_SLOTS_VERSION] = System.currentTimeMillis()
                editPrefs[KEY_RECENT_SLOT_IDS] = updatedRecentStr
                if (needsArt) {
                    editPrefs[KEY_IS_REFRESHING] = true
                }
            }
            activeStyle to needsWork
        }
    }

    suspend fun getActiveStyle(context: Context): String =
        appContext(context).dataStore.data.first()[KEY_ACTIVE_STYLE] ?: TrackConstants.DEFAULT_STYLE

    suspend fun exportPlaybackPrefsSnapshot(context: Context): PlaybackPrefsSnapshot =
        withContext(Dispatchers.IO) {
            val prefs = appContext(context).dataStore.data.first()
            PlaybackPrefsSnapshot(
                activeStyle = prefs[KEY_ACTIVE_STYLE] ?: TrackConstants.DEFAULT_STYLE,
                likedKeys = prefs[KEY_LIKED_KEYS]?.toSet().orEmpty(),
                dislikedKeys = prefs[KEY_DISLIKED_KEYS]?.toSet().orEmpty()
            )
        }

    suspend fun importPlaybackPrefsSnapshot(
        context: Context,
        activeStyle: String,
        likedKeys: Set<String>,
        dislikedKeys: Set<String>
    ) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        ioMutex.withLock {
            ctx.dataStore.edit { prefs ->
                prefs[KEY_ACTIVE_STYLE] = activeStyle
                prefs[KEY_LIKED_KEYS] = likedKeys
                prefs[KEY_DISLIKED_KEYS] = dislikedKeys
            }
        }
    }

    suspend fun toggleLikeCurrent(context: Context) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        var feedbackUpdate: Triple<String, String, Pair<TrackFeedback, String?>>? = null
        ioMutex.withLock {
            ctx.dataStore.edit { prefs ->
                val title = prefs[KEY_NOW_TITLE] ?: return@edit
                if (title == TrackConstants.DEFAULT_TITLE) return@edit
                val artist = prefs[KEY_NOW_ARTIST] ?: ""
                val key = prefs[KEY_NOW_TRACK_KEY] ?: TrackUtils.normalizeTrackKey(title, artist)
                val videoId = prefs[KEY_NOW_VIDEO_ID]
                val updatedLiked = prefs[KEY_LIKED_KEYS]?.toMutableSet() ?: mutableSetOf()
                val alreadyLiked = key in updatedLiked || (videoId != null && videoId in updatedLiked)
                if (alreadyLiked) {
                    updatedLiked.remove(key)
                    if (videoId != null) updatedLiked.remove(videoId)
                    feedbackUpdate = Triple(title, artist, TrackFeedback.NONE to videoId)
                } else {
                    updatedLiked.add(key)
                    if (videoId != null) updatedLiked.add(videoId)
                    val updatedDisliked = prefs[KEY_DISLIKED_KEYS]?.toMutableSet()
                    if (updatedDisliked != null) {
                        updatedDisliked.remove(key)
                        if (videoId != null) updatedDisliked.remove(videoId)
                        prefs[KEY_DISLIKED_KEYS] = updatedDisliked
                    }
                    feedbackUpdate = Triple(title, artist, TrackFeedback.LIKED to videoId)
                }
                prefs[KEY_LIKED_KEYS] = updatedLiked
            }
        }
        val update = feedbackUpdate
        if (update != null) {
            val (title, artist, pair) = update
            val (status, videoId) = pair
            if (status == TrackFeedback.LIKED) {
                DeezerRecommendationEngine.recordFeedback(ctx, title, artist, isLike = true, videoId = videoId)
            } else {
                DeezerRecommendationEngine.setTrackFeedback(ctx, "", title, artist, TrackFeedback.NONE, videoId)
            }
        }
    }

    suspend fun requestDislikeCurrent(context: Context) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        ioMutex.withLock {
            ctx.dataStore.edit { prefs ->
                val title = prefs[KEY_NOW_TITLE] ?: return@edit
                if (title == TrackConstants.DEFAULT_TITLE) return@edit
                val artist = prefs[KEY_NOW_ARTIST] ?: ""
                val key = prefs[KEY_NOW_TRACK_KEY] ?: TrackUtils.normalizeTrackKey(title, artist)
                prefs[KEY_PENDING_DISLIKE_KEY] = key
                prefs[KEY_PENDING_DISLIKE_TITLE] = title
                prefs[KEY_PENDING_DISLIKE_ARTIST] = artist
                val videoId = prefs[KEY_NOW_VIDEO_ID]
                if (videoId != null) {
                    prefs[KEY_PENDING_DISLIKE_VIDEO_ID] = videoId
                } else {
                    prefs.remove(KEY_PENDING_DISLIKE_VIDEO_ID)
                }
            }
        }
    }

    suspend fun cancelPendingDislike(context: Context) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        ioMutex.withLock {
            ctx.dataStore.edit { prefs ->
                prefs.remove(KEY_PENDING_DISLIKE_KEY)
                prefs.remove(KEY_PENDING_DISLIKE_TITLE)
                prefs.remove(KEY_PENDING_DISLIKE_ARTIST)
                prefs.remove(KEY_PENDING_DISLIKE_VIDEO_ID)
            }
        }
    }

    suspend fun confirmPendingDislike(context: Context): Boolean = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        var dislikedInfo: Triple<String, String, String?>? = null
        val shouldSkip = ioMutex.withLock {
            var skip = false
            ctx.dataStore.edit { prefs ->
                val pendingKey = prefs[KEY_PENDING_DISLIKE_KEY] ?: return@edit
                val pendingTitle = prefs[KEY_PENDING_DISLIKE_TITLE] ?: prefs[KEY_NOW_TITLE].orEmpty()
                val pendingArtist = prefs[KEY_PENDING_DISLIKE_ARTIST]
                val pendingVideoId = prefs[KEY_PENDING_DISLIKE_VIDEO_ID]
                val currentKey = prefs[KEY_NOW_TRACK_KEY]
                val artist = pendingArtist?.takeIf { it.isNotBlank() }
                    ?: if (currentKey == pendingKey) prefs[KEY_NOW_ARTIST].orEmpty() else ""
                skip = currentKey == pendingKey
                if (pendingTitle.isNotBlank() && artist.isNotBlank()) {
                    dislikedInfo = Triple(pendingTitle, artist, pendingVideoId)
                }

                val disliked = prefs[KEY_DISLIKED_KEYS]?.toMutableSet() ?: mutableSetOf()
                disliked.add(pendingKey)
                if (!pendingVideoId.isNullOrBlank()) disliked.add(pendingVideoId)
                prefs[KEY_DISLIKED_KEYS] = disliked

                val liked = prefs[KEY_LIKED_KEYS]?.toMutableSet()
                if (liked != null) {
                    liked.remove(pendingKey)
                    if (!pendingVideoId.isNullOrBlank()) liked.remove(pendingVideoId)
                    prefs[KEY_LIKED_KEYS] = liked
                }

                prefs.remove(KEY_PENDING_DISLIKE_KEY)
                prefs.remove(KEY_PENDING_DISLIKE_TITLE)
                prefs.remove(KEY_PENDING_DISLIKE_ARTIST)
                prefs.remove(KEY_PENDING_DISLIKE_VIDEO_ID)
            }
            skip
        }
        val info = dislikedInfo
        if (info != null) {
            DeezerRecommendationEngine.recordFeedback(
                context = ctx,
                rawTitle = info.first,
                rawArtist = info.second,
                isLike = false,
                videoId = info.third
            )
        }
        shouldSkip
    }

    suspend fun getFeedbackTracks(context: Context): List<FeedbackTrackItem> =
        DeezerRecommendationEngine.getFeedbackTracks(appContext(context))

    suspend fun updateFeedbackFromApp(
        context: Context,
        item: FeedbackTrackItem,
        newStatus: TrackFeedback
    ): List<FeedbackTrackItem> = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        DeezerRecommendationEngine.setTrackFeedback(
            context = ctx,
            entryKey = item.key,
            title = item.title,
            artist = item.artist,
            status = newStatus,
            videoId = item.videoId
        )
        val normKey = TrackUtils.normalizeTrackKey(item.title, item.artist)
        val dzrId = DeezerRecommendationEngine.syntheticTrackId(item.title, item.artist)
        val baseKeys = buildSet {
            if (normKey.isNotBlank()) add(normKey)
            add(dzrId)
            if (!item.videoId.isNullOrBlank()) add(item.videoId)
        }
        val activeStyle = ioMutex.withLock {
            var style = TrackConstants.DEFAULT_STYLE
            ctx.dataStore.edit { prefs ->
                style = prefs[KEY_ACTIVE_STYLE] ?: TrackConstants.DEFAULT_STYLE
                val currentKey = prefs[KEY_NOW_TRACK_KEY]
                val currentVideoId = prefs[KEY_NOW_VIDEO_ID]
                val allKeys = if (currentKey == normKey && !currentVideoId.isNullOrBlank()) {
                    baseKeys + currentVideoId
                } else {
                    baseKeys
                }
                val liked = prefs[KEY_LIKED_KEYS]?.toMutableSet() ?: mutableSetOf()
                val disliked = prefs[KEY_DISLIKED_KEYS]?.toMutableSet() ?: mutableSetOf()
                when (newStatus) {
                    TrackFeedback.LIKED -> {
                        liked.addAll(allKeys)
                        disliked.removeAll(allKeys)
                    }
                    TrackFeedback.DISLIKED -> {
                        disliked.addAll(allKeys)
                        liked.removeAll(allKeys)
                    }
                    TrackFeedback.NONE -> {
                        liked.removeAll(allKeys)
                        disliked.removeAll(allKeys)
                    }
                }
                prefs[KEY_LIKED_KEYS] = liked
                prefs[KEY_DISLIKED_KEYS] = disliked
            }
            style
        }
        if (newStatus == TrackFeedback.DISLIKED) {
            SuggestionsWorker.enqueue(ctx, style = activeStyle, forceNetwork = false)
        }
        DeezerRecommendationEngine.getFeedbackTracks(ctx)
    }

    suspend fun switchStyleLocally(context: Context, newStyle: String): Boolean =
        withContext(Dispatchers.IO) {
            val ctx = appContext(context)
            ioMutex.withLock {
                val prefs = ctx.dataStore.data.first()
                val disliked = prefs[KEY_DISLIKED_KEYS] ?: emptySet()
                val liked = prefs[KEY_LIKED_KEYS] ?: emptySet()
                val recentIds = prefs[KEY_RECENT_SLOT_IDS]
                    ?.split(",")
                    ?.filter { it.isNotBlank() }
                    ?.toSet()
                    ?: emptySet()

                val cachedSlots = loadSavedStyleSlots(ctx, newStyle).filter {
                    it.videoId !in disliked && TrackUtils.normalizeTrackKey(it.title, it.artist) !in disliked
                }
                val pool = loadPoolFromDisk(ctx, newStyle)
                val poolFile = stylePoolCacheFile(ctx, newStyle)
                val hasLegacyRssPool = pool.isNotEmpty() &&
                    pool.none { DeezerRecommendationEngine.isExternalRecId(it.videoId) }
                val poolExpired = !poolFile.exists() ||
                    hasLegacyRssPool ||
                    (System.currentTimeMillis() - poolFile.lastModified() > POOL_MAX_AGE_MS)

                val queueSets = loadCachedSetsFromDisk(ctx, newStyle)
                    .map { set -> filterValidSet(set, disliked) }
                    .filter { it.size == TrackConstants.SLOTS_COUNT }

                var remainingQueue = queueSets
                val immediateBase = when {
                    cachedSlots.size == TrackConstants.SLOTS_COUNT && !hasLegacyRssPool -> cachedSlots
                    remainingQueue.isNotEmpty() -> {
                        val popped = remainingQueue.first()
                        remainingQueue = remainingQueue.drop(1)
                        saveCachedSetsToDisk(ctx, newStyle, remainingQueue)
                        popped
                    }
                    pool.isNotEmpty() -> DeezerRecommendationEngine.selectDiverseSuggestions(
                        pool, liked, disliked, recentIds
                    ).ifEmpty { TrackConstants.fallbackTracksFor(newStyle) }
                    else -> TrackConstants.fallbackTracksFor(newStyle)
                }

                val immediateSlots = ensureBackupInspirationIncluded(
                    ctx = ctx,
                    style = newStyle,
                    selected = immediateBase,
                    disliked = disliked,
                    excludeVideoIds = recentIds
                )

                val missingArt = immediateSlots.any { !artCacheFile(ctx, it.videoId).exists() }
                val missingYtId = isOnline(ctx) && immediateSlots.any {
                    DeezerRecommendationEngine.needsYoutubeIdPrefetch(ctx, it.videoId)
                }
                val needsRefill = remainingQueue.size < TARGET_CACHED_SETS
                val needsWork = pool.isEmpty() || poolExpired || missingArt || missingYtId || needsRefill

                val json = serializeTracksToJson(immediateSlots)
                writeTextSafely(styleLastSlotsFile(ctx, newStyle), json)

                ctx.dataStore.edit { editPrefs ->
                    editPrefs[KEY_ACTIVE_STYLE] = newStyle
                    editPrefs[KEY_CURRENT_SLOTS_JSON] = json
                    editPrefs[KEY_SLOTS_VERSION] = System.currentTimeMillis()
                    editPrefs[KEY_IS_REFRESHING] = pool.isEmpty() || poolExpired || missingArt
                    editPrefs.remove(KEY_RADIO_SEED_LABEL)
                }
                needsWork
            }
        }

    /**
     * Consomme instantanément le prochain set de 4 recommandations prêt dans le cache disque
     * (pochettes + IDs déjà préchargés) pour un rafraîchissement sans attente.
     * Retourne `true` si un set prêt a été affiché immédiatement, sinon `false`.
     */
    suspend fun consumeNextCachedSet(context: Context, style: String): Boolean =
        withContext(Dispatchers.IO) {
            val ctx = appContext(context)
            ioMutex.withLock {
                val prefs = ctx.dataStore.data.first()
                val disliked = prefs[KEY_DISLIKED_KEYS] ?: emptySet()
                val recentIds = prefs[KEY_RECENT_SLOT_IDS]
                    ?.split(",")
                    ?.filter { it.isNotBlank() }
                    ?.toMutableList()
                    ?: mutableListOf()

                val rawQueue = loadCachedSetsFromDisk(ctx, style)
                val validQueue = rawQueue
                    .map { set -> filterValidSet(set, disliked) }
                    .filter { it.size == TrackConstants.SLOTS_COUNT }

                if (validQueue.isEmpty()) {
                    if (rawQueue.isNotEmpty()) saveCachedSetsToDisk(ctx, style, emptyList())
                    return@withLock false
                }

                val nextSet = validQueue.first()
                val remaining = validQueue.drop(1)
                saveCachedSetsToDisk(ctx, style, remaining)

                nextSet.forEach { t ->
                    recentIds.remove(t.videoId)
                    recentIds.add(t.videoId)
                }
                while (recentIds.size > MAX_RECENT_SLOT_IDS) {
                    recentIds.removeAt(0)
                }

                val json = serializeTracksToJson(nextSet)
                writeTextSafely(styleLastSlotsFile(ctx, style), json)
                ctx.dataStore.edit { editPrefs ->
                    editPrefs[KEY_ACTIVE_STYLE] = style
                    editPrefs[KEY_CURRENT_SLOTS_JSON] = json
                    editPrefs[KEY_SLOTS_VERSION] = System.currentTimeMillis()
                    editPrefs[KEY_RECENT_SLOT_IDS] = recentIds.joinToString(",")
                    editPrefs[KEY_IS_REFRESHING] = false
                    editPrefs.remove(KEY_RADIO_SEED_LABEL)
                }
                true
            }
        }

    /** Vide la file des 5 sets préchargés pour [style] (ex. après modification des Inspirations). */
    suspend fun clearCachedSetsForStyle(context: Context, style: String) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        ioMutex.withLock {
            runCatching { styleCachedSetsFile(ctx, style).delete() }
            runCatching { stylePoolCacheFile(ctx, style).delete() }
        }
    }

    /** Vide la file des sets préchargés de tous les genres (ex. synchronisation globale forcée). */
    suspend fun clearAllCachedSets(context: Context) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        ioMutex.withLock {
            ctx.cacheDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("sets_v1_") || file.name.startsWith("pool_v3_")) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    /**
     * Remplit en arrière-plan le cache disque de [style] jusqu'à disposer de [targetSets] sets
     * prêts (4 titres + 1 Inspiration de secours + pochettes + IDs YouTube préchargés).
     * Si les slots actuellement affichés sont encore vides ou issus du catalogue de secours,
     * met aussi à jour immédiatement l'affichage dès le premier set construit.
     */
    suspend fun ensureCachedSetsForStyle(
        context: Context,
        style: String,
        targetSets: Int = TARGET_CACHED_SETS,
        forceRefreshPool: Boolean = false,
        isCancelled: () -> Boolean = { false },
        onActiveSlotsUpdated: suspend () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        if (!isOnline(ctx) || isCancelled()) return@withContext

        val initialPrefs = ctx.dataStore.data.first()
        val disliked = initialPrefs[KEY_DISLIKED_KEYS] ?: emptySet()
        val liked = initialPrefs[KEY_LIKED_KEYS] ?: emptySet()
        val recentIds = initialPrefs[KEY_RECENT_SLOT_IDS]
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?.toSet()
            ?: emptySet()

        val poolFile = stylePoolCacheFile(ctx, style)
        var pool = loadPoolFromDisk(ctx, style)
        val hasLegacyRssPool = pool.isNotEmpty() &&
            pool.none { DeezerRecommendationEngine.isExternalRecId(it.videoId) }
        val poolExpired = !poolFile.exists() ||
            hasLegacyRssPool ||
            (System.currentTimeMillis() - poolFile.lastModified() > POOL_MAX_AGE_MS)

        if (forceRefreshPool || pool.isEmpty() || poolExpired) {
            val fetchedDeezer = DeezerRecommendationEngine.buildPoolForStyle(ctx, style, isCancelled)
            val fetched = if (fetchedDeezer.isNotEmpty()) {
                fetchedDeezer
            } else {
                val playlistId = TrackConstants.optionalPlaylistIdFor(style)
                val xml = if (playlistId != null) {
                    httpGetString("https://www.youtube.com/feeds/videos.xml?playlist_id=$playlistId")
                } else {
                    null
                }
                if (!xml.isNullOrBlank()) parseRssXml(xml, style) else emptyList()
            }
            if (fetched.isNotEmpty()) {
                pool = fetched
                ioMutex.withLock {
                    writeTextSafely(poolFile, serializeTracksToJson(fetched))
                }
            }
        }

        if (pool.isEmpty() || isCancelled()) return@withContext

        // Si le genre ne possède pas encore de vrais slots externes (ex. première installation),
        // on pousse tout de suite un premier set complet pour éviter d'attendre tous les genres.
        val fallbackIds = TrackConstants.fallbackTracksFor(style).map { it.videoId }.toSet()
        val currentSavedSlots = loadSavedStyleSlots(ctx, style)
        val needsImmediateSlots = currentSavedSlots.size < TrackConstants.SLOTS_COUNT ||
            currentSavedSlots.none { DeezerRecommendationEngine.isExternalRecId(it.videoId) } ||
            currentSavedSlots.all { it.videoId in fallbackIds }

        val queue = ioMutex.withLock {
            loadCachedSetsFromDisk(ctx, style)
                .map { set -> filterValidSet(set, disliked) }
                .filter { it.size == TrackConstants.SLOTS_COUNT }
                .toMutableList()
        }

        val usedInQueue = mutableSetOf<String>()
        usedInQueue.addAll(recentIds)
        currentSavedSlots.forEach { usedInQueue.add(it.videoId) }
        queue.flatten().forEach { usedInQueue.add(it.videoId) }

        if (needsImmediateSlots && !isCancelled()) {
            val firstSelected = ensureBackupInspirationIncluded(
                ctx = ctx,
                style = style,
                selected = DeezerRecommendationEngine.selectDiverseSuggestions(
                    pool = pool,
                    likedKeys = liked,
                    dislikedKeys = disliked,
                    excludeVideoIds = usedInQueue
                ).ifEmpty {
                    DeezerRecommendationEngine.selectDiverseSuggestions(pool, liked, disliked)
                },
                disliked = disliked,
                excludeVideoIds = usedInQueue
            )
            if (firstSelected.isNotEmpty()) {
                prefetchSetAssets(ctx, firstSelected, isCancelled)
                if (!isCancelled()) {
                    var updatedActive = false
                    ioMutex.withLock {
                        val json = serializeTracksToJson(firstSelected)
                        writeTextSafely(styleLastSlotsFile(ctx, style), json)
                        val active = ctx.dataStore.data.first()[KEY_ACTIVE_STYLE] ?: TrackConstants.DEFAULT_STYLE
                        if (active == style) {
                            ctx.dataStore.edit { editPrefs ->
                                editPrefs[KEY_CURRENT_SLOTS_JSON] = json
                                editPrefs[KEY_SLOTS_VERSION] = System.currentTimeMillis()
                                editPrefs[KEY_IS_REFRESHING] = false
                                editPrefs.remove(KEY_RADIO_SEED_LABEL)
                            }
                            updatedActive = true
                        }
                    }
                    firstSelected.forEach { usedInQueue.add(it.videoId) }
                    if (updatedActive) onActiveSlotsUpdated()
                }
            }
        }

        while (queue.size < targetSets && !isCancelled()) {
            val candidateBase = DeezerRecommendationEngine.selectDiverseSuggestions(
                pool = pool,
                likedKeys = liked,
                dislikedKeys = disliked,
                excludeVideoIds = usedInQueue
            ).ifEmpty {
                DeezerRecommendationEngine.selectDiverseSuggestions(
                    pool = pool,
                    likedKeys = liked,
                    dislikedKeys = disliked,
                    excludeVideoIds = queue.lastOrNull()?.map { it.videoId }?.toSet().orEmpty()
                )
            }
            if (candidateBase.isEmpty()) break

            val readySet = ensureBackupInspirationIncluded(
                ctx = ctx,
                style = style,
                selected = candidateBase,
                disliked = disliked,
                excludeVideoIds = usedInQueue
            )
            if (readySet.size < TrackConstants.SLOTS_COUNT) break

            prefetchSetAssets(ctx, readySet, isCancelled)
            if (isCancelled()) break

            queue.add(readySet)
            readySet.forEach { usedInQueue.add(it.videoId) }

            ioMutex.withLock {
                saveCachedSetsToDisk(ctx, style, queue)
            }
        }
    }

    /** Précharge les 5 sets de recommandations pour tous les genres actifs (genre affiché en priorité). */
    suspend fun preloadAllEnabledStyles(
        context: Context,
        forceRefreshPool: Boolean = false,
        isCancelled: () -> Boolean = { false },
        onActiveSlotsUpdated: suspend () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        if (!isOnline(ctx) || isCancelled()) return@withContext
        val active = getActiveStyle(ctx)
        val enabledIds = WidgetConfigStore.get(ctx).enabledStyles().map { it.id }
        val ordered = buildList {
            if (active in enabledIds) add(active)
            enabledIds.forEach { id -> if (id != active) add(id) }
        }
        for (styleId in ordered) {
            if (isCancelled()) return@withContext
            ensureCachedSetsForStyle(
                context = ctx,
                style = styleId,
                targetSets = TARGET_CACHED_SETS,
                forceRefreshPool = forceRefreshPool,
                isCancelled = isCancelled,
                onActiveSlotsUpdated = onActiveSlotsUpdated
            )
        }
    }

    private suspend fun prefetchSetAssets(
        ctx: Context,
        tracks: List<TrackSuggestion>,
        isCancelled: () -> Boolean
    ) {
        coroutineScope {
            tracks.map { track ->
                async(Dispatchers.IO) {
                    if (!isCancelled()) {
                        fetchAndCacheSquareAlbumArt(ctx, track)
                    }
                    if (!isCancelled() &&
                        DeezerRecommendationEngine.needsYoutubeIdPrefetch(ctx, track.videoId)
                    ) {
                        DeezerRecommendationEngine.resolveYoutubeVideoId(ctx, track)
                    }
                }
            }.awaitAll()
        }
    }

    private fun filterValidSet(set: List<TrackSuggestion>, disliked: Set<String>): List<TrackSuggestion> =
        set.filter { it.videoId !in disliked && TrackUtils.normalizeTrackKey(it.title, it.artist) !in disliked }

    suspend fun setRefreshing(context: Context, style: String, refreshing: Boolean) =
        withContext(Dispatchers.IO) {
            val ctx = appContext(context)
            ioMutex.withLock {
                val prefs = ctx.dataStore.data.first()
                if (prefs[KEY_ACTIVE_STYLE] == style || !refreshing) {
                    ctx.dataStore.edit { it[KEY_IS_REFRESHING] = refreshing }
                }
            }
        }

    suspend fun getSlotTrack(context: Context, index: Int): TrackSuggestion? =
        withContext(Dispatchers.IO) {
            val ctx = appContext(context)
            val prefs = ctx.dataStore.data.first()
            val activeStyle = prefs[KEY_ACTIVE_STYLE] ?: TrackConstants.DEFAULT_STYLE
            val slots = parseTracksFromJson(prefs[KEY_CURRENT_SLOTS_JSON])
                .filter { it.style == activeStyle }
                .ifEmpty { loadSavedStyleSlots(ctx, activeStyle) }
                .ifEmpty { TrackConstants.fallbackTracksFor(activeStyle) }
            slots.getOrNull(index)
        }

    /**
     * Charge en lecture seule les suggestions d'un [style] avec leurs pochettes en cache,
     * sans modifier le style actif du widget. Utilisé par le prototype Android Auto.
     */
    suspend fun loadStyleSuggestionsWithArt(
        context: Context,
        style: String,
        maxExtraCached: Int = 4
    ): List<Pair<TrackSuggestion, Bitmap?>> = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        val prefs = ctx.dataStore.data.first()
        val disliked = prefs[KEY_DISLIKED_KEYS] ?: emptySet()
        val activeStyle = prefs[KEY_ACTIVE_STYLE] ?: TrackConstants.DEFAULT_STYLE
        val activeSlots = if (activeStyle == style) {
            parseTracksFromJson(prefs[KEY_CURRENT_SLOTS_JSON]).filter { it.style == style }
        } else {
            emptyList()
        }
        val queuedSets = loadCachedSetsFromDisk(ctx, style)
        val baseTracks = activeSlots
            .ifEmpty { loadSavedStyleSlots(ctx, style) }
            .ifEmpty { queuedSets.firstOrNull().orEmpty() }
            .ifEmpty { TrackConstants.fallbackTracksFor(style) }
            .filter { it.videoId !in disliked && TrackUtils.normalizeTrackKey(it.title, it.artist) !in disliked }
            .take(TrackConstants.SLOTS_COUNT)

        val seenIds = baseTracks.map { it.videoId }.toMutableSet()
        val extras = if (maxExtraCached > 0) {
            queuedSets.asSequence()
                .flatten()
                .filter {
                    it.videoId !in seenIds &&
                        it.videoId !in disliked &&
                        TrackUtils.normalizeTrackKey(it.title, it.artist) !in disliked
                }
                .onEach { seenIds.add(it.videoId) }
                .take(maxExtraCached)
                .toList()
        } else {
            emptyList()
        }

        (baseTracks + extras).map { track ->
            track to loadCachedCover(ctx, track.videoId)
        }
    }

    /** Retrouve un morceau par [videoId] dans les slots, les 5 sets préchargés ou le pool d'un [style]. */
    suspend fun findTrackAcrossStyle(
        context: Context,
        style: String,
        videoId: String
    ): TrackSuggestion? = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        val prefs = ctx.dataStore.data.first()
        val candidates = buildList {
            addAll(parseTracksFromJson(prefs[KEY_CURRENT_SLOTS_JSON]))
            addAll(loadSavedStyleSlots(ctx, style))
            loadCachedSetsFromDisk(ctx, style).forEach { addAll(it) }
            addAll(loadPoolFromDisk(ctx, style))
            addAll(TrackConstants.fallbackTracksFor(style))
        }
        candidates.firstOrNull { it.videoId == videoId }
    }

    suspend fun refreshSuggestionsAndCovers(
        context: Context,
        style: String,
        forceNetwork: Boolean,
        isCancelled: () -> Boolean
    ) = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        val initialPrefs = ctx.dataStore.data.first()
        val disliked = initialPrefs[KEY_DISLIKED_KEYS] ?: emptySet()
        val liked = initialPrefs[KEY_LIKED_KEYS] ?: emptySet()
        val recentIds = initialPrefs[KEY_RECENT_SLOT_IDS]
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?.toMutableList()
            ?: mutableListOf()
        val currentlyShownIds = parseTracksFromJson(initialPrefs[KEY_CURRENT_SLOTS_JSON])
            .filter { it.style == style }
            .map { it.videoId }
            .toSet()

        val poolFile = stylePoolCacheFile(ctx, style)
        val existingPool = loadPoolFromDisk(ctx, style)
        val hasLegacyRssPool = existingPool.isNotEmpty() &&
            existingPool.none { DeezerRecommendationEngine.isExternalRecId(it.videoId) }
        val poolExpired = !poolFile.exists() ||
            hasLegacyRssPool ||
            (System.currentTimeMillis() - poolFile.lastModified() > POOL_MAX_AGE_MS)

        var pool = existingPool
        val online = isOnline(ctx)
        if ((forceNetwork || existingPool.isEmpty() || poolExpired) && online) {
            val fetchedDeezer = DeezerRecommendationEngine.buildPoolForStyle(ctx, style, isCancelled)
            val fetched = if (fetchedDeezer.isNotEmpty()) {
                fetchedDeezer
            } else {
                val playlistId = TrackConstants.optionalPlaylistIdFor(style)
                val xml = if (playlistId != null) {
                    httpGetString("https://www.youtube.com/feeds/videos.xml?playlist_id=$playlistId")
                } else {
                    null
                }
                if (!xml.isNullOrBlank()) parseRssXml(xml, style) else emptyList()
            }

            if (fetched.isNotEmpty()) {
                pool = fetched
                ioMutex.withLock {
                    writeTextSafely(poolFile, serializeTracksToJson(fetched))
                }
            }
        }

        if (isCancelled()) return@withContext

        val sourcePool = if (pool.isNotEmpty()) pool else TrackConstants.fallbackTracksFor(style)
        val excludeSet = if (forceNetwork || hasLegacyRssPool) {
            (recentIds + currentlyShownIds).toSet()
        } else {
            emptySet()
        }

        val baseSelected = if (forceNetwork || hasLegacyRssPool || currentlyShownIds.size < TrackConstants.SLOTS_COUNT) {
            DeezerRecommendationEngine.selectDiverseSuggestions(
                pool = sourcePool,
                likedKeys = liked,
                dislikedKeys = disliked,
                excludeVideoIds = excludeSet
            ).ifEmpty {
                DeezerRecommendationEngine.selectDiverseSuggestions(
                    pool = sourcePool,
                    likedKeys = liked,
                    dislikedKeys = disliked,
                    excludeVideoIds = currentlyShownIds
                )
            }.ifEmpty {
                TrackConstants.fallbackTracksFor(style)
            }
        } else {
            val currentTracks = parseTracksFromJson(initialPrefs[KEY_CURRENT_SLOTS_JSON])
                .filter { it.style == style }
                .filter { it.videoId !in disliked && TrackUtils.normalizeTrackKey(it.title, it.artist) !in disliked }
            if (currentTracks.size == TrackConstants.SLOTS_COUNT) {
                currentTracks
            } else {
                DeezerRecommendationEngine.selectDiverseSuggestions(sourcePool, liked, disliked, excludeSet)
                    .ifEmpty { TrackConstants.fallbackTracksFor(style) }
            }
        }
        val selected = ensureBackupInspirationIncluded(
            ctx = ctx,
            style = style,
            selected = baseSelected,
            disliked = disliked,
            excludeVideoIds = excludeSet
        )

        coroutineScope {
            selected.map { track ->
                async(Dispatchers.IO) {
                    if (!isCancelled()) {
                        fetchAndCacheSquareAlbumArt(ctx, track)
                    }
                    if (!isCancelled() &&
                        online &&
                        DeezerRecommendationEngine.needsYoutubeIdPrefetch(ctx, track.videoId)
                    ) {
                        DeezerRecommendationEngine.resolveYoutubeVideoId(ctx, track)
                    }
                }
            }.awaitAll()
        }

        if (isCancelled()) return@withContext

        ioMutex.withLock {
            val latestStyle = ctx.dataStore.data.first()[KEY_ACTIVE_STYLE] ?: TrackConstants.DEFAULT_STYLE
            if (latestStyle != style) return@withLock

            selected.forEach { t ->
                recentIds.remove(t.videoId)
                recentIds.add(t.videoId)
            }
            while (recentIds.size > MAX_RECENT_SLOT_IDS) {
                recentIds.removeAt(0)
            }

            val json = serializeTracksToJson(selected)
            writeTextSafely(styleLastSlotsFile(ctx, style), json)
            ctx.dataStore.edit { editPrefs ->
                editPrefs[KEY_CURRENT_SLOTS_JSON] = json
                editPrefs[KEY_SLOTS_VERSION] = System.currentTimeMillis()
                editPrefs[KEY_RECENT_SLOT_IDS] = recentIds.joinToString(",")
                editPrefs[KEY_IS_REFRESHING] = false
                editPrefs.remove(KEY_RADIO_SEED_LABEL)
            }
        }
    }

    /**
     * Garantit qu'au moins 1 Inspiration du genre [style] figure parmi les 4 pochettes
     * (en dernier slot si absente) afin d'avoir toujours un titre sûr à lancer.
     */
    private suspend fun ensureBackupInspirationIncluded(
        ctx: Context,
        style: String,
        selected: List<TrackSuggestion>,
        disliked: Set<String>,
        excludeVideoIds: Set<String>
    ): List<TrackSuggestion> {
        val candidates = DeezerRecommendationEngine.getBackupInspirationsForStyle(ctx, style, disliked)
        if (candidates.isEmpty()) return selected

        val candidateKeys = candidates.map { TrackUtils.normalizeTrackKey(it.title, it.artist) }.toSet()
        val candidateIds = candidates.map { it.videoId }.toSet()
        val alreadyHasOne = selected.any { track ->
            track.videoId in candidateIds ||
                TrackUtils.normalizeTrackKey(track.title, track.artist) in candidateKeys
        }
        if (alreadyHasOne) return selected

        val fresh = candidates.filter { it.videoId !in excludeVideoIds }
        val pool = if (fresh.isNotEmpty()) fresh else candidates
        val backup = pool.random()

        return if (selected.size >= TrackConstants.SLOTS_COUNT) {
            selected.take(TrackConstants.SLOTS_COUNT - 1) + backup
        } else {
            selected + backup
        }
    }

    suspend fun refreshSimilarRadio(
        context: Context,
        style: String,
        seedTitle: String,
        seedArtist: String,
        isCancelled: () -> Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val ctx = appContext(context)
        if (!isOnline(ctx)) return@withContext false
        val initialPrefs = ctx.dataStore.data.first()
        val disliked = initialPrefs[KEY_DISLIKED_KEYS] ?: emptySet()
        val liked = initialPrefs[KEY_LIKED_KEYS] ?: emptySet()

        val radioPool = DeezerRecommendationEngine.buildSimilarPool(
            context = ctx,
            seedTitle = seedTitle,
            seedArtist = seedArtist,
            styleTag = style,
            isCancelled = isCancelled
        )
        if (radioPool.isEmpty() || isCancelled()) return@withContext false

        val selected = DeezerRecommendationEngine.selectDiverseSuggestions(
            pool = radioPool,
            likedKeys = liked,
            dislikedKeys = disliked,
            excludeVideoIds = emptySet()
        ).ifEmpty { radioPool.take(TrackConstants.SLOTS_COUNT) }

        coroutineScope {
            selected.map { track ->
                async(Dispatchers.IO) {
                    if (!isCancelled()) fetchAndCacheSquareAlbumArt(ctx, track)
                    if (!isCancelled() && DeezerRecommendationEngine.needsYoutubeIdPrefetch(ctx, track.videoId)) {
                        DeezerRecommendationEngine.resolveYoutubeVideoId(ctx, track)
                    }
                }
            }.awaitAll()
        }
        if (isCancelled()) return@withContext false

        val shortLabel = seedArtist
            .takeIf { it.isNotBlank() && it != TrackConstants.DEFAULT_ARTIST && it != TrackConstants.UNKNOWN_ARTIST }
            ?: seedTitle.take(18)

        ioMutex.withLock {
            val json = serializeTracksToJson(selected)
            writeTextSafely(styleLastSlotsFile(ctx, style), json)
            ctx.dataStore.edit { editPrefs ->
                editPrefs[KEY_CURRENT_SLOTS_JSON] = json
                editPrefs[KEY_SLOTS_VERSION] = System.currentTimeMillis()
                editPrefs[KEY_RADIO_SEED_LABEL] = shortLabel
                editPrefs[KEY_IS_REFRESHING] = false
            }
        }
        true
    }

    suspend fun downloadBitmapFromUrl(urlString: String): Bitmap? = withContext(Dispatchers.IO) {
        downloadAndDecodeSquareBitmap(urlString)
    }

    private suspend fun fetchAndCacheSquareAlbumArt(context: Context, track: TrackSuggestion): Bitmap? =
        withContext(Dispatchers.IO) {
            loadCachedCover(context, track.videoId)?.let { return@withContext it }
            if (!isOnline(context)) return@withContext null

            val cacheFile = artCacheFile(context, track.videoId)
            val query = TrackUtils.cleanTrackQuery(track.title, track.artist)

            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val jsonStr = httpGetString("https://itunes.apple.com/search?term=$encoded&entity=song&limit=1")
                if (!jsonStr.isNullOrBlank()) {
                    val results = JSONObject(jsonStr).optJSONArray("results")
                    if (results != null && results.length() > 0) {
                        val artUrl = results.optJSONObject(0)
                            ?.optString("artworkUrl100")
                            ?.replace("100x100bb", "300x300bb")
                        if (!artUrl.isNullOrBlank()) {
                            val bmp = downloadAndDecodeSquareBitmap(artUrl)
                            if (bmp != null) {
                                saveAndIndexCover(context, cacheFile, track.videoId, bmp)
                                return@withContext bmp
                            }
                        }
                    }
                }
            } catch (_: Exception) { }

            try {
                val encoded = URLEncoder.encode("${track.artist} ${track.title}".trim(), "UTF-8")
                val jsonStr = httpGetString("https://api.deezer.com/search?q=$encoded&limit=1")
                if (!jsonStr.isNullOrBlank()) {
                    val data = JSONObject(jsonStr).optJSONArray("data")
                    if (data != null && data.length() > 0) {
                        val artUrl = data.optJSONObject(0)
                            ?.optJSONObject("album")
                            ?.optString("cover_medium")
                        if (!artUrl.isNullOrBlank()) {
                            val bmp = downloadAndDecodeSquareBitmap(artUrl)
                            if (bmp != null) {
                                saveAndIndexCover(context, cacheFile, track.videoId, bmp)
                                return@withContext bmp
                            }
                        }
                    }
                }
            } catch (_: Exception) { }

            if (DeezerRecommendationEngine.isExternalRecId(track.videoId)) return@withContext null

            val fallbackBmp = downloadAndDecodeSquareBitmap(track.fallbackThumb) ?: return@withContext null
            saveAndIndexCover(context, cacheFile, track.videoId, fallbackBmp)
            fallbackBmp
        }

    private suspend fun saveAndIndexCover(context: Context, file: File, videoId: String, bmp: Bitmap) {
        ioMutex.withLock {
            if (saveBitmapAtomically(file, bmp)) {
                coverMemoryCache.put("${videoId}@${file.lastModified()}", bmp)
                pruneArtCache(context)
            }
        }
    }

    private fun loadCurrentCover(context: Context, coverVersion: Long): Bitmap? {
        val cacheKey = "__current__@$coverVersion"
        coverMemoryCache.get(cacheKey)?.let { if (!it.isRecycled) return it }
        val file = currentCoverFile(context)
        if (!file.exists()) return null
        return decodeSquareBitmapFromFile(file)?.also {
            coverMemoryCache.put(cacheKey, it)
        }
    }

    private fun loadCachedCover(context: Context, videoId: String): Bitmap? {
        val file = artCacheFile(context, videoId)
        if (!file.exists()) return null
        val cacheKey = "${videoId}@${file.lastModified()}"
        coverMemoryCache.get(cacheKey)?.let { if (!it.isRecycled) return it }
        return decodeSquareBitmapFromFile(file)?.also {
            touchFile(file)
            coverMemoryCache.put("${videoId}@${file.lastModified()}", it)
        }
    }

    private fun decodeSquareBitmapFromFile(file: File): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, TrackConstants.COVER_SIZE_PX)
            }
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            val square = cropAndScaleToSquare(raw, TrackConstants.COVER_SIZE_PX)
            if (square !== raw && !raw.isRecycled) raw.recycle()
            square
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadAndDecodeSquareBitmap(urlString: String): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            conn = SecurityUtils.openSafeHttpsConnection(
                urlString = urlString,
                timeoutMs = 3500,
                headers = mapOf("User-Agent" to "CTRL_MUSIC/2.1 (Android)")
            ) ?: return null
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val bytes = conn.inputStream.use { SecurityUtils.readBytesWithLimit(it, MAX_DOWNLOAD_BYTES) } ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, TrackConstants.COVER_SIZE_PX)
            }
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            val square = cropAndScaleToSquare(raw, TrackConstants.COVER_SIZE_PX)
            if (square !== raw && !raw.isRecycled) raw.recycle()
            square
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqSize: Int): Int {
        var inSampleSize = 1
        val minSide = minOf(width, height)
        if (minSide > reqSize) {
            val half = minSide / 2
            while ((half / inSampleSize) >= reqSize) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    fun cropAndScaleToSquare(source: Bitmap, targetSizePx: Int = TrackConstants.COVER_SIZE_PX): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source
        val side = minOf(w, h)
        val x = (w - side) / 2
        val y = (h - side) / 2
        val cropped = if (w == h) source else Bitmap.createBitmap(source, x, y, side, side)
        val scaled = if (cropped.width == targetSizePx && cropped.height == targetSizePx) {
            cropped
        } else {
            Bitmap.createScaledBitmap(cropped, targetSizePx, targetSizePx, true)
        }
        if (cropped !== source && cropped !== scaled && !cropped.isRecycled) {
            cropped.recycle()
        }
        return scaled
    }

    private fun extractAmbientColor(bitmap: Bitmap): Int {
        return try {
            val palette = Palette.from(bitmap).generate()
            val baseColor = listOfNotNull(
                palette.vibrantSwatch,
                palette.darkVibrantSwatch,
                palette.dominantSwatch,
                palette.mutedSwatch,
                palette.lightVibrantSwatch,
                palette.darkMutedSwatch
            ).firstOrNull()?.rgb ?: TrackConstants.DEFAULT_AMBIENT_COLOR

            val hsv = FloatArray(3)
            Color.colorToHSV(baseColor, hsv)

            if (hsv[1] < 0.15f) {
                Color.rgb(31, 31, 31)
            } else {
                val hue = hsv[0]
                hsv[1] = (hsv[1] * 1.15f).coerceIn(0.32f, 0.72f)
                hsv[2] = when (hue) {
                    in 40f..165f -> 0.25f
                    in 165f..210f -> 0.30f
                    else -> 0.34f
                }
                Color.HSVToColor(hsv)
            }
        } catch (_: Exception) {
            TrackConstants.DEFAULT_AMBIENT_COLOR
        }
    }

    private fun deriveBorderColor(ambientColor: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(ambientColor, hsv)
        hsv[2] = (hsv[2] + 0.13f).coerceAtMost(0.50f)
        hsv[1] = (hsv[1] * 0.85f).coerceIn(0f, 0.70f)
        return Color.HSVToColor(hsv)
    }

    private fun derivePillColor(ambientColor: Int): Int {
        val r = (Color.red(ambientColor) * 0.42f).toInt().coerceIn(10, 42)
        val g = (Color.green(ambientColor) * 0.42f).toInt().coerceIn(10, 42)
        val b = (Color.blue(ambientColor) * 0.42f).toInt().coerceIn(10, 42)
        return Color.rgb(r, g, b)
    }

    private fun isOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }

    private fun httpGetString(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = SecurityUtils.openSafeHttpsConnection(
                urlString = urlString,
                timeoutMs = 4000,
                headers = mapOf("User-Agent" to "CTRL_MUSIC/2.1 (Android)")
            ) ?: return null
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.use { SecurityUtils.readBytesWithLimit(it, MAX_HTTP_BYTES)?.toString(Charsets.UTF_8) }
            } else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseRssXml(xml: String, style: String): List<TrackSuggestion> {
        val list = mutableListOf<TrackSuggestion>()
        try {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xml))

            var eventType = parser.eventType
            var insideEntry = false
            var currentTag = ""
            var videoId = ""
            var title = ""
            var author = ""

            while (eventType != XmlPullParser.END_DOCUMENT && list.size < MAX_RSS_ENTRIES) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name ?: ""
                        if (currentTag == "entry") {
                            insideEntry = true
                            videoId = ""
                            title = ""
                            author = ""
                        }
                    }
                    XmlPullParser.TEXT -> if (insideEntry) {
                        val txt = parser.text ?: ""
                        when (currentTag) {
                            "yt:videoId" -> videoId += txt
                            "title" -> title += txt
                            "name" -> author += txt
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "entry" && insideEntry) {
                            val cleanId = videoId.trim()
                            val cleanTitle = title.trim()
                            if (SecurityUtils.isValidYoutubeVideoId(cleanId) && TrackUtils.isValidRssTitle(cleanTitle)) {
                                list.add(
                                    TrackSuggestion(
                                        videoId = cleanId,
                                        title = cleanTitle,
                                        artist = author.trim().ifBlank { style },
                                        style = style
                                    )
                                )
                            }
                            insideEntry = false
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) { }
        return list
    }

    private fun serializeTracksToJson(tracks: List<TrackSuggestion>): String {
        val arr = JSONArray()
        tracks.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("videoId", t.videoId)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("style", t.style)
                }
            )
        }
        return arr.toString()
    }

    private fun parseTracksFromJson(raw: String?): List<TrackSuggestion> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val vId = obj.optString("videoId")
                    val title = obj.optString("title")
                    if (vId.isNotBlank() && title.isNotBlank()) {
                        add(
                            TrackSuggestion(
                                videoId = vId,
                                title = title,
                                artist = obj.optString("artist"),
                                style = obj.optString("style", TrackConstants.DEFAULT_STYLE)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadPoolFromDisk(context: Context, style: String): List<TrackSuggestion> {
        return try {
            val file = stylePoolCacheFile(context, style)
            if (file.exists()) parseTracksFromJson(file.readText()) else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadSavedStyleSlots(context: Context, style: String): List<TrackSuggestion> {
        return try {
            val file = styleLastSlotsFile(context, style)
            if (file.exists()) parseTracksFromJson(file.readText()) else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadCachedSetsFromDisk(context: Context, style: String): List<List<TrackSuggestion>> {
        return try {
            val file = styleCachedSetsFile(context, style)
            if (!file.exists()) return emptyList()
            val outer = JSONArray(file.readText())
            buildList {
                for (i in 0 until outer.length()) {
                    val inner = outer.optJSONArray(i) ?: continue
                    val parsed = parseTracksFromJson(inner.toString())
                    if (parsed.isNotEmpty()) add(parsed)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveCachedSetsToDisk(context: Context, style: String, sets: List<List<TrackSuggestion>>) {
        val outer = JSONArray()
        sets.forEach { set ->
            outer.put(JSONArray(serializeTracksToJson(set)))
        }
        writeTextSafely(styleCachedSetsFile(context, style), outer.toString())
    }

    private fun saveBitmapAtomically(target: File, bmp: Bitmap): Boolean {
        var tempFile: File? = null
        return try {
            val parent = target.parentFile ?: return false
            tempFile = File.createTempFile("ytm_img_", ".tmp", parent)
            FileOutputStream(tempFile).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            if (!tempFile.renameTo(target)) {
                tempFile.copyTo(target, overwrite = true)
            }
            true
        } catch (_: Exception) {
            false
        } finally {
            try {
                if (tempFile != null && tempFile.exists()) tempFile.delete()
            } catch (_: Exception) { }
        }
    }

    private fun writeTextSafely(target: File, content: String) {
        var tempFile: File? = null
        try {
            val parent = target.parentFile ?: return
            tempFile = File.createTempFile("ytm_txt_", ".tmp", parent)
            tempFile.writeText(content)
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

    private fun touchFile(file: File) {
        try {
            file.setLastModified(System.currentTimeMillis())
        } catch (_: Exception) { }
    }

    suspend fun getPendingItunesCoverLookup(context: Context): Triple<String, String, String>? =
        withContext(Dispatchers.IO) {
            val prefs = appContext(context).dataStore.data.first()
            val title = prefs[KEY_NOW_TITLE] ?: return@withContext null
            if (title == TrackConstants.DEFAULT_TITLE) return@withContext null
            val artist = prefs[KEY_NOW_ARTIST] ?: ""
            val normKey = prefs[KEY_NOW_TRACK_KEY] ?: TrackUtils.normalizeTrackKey(title, artist)
            if (normKey.isBlank()) return@withContext null

            val coverSource = prefs[KEY_NOW_COVER_SOURCE] ?: COVER_SOURCE_NONE
            if (coverSource == COVER_SOURCE_SUGGESTION || coverSource == COVER_SOURCE_ITUNES) {
                return@withContext null
            }

            val attemptedKey = prefs[KEY_NOW_ITUNES_ATTEMPTED_KEY]
            if (attemptedKey == normKey) return@withContext null

            Triple(normKey, title, artist)
        }

    suspend fun fetchAndApplyNowPlayingCover(
        context: Context,
        expectedNormKey: String,
        title: String,
        artist: String,
        isCancelled: () -> Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        if (isCancelled()) return@withContext false
        val ctx = appContext(context)
        val cacheFile = nowPlayingArtFile(ctx, expectedNormKey)

        val existingBmp = if (cacheFile.exists()) {
            decodeSquareBitmapFromFile(cacheFile)?.also { touchFile(cacheFile) }
        } else null

        val bmpToApply = if (existingBmp != null) {
            existingBmp
        } else {
            if (!isOnline(ctx)) return@withContext false
            when (val searchResult = searchItunesArtworkUrl(title, artist)) {
                is ItunesSearchResult.NetworkError -> return@withContext false
                is ItunesSearchResult.NotFound -> {
                    ioMutex.withLock {
                        val currentKey = ctx.dataStore.data.first()[KEY_NOW_TRACK_KEY]
                        if (currentKey == expectedNormKey) {
                            ctx.dataStore.edit { it[KEY_NOW_ITUNES_ATTEMPTED_KEY] = expectedNormKey }
                        }
                    }
                    return@withContext false
                }
                is ItunesSearchResult.Found -> {
                    if (isCancelled()) return@withContext false
                    val downloaded = downloadAndDecodeSquareBitmap(searchResult.artUrl)
                        ?: return@withContext false
                    ioMutex.withLock {
                        if (saveBitmapAtomically(cacheFile, downloaded)) {
                            pruneNowPlayingArtCache(ctx)
                        }
                    }
                    downloaded
                }
            }
        }

        if (isCancelled()) return@withContext false

        ioMutex.withLock {
            val prefs = ctx.dataStore.data.first()
            if (prefs[KEY_NOW_TRACK_KEY] != expectedNormKey) return@withLock false
            val coverFile = currentCoverFile(ctx)
            if (prefs[KEY_NOW_COVER_SOURCE] == COVER_SOURCE_SUGGESTION && coverFile.exists()) {
                return@withLock false
            }

            val prevCoverVersion = prefs[KEY_NOW_COVER_VERSION] ?: 0L
            val nowMs = System.currentTimeMillis()
            val newAmbient = extractAmbientColor(bmpToApply)
            if (!saveBitmapAtomically(coverFile, bmpToApply)) return@withLock false

            val newCoverVersion = if (nowMs > prevCoverVersion) nowMs else prevCoverVersion + 1L
            coverMemoryCache.put("__current__@$newCoverVersion", bmpToApply)
            ctx.dataStore.edit { editPrefs ->
                editPrefs[KEY_NOW_AMBIENT] = newAmbient
                editPrefs[KEY_AMBIENT_VERSION] = AMBIENT_ALGO_VERSION
                editPrefs[KEY_NOW_COVER_VERSION] = newCoverVersion
                editPrefs[KEY_NOW_COVER_SOURCE] = COVER_SOURCE_ITUNES
                editPrefs[KEY_NOW_ITUNES_ATTEMPTED_KEY] = expectedNormKey
            }
            true
        }
    }

    private fun searchItunesArtworkUrl(rawTitle: String, rawArtist: String): ItunesSearchResult {
        val rawCleanTitle = rawTitle
            .replace(Regex("\\(.*?\\)|\\[.*?\\]"), " ")
            .replace(
                Regex(
                    "\\b(official\\s+music\\s+video|official\\s+video|official\\s+audio|clip\\s+officiel|lyric\\s+video|lyrics|remastered(?:\\s+\\d{4})?|hd|4k)\\b",
                    RegexOption.IGNORE_CASE
                ),
                " "
            )
            .trim()
        val split = TrackUtils.splitArtistAndTitle(rawCleanTitle)
        val isGenericArtist = rawArtist.isBlank() ||
            rawArtist.equals(TrackConstants.UNKNOWN_ARTIST, ignoreCase = true) ||
            rawArtist.endsWith("VEVO", ignoreCase = true) ||
            rawArtist.endsWith("- Topic", ignoreCase = true)

        val (matchTitle, matchArtist) = if (split != null && isGenericArtist) {
            split.second to split.first
        } else {
            rawTitle to rawArtist
        }

        val query = TrackUtils.cleanTrackQuery(matchTitle, matchArtist)
        if (query.isBlank()) return ItunesSearchResult.NotFound

        val encoded = URLEncoder.encode(query, "UTF-8")
        val jsonStr = httpGetString("https://itunes.apple.com/search?term=$encoded&entity=song&limit=5")
            ?: return ItunesSearchResult.NetworkError

        return try {
            val results = JSONObject(jsonStr).optJSONArray("results")
                ?: return ItunesSearchResult.NotFound
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val candTitle = obj.optString("trackName")
                val candArtist = obj.optString("artistName")
                val artUrl = obj.optString("artworkUrl100").replace("100x100bb", "300x300bb")
                if (artUrl.isBlank()) continue
                if (matchesItunesTrack(matchTitle, matchArtist, candTitle, candArtist)) {
                    return ItunesSearchResult.Found(artUrl)
                }
            }
            ItunesSearchResult.NotFound
        } catch (_: Exception) {
            ItunesSearchResult.NotFound
        }
    }

    private fun matchesItunesTrack(
        queryTitle: String,
        queryArtist: String,
        candTitle: String,
        candArtist: String
    ): Boolean {
        val wantTitle = TrackUtils.normalizeTrackKey(queryTitle, "")
        val gotTitle = TrackUtils.normalizeTrackKey(candTitle, "")
        if (wantTitle.isBlank() || gotTitle.isBlank()) return false

        val wantTitleTokens = wantTitle.split(" ").filter { it.isNotBlank() }.toSet()
        val gotTitleTokens = gotTitle.split(" ").filter { it.isNotBlank() }.toSet()
        val titleMatches = gotTitle.contains(wantTitle) ||
            wantTitle.contains(gotTitle) ||
            (wantTitleTokens.isNotEmpty() && wantTitleTokens.intersect(gotTitleTokens).size * 2 >= wantTitleTokens.size)

        val wantArtist = TrackUtils.normalizeTrackKey("", queryArtist)
        if (wantArtist.isBlank() || wantArtist == "youtube music") {
            return gotTitle.contains(wantTitle) || wantTitle.contains(gotTitle)
        }

        val gotArtist = TrackUtils.normalizeTrackKey("", candArtist)
        if (gotArtist.isBlank()) return false

        val wantArtistCompact = wantArtist.replace(" ", "")
        val gotArtistCompact = gotArtist.replace(" ", "")
        val artistMatches = gotArtistCompact.contains(wantArtistCompact) ||
            wantArtistCompact.contains(gotArtistCompact) ||
            wantArtist.split(" ").filter { it.length >= 2 }.any { it in gotArtist.split(" ") }

        return titleMatches && artistMatches
    }

    private fun pruneNowPlayingArtCache(context: Context) {
        try {
            val files = context.cacheDir.listFiles { f ->
                f.name.startsWith("np_art_") && f.name.endsWith(".jpg")
            } ?: return
            if (files.size > MAX_NP_CACHE_FILES) {
                files.sortedBy { it.lastModified() }
                    .take(files.size - MAX_NP_CACHE_FILES)
                    .forEach { it.delete() }
            }
        } catch (_: Exception) { }
    }

    private fun pruneArtCache(context: Context) {
        try {
            val files = context.cacheDir.listFiles { f ->
                f.name.startsWith("art_") && f.name.endsWith(".jpg")
            } ?: return
            if (files.size > MAX_CACHE_FILES) {
                files.sortedBy { it.lastModified() }
                    .take(files.size - MAX_CACHE_FILES)
                    .forEach { it.delete() }
            }
        } catch (_: Exception) { }
    }
}

