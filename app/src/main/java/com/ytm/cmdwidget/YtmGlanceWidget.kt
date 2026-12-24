package com.ytm.cmdwidget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentHeight
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

class YtmWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = YtmGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        SuggestionsWorker.schedulePeriodic(context)
        SuggestionsWorker.enqueuePreloadAllStyles(context)
    }
}

/**
 * Widget Android Jetpack Glance (`SizeMode.Exact`) s'adaptant automatiquement au format :
 * - Compact (< 195 dp) : mini lecteur, barre dot-matrix, contrôles et onglets de styles.
 * - Étendu (≥ 195 dp) : lecteur double-bloc, titre matriciel, Radio similaire (`≈`) et 4 pochettes.
 * Chaque interaction passe par une [ActionCallback] dédiée en bas de fichier.
 */
class YtmGlanceWidget : GlanceAppWidget() {

    companion object {
        val PARAM_STYLE = ActionParameters.Key<String>("style")
        val PARAM_SLOT_INDEX = ActionParameters.Key<Int>("slot_index")
        val PARAM_LAUNCH_PACKAGE = ActionParameters.Key<String>("launch_package")
    }

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialState = MusicRepository.loadWidgetUiState(context)
        val initialConfig = WidgetConfigStore.get(context)

        val needsBackgroundPrep = initialState.suggestions.any { (track, bmp) ->
            bmp == null || DeezerRecommendationEngine.needsYoutubeIdPrefetch(context, track.videoId)
        }
        if (needsBackgroundPrep) {
            SuggestionsWorker.enqueue(context, initialState.activeStyle, forceNetwork = false)
        }

        provideContent {
            val state by MusicRepository.observeWidgetUiState(context)
                .collectAsState(initial = initialState)
            val config by WidgetConfigStore.observe(context)
                .collectAsState(initial = initialConfig)
            val progressTick by MusicRepository.progressTickMs.collectAsState()
            val servicePickerOpen by MusicRepository.servicePickerOpen.collectAsState()
            val isCompact = LocalSize.current.height < 195.dp

            WidgetRoot(
                state = state,
                config = config,
                isCompact = isCompact,
                progressTickMs = progressTick,
                servicePickerOpen = servicePickerOpen
            )
        }
    }

    @Composable
    private fun WidgetRoot(
        state: WidgetUiState,
        config: WidgetConfig,
        isCompact: Boolean,
        progressTickMs: Long,
        servicePickerOpen: Boolean
    ) {
        val cmdGreen = Color(config.themePreset.accentArgb)
        val cmdGreenText = Color(config.themePreset.accentTextArgb)
        val textPrimary = Color(0xFFF5F5F5)
        val textMuted = Color(0xFFB4B4B4)
        val cardSurface = Color(state.playback.ambientColor)
        val borderColor = Color(state.playback.borderColor)
        val pillColor = Color(state.playback.pillColor)

        if (isCompact) {
            CompactWidgetLayout(
                state = state,
                config = config,
                progressTickMs = progressTickMs,
                servicePickerOpen = servicePickerOpen,
                cmdGreen = cmdGreen,
                cmdGreenText = cmdGreenText,
                textPrimary = textPrimary,
                textMuted = textMuted,
                cardSurface = cardSurface,
                pillColor = pillColor,
                borderColor = borderColor
            )
        } else {
            ExpandedWidgetLayout(
                state = state,
                config = config,
                progressTickMs = progressTickMs,
                servicePickerOpen = servicePickerOpen,
                cmdGreen = cmdGreen,
                cmdGreenText = cmdGreenText,
                textPrimary = textPrimary,
                textMuted = textMuted,
                cardSurface = cardSurface,
                pillColor = pillColor,
                borderColor = borderColor
            )
        }
    }

    @Composable
    private fun DotMatrixTitleImage(
        title: String,
        maxWidthDp: Float,
        textColor: Color,
        preserveAccents: Boolean,
        showOffDots: Boolean,
        dotDensity: DotDensity
    ) {
        val context = LocalContext.current
        val density = context.resources.displayMetrics.density
        val titleBmp = remember(title, maxWidthDp, textColor, preserveAccents, showOffDots, dotDensity) {
            DotMatrixRenderer.renderTitleBitmap(
                context = context,
                rawText = title,
                maxWidthDp = maxWidthDp.coerceAtLeast(80f),
                textColor = textColor.toArgb(),
                offDotColor = if (showOffDots) 0x1AFFFFFF else 0x00000000,
                preserveAccents = preserveAccents,
                dotDensity = dotDensity
            )
        }
        Image(
            provider = ImageProvider(titleBmp),
            contentDescription = title,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier
                .width((titleBmp.width / density).dp)
                .height((titleBmp.height / density).dp)
        )
    }

    @Composable
    private fun DotMatrixProgressRow(
        playback: PlaybackSnapshot,
        progressTickMs: Long,
        barWidthDp: Float,
        accentColor: Color,
        textMuted: Color,
        showOffDots: Boolean,
        dotDensity: DotDensity,
        showTimestamps: Boolean
    ) {
        val context = LocalContext.current
        val density = context.resources.displayMetrics.density
        val livePos = TrackUtils.computeLivePositionMs(
            positionMs = playback.positionMs,
            durationMs = playback.durationMs,
            updatedAtMs = playback.positionUpdatedAtMs,
            isPlaying = playback.isPlaying,
            nowMs = maxOf(progressTickMs, System.currentTimeMillis())
        )
        val fraction = if (playback.durationMs > 0L) {
            (livePos.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val reservedForText = if (showTimestamps && playback.durationMs > 0L) 66f else 0f
        val effectiveWidthDp = (barWidthDp - reservedForText).coerceAtLeast(52f)
        val barStep = (fraction * effectiveWidthDp.coerceAtLeast(1f)).toInt()
        val progressBmp = remember(effectiveWidthDp, barStep, accentColor, showOffDots, dotDensity) {
            DotMatrixRenderer.renderProgressBarBitmap(
                context = context,
                widthDp = effectiveWidthDp,
                progress = fraction,
                accentColor = accentColor.toArgb(),
                offDotColor = if (showOffDots) 0x26FFFFFF else 0x14FFFFFF,
                dotDensity = dotDensity
            )
        }
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                provider = ImageProvider(progressBmp),
                contentDescription = if (playback.durationMs > 0L) {
                    "${TrackUtils.formatDurationMs(livePos)} sur ${TrackUtils.formatDurationMs(playback.durationMs)}"
                } else {
                    "Barre de lecture"
                },
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier
                    .width((progressBmp.width / density).dp)
                    .height((progressBmp.height / density).dp)
            )
            if (showTimestamps && playback.durationMs > 0L) {
                Spacer(modifier = GlanceModifier.defaultWeight())
                Text(
                    text = "${TrackUtils.formatDurationMs(livePos)}/${TrackUtils.formatDurationMs(playback.durationMs)}",
                    maxLines = 1,
                    style = TextStyle(
                        color = ColorProvider(textMuted),
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }
        }
    }

    @Composable
    private fun CompactWidgetLayout(
        state: WidgetUiState,
        config: WidgetConfig,
        progressTickMs: Long,
        servicePickerOpen: Boolean,
        cmdGreen: Color,
        cmdGreenText: Color,
        textPrimary: Color,
        textMuted: Color,
        cardSurface: Color,
        pillColor: Color,
        borderColor: Color
    ) {
        val widgetSize = LocalSize.current
        val availablePlayers = config.availableTargetPlayers()
        val launchPkg = config.effectiveLaunchPackage()
        Box(
            modifier = GlanceModifier
                .fillMaxWidth()
                .wrapContentHeight()
                .background(borderColor)
                .cornerRadius(20.dp)
                .padding(1.dp)
        ) {
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(cardSurface)
                    .cornerRadius(19.dp)
                    .padding(horizontal = 9.dp, vertical = 8.dp)
            ) {
                val pending = state.pendingDislike
                if (pending != null) {
                    DislikeConfirmBlock(pending, cmdGreen, cmdGreenText, textPrimary, textMuted, pillColor)
                } else {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlbumArtBox(
                            playback = state.playback,
                            sizeDp = 58,
                            cmdGreen = cmdGreen,
                            borderColor = borderColor
                        )
                        Spacer(modifier = GlanceModifier.width(9.dp))
                        Column(
                            modifier = GlanceModifier.defaultWeight(),
                            horizontalAlignment = Alignment.Start
                        ) {
                            DotMatrixTitleImage(
                                title = state.playback.title,
                                maxWidthDp = widgetSize.width.value - 96f,
                                textColor = textPrimary,
                                preserveAccents = config.preserveDotAccents,
                                showOffDots = config.showOffDots,
                                dotDensity = config.dotDensity
                            )
                            Text(
                                text = state.playback.artist,
                                maxLines = 1,
                                style = TextStyle(
                                    color = ColorProvider(textMuted),
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            )
                            if (state.playback.durationMs > 0L) {
                                Spacer(modifier = GlanceModifier.height(2.dp))
                                DotMatrixProgressRow(
                                    playback = state.playback,
                                    progressTickMs = progressTickMs,
                                    barWidthDp = widgetSize.width.value - 98f,
                                    accentColor = cmdGreenText,
                                    textMuted = textMuted,
                                    showOffDots = config.showOffDots,
                                    dotDensity = config.dotDensity,
                                    showTimestamps = true
                                )
                            }
                            Spacer(modifier = GlanceModifier.height(4.dp))
                            Row(
                                modifier = GlanceModifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ControlPill("<<", pillColor, textPrimary, actionRunCallback<PrevAction>(), heightDp = 32, fontSizeSp = 10)
                                Spacer(modifier = GlanceModifier.width(4.dp))
                                ControlPill(
                                    if (state.playback.isPlaying) "II" else "▶",
                                    cmdGreen,
                                    Color.Black,
                                    actionRunCallback<PlayPauseAction>(),
                                    heightDp = 32,
                                    fontSizeSp = 11
                                )
                                Spacer(modifier = GlanceModifier.width(4.dp))
                                ControlPill(">>", pillColor, textPrimary, actionRunCallback<NextAction>(), heightDp = 32, fontSizeSp = 10)
                                Spacer(modifier = GlanceModifier.width(4.dp))
                                ControlPill(
                                    if (state.isLiked) "♥" else "♡",
                                    pillColor,
                                    if (state.isLiked) cmdGreenText else textMuted,
                                    actionRunCallback<ToggleLikeAction>(),
                                    heightDp = 32,
                                    fontSizeSp = 13
                                )
                                Spacer(modifier = GlanceModifier.width(4.dp))
                                ControlPill(
                                    "✕",
                                    pillColor,
                                    textMuted,
                                    actionRunCallback<RequestDislikeAction>(),
                                    heightDp = 32,
                                    fontSizeSp = 12
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = GlanceModifier.height(6.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = GlanceModifier.defaultWeight()) {
                        StyleChipsRow(
                            activeStyle = state.activeStyle,
                            styles = config.enabledStyles(),
                            cmdGreen = cmdGreen,
                            pillColor = pillColor,
                            textMuted = textMuted,
                            chipHeightDp = 30
                        )
                    }
                    if (availablePlayers.size > 1) {
                        Spacer(modifier = GlanceModifier.width(4.dp))
                        ServicePickerPill(
                            activePackage = launchPkg,
                            canSwitch = true,
                            isOpen = servicePickerOpen,
                            cmdGreen = cmdGreen,
                            cmdGreenText = cmdGreenText,
                            pillColor = pillColor,
                            heightDp = 30
                        )
                    }
                }
                if (servicePickerOpen && availablePlayers.size > 1) {
                    Spacer(modifier = GlanceModifier.height(5.dp))
                    ServicePickerDropdownRow(
                        players = availablePlayers,
                        activePackage = launchPkg,
                        cmdGreen = cmdGreen,
                        pillColor = pillColor,
                        textMuted = textMuted
                    )
                }
            }
        }
    }

    @Composable
    private fun ExpandedWidgetLayout(
        state: WidgetUiState,
        config: WidgetConfig,
        progressTickMs: Long,
        servicePickerOpen: Boolean,
        cmdGreen: Color,
        cmdGreenText: Color,
        textPrimary: Color,
        textMuted: Color,
        cardSurface: Color,
        pillColor: Color,
        borderColor: Color
    ) {
        val widgetSize = LocalSize.current
        val maxFromWidth = (widgetSize.width.value - 38f) / 4f
        val maxFromHeight = widgetSize.height.value - 234f
        val coverSizeDp = minOf(maxFromWidth, maxFromHeight).coerceIn(46f, 86f).dp
        val badgeLabel = config.findStyle(state.activeStyle)?.badgeLabel?.uppercase(Locale.FRENCH)
            ?: state.activeStyle.uppercase(Locale.FRENCH)
        val availablePlayers = config.availableTargetPlayers()
        val launchPkg = config.effectiveLaunchPackage()

        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .wrapContentHeight()
                .background(Color.Transparent)
        ) {
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(borderColor)
                    .cornerRadius(22.dp)
                    .padding(1.dp)
            ) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(cardSurface)
                        .cornerRadius(21.dp)
                        .padding(horizontal = 9.dp, vertical = 8.dp)
                ) {
                    val pending = state.pendingDislike
                    if (pending != null) {
                        DislikeConfirmBlock(pending, cmdGreen, cmdGreenText, textPrimary, textMuted, pillColor)
                    } else {
                        Row(
                            modifier = GlanceModifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = GlanceModifier
                                    .background(pillColor)
                                    .cornerRadius(8.dp)
                                    .clickable(actionStartActivity<MainActivity>())
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                val statusDot = if (state.playback.isPlaying) "●" else "○"
                                val radioLabel = state.radioLabel
                                val activeLabel = if (!radioLabel.isNullOrBlank()) {
                                    "RADIO · ${radioLabel.uppercase(Locale.FRENCH).take(10)}"
                                } else {
                                    badgeLabel.take(12)
                                }
                                val badgeSuffix = if (state.isRefreshing) " · SYNC" else ""
                                Text(
                                    text = "$statusDot $activeLabel$badgeSuffix",
                                    maxLines = 1,
                                    style = TextStyle(
                                        color = ColorProvider(cmdGreenText),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )
                            }

                            Spacer(modifier = GlanceModifier.width(5.dp))

                            ServicePickerPill(
                                activePackage = launchPkg,
                                canSwitch = availablePlayers.size > 1,
                                isOpen = servicePickerOpen,
                                cmdGreen = cmdGreen,
                                cmdGreenText = cmdGreenText,
                                pillColor = pillColor,
                                heightDp = 26
                            )

                            Spacer(modifier = GlanceModifier.defaultWeight())

                            val isRadioActive = !state.radioLabel.isNullOrBlank()
                            IconActionPill(
                                symbol = "≈",
                                bg = if (isRadioActive) cmdGreen else pillColor,
                                fg = if (isRadioActive) Color.Black else cmdGreenText,
                                widthDp = 34,
                                action = actionRunCallback<SimilarRadioAction>()
                            )
                            Spacer(modifier = GlanceModifier.width(4.dp))
                            IconActionPill(
                                symbol = if (state.isLiked) "♥" else "♡",
                                bg = pillColor,
                                fg = if (state.isLiked) cmdGreenText else textMuted,
                                widthDp = 34,
                                action = actionRunCallback<ToggleLikeAction>()
                            )
                            Spacer(modifier = GlanceModifier.width(4.dp))
                            IconActionPill(
                                symbol = "✕",
                                bg = pillColor,
                                fg = textMuted,
                                widthDp = 34,
                                action = actionRunCallback<RequestDislikeAction>()
                            )
                        }

                        if (servicePickerOpen && availablePlayers.size > 1) {
                            Spacer(modifier = GlanceModifier.height(5.dp))
                            ServicePickerDropdownRow(
                                players = availablePlayers,
                                activePackage = launchPkg,
                                cmdGreen = cmdGreen,
                                pillColor = pillColor,
                                textMuted = textMuted
                            )
                        }

                        Spacer(modifier = GlanceModifier.height(6.dp))

                        Row(
                            modifier = GlanceModifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtBox(
                                playback = state.playback,
                                sizeDp = 68,
                                cmdGreen = cmdGreen,
                                borderColor = borderColor
                            )

                            Spacer(modifier = GlanceModifier.width(10.dp))

                            Column(
                                modifier = GlanceModifier.defaultWeight(),
                                horizontalAlignment = Alignment.Start
                            ) {
                                DotMatrixTitleImage(
                                    title = state.playback.title,
                                    maxWidthDp = widgetSize.width.value - 108f,
                                    textColor = textPrimary,
                                    preserveAccents = config.preserveDotAccents,
                                    showOffDots = config.showOffDots,
                                    dotDensity = config.dotDensity
                                )

                                Text(
                                    text = state.playback.artist,
                                    maxLines = 1,
                                    style = TextStyle(
                                        color = ColorProvider(textMuted),
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                )

                                Spacer(modifier = GlanceModifier.height(3.dp))
                                DotMatrixProgressRow(
                                    playback = state.playback,
                                    progressTickMs = progressTickMs,
                                    barWidthDp = widgetSize.width.value - 110f,
                                    accentColor = cmdGreenText,
                                    textMuted = textMuted,
                                    showOffDots = config.showOffDots,
                                    dotDensity = config.dotDensity,
                                    showTimestamps = state.playback.durationMs > 0L
                                )

                                Spacer(modifier = GlanceModifier.height(4.dp))

                                Row(
                                    modifier = GlanceModifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ControlPill("<<", pillColor, textPrimary, actionRunCallback<PrevAction>(), heightDp = 32, fontSizeSp = 11)
                                    Spacer(modifier = GlanceModifier.width(5.dp))
                                    ControlPill(
                                        if (state.playback.isPlaying) "PAUSE" else "PLAY",
                                        cmdGreen,
                                        Color.Black,
                                        actionRunCallback<PlayPauseAction>(),
                                        heightDp = 32,
                                        fontSizeSp = 10
                                    )
                                    Spacer(modifier = GlanceModifier.width(5.dp))
                                    ControlPill(">>", pillColor, textPrimary, actionRunCallback<NextAction>(), heightDp = 32, fontSizeSp = 11)
                                    Spacer(modifier = GlanceModifier.width(5.dp))
                                    ControlPill(
                                        "↻",
                                        pillColor,
                                        if (state.isRefreshing) textMuted else cmdGreenText,
                                        actionRunCallback<RefreshSuggestionsAction>(),
                                        heightDp = 32,
                                        fontSizeSp = 15
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = GlanceModifier.height(6.dp))

            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(borderColor)
                    .cornerRadius(22.dp)
                    .padding(1.dp)
            ) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(cardSurface)
                        .cornerRadius(21.dp)
                        .padding(horizontal = 9.dp, vertical = 8.dp)
                ) {
                    StyleChipsRow(
                        activeStyle = state.activeStyle,
                        styles = config.enabledStyles(),
                        cmdGreen = cmdGreen,
                        pillColor = pillColor,
                        textMuted = textMuted,
                        chipHeightDp = 32
                    )

                    Spacer(modifier = GlanceModifier.height(7.dp))

                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        for (index in 0 until TrackConstants.SLOTS_COUNT) {
                            if (index > 0) Spacer(modifier = GlanceModifier.width(5.dp))
                            CoverSlot(
                                item = state.suggestions.getOrNull(index),
                                slotIndex = index,
                                coverSizeDp = coverSizeDp,
                                pillColor = pillColor,
                                borderColor = borderColor,
                                cmdGreenText = cmdGreenText,
                                textPrimary = textPrimary,
                                textMuted = textMuted
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun DislikeConfirmBlock(
        pending: PendingDislike,
        cmdGreen: Color,
        cmdGreenText: Color,
        textPrimary: Color,
        textMuted: Color,
        pillColor: Color
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(pillColor)
                .cornerRadius(14.dp)
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "[ EXCLURE CE MORCEAU ? ]",
                style = TextStyle(
                    color = ColorProvider(cmdGreenText),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            )
            Spacer(modifier = GlanceModifier.height(5.dp))
            Text(
                text = pending.title,
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(textPrimary),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center
                )
            )
            Spacer(modifier = GlanceModifier.height(8.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = GlanceModifier
                        .height(34.dp)
                        .background(Color(0xFF262626))
                        .cornerRadius(9.dp)
                        .padding(horizontal = 18.dp)
                        .clickable(actionRunCallback<CancelDislikeAction>()),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "ANNULER",
                        style = TextStyle(
                            color = ColorProvider(textMuted),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }
                Spacer(modifier = GlanceModifier.width(12.dp))
                Box(
                    modifier = GlanceModifier
                        .height(34.dp)
                        .background(cmdGreen)
                        .cornerRadius(9.dp)
                        .padding(horizontal = 18.dp)
                        .clickable(actionRunCallback<ConfirmDislikeAction>()),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "MASQUER",
                        style = TextStyle(
                            color = ColorProvider(Color.Black),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }
            }
        }
    }

    @Composable
    private fun AlbumArtBox(
        playback: PlaybackSnapshot,
        sizeDp: Int,
        cmdGreen: Color,
        borderColor: Color
    ) {
        Box(
            modifier = GlanceModifier
                .size(sizeDp.dp)
                .background(if (playback.isPlaying) cmdGreen else borderColor)
                .cornerRadius(13.dp)
                .padding(1.dp),
            contentAlignment = Alignment.Center
        ) {
            if (playback.cover != null) {
                Image(
                    provider = ImageProvider(playback.cover),
                    contentDescription = "Pochette de ${playback.title}",
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .cornerRadius(12.dp)
                )
            } else {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(Color(0xFF0A0A0A))
                        .cornerRadius(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "CTRL",
                        style = TextStyle(
                            color = ColorProvider(cmdGreen),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }
            }
        }
    }

    @Composable
    private fun ServicePickerPill(
        activePackage: String,
        canSwitch: Boolean,
        isOpen: Boolean,
        cmdGreen: Color,
        cmdGreenText: Color,
        pillColor: Color,
        heightDp: Int = 26
    ) {
        val label = TrackUtils.shortSourceLabel(activePackage)
        val suffix = when {
            !canSwitch -> ""
            isOpen -> " ▴"
            else -> " ▾"
        }
        val bg = if (isOpen && canSwitch) cmdGreen else pillColor
        val fg = if (isOpen && canSwitch) Color.Black else cmdGreenText
        val clickModifier = if (canSwitch) {
            GlanceModifier.clickable(actionRunCallback<ToggleServicePickerAction>())
        } else {
            GlanceModifier.clickable(actionStartActivity<MainActivity>())
        }
        Box(
            modifier = GlanceModifier
                .height(heightDp.dp)
                .background(bg)
                .cornerRadius(8.dp)
                .then(clickModifier)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$label$suffix",
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(fg),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            )
        }
    }

    @Composable
    private fun ServicePickerDropdownRow(
        players: List<KnownPlayer>,
        activePackage: String,
        cmdGreen: Color,
        pillColor: Color,
        textMuted: Color
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(Color(0xFF0E0E0E))
                .cornerRadius(10.dp)
                .padding(4.dp)
        ) {
            players.chunked(3).forEachIndexed { rowIdx, rowPlayers ->
                if (rowIdx > 0) Spacer(modifier = GlanceModifier.height(4.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rowPlayers.forEachIndexed { colIdx, player ->
                        if (colIdx > 0) Spacer(modifier = GlanceModifier.width(4.dp))
                        val selected = player.packageName == activePackage
                        val short = TrackUtils.shortSourceLabel(player.packageName)
                        Box(
                            modifier = GlanceModifier
                                .defaultWeight()
                                .height(26.dp)
                                .background(if (selected) cmdGreen else pillColor)
                                .cornerRadius(7.dp)
                                .clickable(
                                    actionRunCallback<SelectLaunchServiceAction>(
                                        actionParametersOf(PARAM_LAUNCH_PACKAGE to player.packageName)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${if (selected) "● " else ""}$short",
                                maxLines = 1,
                                style = TextStyle(
                                    color = ColorProvider(if (selected) Color.Black else textMuted),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.Center
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun StyleChipsRow(
        activeStyle: String,
        styles: List<StyleConfig>,
        cmdGreen: Color,
        pillColor: Color,
        textMuted: Color,
        chipHeightDp: Int
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            styles.forEachIndexed { idx, style ->
                if (idx > 0) Spacer(modifier = GlanceModifier.width(4.dp))
                val selected = activeStyle == style.id
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .height(chipHeightDp.dp)
                        .background(if (selected) cmdGreen else pillColor)
                        .cornerRadius(9.dp)
                        .padding(horizontal = 2.dp)
                        .clickable(
                            actionRunCallback<SelectStyleAction>(
                                actionParametersOf(PARAM_STYLE to style.id)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = style.chipLabel,
                        maxLines = 1,
                        style = TextStyle(
                            color = ColorProvider(if (selected) Color.Black else textMuted),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center
                        )
                    )
                }
            }
        }
    }

    @Composable
    private fun RowScope.CoverSlot(
        item: Pair<TrackSuggestion, Bitmap?>?,
        slotIndex: Int,
        coverSizeDp: Dp,
        pillColor: Color,
        borderColor: Color,
        cmdGreenText: Color,
        textPrimary: Color,
        textMuted: Color
    ) {
        val track = item?.first
        val bmp = item?.second
        val clickModifier = if (track != null) {
            GlanceModifier.clickable(
                actionRunCallback<PlaySlotAction>(
                    actionParametersOf(PARAM_SLOT_INDEX to slotIndex)
                )
            )
        } else {
            GlanceModifier
        }

        Column(
            modifier = GlanceModifier
                .defaultWeight()
                .wrapContentHeight()
                .then(clickModifier),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = GlanceModifier
                    .size(coverSizeDp)
                    .background(borderColor)
                    .cornerRadius(13.dp)
                    .padding(1.dp),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null && track != null) {
                    Image(
                        provider = ImageProvider(bmp),
                        contentDescription = "${track.title} — ${track.artist}",
                        contentScale = ContentScale.Crop,
                        modifier = GlanceModifier
                            .fillMaxSize()
                            .cornerRadius(12.dp)
                    )
                } else {
                    Box(
                        modifier = GlanceModifier
                            .fillMaxSize()
                            .background(pillColor)
                            .cornerRadius(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "▶",
                            style = TextStyle(
                                color = ColorProvider(cmdGreenText),
                                fontSize = 16.sp
                            )
                        )
                    }
                }
            }

            Spacer(modifier = GlanceModifier.height(4.dp))

            Text(
                text = track?.title.orEmpty(),
                modifier = GlanceModifier.fillMaxWidth(),
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(textPrimary),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center
                )
            )

            Text(
                text = track?.artist.orEmpty(),
                modifier = GlanceModifier.fillMaxWidth(),
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(textMuted),
                    fontSize = 8.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center
                )
            )
        }
    }

    @Composable
    private fun IconActionPill(
        symbol: String,
        bg: Color,
        fg: Color,
        action: Action,
        widthDp: Int = 42
    ) {
        Box(
            modifier = GlanceModifier
                .width(widthDp.dp)
                .height(32.dp)
                .background(bg)
                .cornerRadius(9.dp)
                .clickable(action),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = symbol,
                style = TextStyle(
                    color = ColorProvider(fg),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            )
        }
    }

    @Composable
    private fun RowScope.ControlPill(
        symbol: String,
        bgColor: Color,
        fgColor: Color,
        action: Action,
        heightDp: Int = 32,
        fontSizeSp: Int = 10
    ) {
        Box(
            modifier = GlanceModifier
                .defaultWeight()
                .height(heightDp.dp)
                .background(bgColor)
                .cornerRadius(9.dp)
                .clickable(action),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = symbol,
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(fgColor),
                    fontSize = fontSizeSp.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center
                )
            )
        }
    }
}

private fun dispatchMediaButton(context: Context, keyCode: Int): Boolean? {
    val controller = MusicListenerService.getActivePlayerController(context)
    return if (controller != null) {
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> MusicListenerService.togglePlayPause(context)
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                controller.transportControls.skipToNext()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                controller.transportControls.skipToPrevious()
                true
            }
            else -> null
        }
    } else {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        null
    }
}

private fun openBrowserFallback(
    context: Context,
    track: TrackSuggestion,
    directVideoId: String?,
    targetPackage: String
): Boolean {
    val fallbackUrl = YtmPlaybackController.webSearchUrlFor(
        targetPackage = targetPackage,
        title = track.title,
        artist = track.artist,
        videoId = directVideoId
    )
    return runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess
}

internal fun normalizeTrackLabel(raw: String?): String =
    raw.orEmpty().trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

private fun titlesMatch(actual: String, target: String): Boolean {
    if (actual.isEmpty() || target.isEmpty()) return false
    return actual == target || actual.contains(target) || target.contains(actual)
}

internal suspend fun awaitBackgroundPlaybackStart(
    controller: MediaController,
    baselineTitle: String,
    targetTitle: String,
    wasNotPlaying: Boolean,
    initialWaitMs: Long,
    bufferingGraceMs: Long = 4_500L
): Pair<Boolean, Boolean> {
    val baseNorm = normalizeTrackLabel(baselineTitle)
    val targetNorm = normalizeTrackLabel(targetTitle)
    val sawBuffering = AtomicBoolean(false)

    fun hasStarted(state: PlaybackState?, metadata: MediaMetadata?): Boolean {
        val pbState = state?.state
        if (pbState == PlaybackState.STATE_BUFFERING || pbState == PlaybackState.STATE_CONNECTING) {
            sawBuffering.set(true)
        }
        val metaTitle = normalizeTrackLabel(
            metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        )
        if (!MusicListenerService.isActivelyPlaying(pbState)) return false

        val changedFromBaseline = metaTitle.isNotEmpty() && baseNorm.isNotEmpty() && metaTitle != baseNorm
        val matchesTarget = titlesMatch(metaTitle, targetNorm)
        val startedSameTitle = wasNotPlaying && matchesTarget
        return changedFromBaseline || (baseNorm.isEmpty() && matchesTarget) || startedSameTitle
    }

    suspend fun waitForTransition(timeoutMs: Long): Boolean {
        var registered: MediaController.Callback? = null
        return try {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    val done = AtomicBoolean(false)
                    val mainHandler = Handler(Looper.getMainLooper())
                    val callback = object : MediaController.Callback() {
                        override fun onPlaybackStateChanged(state: PlaybackState?) {
                            Log.d(YtmPlaybackController.LOG_TAG, "cb state=${state?.state}")
                            val meta = runCatching { controller.metadata }.getOrNull()
                            if (hasStarted(state, meta) && done.compareAndSet(false, true) && cont.isActive) {
                                cont.resume(true)
                            }
                        }

                        override fun onMetadataChanged(metadata: MediaMetadata?) {
                            val t = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                            Log.d(YtmPlaybackController.LOG_TAG, "cb meta='$t'")
                            val state = runCatching { controller.playbackState }.getOrNull()
                            if (hasStarted(state, metadata) && done.compareAndSet(false, true) && cont.isActive) {
                                cont.resume(true)
                            }
                        }
                    }
                    registered = callback
                    runCatching { controller.registerCallback(callback, mainHandler) }
                    cont.invokeOnCancellation {
                        runCatching { controller.unregisterCallback(callback) }
                    }
                    val initState = runCatching { controller.playbackState }.getOrNull()
                    val initMeta = runCatching { controller.metadata }.getOrNull()
                    if (hasStarted(initState, initMeta) && done.compareAndSet(false, true) && cont.isActive) {
                        cont.resume(true)
                    }
                }
            } ?: false
        } finally {
            registered?.let { runCatching { controller.unregisterCallback(it) } }
        }
    }

    var started = waitForTransition(initialWaitMs)
    if (!started && sawBuffering.get()) {
        Log.d(YtmPlaybackController.LOG_TAG, "Buffering détecté -> prolongation ${bufferingGraceMs}ms")
        started = waitForTransition(bufferingGraceMs)
    }
    return started to sawBuffering.get()
}

class PlayPauseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val optimisticPlaying = dispatchMediaButton(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        if (optimisticPlaying != null) {
            MusicRepository.updatePlayingFlag(context, optimisticPlaying)
            YtmGlanceWidget().updateAll(context)
        }
        delay(350)
        MusicListenerService.syncWithActiveMediaSessionSuspend(context)
        YtmGlanceWidget().updateAll(context)
    }
}

class NextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        dispatchMediaButton(context, KeyEvent.KEYCODE_MEDIA_NEXT)
        delay(550)
        MusicListenerService.syncWithActiveMediaSessionSuspend(context)
        YtmGlanceWidget().updateAll(context)
    }
}

class PrevAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        dispatchMediaButton(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        delay(550)
        MusicListenerService.syncWithActiveMediaSessionSuspend(context)
        YtmGlanceWidget().updateAll(context)
    }
}

class ToggleLikeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        MusicRepository.toggleLikeCurrent(context)
        YtmGlanceWidget().updateAll(context)
    }
}

class RequestDislikeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        MusicRepository.requestDislikeCurrent(context)
        YtmGlanceWidget().updateAll(context)
    }
}

class CancelDislikeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        MusicRepository.cancelPendingDislike(context)
        YtmGlanceWidget().updateAll(context)
    }
}

class ConfirmDislikeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val shouldSkip = MusicRepository.confirmPendingDislike(context)
        val style = MusicRepository.getActiveStyle(context)
        if (shouldSkip) {
            dispatchMediaButton(context, KeyEvent.KEYCODE_MEDIA_NEXT)
            delay(500)
            MusicListenerService.syncWithActiveMediaSessionSuspend(context)
        }
        YtmGlanceWidget().updateAll(context)
        SuggestionsWorker.enqueue(context, style = style, forceNetwork = false)
    }
}

class SelectStyleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val style = parameters[YtmGlanceWidget.PARAM_STYLE] ?: return
        val needsWork = MusicRepository.switchStyleLocally(context, style)
        YtmGlanceWidget().updateAll(context)
        if (needsWork) {
            SuggestionsWorker.enqueueRefill(context, style = style, forceNetwork = false)
        }
    }
}

class RefreshSuggestionsAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val style = MusicRepository.getActiveStyle(context)
        val servedInstant = MusicRepository.consumeNextCachedSet(context, style)
        if (servedInstant) {
            YtmGlanceWidget().updateAll(context)
            // Remplit silencieusement la file en arrière-plan pour garder toujours 5 sets d'avance
            SuggestionsWorker.enqueueRefill(context, style = style, forceNetwork = false)
        } else {
            SuggestionsWorker.enqueue(context, style = style, forceNetwork = true)
        }
    }
}

class SimilarRadioAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val state = MusicRepository.loadWidgetUiState(context)
        val style = state.activeStyle
        val title = state.playback.title
        val artist = state.playback.artist
        if (title.isBlank() || title == TrackConstants.DEFAULT_TITLE ||
            artist.isBlank() || artist == TrackConstants.DEFAULT_ARTIST || artist == TrackConstants.UNKNOWN_ARTIST
        ) {
            SuggestionsWorker.enqueue(context, style = style, forceNetwork = true)
            return
        }
        SuggestionsWorker.enqueueSimilarRadio(
            context = context,
            style = style,
            seedTitle = title,
            seedArtist = artist
        )
    }
}

class ToggleServicePickerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        MusicRepository.toggleServicePicker()
        YtmGlanceWidget().updateAll(context)
    }
}

class SelectLaunchServiceAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val pkg = parameters[YtmGlanceWidget.PARAM_LAUNCH_PACKAGE] ?: return
        WidgetConfigStore.setPreferredLaunchPackage(context, pkg)
        MusicRepository.closeServicePicker()
        YtmGlanceWidget().updateAll(context)
    }
}

class PlaySlotAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val index = parameters[YtmGlanceWidget.PARAM_SLOT_INDEX] ?: return
        val track = MusicRepository.getSlotTrack(context, index) ?: return
        val targetPackage = WidgetConfigStore.get(context).effectiveLaunchPackage()
        val isYtmTarget = targetPackage == TrackConstants.YTM_PACKAGE

        MusicRepository.closeServicePicker()
        MusicRepository.recordLaunchedTrack(context, track)
        val previousTitle = MusicRepository.getCurrentTitle(context)

        val directVideoId = if (isYtmTarget && DeezerRecommendationEngine.isExternalRecId(track.videoId)) {
            DeezerRecommendationEngine.resolveYoutubeVideoId(context, track, allowRetryMiss = true)
        } else if (isYtmTarget) {
            track.videoId
        } else {
            null
        }

        val controller = YtmPlaybackController.findActiveControllerForPackage(context, targetPackage)
        Log.d(
            YtmPlaybackController.LOG_TAG,
            "Slot $index '${track.title}' -> $targetPackage videoId=${directVideoId ?: "null"} | ${
                YtmPlaybackController.formatSessionDiagnostics(context, controller, targetPackage)
            }"
        )

        val baselineTitle = runCatching {
            controller?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: controller?.metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        }.getOrNull().orEmpty().ifBlank { previousTitle }
        val wasNotPlaying = !MusicListenerService.isActivelyPlaying(
            runCatching { controller?.playbackState?.state }.getOrNull()
        )

        var started = false
        var openedApp = false
        var dispatchedAny = false

        if (controller != null) {
            val strategies = YtmPlaybackController.getAvailableBackgroundStrategies(
                controller = controller,
                videoId = directVideoId,
                targetPackage = targetPackage
            )
            Log.d(YtmPlaybackController.LOG_TAG, "Stratégies arrière-plan ($targetPackage): $strategies")

            for (strategy in strategies) {
                val sent = YtmPlaybackController.dispatchBackgroundPlay(
                    controller = controller,
                    strategy = strategy,
                    title = track.title,
                    artist = track.artist,
                    videoId = directVideoId
                )
                if (!sent) continue
                if (!dispatchedAny) {
                    dispatchedAny = true
                    val replaceResult = MusicRepository.replaceSlotWithNewTrack(context, index, track.videoId)
                    if (replaceResult != null) {
                        val (style, needsWork) = replaceResult
                        YtmGlanceWidget().updateAll(context)
                        if (needsWork) SuggestionsWorker.enqueue(context, style = style, forceNetwork = false)
                    }
                }
                val waitMs = if (strategy == YtmBackgroundStrategy.URI) 3_000L else 5_000L
                val (ok, sawBuffering) = awaitBackgroundPlaybackStart(
                    controller = controller,
                    baselineTitle = baselineTitle,
                    targetTitle = track.title,
                    wasNotPlaying = wasNotPlaying,
                    initialWaitMs = waitMs
                )
                Log.d(YtmPlaybackController.LOG_TAG, "Résultat $strategy ($targetPackage): started=$ok sawBuffering=$sawBuffering")
                if (ok) {
                    started = true
                    break
                }
                if (sawBuffering) {
                    // Ne relance pas une autre commande ni l'app si le lecteur est déjà en chargement
                    break
                }
            }
        }

        if (!started) {
            val curMetaTitle = runCatching {
                controller?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?: controller?.metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            }.getOrNull()
            val shouldOpen = controller == null ||
                !MusicListenerService.isPlayingOrTransitioning(
                    runCatching { controller.playbackState?.state }.getOrNull()
                ) ||
                normalizeTrackLabel(curMetaTitle) == normalizeTrackLabel(baselineTitle)

            if (shouldOpen) {
                Log.w(YtmPlaybackController.LOG_TAG, "Fallback ouverture $targetPackage")
                openedApp = YtmPlaybackController.openStreamingApp(
                    context = context,
                    targetPackage = targetPackage,
                    title = track.title,
                    artist = track.artist,
                    videoId = directVideoId
                )
                if (!openedApp && !openBrowserFallback(context, track, directVideoId, targetPackage)) return
            }
        }

        if (!dispatchedAny) {
            val replaceResult = MusicRepository.replaceSlotWithNewTrack(context, index, track.videoId)
            if (replaceResult != null) {
                val (style, needsWork) = replaceResult
                YtmGlanceWidget().updateAll(context)
                if (needsWork) SuggestionsWorker.enqueue(context, style = style, forceNetwork = false)
            }
        }

        if (openedApp && !started) {
            val baseNorm = normalizeTrackLabel(baselineTitle)
            val targetNorm = normalizeTrackLabel(track.title)
            var elapsed = 0L
            while (elapsed < 4_500L) {
                delay(300L)
                elapsed += 300L
                MusicListenerService.syncWithActiveMediaSessionSuspend(context)
                val c = MusicListenerService.getControllerForPackage(context, targetPackage)
                val curTitle = runCatching {
                    c?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                        ?: c?.metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                }.getOrNull().orEmpty().ifBlank { MusicRepository.getCurrentTitle(context) }
                val curNorm = normalizeTrackLabel(curTitle)
                if (MusicListenerService.isActivelyPlaying(c?.playbackState?.state) &&
                    (curNorm != baseNorm || (wasNotPlaying && titlesMatch(curNorm, targetNorm)))
                ) {
                    started = true
                    break
                }
            }
            if (started) {
                runCatching {
                    val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_HOME)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(homeIntent)
                }
                delay(250L)
            }
        }

        MusicListenerService.syncWithActiveMediaSessionSuspend(context)
        YtmGlanceWidget().updateAll(context)
    }
}
