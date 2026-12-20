package com.ytm.cmdwidget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tuile Quick Settings Android affichant le titre courant et permettant de basculer
 * lecture/pause depuis le panneau déroulant. Si aucun lecteur actif n'est détecté,
 * un appui ouvre YouTube Music (ou CTRL_MUSIC en repli).
 */
class CtrlMusicTileService : TileService() {

    private var tileScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        tileScope?.cancel()
        tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        refreshTileAsync()
    }

    override fun onStopListening() {
        tileScope?.cancel()
        tileScope = null
        super.onStopListening()
    }

    override fun onDestroy() {
        tileScope?.cancel()
        tileScope = null
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val scope = tileScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO).also { tileScope = it }
        scope.launch {
            val toggled = MusicListenerService.togglePlayPause(applicationContext)
            if (toggled != null) {
                MusicRepository.updatePlayingFlag(applicationContext, toggled)
                YtmGlanceWidget().updateAll(applicationContext)
                updateTileUi(
                    isPlaying = toggled,
                    title = MusicRepository.getCurrentTitle(applicationContext),
                    subtitle = if (toggled) "En lecture" else "En pause"
                )
                delay(350)
                MusicListenerService.syncWithActiveMediaSessionSuspend(applicationContext)
                refreshTileSync()
            } else {
                val launchIntent = packageManager.getLaunchIntentForPackage(TrackConstants.YTM_PACKAGE)
                    ?: Intent(applicationContext, MainActivity::class.java)
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                launchFromTile(launchIntent)
            }
        }
    }

    private fun launchFromTile(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching { startActivityAndCollapse(pending) }
        } else {
            launchLegacyFromTile(intent)
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchLegacyFromTile(intent: Intent) {
        runCatching { startActivityAndCollapse(intent) }
    }

    private fun refreshTileAsync() {
        tileScope?.launch {
            refreshTileSync()
        }
    }

    private suspend fun refreshTileSync() {
        val state = runCatching { MusicRepository.loadWidgetUiState(applicationContext) }.getOrNull()
        if (state == null) {
            updateTileUi(isPlaying = false, title = "CTRL_MUSIC", subtitle = "Ouvrir")
            return
        }
        val playback = state.playback
        val hasTrack = playback.title.isNotBlank() && playback.title != TrackConstants.DEFAULT_TITLE
        val label = if (hasTrack) playback.title else "CTRL_MUSIC"
        val sub = when {
            playback.isPlaying && hasTrack -> playback.artist
            hasTrack -> "Pause · ${playback.artist}"
            else -> "Appuyer pour lire"
        }
        updateTileUi(isPlaying = playback.isPlaying, title = label, subtitle = sub)
    }

    private fun updateTileUi(isPlaying: Boolean, title: String, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = if (isPlaying) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = title.take(28)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle.take(28)
        }
        runCatching { tile.updateTile() }
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, CtrlMusicTileService::class.java)
                )
            }
        }
    }
}
