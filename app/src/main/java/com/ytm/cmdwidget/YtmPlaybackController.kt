package com.ytm.cmdwidget

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import java.net.URLEncoder

enum class YtmPlayResult {
    SENT_BACKGROUND,
    OPENED_APP,
    FAILED
}

enum class YtmBackgroundStrategy {
    URI,
    SEARCH
}

/**
 * Orchestre le lancement de morceaux et la récupération des contrôleurs média actifs.
 * Tente d'abord une lecture en arrière-plan via la MediaSession YouTube Music (`playFromUri`
 * puis `playFromSearch`), puis ouvre l'application en dernier recours.
 */
object YtmPlaybackController {
    const val LOG_TAG = "YtmPlay"
    private const val YTM_PACKAGE = "com.google.android.apps.youtube.music"

    /** Lance un morceau silencieusement sur [targetPackage] si une session média répond, sinon ouvre l'app choisie. */
    fun playOrOpen(
        context: Context,
        title: String,
        artist: String,
        videoId: String? = null,
        targetPackage: String = WidgetConfigStore.get(context).effectiveLaunchPackage(),
        listenerServiceClass: Class<*> = MusicListenerService::class.java
    ): YtmPlayResult {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        val query = listOf(cleanArtist, cleanTitle)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()

        if (query.isBlank() && videoId.isNullOrBlank()) {
            return YtmPlayResult.FAILED
        }

        val resolvedPkg = targetPackage.takeIf { it in WidgetConfigStore.KNOWN_PLAYER_PACKAGES }
            ?: TrackConstants.YTM_PACKAGE

        // 1. Si le service ciblé a déjà une session média active -> lecture silencieuse
        val activeController = findActiveControllerForPackage(context, resolvedPkg, listenerServiceClass)
        Log.d(
            LOG_TAG,
            "playOrOpen '$cleanTitle' -> $resolvedPkg | ${formatSessionDiagnostics(context, activeController, resolvedPkg, listenerServiceClass)}"
        )
        if (activeController != null) {
            val strategies = getAvailableBackgroundStrategies(activeController, videoId, resolvedPkg)
            for (strategy in strategies) {
                if (dispatchBackgroundPlay(activeController, strategy, cleanTitle, cleanArtist, videoId)) {
                    return YtmPlayResult.SENT_BACKGROUND
                }
            }
        }

        // 2. Sinon -> ouverture directe dans le service de streaming sélectionné
        return if (openStreamingApp(context, resolvedPkg, cleanTitle, cleanArtist, videoId)) {
            YtmPlayResult.OPENED_APP
        } else {
            YtmPlayResult.FAILED
        }
    }

    fun findActiveControllerForPackage(
        context: Context,
        packageName: String,
        listenerServiceClass: Class<*> = MusicListenerService::class.java
    ): MediaController? {
        if (!isNotificationListenerEnabled(context)) return null
        val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return null
        val component = ComponentName(context, listenerServiceClass)
        return runCatching {
            MusicListenerService.pickBestControllerForPackage(msm.getActiveSessions(component), packageName)
        }.getOrNull()
    }

    fun findActiveYtmController(
        context: Context,
        listenerServiceClass: Class<*> = MusicListenerService::class.java
    ): MediaController? = findActiveControllerForPackage(context, YTM_PACKAGE, listenerServiceClass)

    fun findActivePlayerController(
        context: Context,
        listenerServiceClass: Class<*> = MusicListenerService::class.java
    ): MediaController? {
        if (!isNotificationListenerEnabled(context)) return null
        val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return null
        val component = ComponentName(context, listenerServiceClass)
        val config = WidgetConfigStore.get(context)
        return runCatching {
            MusicListenerService.pickBestController(msm.getActiveSessions(component), config)
        }.getOrNull()
    }

    /** Liste les stratégies de lecture silencieuse supportées par le [controller] selon ses flags d'actions. */
    fun getAvailableBackgroundStrategies(
        controller: MediaController,
        videoId: String?,
        targetPackage: String = YTM_PACKAGE
    ): List<YtmBackgroundStrategy> {
        val actions = runCatching { controller.playbackState?.actions }.getOrNull() ?: 0L
        val canUri = targetPackage == YTM_PACKAGE &&
            SecurityUtils.isValidYoutubeVideoId(videoId) &&
            (actions and PlaybackState.ACTION_PLAY_FROM_URI) != 0L
        val canSearch = actions == 0L || (actions and PlaybackState.ACTION_PLAY_FROM_SEARCH) != 0L
        return buildList {
            if (canUri) add(YtmBackgroundStrategy.URI)
            if (canSearch) add(YtmBackgroundStrategy.SEARCH)
        }
    }

    fun dispatchBackgroundPlay(
        controller: MediaController,
        strategy: YtmBackgroundStrategy,
        title: String,
        artist: String,
        videoId: String?
    ): Boolean {
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        val query = listOf(cleanArtist, cleanTitle)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()

        return when (strategy) {
            YtmBackgroundStrategy.URI -> {
                val cleanId = videoId?.trim().orEmpty()
                if (!SecurityUtils.isValidYoutubeVideoId(cleanId)) return false
                val uri = Uri.parse("https://music.youtube.com/watch?v=$cleanId")
                runCatching {
                    controller.transportControls.playFromUri(uri, Bundle())
                    Log.d(LOG_TAG, "Dispatched playFromUri($uri)")
                }.onFailure {
                    Log.w(LOG_TAG, "playFromUri failed: ${it.message}")
                }.isSuccess
            }

            YtmBackgroundStrategy.SEARCH -> {
                if (query.isBlank()) return false
                val extras = Bundle().apply {
                    putString(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
                    if (cleanArtist.isNotBlank()) putString(MediaStore.EXTRA_MEDIA_ARTIST, cleanArtist)
                    if (cleanTitle.isNotBlank()) putString(MediaStore.EXTRA_MEDIA_TITLE, cleanTitle)
                    putString(SearchManager.QUERY, query)
                }
                runCatching {
                    controller.transportControls.playFromSearch(query, extras)
                    Log.d(LOG_TAG, "Dispatched playFromSearch('$query')")
                }.onFailure {
                    Log.w(LOG_TAG, "playFromSearch failed: ${it.message}")
                }.isSuccess
            }
        }
    }

    /** Ouvre le service de streaming ciblé via intention média, deep-link de recherche, ou lancement simple. */
    fun openStreamingApp(
        context: Context,
        targetPackage: String,
        title: String,
        artist: String,
        videoId: String?
    ): Boolean {
        if (targetPackage == YTM_PACKAGE) {
            return openYouTubeMusic(context, title, artist, videoId)
        }
        val pm = context.packageManager
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        val query = listOf(cleanArtist, cleanTitle)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()

        // 1. Intention standard Android de lecture/recherche ciblant explicitement l'app choisie
        if (query.isNotBlank()) {
            val searchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(targetPackage)
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
                if (cleanArtist.isNotBlank()) putExtra(MediaStore.EXTRA_MEDIA_ARTIST, cleanArtist)
                if (cleanTitle.isNotBlank()) putExtra(MediaStore.EXTRA_MEDIA_TITLE, cleanTitle)
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (searchIntent.resolveActivity(pm) != null &&
                runCatching { context.startActivity(searchIntent) }.isSuccess
            ) {
                return true
            }
        }

        // 2. Deep-link de recherche spécifique au service, restreint à son package
        if (query.isNotBlank()) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val deepLink = when (targetPackage) {
                "com.spotify.music" -> "spotify:search:$encoded"
                else -> webSearchUrlFor(targetPackage, cleanTitle, cleanArtist, videoId)
            }
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)).apply {
                setPackage(targetPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (viewIntent.resolveActivity(pm) != null &&
                runCatching { context.startActivity(viewIntent) }.isSuccess
            ) {
                return true
            }
        }

        // 3. Repli : simple ouverture de l'application sélectionnée
        val launchIntent = pm.getLaunchIntentForPackage(targetPackage)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        return runCatching { context.startActivity(launchIntent) }.isSuccess
    }

    /** URL web de repli correspondant au service de streaming sélectionné. */
    fun webSearchUrlFor(
        targetPackage: String,
        title: String,
        artist: String,
        videoId: String? = null
    ): String {
        val query = listOf(artist.trim(), title.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        val encoded = URLEncoder.encode(query, "UTF-8")
        return when (targetPackage) {
            "com.spotify.music" -> "https://open.spotify.com/search/$encoded"
            "deezer.android.app" -> "https://www.deezer.com/search/$encoded"
            "com.aspiro.tidal" -> "https://listen.tidal.com/search?q=$encoded"
            "com.qobuz.music" -> "https://play.qobuz.com/search?q=$encoded"
            "com.apple.android.music" -> "https://music.apple.com/search?term=$encoded"
            else -> if (SecurityUtils.isValidYoutubeVideoId(videoId)) {
                "https://music.youtube.com/watch?v=${videoId!!.trim()}"
            } else {
                "https://music.youtube.com/search?q=$encoded"
            }
        }
    }

    /** Ouvre YouTube Music via lien direct vidéo, intention de recherche média, ou simple lancement d'app. */
    fun openYouTubeMusic(
        context: Context,
        title: String,
        artist: String,
        videoId: String?
    ): Boolean {
        val pm = context.packageManager
        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        val query = listOf(cleanArtist, cleanTitle)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()

        if (SecurityUtils.isValidYoutubeVideoId(videoId)) {
            val viewIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://music.youtube.com/watch?v=${videoId!!.trim()}")
            ).apply {
                setPackage(YTM_PACKAGE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (runCatching { context.startActivity(viewIntent) }.isSuccess) return true
        }

        if (query.isNotBlank()) {
            val searchIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(YTM_PACKAGE)
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
                if (cleanArtist.isNotBlank()) putExtra(MediaStore.EXTRA_MEDIA_ARTIST, cleanArtist)
                if (cleanTitle.isNotBlank()) putExtra(MediaStore.EXTRA_MEDIA_TITLE, cleanTitle)
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            if (searchIntent.resolveActivity(pm) != null &&
                runCatching { context.startActivity(searchIntent) }.isSuccess
            ) {
                return true
            }
        }

        val launchIntent = pm.getLaunchIntentForPackage(YTM_PACKAGE)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        return runCatching { context.startActivity(launchIntent) }.isSuccess
    }

    fun formatSessionDiagnostics(
        context: Context,
        controller: MediaController?,
        targetPackage: String = YTM_PACKAGE,
        listenerServiceClass: Class<*> = MusicListenerService::class.java
    ): String {
        val listenerOk = isNotificationListenerEnabled(context)
        val sessionCount = if (listenerOk) {
            runCatching {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                val component = ComponentName(context, listenerServiceClass)
                msm?.getActiveSessions(component)?.count { it.packageName == targetPackage } ?: 0
            }.getOrDefault(-1)
        } else {
            -1
        }
        if (controller == null) {
            return "listener=$listenerOk pkg=$targetPackage sessions=$sessionCount ctrl=null"
        }
        val pb = runCatching { controller.playbackState }.getOrNull()
        val stateName = when (pb?.state) {
            PlaybackState.STATE_PLAYING -> "PLAYING"
            PlaybackState.STATE_PAUSED -> "PAUSED"
            PlaybackState.STATE_BUFFERING -> "BUFFERING"
            PlaybackState.STATE_CONNECTING -> "CONNECTING"
            PlaybackState.STATE_STOPPED -> "STOPPED"
            PlaybackState.STATE_ERROR -> "ERROR"
            PlaybackState.STATE_NONE -> "NONE"
            null -> "NULL"
            else -> "STATE_${pb.state}"
        }
        val actions = pb?.actions ?: 0L
        val canUri = (actions and PlaybackState.ACTION_PLAY_FROM_URI) != 0L
        val canSearch = (actions and PlaybackState.ACTION_PLAY_FROM_SEARCH) != 0L
        val canMediaId = (actions and PlaybackState.ACTION_PLAY_FROM_MEDIA_ID) != 0L
        val curTitle = runCatching {
            controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        }.getOrNull().orEmpty()
        return "listener=$listenerOk ytmSessions=$sessionCount state=$stateName actions=0x${actions.toString(16)} uri=$canUri search=$canSearch mediaId=$canMediaId title='$curTitle'"
    }
}
