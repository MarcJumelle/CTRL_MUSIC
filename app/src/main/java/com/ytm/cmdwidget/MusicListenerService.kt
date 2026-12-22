package com.ytm.cmdwidget

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Service NotificationListener Android écoutant en temps réel les MediaSessions actives
 * (YouTube Music seul, tous lecteurs, ou sélection personnalisée selon [WidgetConfig]).
 * Synchronise automatiquement l'état de lecture dans DataStore, le widget Glance et la tuile rapide.
 */
class MusicListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var progressTickerJob: Job? = null
    private var screenOnReceiverRegistered = false
    private var elapsedSinceRealSyncMs: Long = 0L
    private var lastKnownTrackKey: String = ""

    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_SCREEN_ON) return
            val ctrl = activeController ?: getActivePlayerController(applicationContext)
            if (ctrl != null) attachController(ctrl)
            elapsedSinceRealSyncMs = 0L
            if (ctrl != null && isActivelyPlaying(runCatching { ctrl.playbackState?.state }.getOrNull())) {
                serviceScope.launch {
                    syncFromControllerSuspend(applicationContext, ctrl)
                    MusicRepository.emitProgressTick()
                    YtmGlanceWidget().updateAll(applicationContext)
                }
                startProgressTicker()
            } else {
                stopProgressTicker()
            }
        }
    }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            val config = WidgetConfigStore.get(applicationContext)
            val best = pickBestController(controllers, config)
            attachController(best)
            elapsedSinceRealSyncMs = 0L
            updateTickerForController(best)
            serviceScope.launch {
                syncFromControllerSuspend(applicationContext, best)
                MusicRepository.emitProgressTick()
            }
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            val newKey = extractTrackKey(metadata)
            val trackChanged = newKey.isNotEmpty() && newKey != lastKnownTrackKey
            if (trackChanged) {
                lastKnownTrackKey = newKey
                // Changement de piste : resynchronise immédiatement la vraie position et repart à 0 pour les 10 s
                elapsedSinceRealSyncMs = 0L
            }
            updateTickerForController(activeController)
            serviceScope.launch {
                syncFromControllerSuspend(applicationContext, activeController)
                MusicRepository.emitProgressTick()
                if (trackChanged) {
                    YtmGlanceWidget().updateAll(applicationContext)
                }
            }
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val playing = isActivelyPlaying(state?.state)
            elapsedSinceRealSyncMs = 0L
            if (!playing) {
                // Pause / arrêt : fige immédiatement la barre sur la vraie position actuelle
                stopProgressTicker()
            }
            serviceScope.launch {
                syncFromControllerSuspend(applicationContext, activeController)
                MusicRepository.emitProgressTick()
                YtmGlanceWidget().updateAll(applicationContext)
            }
            if (playing) {
                startProgressTicker()
            }
        }

        override fun onSessionDestroyed() {
            val fallback = getActivePlayerController(applicationContext)
            attachController(fallback)
            elapsedSinceRealSyncMs = 0L
            updateTickerForController(fallback)
            serviceScope.launch {
                if (fallback == null) {
                    lastKnownTrackKey = ""
                    MusicRepository.updatePlayingFlag(applicationContext, false)
                    MusicRepository.emitProgressTick()
                    YtmGlanceWidget().updateAll(applicationContext)
                } else {
                    syncFromControllerSuspend(applicationContext, fallback)
                    MusicRepository.emitProgressTick()
                }
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        try {
            if (!screenOnReceiverRegistered) {
                val filter = IntentFilter(Intent.ACTION_SCREEN_ON)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(screenOnReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("DEPRECATION")
                    registerReceiver(screenOnReceiver, filter)
                }
                screenOnReceiverRegistered = true
            }
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            mediaSessionManager = manager
            val component = ComponentName(this, MusicListenerService::class.java)
            manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component, mainHandler)
            val config = WidgetConfigStore.get(applicationContext)
            val best = pickBestController(manager.getActiveSessions(component), config)
            attachController(best)
            updateTickerForController(best)
            serviceScope.launch {
                syncFromControllerSuspend(applicationContext, best)
            }
        } catch (_: SecurityException) { }
    }

    override fun onListenerDisconnected() {
        detachListeners()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        detachListeners()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val config = WidgetConfigStore.get(applicationContext)
        if (!config.isPackageAllowed(sbn?.packageName)) return
        val best = getActivePlayerController(applicationContext)
        attachController(best)
        updateTickerForController(best)
        serviceScope.launch {
            syncFromControllerSuspend(applicationContext, best)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val config = WidgetConfigStore.get(applicationContext)
        if (!config.isPackageAllowed(sbn?.packageName)) return
        serviceScope.launch {
            val controller = getActivePlayerController(applicationContext)
            if (!isPlayingOrTransitioning(controller?.playbackState?.state)) {
                stopProgressTicker()
                MusicRepository.updatePlayingFlag(applicationContext, false)
                MusicRepository.emitProgressTick()
                YtmGlanceWidget().updateAll(applicationContext)
            }
        }
    }

    private fun attachController(controller: MediaController?) {
        if (activeController?.sessionToken == controller?.sessionToken) return
        try {
            activeController?.unregisterCallback(controllerCallback)
        } catch (_: Exception) { }
        activeController = controller
        try {
            controller?.registerCallback(controllerCallback, mainHandler)
        } catch (_: Exception) { }
    }

    private fun updateTickerForController(controller: MediaController?) {
        val playing = isActivelyPlaying(runCatching { controller?.playbackState?.state }.getOrNull())
        if (playing && controller != null) {
            startProgressTicker()
        } else {
            stopProgressTicker()
        }
    }

    private fun extractTrackKey(meta: MediaMetadata?): String {
        if (meta == null) return ""
        val rawTitle = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: return ""
        val rawArtist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        return TrackUtils.normalizeTrackKey(rawTitle, rawArtist)
    }

    private fun startProgressTicker() {
        if (progressTickerJob?.isActive == true) return
        progressTickerJob = serviceScope.launch {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            while (isActive) {
                delay(SIM_TICK_MS)
                val ctrl = activeController ?: break
                elapsedSinceRealSyncMs += SIM_TICK_MS
                val shouldRealSync = elapsedSinceRealSyncMs >= REAL_SYNC_MS
                // Simulation locale pure chaque seconde écran allumé (aucun appel MediaSession ni disque)
                if (pm?.isInteractive != false) {
                    if (shouldRealSync) {
                        elapsedSinceRealSyncMs = 0L
                        val stillPlaying = isActivelyPlaying(runCatching { ctrl.playbackState?.state }.getOrNull())
                        // syncFromControllerSuspend appelle déjà updateAll() uniquement si dérive ≥ 1,5 s ou changement d'état/piste
                        syncFromControllerSuspend(applicationContext, ctrl)
                        MusicRepository.emitProgressTick()
                        if (!stillPlaying) break
                    } else {
                        MusicRepository.emitProgressTick()
                    }
                } else if (shouldRealSync) {
                    // Écran éteint : vérifie seulement si la lecture s'est arrêtée pour couper la boucle proprement
                    elapsedSinceRealSyncMs = 0L
                    if (!isActivelyPlaying(runCatching { ctrl.playbackState?.state }.getOrNull())) {
                        syncFromControllerSuspend(applicationContext, ctrl)
                        break
                    }
                }
            }
            progressTickerJob = null
        }
    }

    private fun stopProgressTicker() {
        progressTickerJob?.cancel()
        progressTickerJob = null
        elapsedSinceRealSyncMs = 0L
    }

    private fun detachListeners() {
        stopProgressTicker()
        attachController(null)
        if (screenOnReceiverRegistered) {
            runCatching { unregisterReceiver(screenOnReceiver) }
            screenOnReceiverRegistered = false
        }
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) { }
        mediaSessionManager = null
    }

    companion object {
        private const val SIM_TICK_MS = 1_000L
        private const val REAL_SYNC_MS = 10_000L

        private fun scoreController(controller: MediaController): Int {
            val pbState = runCatching { controller.playbackState }.getOrNull()
            val stateScore = when (pbState?.state) {
                PlaybackState.STATE_PLAYING,
                PlaybackState.STATE_BUFFERING,
                PlaybackState.STATE_CONNECTING -> 40
                PlaybackState.STATE_PAUSED -> 30
                PlaybackState.STATE_STOPPED,
                PlaybackState.STATE_FAST_FORWARDING,
                PlaybackState.STATE_REWINDING,
                PlaybackState.STATE_SKIPPING_TO_NEXT,
                PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
                PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> 20
                null,
                PlaybackState.STATE_NONE,
                PlaybackState.STATE_ERROR -> 0
                else -> 10
            }
            val actions = pbState?.actions ?: 0L
            val actionScore =
                (if ((actions and PlaybackState.ACTION_PLAY_FROM_URI) != 0L) 4 else 0) +
                    (if ((actions and PlaybackState.ACTION_PLAY_FROM_SEARCH) != 0L) 2 else 0)
            val metaScore = if (runCatching { controller.metadata }.getOrNull() != null) 1 else 0
            val ytmTieBreak = if (controller.packageName == TrackConstants.YTM_PACKAGE) 1 else 0
            return stateScore * 10 + actionScore + metaScore + ytmTieBreak
        }

        /** Retourne le contrôleur autorisé par [config] ayant le meilleur score (en lecture > pause > capacités). */
        fun pickBestController(
            controllers: List<MediaController>?,
            config: WidgetConfig
        ): MediaController? {
            if (controllers.isNullOrEmpty()) return null
            return controllers
                .filter { config.isPackageAllowed(it.packageName) }
                .maxByOrNull { scoreController(it) }
        }

        fun pickBestControllerForPackage(
            controllers: List<MediaController>?,
            packageName: String
        ): MediaController? {
            if (controllers.isNullOrEmpty()) return null
            return controllers
                .filter { it.packageName == packageName }
                .maxByOrNull { scoreController(it) }
        }

        fun pickBestYtmController(controllers: List<MediaController>?): MediaController? =
            pickBestControllerForPackage(controllers, TrackConstants.YTM_PACKAGE)

        fun getActivePlayerController(context: Context): MediaController? {
            return try {
                val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                val component = ComponentName(context, MusicListenerService::class.java)
                val config = WidgetConfigStore.get(context)
                pickBestController(manager.getActiveSessions(component), config)
            } catch (_: Exception) {
                null
            }
        }

        fun getControllerForPackage(context: Context, packageName: String): MediaController? {
            return try {
                val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
                val component = ComponentName(context, MusicListenerService::class.java)
                pickBestControllerForPackage(manager.getActiveSessions(component), packageName)
            } catch (_: Exception) {
                null
            }
        }

        fun getYtmController(context: Context): MediaController? =
            getControllerForPackage(context, TrackConstants.YTM_PACKAGE)

        fun isActivelyPlaying(state: Int?): Boolean =
            state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

        fun isPlayingOrTransitioning(state: Int?): Boolean =
            state == PlaybackState.STATE_PLAYING ||
                state == PlaybackState.STATE_BUFFERING ||
                state == PlaybackState.STATE_CONNECTING

        /** Bascule lecture/pause sur la session média active et retourne le nouvel état (`null` si aucune session). */
        fun togglePlayPause(context: Context): Boolean? {
            val controller = getActivePlayerController(context) ?: return null
            val playing = isActivelyPlaying(controller.playbackState?.state)
            if (playing) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
            return !playing
        }

        suspend fun syncWithActiveMediaSessionSuspend(context: Context): Boolean {
            val controller = getActivePlayerController(context)
            return syncFromControllerSuspend(context.applicationContext, controller)
        }

        private suspend fun syncFromControllerSuspend(
            context: Context,
            controller: MediaController?
        ): Boolean {
            if (controller == null) return false
            val meta = try {
                controller.metadata
            } catch (_: Exception) {
                null
            } ?: return false

            val rawTitle = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: return false
            val rawArtist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                ?: ""

            val (title, artist) = if (rawArtist.isBlank()) {
                val split = TrackUtils.splitArtistAndTitle(rawTitle)
                if (split != null) split.second to split.first else rawTitle to TrackConstants.UNKNOWN_ARTIST
            } else {
                rawTitle to rawArtist
            }

            val pbState = runCatching { controller.playbackState }.getOrNull()
            val playing = isActivelyPlaying(pbState?.state)
            val durationMs = runCatching { meta.getLong(MediaMetadata.METADATA_KEY_DURATION) }
                .getOrDefault(0L)
                .coerceAtLeast(0L)
            val rawPos = (pbState?.position ?: 0L).coerceAtLeast(0L)
            val lastUpdateRealtime = pbState?.lastPositionUpdateTime ?: 0L
            val speed = pbState?.playbackSpeed?.takeIf { it > 0f } ?: 1f
            val positionMs = if (playing && lastUpdateRealtime > 0L) {
                val delta = (SystemClock.elapsedRealtime() - lastUpdateRealtime).coerceAtLeast(0L)
                val est = rawPos + (delta * speed).toLong()
                if (durationMs > 0L) est.coerceIn(0L, durationMs) else est
            } else {
                if (durationMs > 0L) rawPos.coerceIn(0L, durationMs) else rawPos
            }
            val sourcePackage = controller.packageName ?: TrackConstants.YTM_PACKAGE

            val normKey = TrackUtils.normalizeTrackKey(title, artist)
            val (prevKey, hasPrevCover, _) = MusicRepository.getCurrentTrackKeyAndCoverStatus(context)
            val isSameTrack = prevKey == normKey

            val directBmp = try {
                meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            } catch (_: Exception) {
                null
            }

            val coverUpdate: CoverUpdate = when {
                directBmp != null && !directBmp.isRecycled -> {
                    if (isSameTrack && hasPrevCover) CoverUpdate.Keep else CoverUpdate.Provided(directBmp)
                }
                isSameTrack && hasPrevCover -> CoverUpdate.Keep
                else -> {
                    val uriStr = meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                        ?: meta.getString(MediaMetadata.METADATA_KEY_ART_URI)
                    val loaded = resolveCoverFromUri(context, uriStr)
                    when {
                        loaded != null -> CoverUpdate.Provided(loaded)
                        !isSameTrack -> CoverUpdate.Clear
                        else -> CoverUpdate.Keep
                    }
                }
            }

            val changed = MusicRepository.savePlaybackState(
                context = context,
                title = title,
                artist = artist,
                playing = playing,
                coverUpdate = coverUpdate,
                positionMs = positionMs,
                durationMs = durationMs,
                sourcePackage = sourcePackage
            )
            if (changed) {
                YtmGlanceWidget().updateAll(context)
                CtrlMusicTileService.requestTileUpdate(context)
            }
            return changed
        }

        private suspend fun resolveCoverFromUri(context: Context, uriString: String?): Bitmap? {
            if (uriString.isNullOrBlank()) return null
            return try {
                val uri = Uri.parse(uriString)
                when (uri.scheme?.lowercase()) {
                    "https" -> {
                        if (!SecurityUtils.isSafeHttpsUrlSyntax(uriString)) return null
                        MusicRepository.downloadBitmapFromUrl(uriString)
                    }
                    "content" -> context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = SecurityUtils.readBytesWithLimit(stream, 4 * 1024 * 1024) ?: return null
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                        var sample = 1
                        val minSide = minOf(bounds.outWidth, bounds.outHeight)
                        while ((minSide / 2) / sample >= TrackConstants.COVER_SIZE_PX) {
                            sample *= 2
                        }
                        val opts = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    }
                    else -> null
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
