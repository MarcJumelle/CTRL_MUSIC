package com.ytm.cmdwidget

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaMetadata
import android.os.Bundle
import android.os.SystemClock
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.glance.appwidget.updateAll
import androidx.media.MediaBrowserServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Prototype Android Auto pour CTRL_MUSIC basé sur [MediaBrowserServiceCompat].
 * Expose les genres actifs, leurs recommandations préchargées (avec pochettes et icônes de tuiles),
 * l'action « Radio similaire », le rafraîchissement instantané depuis le cache de 5 sets
 * et le contrôle temps réel du service de streaming sélectionné.
 */
class CtrlMusicAutoService : MediaBrowserServiceCompat() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var mediaSession: MediaSessionCompat
    private val tileIconCache = HashMap<String, Bitmap>()

    @Volatile
    private var lastUiState: WidgetUiState? = null
    @Volatile
    private var lastNotifiedSlotKey: String = ""
    @Volatile
    private var lastErrorUntilMs: Long = 0L

    private val sessionCallback = object : MediaSessionCompat.Callback() {
        override fun onPlay() {
            serviceScope.launch {
                val targetPkg = WidgetConfigStore.get(applicationContext).effectiveLaunchPackage()
                val controller = YtmPlaybackController.findActiveControllerForPackage(applicationContext, targetPkg)
                    ?: MusicListenerService.getActivePlayerController(applicationContext)
                if (controller != null) {
                    runCatching { controller.transportControls.play() }
                } else {
                    val activeStyle = MusicRepository.getActiveStyle(applicationContext)
                    val firstTrack = MusicRepository.getSlotTrack(applicationContext, 0)
                    if (firstTrack != null) {
                        playTrackInSelectedService(firstTrack, activeStyle)
                    } else {
                        publishError("Aucun titre prêt à lire.")
                    }
                }
            }
        }

        override fun onPause() {
            serviceScope.launch {
                val targetPkg = WidgetConfigStore.get(applicationContext).effectiveLaunchPackage()
                val controller = YtmPlaybackController.findActiveControllerForPackage(applicationContext, targetPkg)
                    ?: MusicListenerService.getActivePlayerController(applicationContext)
                runCatching { controller?.transportControls?.pause() }
            }
        }

        override fun onStop() {
            onPause()
        }

        override fun onSkipToNext() {
            serviceScope.launch {
                val targetPkg = WidgetConfigStore.get(applicationContext).effectiveLaunchPackage()
                val controller = YtmPlaybackController.findActiveControllerForPackage(applicationContext, targetPkg)
                    ?: MusicListenerService.getActivePlayerController(applicationContext)
                runCatching { controller?.transportControls?.skipToNext() }
            }
        }

        override fun onSkipToPrevious() {
            serviceScope.launch {
                val targetPkg = WidgetConfigStore.get(applicationContext).effectiveLaunchPackage()
                val controller = YtmPlaybackController.findActiveControllerForPackage(applicationContext, targetPkg)
                    ?: MusicListenerService.getActivePlayerController(applicationContext)
                runCatching { controller?.transportControls?.skipToPrevious() }
            }
        }

        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            val id = mediaId?.trim().orEmpty()
            if (id.isEmpty()) return
            serviceScope.launch {
                when {
                    id == ACTION_RADIO -> {
                        val ui = lastUiState ?: MusicRepository.loadWidgetUiState(applicationContext)
                        val title = ui.playback.title
                        val artist = ui.playback.artist
                        if (title.isNotBlank() && title != TrackConstants.DEFAULT_TITLE && artist.isNotBlank()) {
                            SuggestionsWorker.enqueueSimilarRadio(
                                context = applicationContext,
                                style = ui.activeStyle,
                                seedTitle = title,
                                seedArtist = artist
                            )
                            notifyChildrenChanged(styleParentId(ui.activeStyle))
                        } else {
                            publishError("Lancez d'abord un titre pour créer une radio similaire.")
                        }
                    }

                    id.startsWith(PREFIX_REFRESH) -> {
                        val styleId = id.removePrefix(PREFIX_REFRESH)
                        if (styleId.isNotBlank()) {
                            refreshStyleFromCache(styleId)
                        }
                    }

                    id.startsWith(PREFIX_TRACK) -> {
                        val payload = id.removePrefix(PREFIX_TRACK)
                        val sep = payload.indexOf(':')
                        if (sep <= 0 || sep >= payload.lastIndex) return@launch
                        val styleId = payload.substring(0, sep)
                        val videoId = payload.substring(sep + 1)
                        val track = MusicRepository.findTrackAcrossStyle(applicationContext, styleId, videoId)
                        if (track == null) {
                            publishError("Piste introuvable dans le cache.")
                            return@launch
                        }
                        playTrackInSelectedService(track, styleId)
                    }
                }
            }
        }

        override fun onPlayFromSearch(query: String?, extras: Bundle?) {
            val clean = query?.trim().orEmpty()
            if (clean.isEmpty()) {
                onPlay()
                return
            }
            serviceScope.launch {
                val config = WidgetConfigStore.get(applicationContext)
                val matchingStyle = config.enabledStyles().firstOrNull { st ->
                    st.badgeLabel.equals(clean, ignoreCase = true) ||
                        st.chipLabel.equals(clean, ignoreCase = true) ||
                        st.apiQuery.equals(clean, ignoreCase = true)
                }
                if (matchingStyle != null) {
                    val items = MusicRepository.loadStyleSuggestionsWithArt(applicationContext, matchingStyle.id, maxExtraCached = 0)
                    val first = items.firstOrNull()?.first
                    if (first != null) {
                        playTrackInSelectedService(first, matchingStyle.id)
                    }
                } else {
                    playTrackInSelectedService(
                        track = TrackSuggestion(videoId = "", title = clean, artist = "", style = config.enabledStyles().first().id),
                        styleId = lastUiState?.activeStyle ?: MusicRepository.getActiveStyle(applicationContext)
                    )
                }
            }
        }

        override fun onCustomAction(action: String?, extras: Bundle?) {
            serviceScope.launch {
                when (action) {
                    CUSTOM_ACTION_LIKE -> {
                        MusicRepository.toggleLikeCurrent(applicationContext)
                        runCatching { YtmGlanceWidget().updateAll(applicationContext) }
                    }

                    CUSTOM_ACTION_REFRESH -> {
                        val styleId = lastUiState?.activeStyle ?: MusicRepository.getActiveStyle(applicationContext)
                        refreshStyleFromCache(styleId)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSessionCompat(this, "CtrlMusicAuto").apply {
            setSessionActivity(sessionActivity)
            setCallback(sessionCallback)
            setPlaybackState(buildIdlePlaybackState())
            isActive = true
        }
        sessionToken = mediaSession.sessionToken

        // Miroir temps réel de l'état déjà maintenu par MusicListenerService / DataStore
        serviceScope.launch {
            MusicRepository.observeWidgetUiState(applicationContext).collectLatest { ui ->
                lastUiState = ui
                updateMediaSessionFromUiState(ui)
                val slotKey = "${ui.activeStyle}:${ui.suggestions.joinToString(",") { it.first.videoId }}"
                if (slotKey != lastNotifiedSlotKey) {
                    val prevStyle = lastNotifiedSlotKey.substringBefore(':')
                    lastNotifiedSlotKey = slotKey
                    if (prevStyle != ui.activeStyle) {
                        notifyChildrenChanged(ROOT_ID)
                    }
                    notifyChildrenChanged(styleParentId(ui.activeStyle))
                }
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        tileIconCache.clear()
        mediaSession.isActive = false
        mediaSession.release()
        super.onDestroy()
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?
    ): BrowserRoot {
        val extras = Bundle().apply {
            putBoolean(CONTENT_STYLE_SUPPORTED, true)
            putInt(CONTENT_STYLE_BROWSABLE_HINT, CONTENT_STYLE_LIST_ITEM_HINT_VALUE)
            putInt(CONTENT_STYLE_PLAYABLE_HINT, CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
        }
        return BrowserRoot(ROOT_ID, extras)
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>
    ) {
        result.detach()
        serviceScope.launch {
            val items = runCatching {
                when {
                    parentId == ROOT_ID -> buildRootItems()
                    parentId.startsWith(PREFIX_STYLE) -> {
                        val styleId = parentId.removePrefix(PREFIX_STYLE)
                        buildStyleItems(styleId)
                    }
                    else -> mutableListOf()
                }
            }.getOrElse { mutableListOf() }
            result.sendResult(items)
        }
    }

    private suspend fun buildRootItems(): MutableList<MediaBrowserCompat.MediaItem> {
        val items = mutableListOf<MediaBrowserCompat.MediaItem>()
        val config = WidgetConfigStore.get(applicationContext)
        val ui = lastUiState ?: MusicRepository.loadWidgetUiState(applicationContext)

        config.enabledStyles().forEach { style ->
            val isCurrent = style.id == ui.activeStyle
            val subtitle = if (isCurrent) "Style actif · recommandations prêtes" else "Recommandations prêtes"
            val icon = renderAutoTileIcon(
                resId = R.drawable.ic_auto_music,
                bgColor = if (isCurrent) TILE_BG_ACCENT else TILE_BG_DARK,
                fgColor = if (isCurrent) COLOR_ACCENT else COLOR_WHITE
            )
            val desc = MediaDescriptionCompat.Builder()
                .setMediaId(styleParentId(style.id))
                .setTitle(style.badgeLabel)
                .setSubtitle(subtitle)
                .setIconBitmap(icon)
                .build()
            items.add(MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_BROWSABLE))
        }

        val hasTrack = ui.playback.title.isNotBlank() && ui.playback.title != TrackConstants.DEFAULT_TITLE
        if (hasTrack) {
            val radioIcon = renderAutoTileIcon(
                resId = R.drawable.ic_auto_radio,
                bgColor = TILE_BG_ACCENT,
                fgColor = COLOR_ACCENT
            )
            val radioDesc = MediaDescriptionCompat.Builder()
                .setMediaId(ACTION_RADIO)
                .setTitle("Radio similaire")
                .setSubtitle("Autour de ${ui.playback.artist}")
                .setIconBitmap(radioIcon)
                .build()
            items.add(MediaBrowserCompat.MediaItem(radioDesc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE))
        }
        return items
    }

    private suspend fun buildStyleItems(styleId: String): MutableList<MediaBrowserCompat.MediaItem> {
        val items = mutableListOf<MediaBrowserCompat.MediaItem>()
        val config = WidgetConfigStore.get(applicationContext)
        val styleLabel = config.findStyle(styleId)?.badgeLabel ?: styleId.uppercase()
        val tracks = MusicRepository.loadStyleSuggestionsWithArt(
            context = applicationContext,
            style = styleId,
            maxExtraCached = 4
        )
        val fallbackTrackIcon = renderAutoTileIcon(
            resId = R.drawable.ic_auto_music,
            bgColor = TILE_BG_DARK,
            fgColor = COLOR_MUTED
        )

        tracks.forEach { (track, cover) ->
            val descBuilder = MediaDescriptionCompat.Builder()
                .setMediaId("$PREFIX_TRACK$styleId:${track.videoId}")
                .setTitle(track.title)
                .setSubtitle(track.artist)
                .setDescription(styleLabel)
                .setIconBitmap(if (cover != null && !cover.isRecycled) cover else fallbackTrackIcon)
            items.add(MediaBrowserCompat.MediaItem(descBuilder.build(), MediaBrowserCompat.MediaItem.FLAG_PLAYABLE))
        }

        val refreshIcon = renderAutoTileIcon(
            resId = R.drawable.ic_auto_refresh,
            bgColor = TILE_BG_ACCENT,
            fgColor = COLOR_ACCENT
        )
        val refreshDesc = MediaDescriptionCompat.Builder()
            .setMediaId("$PREFIX_REFRESH$styleId")
            .setTitle("Nouvelle série")
            .setSubtitle("Charger 4 autres titres $styleLabel")
            .setIconBitmap(refreshIcon)
            .build()
        items.add(MediaBrowserCompat.MediaItem(refreshDesc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE))
        return items
    }

    /**
     * Lance la piste sélectionnée sur le service de streaming choisi avec la même pipeline
     * que le widget : résolution d'ID YouTube pour YTM, envoi silencieux sur la MediaSession
     * active avec vérification de démarrage, repli par ouverture de l'app puis erreur claire.
     */
    private suspend fun playTrackInSelectedService(track: TrackSuggestion, styleId: String) {
        val ctx = applicationContext
        val targetPackage = WidgetConfigStore.get(ctx).effectiveLaunchPackage()
        val serviceName = TrackUtils.shortSourceLabel(targetPackage)
        val isYtmTarget = targetPackage == TrackConstants.YTM_PACKAGE

        lastErrorUntilMs = 0L
        publishConnectingState(track)

        MusicRepository.switchStyleLocally(ctx, styleId)
        if (track.videoId.isNotBlank()) {
            MusicRepository.recordLaunchedTrack(ctx, track)
        }

        val previousTitle = MusicRepository.getCurrentTitle(ctx)
        val directVideoId = if (isYtmTarget && DeezerRecommendationEngine.isExternalRecId(track.videoId)) {
            DeezerRecommendationEngine.resolveYoutubeVideoId(ctx, track, allowRetryMiss = true)
        } else if (isYtmTarget) {
            track.videoId.takeIf { SecurityUtils.isValidYoutubeVideoId(it) }
        } else {
            null
        }

        val listenerEnabled = isNotificationListenerEnabled(ctx)
        val controller = if (listenerEnabled) {
            YtmPlaybackController.findActiveControllerForPackage(ctx, targetPackage)
        } else {
            null
        }
        Log.d(
            YtmPlaybackController.LOG_TAG,
            "[Auto] '${track.title}' -> $targetPackage videoId=${directVideoId ?: "null"} | ${
                YtmPlaybackController.formatSessionDiagnostics(ctx, controller, targetPackage)
            }"
        )

        var started = false
        var sawBuffering = false

        if (controller != null) {
            val baselineTitle = runCatching {
                controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: controller.metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            }.getOrNull().orEmpty().ifBlank { previousTitle }
            val wasNotPlaying = !MusicListenerService.isActivelyPlaying(
                runCatching { controller.playbackState?.state }.getOrNull()
            )

            val strategies = YtmPlaybackController.getAvailableBackgroundStrategies(
                controller = controller,
                videoId = directVideoId,
                targetPackage = targetPackage
            ).toMutableList()
            // Certains lecteurs omettent ACTION_PLAY_FROM_SEARCH dans playbackState tout en le supportant
            if (YtmBackgroundStrategy.SEARCH !in strategies) {
                strategies.add(YtmBackgroundStrategy.SEARCH)
            }

            for (strategy in strategies) {
                val sent = YtmPlaybackController.dispatchBackgroundPlay(
                    controller = controller,
                    strategy = strategy,
                    title = track.title,
                    artist = track.artist,
                    videoId = directVideoId
                )
                if (!sent) continue
                val waitMs = if (strategy == YtmBackgroundStrategy.URI) 3_000L else 4_500L
                val (ok, buffering) = awaitBackgroundPlaybackStart(
                    controller = controller,
                    baselineTitle = baselineTitle,
                    targetTitle = track.title,
                    wasNotPlaying = wasNotPlaying,
                    initialWaitMs = waitMs
                )
                Log.d(YtmPlaybackController.LOG_TAG, "[Auto] $strategy ($targetPackage): started=$ok buffering=$buffering")
                if (ok) {
                    started = true
                    break
                }
                if (buffering) {
                    sawBuffering = true
                    break
                }
            }
        }

        if (!started && !sawBuffering) {
            if (!listenerEnabled) {
                publishError("Activez l'accès aux notifications dans CTRL_MUSIC.")
            } else {
                val opened = YtmPlaybackController.openStreamingApp(
                    context = ctx,
                    targetPackage = targetPackage,
                    title = track.title,
                    artist = track.artist,
                    videoId = directVideoId
                )
                Log.w(YtmPlaybackController.LOG_TAG, "[Auto] Fallback openStreamingApp($targetPackage) -> opened=$opened")
                if (opened) {
                    // Attend brièvement qu'une session média s'active après le lancement éventuel
                    started = awaitOpenedPlayerSession(ctx, targetPackage, track, directVideoId)
                }
                if (!started) {
                    publishError("Ouvrez $serviceName sur le téléphone puis réessayez.")
                }
            }
        }

        runCatching { YtmGlanceWidget().updateAll(ctx) }
        notifyChildrenChanged(ROOT_ID)
        notifyChildrenChanged(styleParentId(styleId))
    }

    private suspend fun awaitOpenedPlayerSession(
        ctx: android.content.Context,
        targetPackage: String,
        track: TrackSuggestion,
        directVideoId: String?
    ): Boolean {
        val targetNorm = normalizeTrackLabel(track.title)
        var dispatchedRetry = false
        repeat(10) {
            delay(350L)
            val ctrl = YtmPlaybackController.findActiveControllerForPackage(ctx, targetPackage) ?: return@repeat
            val state = runCatching { ctrl.playbackState?.state }.getOrNull()
            val metaTitle = normalizeTrackLabel(
                runCatching {
                    ctrl.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                        ?: ctrl.metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                }.getOrNull()
            )
            if (MusicListenerService.isPlayingOrTransitioning(state) &&
                (metaTitle.isEmpty() || targetNorm.isEmpty() || metaTitle.contains(targetNorm) || targetNorm.contains(metaTitle))
            ) {
                return true
            }
            if (!dispatchedRetry) {
                dispatchedRetry = true
                val strategy = if (targetPackage == TrackConstants.YTM_PACKAGE && SecurityUtils.isValidYoutubeVideoId(directVideoId)) {
                    YtmBackgroundStrategy.URI
                } else {
                    YtmBackgroundStrategy.SEARCH
                }
                YtmPlaybackController.dispatchBackgroundPlay(ctrl, strategy, track.title, track.artist, directVideoId)
            }
        }
        return false
    }

    private suspend fun refreshStyleFromCache(styleId: String) {
        val servedFromCache = MusicRepository.consumeNextCachedSet(applicationContext, styleId)
        if (servedFromCache) {
            SuggestionsWorker.enqueueRefill(applicationContext, style = styleId, forceNetwork = false)
        } else {
            SuggestionsWorker.enqueue(applicationContext, style = styleId, forceNetwork = true)
        }
        runCatching { YtmGlanceWidget().updateAll(applicationContext) }
        notifyChildrenChanged(styleParentId(styleId))
    }

    private fun publishConnectingState(track: TrackSuggestion) {
        if (track.title.isNotBlank()) {
            val metaBuilder = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, track.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, track.artist)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "CTRL_MUSIC")
            mediaSession.setMetadata(metaBuilder.build())
        }
        val state = PlaybackStateCompat.Builder()
            .setActions(SUPPORTED_ACTIONS)
            .setState(PlaybackStateCompat.STATE_CONNECTING, 0L, 0.0f, SystemClock.elapsedRealtime())
            .addCustomAction(CUSTOM_ACTION_REFRESH, "Nouvelle série", R.drawable.ic_auto_refresh)
            .build()
        mediaSession.setPlaybackState(state)
    }

    private fun publishError(message: String) {
        lastErrorUntilMs = SystemClock.elapsedRealtime() + ERROR_HOLD_MS
        val state = PlaybackStateCompat.Builder()
            .setActions(SUPPORTED_ACTIONS)
            .setState(PlaybackStateCompat.STATE_ERROR, 0L, 0.0f, SystemClock.elapsedRealtime())
            .setErrorMessage(PlaybackStateCompat.ERROR_CODE_APP_ERROR, message)
            .addCustomAction(CUSTOM_ACTION_REFRESH, "Nouvelle série", R.drawable.ic_auto_refresh)
            .build()
        mediaSession.setPlaybackState(state)
    }

    private fun updateMediaSessionFromUiState(ui: WidgetUiState) {
        val pb = ui.playback
        val hasTrack = pb.title.isNotBlank() && pb.title != TrackConstants.DEFAULT_TITLE
        if (pb.isPlaying) {
            lastErrorUntilMs = 0L
        } else if (SystemClock.elapsedRealtime() < lastErrorUntilMs) {
            // Laisse le message d'erreur visible quelques secondes sur Android Auto
            return
        }

        if (hasTrack) {
            val metaBuilder = MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, pb.videoId ?: pb.trackKey)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, pb.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, pb.artist)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "CTRL_MUSIC · ${ui.activeStyle.uppercase()}")
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, pb.durationMs.coerceAtLeast(0L))
            pb.cover?.takeIf { !it.isRecycled }?.let { bmp ->
                metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bmp)
                metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, bmp)
            }
            mediaSession.setMetadata(metaBuilder.build())
        }

        val stateCode = when {
            !hasTrack -> PlaybackStateCompat.STATE_NONE
            pb.isPlaying -> PlaybackStateCompat.STATE_PLAYING
            else -> PlaybackStateCompat.STATE_PAUSED
        }
        val livePos = TrackUtils.computeLivePositionMs(
            positionMs = pb.positionMs,
            durationMs = pb.durationMs,
            updatedAtMs = pb.positionUpdatedAtMs,
            isPlaying = pb.isPlaying
        )
        val likeIcon = if (ui.isLiked) R.drawable.ic_auto_liked else R.drawable.ic_auto_like
        val likeLabel = if (ui.isLiked) "Retirer J'aime" else "J'aime"

        val state = PlaybackStateCompat.Builder()
            .setActions(SUPPORTED_ACTIONS)
            .setState(
                stateCode,
                livePos,
                if (pb.isPlaying) 1.0f else 0.0f,
                SystemClock.elapsedRealtime()
            )
            .addCustomAction(CUSTOM_ACTION_LIKE, likeLabel, likeIcon)
            .addCustomAction(CUSTOM_ACTION_REFRESH, "Nouvelle série", R.drawable.ic_auto_refresh)
            .build()
        mediaSession.setPlaybackState(state)
    }

    /** Rend un icône vectoriel en Bitmap tuile (compatible avec tous les écrans Android Auto). */
    private fun renderAutoTileIcon(
        @DrawableRes resId: Int,
        bgColor: Int,
        fgColor: Int
    ): Bitmap {
        val cacheKey = "$resId:$bgColor:$fgColor"
        synchronized(tileIconCache) {
            tileIconCache[cacheKey]?.takeIf { !it.isRecycled }?.let { return it }
            val size = TILE_ICON_SIZE_PX
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
            val radius = size * 0.2f
            canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, paint)

            val raw = ContextCompat.getDrawable(applicationContext, resId)
            if (raw != null) {
                val drawable = DrawableCompat.wrap(raw.mutate())
                DrawableCompat.setTint(drawable, fgColor)
                val pad = (size * 0.24f).toInt()
                drawable.setBounds(pad, pad, size - pad, size - pad)
                drawable.draw(canvas)
            }
            tileIconCache[cacheKey] = bitmap
            return bitmap
        }
    }

    private fun buildIdlePlaybackState(): PlaybackStateCompat =
        PlaybackStateCompat.Builder()
            .setActions(SUPPORTED_ACTIONS)
            .setState(PlaybackStateCompat.STATE_NONE, 0L, 0.0f, SystemClock.elapsedRealtime())
            .build()

    private fun styleParentId(styleId: String): String = "$PREFIX_STYLE$styleId"

    companion object {
        private const val ROOT_ID = "ctrl_music_root"
        private const val PREFIX_STYLE = "style:"
        private const val PREFIX_TRACK = "track:"
        private const val PREFIX_REFRESH = "refresh:"
        private const val ACTION_RADIO = "action:radio"

        private const val CUSTOM_ACTION_LIKE = "com.ytm.cmdwidget.auto.LIKE"
        private const val CUSTOM_ACTION_REFRESH = "com.ytm.cmdwidget.auto.REFRESH"

        private const val TILE_ICON_SIZE_PX = 160
        private const val ERROR_HOLD_MS = 5_000L
        private const val TILE_BG_DARK = 0xFF181818.toInt()
        private const val TILE_BG_ACCENT = 0xFF1C2608.toInt()
        private const val COLOR_ACCENT = 0xFFB8F229.toInt()
        private const val COLOR_WHITE = 0xFFFFFFFF.toInt()
        private const val COLOR_MUTED = 0xFF9AA0A6.toInt()

        // Clés officielles Android Auto Media Content Style (sans dépendance androidx.car.app)
        private const val CONTENT_STYLE_SUPPORTED = "android.media.browse.CONTENT_STYLE_SUPPORTED"
        private const val CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.CONTENT_STYLE_BROWSABLE_HINT"
        private const val CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.CONTENT_STYLE_PLAYABLE_HINT"
        private const val CONTENT_STYLE_LIST_ITEM_HINT_VALUE = 1
        private const val CONTENT_STYLE_GRID_ITEM_HINT_VALUE = 2

        private const val SUPPORTED_ACTIONS =
            PlaybackStateCompat.ACTION_PLAY or
                PlaybackStateCompat.ACTION_PAUSE or
                PlaybackStateCompat.ACTION_PLAY_PAUSE or
                PlaybackStateCompat.ACTION_STOP or
                PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or
                PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH
    }
}
