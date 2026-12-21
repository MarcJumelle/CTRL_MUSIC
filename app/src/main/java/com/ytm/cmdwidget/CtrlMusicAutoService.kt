package com.ytm.cmdwidget

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.glance.appwidget.updateAll
import androidx.media.MediaBrowserServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Prototype Android Auto pour CTRL_MUSIC basé sur [MediaBrowserServiceCompat].
 * Expose les genres actifs, leurs recommandations préchargées (avec pochettes),
 * l'action « Radio similaire », le rafraîchissement instantané depuis le cache de 5 sets
 * et le contrôle temps réel du lecteur actif (lecture/pause/suivant/précédent/like).
 *
 * Note : en dehors du Play Store, l'utilisateur doit activer le mode développeur
 * Android Auto → « Sources inconnues » pour voir l'application sur l'écran voiture.
 */
class CtrlMusicAutoService : MediaBrowserServiceCompat() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var mediaSession: MediaSessionCompat

    @Volatile
    private var lastUiState: WidgetUiState? = null
    @Volatile
    private var lastNotifiedSlotKey: String = ""

    private val sessionCallback = object : MediaSessionCompat.Callback() {
        override fun onPlay() {
            serviceScope.launch {
                val controller = MusicListenerService.getActivePlayerController(applicationContext)
                if (controller != null) {
                    runCatching { controller.transportControls.play() }
                } else {
                    val activeStyle = MusicRepository.getActiveStyle(applicationContext)
                    val firstTrack = MusicRepository.getSlotTrack(applicationContext, 0)
                    if (firstTrack != null) {
                        playTrackInYtm(firstTrack, activeStyle)
                    }
                }
            }
        }

        override fun onPause() {
            serviceScope.launch {
                val controller = MusicListenerService.getActivePlayerController(applicationContext)
                runCatching { controller?.transportControls?.pause() }
            }
        }

        override fun onStop() {
            onPause()
        }

        override fun onSkipToNext() {
            serviceScope.launch {
                val controller = MusicListenerService.getActivePlayerController(applicationContext)
                runCatching { controller?.transportControls?.skipToNext() }
            }
        }

        override fun onSkipToPrevious() {
            serviceScope.launch {
                val controller = MusicListenerService.getActivePlayerController(applicationContext)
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
                            ?: return@launch
                        playTrackInYtm(track, styleId)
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
                        playTrackInYtm(first, matchingStyle.id)
                    }
                } else {
                    YtmPlaybackController.playOrOpen(
                        context = applicationContext,
                        title = clean,
                        artist = "",
                        videoId = null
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
            val desc = MediaDescriptionCompat.Builder()
                .setMediaId(styleParentId(style.id))
                .setTitle(style.badgeLabel)
                .setSubtitle(subtitle)
                .build()
            items.add(MediaBrowserCompat.MediaItem(desc, MediaBrowserCompat.MediaItem.FLAG_BROWSABLE))
        }

        val hasTrack = ui.playback.title.isNotBlank() && ui.playback.title != TrackConstants.DEFAULT_TITLE
        if (hasTrack) {
            val radioDesc = MediaDescriptionCompat.Builder()
                .setMediaId(ACTION_RADIO)
                .setTitle("Radio similaire")
                .setSubtitle("Autour de ${ui.playback.artist}")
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

        tracks.forEach { (track, cover) ->
            val descBuilder = MediaDescriptionCompat.Builder()
                .setMediaId("$PREFIX_TRACK$styleId:${track.videoId}")
                .setTitle(track.title)
                .setSubtitle(track.artist)
                .setDescription(styleLabel)
            if (cover != null && !cover.isRecycled) {
                descBuilder.setIconBitmap(cover)
            }
            items.add(MediaBrowserCompat.MediaItem(descBuilder.build(), MediaBrowserCompat.MediaItem.FLAG_PLAYABLE))
        }

        val refreshDesc = MediaDescriptionCompat.Builder()
            .setMediaId("$PREFIX_REFRESH$styleId")
            .setTitle("Nouvelle série")
            .setSubtitle("Charger 4 autres titres $styleLabel")
            .build()
        items.add(MediaBrowserCompat.MediaItem(refreshDesc, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE))
        return items
    }

    private suspend fun playTrackInYtm(track: TrackSuggestion, styleId: String) {
        MusicRepository.switchStyleLocally(applicationContext, styleId)
        MusicRepository.recordLaunchedTrack(applicationContext, track)
        YtmPlaybackController.playOrOpen(
            context = applicationContext,
            title = track.title,
            artist = track.artist,
            videoId = track.videoId
        )
        runCatching { YtmGlanceWidget().updateAll(applicationContext) }
        notifyChildrenChanged(ROOT_ID)
        notifyChildrenChanged(styleParentId(styleId))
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

    private fun updateMediaSessionFromUiState(ui: WidgetUiState) {
        val pb = ui.playback
        val hasTrack = pb.title.isNotBlank() && pb.title != TrackConstants.DEFAULT_TITLE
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
