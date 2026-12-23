package com.ytm.cmdwidget

import android.app.SearchManager
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Interface principale Jetpack Compose de CTRL_MUSIC structurée en 4 onglets :
 * `GENRES` (styles actifs), `INSPIRATIONS` (morceaux d'inspiration et likes/dislikes),
 * `THÈMES` (palettes, densité dot-matrix, aperçu en direct et QR code),
 * `SYST.` (ajout du widget, permissions, exclusion batterie, multi-lecteurs, sauvegarde auto et import/export JSON).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SuggestionsWorker.schedulePeriodic(applicationContext)
        SuggestionsWorker.enqueuePreloadAllStyles(applicationContext)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContent {
            CmdConfigApp()
        }
        handleVoiceSearchIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleVoiceSearchIntent(intent)
    }

    private fun handleVoiceSearchIntent(incoming: Intent?) {
        if (incoming?.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        val query = incoming.getStringExtra(SearchManager.QUERY)?.trim().orEmpty()
        if (query.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            YtmPlaybackController.playOrOpen(
                context = applicationContext,
                title = query,
                artist = "",
                videoId = null
            )
        }
    }
}

private enum class ConfigTab(val label: String) {
    GENRES("GENRES"),
    SEEDS("INSPIRATIONS"),
    THEMES("THÈMES"),
    SYSTEM("SYST.")
}

private enum class InspirationsSubTab(val label: String) {
    SEEDS("INSPIRATIONS"),
    FEEDBACK("LIKÉS / DISLIKÉS")
}

private enum class FeedbackFilter {
    ALL,
    LIKED,
    DISLIKED
}

internal data class CmdPalette(
    val rootBg: Color = Color(0xFF0A0A0A),
    val cardSurface: Color = Color(0xFF141414),
    val border: Color = Color(0xFF2E2E2E),
    val pill: Color = Color(0xFF202020),
    val cmdGreen: Color = Color(0xFF38B05A),
    val cmdGreenText: Color = Color(0xFF46C96B),
    val textPrimary: Color = Color(0xFFF5F5F5),
    val textMuted: Color = Color(0xFFB4B4B4),
    val danger: Color = Color(0xFFE06C75)
)

private suspend fun pinCtrlMusicWidget(context: Context, s: AppStrings): String {
    if (!isNotificationListenerEnabled(context)) {
        return s.needNotifFirstMsg
    }
    val supported = runCatching {
        AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
    }.getOrDefault(false)
    if (!supported) {
        return s.pinUnsupportedMsg
    }
    val ok = runCatching {
        GlanceAppWidgetManager(context).requestPinGlanceAppWidget(
            receiver = YtmWidgetReceiver::class.java,
            preview = YtmGlanceWidget()
        )
    }.getOrDefault(false)
    return if (ok) s.pinRequestedMsg else s.pinFailedMsg
}

internal fun isNotificationListenerEnabled(context: Context): Boolean {
    val flat = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners"
    ) ?: return false
    return flat.split(":").any { entry ->
        ComponentName.unflattenFromString(entry)?.packageName == context.packageName
    }
}

private fun parseBatchLines(raw: String): List<Pair<String, String>> {
    val out = mutableListOf<Pair<String, String>>()
    raw.lineSequence().forEach { line ->
        val clean = line.trim()
        if (clean.isBlank()) return@forEach
        val sepIndex = when {
            " - " in clean -> clean.indexOf(" - ")
            " — " in clean -> clean.indexOf(" — ")
            " – " in clean -> clean.indexOf(" – ")
            else -> -1
        }
        if (sepIndex > 0) {
            val artist = clean.substring(0, sepIndex).trim()
            val title = clean.substring(sepIndex + 3).trim()
            if (artist.isNotBlank() && title.isNotBlank()) out.add(artist to title)
        } else {
            out.add("" to clean)
        }
    }
    return out
}

@Composable
private fun CmdConfigApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val savedConfig by WidgetConfigStore.observe(context).collectAsState()
    val currentLanguage by AppI18n.observe(context).collectAsState()
    val s = remember(currentLanguage) { AppI18n.strings(currentLanguage) }
    var activeTab by remember { mutableStateOf(ConfigTab.GENRES) }
    var configVersion by remember { mutableIntStateOf(0) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isSyncing by remember { mutableStateOf(false) }
    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var batteryOk by remember { mutableStateOf(isIgnoringBattery(context)) }
    var nowTitle by remember { mutableStateOf("") }
    var nowArtist by remember { mutableStateOf("") }
    var showOnboarding by remember { mutableStateOf(!OnboardingPrefs.isDone(context)) }
    var showUserGuide by remember { mutableStateOf(false) }
    var showUserGuidePrompt by remember { mutableStateOf(OnboardingPrefs.shouldPromptUserGuide(context)) }
    var backupStatus by remember { mutableStateOf(BackupSyncManager.getStatus(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val palette = remember(savedConfig.themePreset) {
        CmdPalette(
            cmdGreen = Color(savedConfig.themePreset.accentArgb),
            cmdGreenText = Color(savedConfig.themePreset.accentTextArgb)
        )
    }

    fun reloadNowPlaying() {
        scope.launch {
            val uiState = withContext(Dispatchers.IO) { MusicRepository.loadWidgetUiState(context) }
            nowTitle = uiState.playback.title
            nowArtist = uiState.playback.artist
            listenerEnabled = isNotificationListenerEnabled(context)
            batteryOk = isIgnoringBattery(context)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = isNotificationListenerEnabled(context)
                batteryOk = isIgnoringBattery(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) { reloadNowPlaying() }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = BackupSyncManager.exportFullBackupJson(context)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }.isSuccess
                }
                statusMessage = if (ok) s.backupExportedMsg else s.backupExportFailedMsg
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                            SecurityUtils.readBytesWithLimit(stream, 2 * 1024 * 1024)
                                ?.toString(Charsets.UTF_8)
                                ?: error(s.backupFileTooLargeMsg)
                        } ?: error(s.backupFileEmptyMsg)
                        val imported = BackupSyncManager.importFullBackupJson(context, raw).getOrThrow()
                        YtmGlanceWidget().updateAll(context)
                        SuggestionsWorker.enqueue(
                            context,
                            style = imported.enabledStyles().first().id,
                            forceNetwork = true
                        )
                    }
                }
                if (result.isSuccess) {
                    showOnboarding = false
                    configVersion++
                    reloadNowPlaying()
                    statusMessage = s.backupRestoredMsg
                } else {
                    statusMessage = s.backupInvalidJsonMsg
                }
            }
        }
    }

    val backupFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    if (BackupSyncManager.setBackupFolder(context, treeUri)) {
                        BackupSyncManager.syncNow(context)
                    } else {
                        false
                    }
                }
                backupStatus = BackupSyncManager.getStatus(context)
                statusMessage = if (ok) {
                    String.format(Locale.ROOT, s.backupAutoEnabledFmt, BackupSyncManager.BACKUP_FILE_NAME)
                } else {
                    s.backupWriteFailedMsg
                }
            }
        }
    }

    fun triggerGlobalSync(forceNetwork: Boolean, message: String) {
        scope.launch {
            isSyncing = true
            withContext(Dispatchers.IO) {
                val enabledIds = savedConfig.enabledStyles().map { it.id }
                val styleId = MusicRepository.getActiveStyle(context)
                    .takeIf { it in enabledIds }
                    ?: enabledIds.first()
                DeezerRecommendationEngine.applyConfigSeeds(context, savedConfig.seeds)
                if (forceNetwork) {
                    MusicRepository.clearAllCachedSets(context)
                }
                YtmGlanceWidget().updateAll(context)
                SuggestionsWorker.enqueue(context, style = styleId, forceNetwork = forceNetwork)
                SuggestionsWorker.enqueuePreloadAllStyles(context, forceNetwork = false)
            }
            reloadNowPlaying()
            statusMessage = message
            isSyncing = false
        }
    }

    CompositionLocalProvider(
        LocalAppLanguage provides currentLanguage,
        LocalAppStrings provides s
    ) {
        if (showOnboarding) {
            OnboardingScreen(
                savedConfig = savedConfig,
                palette = palette,
                onFinished = {
                    showOnboarding = false
                    configVersion++
                    reloadNowPlaying()
                },
                onRestoreBackup = {
                    importLauncher.launch(
                        arrayOf("application/json", "text/plain", "application/octet-stream")
                    )
                },
                onOpenUserGuide = { showUserGuide = true }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.rootBg)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CmdCard(palette = palette) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.pill)
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                val suffix = if (isSyncing) " ..." else ""
                                CmdText(
                                    text = "${s.appBadge}$suffix",
                                    color = palette.cmdGreenText,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            CmdPillButton(
                                text = if (listenerEnabled) s.addWidgetShort else s.widgetLockedShort,
                                bg = if (listenerEnabled) palette.cmdGreen else palette.pill,
                                fg = if (listenerEnabled) Color.Black else palette.textMuted,
                                height = 28.dp,
                                horizontalPadding = 8.dp,
                                fontSize = 8.sp,
                                onClick = {
                                    if (!listenerEnabled) {
                                        activeTab = ConfigTab.SYSTEM
                                        statusMessage = s.needNotifToPinMsg
                                    } else {
                                        scope.launch {
                                            statusMessage = pinCtrlMusicWidget(context, s)
                                        }
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            CmdPillButton(
                                text = s.syncBtn,
                                bg = palette.pill,
                                fg = if (isSyncing) palette.textMuted else palette.cmdGreenText,
                                width = 30.dp,
                                height = 28.dp,
                                horizontalPadding = 4.dp,
                                fontSize = 11.sp,
                                onClick = {
                                    triggerGlobalSync(forceNetwork = true, message = s.syncSentMsg)
                                }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            LanguageSwitcherButton(
                                current = currentLanguage,
                                palette = palette,
                                height = 28.dp,
                                onSelect = { AppI18n.setLanguage(context, it) }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        DotMatrixBanner(
                            text = "CTRL_MUSIC",
                            textColor = palette.textPrimary,
                            preserveAccents = savedConfig.preserveDotAccents,
                            maxWidthDp = LocalConfiguration.current.screenWidthDp.toFloat() - 60f,
                            showOffDots = savedConfig.showOffDots,
                            dotDensity = savedConfig.dotDensity
                        )

                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CmdText(
                                text = s.subtitle,
                                color = palette.textMuted,
                                fontSize = 10.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            CmdPillButton(
                                text = s.howItWorks,
                                bg = palette.pill,
                                fg = palette.cmdGreenText,
                                height = 24.dp,
                                horizontalPadding = 8.dp,
                                fontSize = 8.sp,
                                onClick = { showUserGuide = true }
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        CmdDottedLine(palette)
                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            ConfigTab.values().forEach { tab ->
                                val selected = tab == activeTab
                                val tabWeight = when (tab) {
                                    ConfigTab.SEEDS -> 1.45f
                                    ConfigTab.SYSTEM -> 0.85f
                                    else -> 1f
                                }
                                val tabLabel = when (tab) {
                                    ConfigTab.GENRES -> s.tabGenres
                                    ConfigTab.SEEDS -> s.tabInspirations
                                    ConfigTab.THEMES -> s.tabThemes
                                    ConfigTab.SYSTEM -> s.tabSystem
                                }
                                CmdPillButton(
                                    text = tabLabel,
                                    bg = if (selected) palette.cmdGreen else palette.pill,
                                    fg = if (selected) Color.Black else palette.textMuted,
                                    modifier = Modifier.weight(tabWeight),
                                    height = 32.dp,
                                    horizontalPadding = 2.dp,
                                    fontSize = 9.sp,
                                    onClick = {
                                        activeTab = tab
                                        statusMessage = null
                                        if (tab == ConfigTab.SYSTEM) reloadNowPlaying()
                                    }
                                )
                            }
                        }
                    }

                    if (statusMessage != null) {
                        CmdCard(palette = palette) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CmdText(
                                    text = "● $statusMessage",
                                    color = palette.cmdGreenText,
                                    fontSize = 10.sp,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 2
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                CmdPillButton(
                                    text = s.ok,
                                    bg = palette.pill,
                                    fg = palette.textMuted,
                                    height = 26.dp,
                                    horizontalPadding = 10.dp,
                                    fontSize = 9.sp,
                                    onClick = { statusMessage = null }
                                )
                            }
                        }
                    }

                when (activeTab) {
                    ConfigTab.GENRES -> GenresTabContent(
                        savedConfig = savedConfig,
                        configVersion = configVersion,
                        palette = palette,
                        onSaveStyles = { updatedStyles, changedQueryStyleIds, msg ->
                            scope.launch {
                                // Ne détache que les inspirations d'un style supprimé ; les styles désactivés gardent les leurs
                                val newSeeds = savedConfig.seeds.map { seed ->
                                    if (seed.styleId != null && updatedStyles.none { it.id == seed.styleId }) {
                                        seed.copy(styleId = null)
                                    } else {
                                        seed
                                    }
                                }
                                val saved = withContext(Dispatchers.IO) {
                                    val next = WidgetConfigStore.save(
                                        context,
                                        savedConfig.copy(styles = updatedStyles, seeds = newSeeds)
                                    )
                                    val enabledIds = next.enabledStyles().map { it.id }
                                    if (MusicRepository.getActiveStyle(context) !in enabledIds) {
                                        MusicRepository.switchStyleLocally(context, enabledIds.first())
                                    }
                                    DeezerRecommendationEngine.applyConfigSeeds(context, next.seeds)
                                    YtmGlanceWidget().updateAll(context)
                                    changedQueryStyleIds.forEach { sid ->
                                        if (sid in enabledIds) {
                                            MusicRepository.clearCachedSetsForStyle(context, sid)
                                            SuggestionsWorker.enqueue(context, style = sid, forceNetwork = true)
                                        }
                                    }
                                    next
                                }
                                if (msg != null) {
                                    val count = saved.enabledStyles().size
                                    val plural = if (count > 1 && currentLanguage in setOf(AppLanguage.FR, AppLanguage.ES)) "s" else ""
                                    statusMessage = String.format(Locale.ROOT, s.activeStylesCountFmt, msg, count, plural)
                                }
                            }
                        },
                        onError = { statusMessage = it }
                    )

                    ConfigTab.SEEDS -> SeedsTabContent(
                        savedConfig = savedConfig,
                        palette = palette,
                        nowTitle = nowTitle,
                        nowArtist = nowArtist,
                        onUpdateSeeds = { updatedSeeds, targetStyleId, msg ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    val next = WidgetConfigStore.save(
                                        context,
                                        savedConfig.copy(seeds = updatedSeeds)
                                    )
                                    DeezerRecommendationEngine.applyConfigSeeds(context, next.seeds)
                                    if (targetStyleId != null) {
                                        MusicRepository.clearCachedSetsForStyle(context, targetStyleId)
                                        SuggestionsWorker.enqueue(context, style = targetStyleId, forceNetwork = true)
                                    } else {
                                        MusicRepository.clearAllCachedSets(context)
                                        SuggestionsWorker.enqueuePreloadAllStyles(context, forceNetwork = true)
                                    }
                                    YtmGlanceWidget().updateAll(context)
                                }
                                statusMessage = msg
                            }
                        },
                        onError = { statusMessage = it }
                    )

                    ConfigTab.THEMES -> ThemesTabContent(
                        savedConfig = savedConfig,
                        palette = palette,
                        nowTitle = nowTitle,
                        nowArtist = nowArtist,
                        onUpdateThemeConfig = { nextConfig, msg ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    WidgetConfigStore.save(context, nextConfig)
                                    YtmGlanceWidget().updateAll(context)
                                }
                                reloadNowPlaying()
                                statusMessage = msg
                            }
                        },
                        onCopyConfigJson = {
                            val json = WidgetConfigStore.exportCompactQrJson(savedConfig)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("CTRL_MUSIC config", json))
                            statusMessage = s.clipboardCopiedMsg
                        },
                        onPasteConfigJson = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val pasted = cm?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                ?.trim()
                            if (pasted.isNullOrBlank()) {
                                statusMessage = s.clipboardEmptyMsg
                            } else {
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val imported = BackupSyncManager.importFullBackupJson(context, pasted).getOrThrow()
                                            YtmGlanceWidget().updateAll(context)
                                            imported
                                        }
                                    }
                                    if (res.isSuccess) {
                                        configVersion++
                                        reloadNowPlaying()
                                        statusMessage = s.clipboardAppliedMsg
                                    } else {
                                        statusMessage = s.clipboardInvalidMsg
                                    }
                                }
                            }
                        }
                    )

                    ConfigTab.SYSTEM -> SystemTabContent(
                        savedConfig = savedConfig,
                        palette = palette,
                        listenerEnabled = listenerEnabled,
                        batteryOk = batteryOk,
                        backupStatus = backupStatus,
                        onOpenListenerSettings = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            }
                        },
                        onOpenBatterySettings = { openBatterySettings(context) },
                        onRefreshStatus = {
                            backupStatus = BackupSyncManager.getStatus(context)
                            reloadNowPlaying()
                        },
                        onPickBackupFolder = { backupFolderLauncher.launch(null) },
                        onSyncBackupNow = {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { BackupSyncManager.syncNow(context) }
                                backupStatus = BackupSyncManager.getStatus(context)
                                statusMessage = if (ok) {
                                    String.format(Locale.ROOT, s.mirrorUpdatedFmt, BackupSyncManager.BACKUP_FILE_NAME)
                                } else {
                                    s.backupWriteFailedMsg
                                }
                            }
                        },
                        onRestoreBackupFolder = {
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    BackupSyncManager.restoreFromFolder(context).also { r ->
                                        if (r.isSuccess) {
                                            YtmGlanceWidget().updateAll(context)
                                            r.getOrNull()?.enabledStyles()?.firstOrNull()?.id?.let { sid ->
                                                SuggestionsWorker.enqueue(context, style = sid, forceNetwork = true)
                                            }
                                        }
                                    }
                                }
                                if (res.isSuccess) {
                                    configVersion++
                                    reloadNowPlaying()
                                    statusMessage = String.format(Locale.ROOT, s.mirrorRestoredFmt, BackupSyncManager.BACKUP_FILE_NAME)
                                } else {
                                    statusMessage = res.exceptionOrNull()?.message ?: s.restoreFailedMsg
                                }
                            }
                        },
                        onClearBackupFolder = {
                            BackupSyncManager.clearBackupFolder(context)
                            backupStatus = BackupSyncManager.getStatus(context)
                            statusMessage = s.mirrorRemovedMsg
                        },
                        onUpdatePlayerSource = { mode, allowed, msg ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    val draft = savedConfig.copy(playerMode = mode, allowedPackages = allowed)
                                    val nextLaunch = draft.effectiveLaunchPackage()
                                    WidgetConfigStore.save(
                                        context,
                                        draft.copy(preferredLaunchPackage = nextLaunch)
                                    )
                                    MusicRepository.closeServicePicker()
                                    MusicListenerService.syncWithActiveMediaSessionSuspend(context)
                                    YtmGlanceWidget().updateAll(context)
                                }
                                reloadNowPlaying()
                                statusMessage = msg
                            }
                        },
                        onSelectLaunchPackage = { pkg, label ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    WidgetConfigStore.setPreferredLaunchPackage(context, pkg)
                                    MusicRepository.closeServicePicker()
                                    YtmGlanceWidget().updateAll(context)
                                }
                                statusMessage = String.format(Locale.ROOT, s.launchServiceChangedFmt, label)
                            }
                        },
                        onReschedulePeriodic = {
                            SuggestionsWorker.schedulePeriodic(context)
                            statusMessage = s.periodicSyncActiveMsg
                        },
                        onToggleAccents = { enabled ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    WidgetConfigStore.save(context, savedConfig.copy(preserveDotAccents = enabled))
                                    YtmGlanceWidget().updateAll(context)
                                }
                                statusMessage = if (enabled) s.accentsOnMsg else s.accentsOffMsg
                            }
                        },
                        onPinWidget = {
                            scope.launch {
                                statusMessage = pinCtrlMusicWidget(context, s)
                            }
                        },
                        onExportJson = { exportLauncher.launch("ctrl_music_config.json") },
                        onImportJson = {
                            importLauncher.launch(
                                arrayOf("application/json", "text/plain", "application/octet-stream")
                            )
                        },
                        onResetAll = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    val reset = WidgetConfigStore.resetToDefaults(context)
                                    DeezerRecommendationEngine.applyConfigSeeds(context, reset.seeds)
                                    MusicRepository.switchStyleLocally(context, reset.enabledStyles().first().id)
                                    YtmGlanceWidget().updateAll(context)
                                    SuggestionsWorker.enqueue(
                                        context,
                                        style = reset.enabledStyles().first().id,
                                        forceNetwork = true
                                    )
                                }
                                configVersion++
                                statusMessage = s.configResetMsg
                            }
                        },
                        onOpenOnboarding = { showOnboarding = true },
                        onOpenUserGuide = { showUserGuide = true }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

        if (showUserGuidePrompt && !showUserGuide) {
            UserGuidePromptDialog(
                palette = palette,
                onOpenGuide = {
                    OnboardingPrefs.markUserGuidePrompted(context)
                    showUserGuidePrompt = false
                    showUserGuide = true
                },
                onDismiss = {
                    OnboardingPrefs.markUserGuidePrompted(context)
                    showUserGuidePrompt = false
                }
            )
        }

        if (showUserGuide) {
            UserGuideDialog(
                palette = palette,
                onDismiss = { showUserGuide = false }
            )
        }
    }
}

@Composable
private fun GenresTabContent(
    savedConfig: WidgetConfig,
    configVersion: Int,
    palette: CmdPalette,
    onSaveStyles: (List<StyleConfig>, List<String>, String?) -> Unit,
    onError: (String) -> Unit
) {
    val s = LocalAppStrings.current
    var draftStyles by remember(configVersion) { mutableStateOf(savedConfig.styles) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var previewSelectedId by remember { mutableStateOf(savedConfig.enabledStyles().first().id) }

    var deezerGenres by remember { mutableStateOf<List<DeezerGenreTag>>(emptyList()) }
    var loadingGenres by remember { mutableStateOf(false) }
    var focusedQueryStyleId by remember { mutableStateOf<String?>(null) }
    var dismissedAutocompleteFor by remember { mutableStateOf<Pair<String, String>?>(null) }

    var pendingTextSaveTick by remember { mutableIntStateOf(0) }
    var pendingTextStyleId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loadingGenres = true
        deezerGenres = WidgetConfigStore.fetchDeezerGenres()
        loadingGenres = false
    }

    // Sauvegarde auto après une pause de saisie pour éviter les appels réseau à chaque lettre
    LaunchedEffect(pendingTextSaveTick) {
        if (pendingTextSaveTick == 0 || pendingTextStyleId == null) return@LaunchedEffect
        delay(600L)
        val oldById = savedConfig.styles.associateBy { it.id }
        val normalized = WidgetConfigStore.normalizeStyles(draftStyles)
        val changedQueries = normalized.filter { st ->
            val prev = oldById[st.id]
            st.apiQuery.trim().length >= 3 &&
                (prev == null || !prev.apiQuery.equals(st.apiQuery, ignoreCase = true))
        }.map { it.id }
        onSaveStyles(normalized, changedQueries, null)
        pendingTextStyleId = null
    }

    fun persistNow(
        nextStyles: List<StyleConfig>,
        changedQueries: List<String> = emptyList(),
        message: String? = null
    ) {
        pendingTextStyleId = null
        draftStyles = nextStyles
        onSaveStyles(WidgetConfigStore.normalizeStyles(nextStyles), changedQueries, message)
    }

    val enabledPreview = draftStyles
        .filter { it.enabled }
        .sortedBy { it.order }
        .take(WidgetConfigStore.MAX_ACTIVE_STYLES)

    val previewActive = enabledPreview.firstOrNull { it.id == previewSelectedId }
        ?: enabledPreview.firstOrNull()

    CmdCard(palette = palette) {
        CmdText(text = s.widgetPreview, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(palette.pill)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            CmdText(
                text = "● ${(previewActive?.badgeLabel ?: "STYLE").uppercase()}",
                color = palette.cmdGreenText,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            enabledPreview.forEach { st ->
                val selected = st.id == previewActive?.id
                CmdPillButton(
                    text = st.chipLabel,
                    bg = if (selected) palette.cmdGreen else palette.pill,
                    fg = if (selected) Color.Black else palette.textMuted,
                    modifier = Modifier.weight(1f),
                    height = 30.dp,
                    fontSize = 9.sp,
                    onClick = { previewSelectedId = st.id }
                )
            }
        }
    }

    CmdCard(palette = palette) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CmdText(
                text = String.format(Locale.ROOT, s.activeCountFmt, enabledPreview.size, WidgetConfigStore.MAX_ACTIVE_STYLES),
                color = palette.cmdGreenText,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            CmdPillButton(
                text = s.addGenreBtn,
                bg = palette.pill,
                fg = palette.textPrimary,
                height = 30.dp,
                horizontalPadding = 12.dp,
                fontSize = 9.sp,
                onClick = {
                    val existingIds = draftStyles.map { it.id }.toSet()
                    val newId = WidgetConfigStore.buildSafeStyleId("genre", existingIds)
                    val canEnable = enabledPreview.size < WidgetConfigStore.MAX_ACTIVE_STYLES
                    val next = draftStyles + StyleConfig(
                        id = newId,
                        apiQuery = "pop",
                        chipLabel = "NEW",
                        badgeLabel = s.newGenreBadge,
                        enabled = canEnable,
                        order = draftStyles.size
                    )
                    expandedId = newId
                    persistNow(
                        nextStyles = next,
                        changedQueries = if (canEnable) listOf(newId) else emptyList(),
                        message = if (canEnable) s.genreAddedMsg else null
                    )
                    if (!canEnable) {
                        onError(s.maxActiveGenresMsg)
                    }
                }
            )
        }
    }

    draftStyles.sortedBy { it.order }.forEachIndexed { idx, style ->
        val isExpanded = expandedId == style.id
        val styleSeedCount = WidgetConfigStore.seedCountForStyle(savedConfig, style.id)

        CmdCard(palette = palette) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CmdPillButton(
                    text = if (style.enabled) "ON" else "OFF",
                    bg = if (style.enabled) palette.cmdGreen else palette.pill,
                    fg = if (style.enabled) Color.Black else palette.textMuted,
                    width = 40.dp,
                    height = 30.dp,
                    fontSize = 9.sp,
                    onClick = {
                        when {
                            style.enabled && enabledPreview.size <= WidgetConfigStore.MIN_ACTIVE_STYLES ->
                                onError(s.minActiveGenresMsg)
                            !style.enabled && enabledPreview.size >= WidgetConfigStore.MAX_ACTIVE_STYLES ->
                                onError(s.maxFiveGenresMsg)
                            else -> {
                                val next = draftStyles.map {
                                    if (it.id == style.id) it.copy(enabled = !style.enabled) else it
                                }
                                persistNow(
                                    nextStyles = next,
                                    changedQueries = if (!style.enabled) listOf(style.id) else emptyList(),
                                    message = if (!style.enabled) {
                                        String.format(Locale.ROOT, s.genreEnabledFmt, style.chipLabel)
                                    } else {
                                        String.format(Locale.ROOT, s.genreDisabledFmt, style.chipLabel)
                                    }
                                )
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { expandedId = if (isExpanded) null else style.id }
                ) {
                    CmdText(
                        text = "${style.chipLabel} · ${style.badgeLabel}",
                        color = if (style.enabled) palette.textPrimary else palette.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    CmdText(
                        text = String.format(Locale.ROOT, s.deezerLineFmt, style.apiQuery, styleSeedCount, WidgetConfigStore.MAX_SEEDS_PER_STYLE),
                        color = palette.textMuted,
                        fontSize = 9.sp
                    )
                }
                CmdPillButton(
                    text = "↑",
                    bg = palette.pill,
                    fg = if (idx > 0) palette.textPrimary else palette.border,
                    width = 28.dp,
                    height = 28.dp,
                    fontSize = 11.sp,
                    onClick = {
                        if (idx > 0) {
                            val sorted = draftStyles.sortedBy { it.order }.toMutableList()
                            val tmp = sorted[idx - 1]
                            sorted[idx - 1] = sorted[idx]
                            sorted[idx] = tmp
                            persistNow(sorted.mapIndexed { i, s -> s.copy(order = i) })
                        }
                    }
                )
                Spacer(modifier = Modifier.width(3.dp))
                CmdPillButton(
                    text = "↓",
                    bg = palette.pill,
                    fg = if (idx < draftStyles.lastIndex) palette.textPrimary else palette.border,
                    width = 28.dp,
                    height = 28.dp,
                    fontSize = 11.sp,
                    onClick = {
                        if (idx < draftStyles.lastIndex) {
                            val sorted = draftStyles.sortedBy { it.order }.toMutableList()
                            val tmp = sorted[idx + 1]
                            sorted[idx + 1] = sorted[idx]
                            sorted[idx] = tmp
                            persistNow(sorted.mapIndexed { i, s -> s.copy(order = i) })
                        }
                    }
                )
                Spacer(modifier = Modifier.width(3.dp))
                CmdPillButton(
                    text = if (isExpanded) "▾" else "▸",
                    bg = palette.pill,
                    fg = palette.cmdGreenText,
                    width = 28.dp,
                    height = 28.dp,
                    fontSize = 11.sp,
                    onClick = { expandedId = if (isExpanded) null else style.id }
                )
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(8.dp))
                CmdDottedLine(palette)
                Spacer(modifier = Modifier.height(8.dp))

                CmdText(
                    text = String.format(Locale.ROOT, s.chipLabelField, WidgetConfigStore.MAX_CHIP_LABEL_LEN),
                    color = palette.textMuted,
                    fontSize = 9.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
                CmdTextInput(
                    value = style.chipLabel,
                    placeholder = s.chipPlaceholder,
                    palette = palette,
                    onValueChange = { raw ->
                        val nextChip = raw.uppercase().take(WidgetConfigStore.MAX_CHIP_LABEL_LEN)
                        draftStyles = draftStyles.map {
                            if (it.id == style.id) it.copy(chipLabel = nextChip) else it
                        }
                        pendingTextStyleId = style.id
                        pendingTextSaveTick++
                    }
                )

                Spacer(modifier = Modifier.height(7.dp))
                CmdText(text = s.badgeLabelField, color = palette.textMuted, fontSize = 9.sp)
                Spacer(modifier = Modifier.height(3.dp))
                CmdTextInput(
                    value = style.badgeLabel,
                    placeholder = s.badgePlaceholder,
                    palette = palette,
                    onValueChange = { raw ->
                        val nextBadge = raw.take(WidgetConfigStore.MAX_BADGE_LABEL_LEN)
                        draftStyles = draftStyles.map {
                            if (it.id == style.id) it.copy(badgeLabel = nextBadge) else it
                        }
                        pendingTextStyleId = style.id
                        pendingTextSaveTick++
                    }
                )

                Spacer(modifier = Modifier.height(7.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CmdText(
                        text = s.deezerTagField,
                        color = palette.textMuted,
                        fontSize = 9.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (loadingGenres) {
                        CmdText(text = s.loadingShort, color = palette.cmdGreenText, fontSize = 8.sp)
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                CmdTextInput(
                    value = style.apiQuery,
                    placeholder = s.deezerTagPlaceholder,
                    palette = palette,
                    imeAction = ImeAction.Done,
                    onFocusChanged = { focused ->
                        focusedQueryStyleId = if (focused) style.id else if (focusedQueryStyleId == style.id) null else focusedQueryStyleId
                    },
                    onImeAction = {
                        dismissedAutocompleteFor = style.id to style.apiQuery
                        persistNow(
                            nextStyles = draftStyles,
                            changedQueries = listOf(style.id),
                            message = String.format(Locale.ROOT, s.recsInitializedFmt, style.apiQuery)
                        )
                    },
                    onValueChange = { raw ->
                        dismissedAutocompleteFor = null
                        draftStyles = draftStyles.map {
                            if (it.id == style.id) it.copy(apiQuery = raw) else it
                        }
                        pendingTextStyleId = style.id
                        pendingTextSaveTick++
                    }
                )

                val showDropdown = focusedQueryStyleId == style.id &&
                    dismissedAutocompleteFor != (style.id to style.apiQuery)
                if (showDropdown) {
                    val suggestions = remember(style.apiQuery, deezerGenres) {
                        WidgetConfigStore.suggestStyleTags(style.apiQuery, deezerGenres, limit = 8)
                    }
                    if (suggestions.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.pill)
                                .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                .padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            suggestions.forEach { preset ->
                                val active = style.apiQuery.equals(preset.apiQuery, ignoreCase = true)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (active) palette.cmdGreen.copy(alpha = 0.22f) else palette.cardSurface)
                                        .clickable {
                                            val next = draftStyles.map {
                                                if (it.id == style.id) {
                                                    it.copy(
                                                        apiQuery = preset.apiQuery,
                                                        chipLabel = preset.chipLabel,
                                                        badgeLabel = preset.badgeLabel
                                                    )
                                                } else it
                                            }
                                            dismissedAutocompleteFor = style.id to preset.apiQuery
                                            persistNow(
                                                nextStyles = next,
                                                changedQueries = listOf(style.id),
                                                message = String.format(Locale.ROOT, s.deezerTagSelectedFmt, preset.apiQuery)
                                            )
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CmdText(
                                        text = preset.apiQuery,
                                        color = if (active) palette.cmdGreenText else palette.textPrimary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    CmdText(
                                        text = preset.badgeLabel,
                                        color = palette.textMuted,
                                        fontSize = 9.sp
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                CmdText(text = s.quickPresets, color = palette.textMuted, fontSize = 9.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WidgetConfigStore.STYLE_PRESETS.forEach { preset ->
                        val active = style.apiQuery.equals(preset.apiQuery, ignoreCase = true)
                        CmdPillButton(
                            text = preset.chipLabel,
                            bg = if (active) palette.cmdGreen else palette.pill,
                            fg = if (active) Color.Black else palette.textMuted,
                            height = 26.dp,
                            horizontalPadding = 9.dp,
                            fontSize = 9.sp,
                            onClick = {
                                val next = draftStyles.map {
                                    if (it.id == style.id) {
                                        it.copy(
                                            apiQuery = preset.apiQuery,
                                            chipLabel = preset.chipLabel,
                                            badgeLabel = preset.badgeLabel
                                        )
                                    } else it
                                }
                                dismissedAutocompleteFor = style.id to preset.apiQuery
                                persistNow(
                                    nextStyles = next,
                                    changedQueries = listOf(style.id),
                                    message = String.format(Locale.ROOT, s.deezerTagSelectedFmt, preset.apiQuery)
                                )
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                if (pendingDeleteId == style.id) {
                    InlineConfirmBar(
                        label = String.format(Locale.ROOT, s.deleteGenreConfirmFmt, style.chipLabel),
                        confirmText = s.delete,
                        palette = palette,
                        onCancel = { pendingDeleteId = null },
                        onConfirm = {
                            if (draftStyles.size <= 1) {
                                onError(s.cannotDeleteLastGenreMsg)
                            } else {
                                val next = draftStyles.filterNot { it.id == style.id }
                                    .mapIndexed { i, st -> st.copy(order = i) }
                                expandedId = null
                                persistNow(nextStyles = next, message = s.genreDeletedMsg)
                            }
                            pendingDeleteId = null
                        }
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CmdPillButton(
                            text = s.delete,
                            bg = palette.pill,
                            fg = palette.danger,
                            modifier = Modifier.weight(1f),
                            height = 30.dp,
                            fontSize = 9.sp,
                            onClick = {
                                if (draftStyles.size <= 1) {
                                    onError(s.keepOneGenreMsg)
                                } else {
                                    pendingDeleteId = style.id
                                }
                            }
                        )
                        CmdPillButton(
                            text = s.close,
                            bg = palette.pill,
                            fg = palette.textPrimary,
                            modifier = Modifier.weight(1f),
                            height = 30.dp,
                            fontSize = 9.sp,
                            onClick = { expandedId = null }
                        )
                    }
                }
            }
        }
    }

    CmdCard(palette = palette) {
        if (confirmReset) {
            InlineConfirmBar(
                label = s.resetGenresConfirm,
                confirmText = s.reset,
                palette = palette,
                onCancel = { confirmReset = false },
                onConfirm = {
                    confirmReset = false
                    persistNow(
                        nextStyles = WidgetConfigStore.DEFAULT_STYLES,
                        changedQueries = WidgetConfigStore.DEFAULT_STYLES.map { it.id },
                        message = s.genresResetMsg
                    )
                }
            )
        } else {
            CmdPillButton(
                text = s.resetDefaultGenresBtn,
                bg = palette.pill,
                fg = palette.textMuted,
                modifier = Modifier.fillMaxWidth(),
                height = 34.dp,
                fontSize = 9.sp,
                onClick = { confirmReset = true }
            )
        }
    }
}

@Composable
private fun SeedsTabContent(
    savedConfig: WidgetConfig,
    palette: CmdPalette,
    nowTitle: String,
    nowArtist: String,
    onUpdateSeeds: (List<SeedTrack>, String?, String) -> Unit,
    onError: (String) -> Unit
) {
    val s = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val enabledStyles = savedConfig.enabledStyles()

    var subTab by remember { mutableStateOf(InspirationsSubTab.SEEDS) }
    var targetStyleId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<DeezerTrackHit>>(emptyList()) }
    val coverCache = remember { mutableStateMapOf<String, Bitmap>() }

    var showBatchInput by remember { mutableStateOf(false) }
    var batchText by remember { mutableStateOf("") }
    var batchProgress by remember { mutableStateOf<String?>(null) }
    var pendingRemoveKey by remember { mutableStateOf<String?>(null) }

    val targetLabel = targetStyleId?.let { id -> savedConfig.findStyle(id)?.chipLabel ?: s.autoLabel } ?: s.autoLabel
    val targetCount = WidgetConfigStore.seedCountForStyle(savedConfig, targetStyleId)
    val displayedSeeds = remember(savedConfig.seeds, targetStyleId) {
        val base = if (targetStyleId == null) {
            savedConfig.seeds
        } else {
            savedConfig.seeds.filter { it.styleId == targetStyleId }
        }
        base.sortedByDescending { it.addedAt }
    }

    CmdCard(palette = palette) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            InspirationsSubTab.values().forEach { tab ->
                val selected = tab == subTab
                val tabLabel = when (tab) {
                    InspirationsSubTab.SEEDS -> s.subTabInspirations
                    InspirationsSubTab.FEEDBACK -> s.subTabFeedback
                }
                CmdPillButton(
                    text = tabLabel,
                    bg = if (selected) palette.cmdGreen else palette.pill,
                    fg = if (selected) Color.Black else palette.textMuted,
                    modifier = Modifier.weight(1f),
                    height = 30.dp,
                    fontSize = 9.sp,
                    onClick = { subTab = tab }
                )
            }
        }
    }

    if (subTab == InspirationsSubTab.FEEDBACK) {
        FeedbackTracksSection(
            palette = palette,
            onStatus = onError
        )
        return
    }

    LaunchedEffect(searchResults) {
        searchResults.forEach { hit ->
            val url = hit.coverUrl
            if (url != null && url !in coverCache) {
                WidgetConfigStore.downloadCoverBitmap(url)?.let { coverCache[url] = it }
            }
        }
    }

    fun runSearch() {
        val q = searchQuery.trim()
        if (q.length < 2) {
            onError(s.typeMinTwoCharsMsg)
            return
        }
        scope.launch {
            isSearching = true
            searchResults = WidgetConfigStore.searchDeezerTracks(q, limit = 10)
            isSearching = false
            if (searchResults.isEmpty()) onError(String.format(Locale.ROOT, s.noDeezerResultsFmt, q))
        }
    }

    CmdCard(palette = palette) {
        CmdText(
            text = if (targetStyleId == null) {
                String.format(Locale.ROOT, s.targetGenreAutoFmt, savedConfig.seeds.size)
            } else {
                String.format(Locale.ROOT, s.targetGenreStyleFmt, targetLabel, targetCount, WidgetConfigStore.MAX_SEEDS_PER_STYLE)
            },
            color = palette.textMuted,
            fontSize = 9.sp
        )
        Spacer(modifier = Modifier.height(5.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CmdPillButton(
                text = "${s.autoLabel} (${savedConfig.seeds.size})",
                bg = if (targetStyleId == null) palette.cmdGreen else palette.pill,
                fg = if (targetStyleId == null) Color.Black else palette.textMuted,
                height = 28.dp,
                horizontalPadding = 10.dp,
                fontSize = 9.sp,
                onClick = {
                    targetStyleId = null
                    pendingRemoveKey = null
                }
            )
            enabledStyles.forEach { st ->
                val selected = targetStyleId == st.id
                val stCount = WidgetConfigStore.seedCountForStyle(savedConfig, st.id)
                CmdPillButton(
                    text = "${st.chipLabel} ($stCount)",
                    bg = if (selected) palette.cmdGreen else palette.pill,
                    fg = if (selected) Color.Black else palette.textMuted,
                    height = 28.dp,
                    horizontalPadding = 10.dp,
                    fontSize = 9.sp,
                    onClick = {
                        targetStyleId = st.id
                        pendingRemoveKey = null
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CmdTextInput(
                value = searchQuery,
                placeholder = s.searchTrackPlaceholder,
                palette = palette,
                modifier = Modifier.weight(1f),
                imeAction = ImeAction.Search,
                onImeAction = { runSearch() },
                onValueChange = { searchQuery = it }
            )
            CmdPillButton(
                text = if (isSearching) "..." else "⌕",
                bg = palette.cmdGreen,
                fg = Color.Black,
                width = 42.dp,
                height = 38.dp,
                fontSize = 14.sp,
                onClick = { runSearch() }
            )
        }

        Spacer(modifier = Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            CmdPillButton(
                text = s.addCurrentTrackBtn,
                bg = palette.pill,
                fg = palette.cmdGreenText,
                modifier = Modifier.weight(1f),
                height = 30.dp,
                fontSize = 9.sp,
                onClick = {
                    if (nowTitle.isBlank() ||
                        nowTitle == TrackConstants.DEFAULT_TITLE ||
                        nowArtist.isBlank() ||
                        nowArtist == TrackConstants.DEFAULT_ARTIST
                    ) {
                        onError(s.noCurrentTrackMsg)
                    } else if (!WidgetConfigStore.canAddSeedForStyle(savedConfig, targetStyleId)) {
                        onError(String.format(Locale.ROOT, s.limitReachedFmt, WidgetConfigStore.MAX_SEEDS_PER_STYLE, targetLabel))
                    } else {
                        scope.launch {
                            val match = WidgetConfigStore.searchDeezerTracks("$nowArtist $nowTitle", limit = 1)
                                .firstOrNull()
                            val key = WidgetConfigStore.buildSeedKey(nowTitle, nowArtist)
                            if (savedConfig.seeds.any { it.key == key }) {
                                onError(s.alreadySavedMsg)
                            } else {
                                val added = SeedTrack(
                                    key = key,
                                    title = match?.title ?: nowTitle,
                                    artist = match?.artist ?: nowArtist,
                                    deezerArtistId = match?.deezerArtistId ?: 0L,
                                    coverUrl = match?.coverUrl,
                                    styleId = targetStyleId
                                )
                                onUpdateSeeds(
                                    listOf(added) + savedConfig.seeds,
                                    targetStyleId,
                                    String.format(Locale.ROOT, s.inspirationAddedFmt, added.title)
                                )
                            }
                        }
                    }
                }
            )
            CmdPillButton(
                text = if (showBatchInput) s.closeListBtn else s.pasteListBtn,
                bg = palette.pill,
                fg = palette.textPrimary,
                modifier = Modifier.weight(1f),
                height = 30.dp,
                fontSize = 9.sp,
                onClick = { showBatchInput = !showBatchInput }
            )
        }

        if (showBatchInput) {
            Spacer(modifier = Modifier.height(8.dp))
            CmdText(text = s.batchHint, color = palette.textMuted, fontSize = 9.sp)
            Spacer(modifier = Modifier.height(3.dp))
            CmdTextInput(
                value = batchText,
                placeholder = "Daft Punk - One More Time\nMylène Farmer - Désenchantée",
                palette = palette,
                singleLine = false,
                minHeight = 84.dp,
                onValueChange = { batchText = it }
            )
            Spacer(modifier = Modifier.height(6.dp))
            CmdPillButton(
                text = batchProgress ?: s.resolveAndAddBtn,
                bg = palette.cmdGreen,
                fg = Color.Black,
                modifier = Modifier.fillMaxWidth(),
                height = 32.dp,
                fontSize = 10.sp,
                onClick = {
                    if (batchProgress != null) return@CmdPillButton
                    val entries = parseBatchLines(batchText)
                    if (entries.isEmpty()) {
                        onError(s.pasteValidLineMsg)
                        return@CmdPillButton
                    }
                    val remaining = WidgetConfigStore.MAX_SEEDS_PER_STYLE - targetCount
                    if (remaining <= 0) {
                        onError(String.format(Locale.ROOT, s.limitReachedFmt, WidgetConfigStore.MAX_SEEDS_PER_STYLE, targetLabel))
                        return@CmdPillButton
                    }
                    scope.launch {
                        val existing = savedConfig.seeds.associateBy { it.key }.toMutableMap()
                        var addedCount = 0
                        var skippedQuota = 0
                        entries.forEachIndexed { idx, (artist, title) ->
                            if (addedCount >= remaining) {
                                skippedQuota++
                                return@forEachIndexed
                            }
                            batchProgress = String.format(Locale.ROOT, s.batchSearchingFmt, idx + 1, entries.size)
                            val hit = WidgetConfigStore.searchDeezerTracks("$artist $title".trim(), limit = 1)
                                .firstOrNull()
                            val finalTitle = hit?.title ?: title
                            val finalArtist = hit?.artist ?: artist.ifBlank { s.unknownArtist }
                            val key = WidgetConfigStore.buildSeedKey(finalTitle, finalArtist)
                            if (key !in existing) {
                                existing[key] = SeedTrack(
                                    key = key,
                                    title = finalTitle,
                                    artist = finalArtist,
                                    deezerArtistId = hit?.deezerArtistId ?: 0L,
                                    coverUrl = hit?.coverUrl,
                                    styleId = targetStyleId
                                )
                                addedCount++
                            }
                        }
                        batchProgress = null
                        batchText = ""
                        showBatchInput = false
                        val suffix = if (skippedQuota > 0) {
                            String.format(Locale.ROOT, s.batchIgnoredFmt, skippedQuota, WidgetConfigStore.MAX_SEEDS_PER_STYLE)
                        } else ""
                        onUpdateSeeds(
                            existing.values.sortedByDescending { it.addedAt },
                            targetStyleId,
                            String.format(Locale.ROOT, s.batchAddedFmt, addedCount, suffix)
                        )
                    }
                }
            )
        }
    }

    if (searchResults.isNotEmpty()) {
        CmdCard(palette = palette) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CmdText(
                    text = String.format(Locale.ROOT, s.deezerResultsFmt, searchResults.size),
                    color = palette.cmdGreenText,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                CmdPillButton(
                    text = s.clearBtn,
                    bg = palette.pill,
                    fg = palette.textMuted,
                    height = 24.dp,
                    horizontalPadding = 8.dp,
                    fontSize = 8.sp,
                    onClick = { searchResults = emptyList() }
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            searchResults.forEachIndexed { idx, hit ->
                if (idx > 0) Spacer(modifier = Modifier.height(5.dp))
                val key = WidgetConfigStore.buildSeedKey(hit.title, hit.artist)
                val existingSeed = savedConfig.seeds.firstOrNull { it.key == key }
                val alreadySaved = existingSeed != null
                val bmp = hit.coverUrl?.let { coverCache[it] }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.pill)
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CoverThumbnail(bmp = bmp, palette = palette, size = 40.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        CmdText(text = hit.title, color = palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        CmdText(text = hit.artist, color = palette.textMuted, fontSize = 9.sp)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    CmdPillButton(
                        text = if (alreadySaved) "✓" else "+",
                        bg = if (alreadySaved) palette.cardSurface else palette.cmdGreen,
                        fg = if (alreadySaved) palette.cmdGreenText else Color.Black,
                        width = 34.dp,
                        height = 34.dp,
                        fontSize = 14.sp,
                        onClick = {
                            if (alreadySaved) {
                                onUpdateSeeds(
                                    savedConfig.seeds.filterNot { it.key == key },
                                    existingSeed?.styleId,
                                    String.format(Locale.ROOT, s.inspirationRemovedFmt, hit.title)
                                )
                            } else if (!WidgetConfigStore.canAddSeedForStyle(savedConfig, targetStyleId)) {
                                onError(String.format(Locale.ROOT, s.limitReachedFmt, WidgetConfigStore.MAX_SEEDS_PER_STYLE, targetLabel))
                            } else {
                                val seed = SeedTrack(
                                    key = key,
                                    title = hit.title,
                                    artist = hit.artist,
                                    deezerArtistId = hit.deezerArtistId,
                                    coverUrl = hit.coverUrl,
                                    styleId = targetStyleId
                                )
                                onUpdateSeeds(
                                    listOf(seed) + savedConfig.seeds,
                                    targetStyleId,
                                    String.format(Locale.ROOT, s.inspirationAddedFmt, hit.title)
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    CmdCard(palette = palette) {
        CmdText(
            text = if (targetStyleId == null) {
                String.format(Locale.ROOT, s.inspirationsAllTitleFmt, displayedSeeds.size)
            } else {
                String.format(Locale.ROOT, s.inspirationsStyleTitleFmt, targetLabel, displayedSeeds.size, WidgetConfigStore.MAX_SEEDS_PER_STYLE)
            },
            color = palette.cmdGreenText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        CmdText(
            text = if (targetStyleId == null) {
                String.format(Locale.ROOT, s.inspirationsAllDescFmt, targetCount, WidgetConfigStore.MAX_SEEDS_PER_STYLE)
            } else {
                String.format(Locale.ROOT, s.inspirationsStyleDescFmt, targetLabel)
            },
            color = palette.textMuted,
            fontSize = 9.sp
        )
        Spacer(modifier = Modifier.height(6.dp))

        if (displayedSeeds.isEmpty()) {
            CmdText(
                text = if (targetStyleId == null) {
                    s.inspirationsAllEmpty
                } else {
                    String.format(Locale.ROOT, s.inspirationsStyleEmptyFmt, targetLabel)
                },
                color = palette.textMuted,
                fontSize = 10.sp,
                maxLines = 3
            )
        } else {
            displayedSeeds.forEachIndexed { idx, seed ->
                if (idx > 0) Spacer(modifier = Modifier.height(5.dp))
                val styleObj = seed.styleId?.let { id -> savedConfig.findStyle(id) }
                val styleChip = when {
                    styleObj == null -> s.autoLabel
                    styleObj.enabled -> styleObj.chipLabel
                    else -> "${styleObj.chipLabel} (OFF)"
                }

                if (pendingRemoveKey == seed.key) {
                    InlineConfirmBar(
                        label = String.format(Locale.ROOT, s.removeConfirmFmt, seed.title),
                        confirmText = s.remove,
                        palette = palette,
                        onCancel = { pendingRemoveKey = null },
                        onConfirm = {
                            onUpdateSeeds(
                                savedConfig.seeds.filterNot { it.key == seed.key },
                                seed.styleId,
                                String.format(Locale.ROOT, s.inspirationRemovedFmt, seed.title)
                            )
                            pendingRemoveKey = null
                        }
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.pill)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.cardSurface)
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            CmdText(
                                text = styleChip,
                                color = if (styleObj?.enabled == false) palette.textMuted else palette.cmdGreenText,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            CmdText(text = seed.title, color = palette.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            CmdText(text = seed.artist, color = palette.textMuted, fontSize = 9.sp)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        CmdPillButton(
                            text = "✕",
                            bg = palette.cardSurface,
                            fg = palette.textMuted,
                            width = 28.dp,
                            height = 28.dp,
                            fontSize = 11.sp,
                            onClick = { pendingRemoveKey = seed.key }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedbackTracksSection(
    palette: CmdPalette,
    onStatus: (String) -> Unit
) {
    val context = LocalContext.current
    val s = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    var items by remember { mutableStateOf<List<FeedbackTrackItem>>(emptyList()) }
    var filter by remember { mutableStateOf(FeedbackFilter.ALL) }
    var isLoading by remember { mutableStateOf(true) }

    fun reload() {
        scope.launch {
            isLoading = true
            items = withContext(Dispatchers.IO) { MusicRepository.getFeedbackTracks(context) }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    val likedCount = items.count { it.status == TrackFeedback.LIKED }
    val dislikedCount = items.count { it.status == TrackFeedback.DISLIKED }
    val displayed = when (filter) {
        FeedbackFilter.ALL -> items
        FeedbackFilter.LIKED -> items.filter { it.status == TrackFeedback.LIKED }
        FeedbackFilter.DISLIKED -> items.filter { it.status == TrackFeedback.DISLIKED }
    }

    fun applyChange(item: FeedbackTrackItem, nextStatus: TrackFeedback) {
        scope.launch {
            items = withContext(Dispatchers.IO) {
                val updated = MusicRepository.updateFeedbackFromApp(context, item, nextStatus)
                YtmGlanceWidget().updateAll(context)
                updated
            }
            val msg = when (nextStatus) {
                TrackFeedback.LIKED -> String.format(Locale.ROOT, s.markedLikedFmt, item.title)
                TrackFeedback.DISLIKED -> String.format(Locale.ROOT, s.markedDislikedFmt, item.title)
                TrackFeedback.NONE -> if (item.status == TrackFeedback.LIKED) {
                    String.format(Locale.ROOT, s.likeRemovedFmt, item.title)
                } else {
                    String.format(Locale.ROOT, s.dislikeRemovedFmt, item.title)
                }
            }
            onStatus(msg)
        }
    }

    CmdCard(palette = palette) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CmdText(
                text = String.format(Locale.ROOT, s.widgetFeedbackTitleFmt, items.size),
                color = palette.cmdGreenText,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            CmdPillButton(
                text = "↻",
                bg = palette.pill,
                fg = palette.textMuted,
                width = 28.dp,
                height = 28.dp,
                fontSize = 12.sp,
                onClick = { reload() }
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CmdPillButton(
                text = String.format(Locale.ROOT, s.allFilterFmt, items.size),
                bg = if (filter == FeedbackFilter.ALL) palette.cmdGreen else palette.pill,
                fg = if (filter == FeedbackFilter.ALL) Color.Black else palette.textMuted,
                modifier = Modifier.weight(1f),
                height = 28.dp,
                fontSize = 9.sp,
                onClick = { filter = FeedbackFilter.ALL }
            )
            CmdPillButton(
                text = "♥ ($likedCount)",
                bg = if (filter == FeedbackFilter.LIKED) palette.cmdGreen else palette.pill,
                fg = if (filter == FeedbackFilter.LIKED) Color.Black else palette.cmdGreenText,
                modifier = Modifier.weight(1f),
                height = 28.dp,
                fontSize = 9.sp,
                onClick = { filter = FeedbackFilter.LIKED }
            )
            CmdPillButton(
                text = "✕ ($dislikedCount)",
                bg = if (filter == FeedbackFilter.DISLIKED) palette.danger else palette.pill,
                fg = if (filter == FeedbackFilter.DISLIKED) Color.Black else palette.danger,
                modifier = Modifier.weight(1f),
                height = 28.dp,
                fontSize = 9.sp,
                onClick = { filter = FeedbackFilter.DISLIKED }
            )
        }

        Spacer(modifier = Modifier.height(5.dp))
        CmdText(
            text = s.feedbackHint,
            color = palette.textMuted,
            fontSize = 9.sp,
            maxLines = 2
        )

        Spacer(modifier = Modifier.height(8.dp))

        when {
            isLoading -> {
                CmdText(
                    text = s.loadingTracks,
                    color = palette.textMuted,
                    fontSize = 10.sp
                )
            }
            displayed.isEmpty() -> {
                val emptyText = when (filter) {
                    FeedbackFilter.ALL -> s.feedbackAllEmpty
                    FeedbackFilter.LIKED -> s.feedbackLikedEmpty
                    FeedbackFilter.DISLIKED -> s.feedbackDislikedEmpty
                }
                CmdText(
                    text = emptyText,
                    color = palette.textMuted,
                    fontSize = 10.sp,
                    maxLines = 3
                )
            }
            else -> {
                displayed.forEachIndexed { idx, item ->
                    if (idx > 0) Spacer(modifier = Modifier.height(5.dp))
                    val isLiked = item.status == TrackFeedback.LIKED
                    val isDisliked = item.status == TrackFeedback.DISLIKED

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.pill)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.cardSurface)
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            CmdText(
                                text = if (isLiked) "♥" else "✕",
                                color = if (isLiked) palette.cmdGreenText else palette.danger,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            CmdText(
                                text = item.title,
                                color = palette.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            CmdText(
                                text = item.artist,
                                color = palette.textMuted,
                                fontSize = 9.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        CmdPillButton(
                            text = "♥",
                            bg = if (isLiked) palette.cmdGreen else palette.cardSurface,
                            fg = if (isLiked) Color.Black else palette.cmdGreenText,
                            width = 30.dp,
                            height = 28.dp,
                            fontSize = 12.sp,
                            onClick = {
                                val next = if (isLiked) TrackFeedback.NONE else TrackFeedback.LIKED
                                applyChange(item, next)
                            }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        CmdPillButton(
                            text = "✕",
                            bg = if (isDisliked) palette.danger else palette.cardSurface,
                            fg = if (isDisliked) Color.Black else palette.danger,
                            width = 30.dp,
                            height = 28.dp,
                            fontSize = 11.sp,
                            onClick = {
                                val next = if (isDisliked) TrackFeedback.NONE else TrackFeedback.DISLIKED
                                applyChange(item, next)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemesTabContent(
    savedConfig: WidgetConfig,
    palette: CmdPalette,
    nowTitle: String,
    nowArtist: String,
    onUpdateThemeConfig: (WidgetConfig, String) -> Unit,
    onCopyConfigJson: () -> Unit,
    onPasteConfigJson: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val s = LocalAppStrings.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val previewTitle = nowTitle.takeIf { it.isNotBlank() && it != TrackConstants.DEFAULT_TITLE } ?: "DÉSENCHANTÉE ÇA"
    val previewArtist = nowArtist.takeIf { it.isNotBlank() && it != TrackConstants.DEFAULT_ARTIST } ?: s.livePreviewArtist
    val accentArgb = savedConfig.themePreset.accentTextArgb
    val progressBmp = remember(accentArgb, savedConfig.showOffDots, savedConfig.dotDensity, screenWidthDp) {
        DotMatrixRenderer.renderProgressBarBitmap(
            context = context,
            widthDp = (screenWidthDp - 130f).coerceAtLeast(100f),
            progress = 0.62f,
            accentColor = accentArgb,
            offDotColor = if (savedConfig.showOffDots) 0x26FFFFFF else 0x14FFFFFF,
            dotDensity = savedConfig.dotDensity
        )
    }

    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val qrPayload = remember(savedConfig) { WidgetConfigStore.exportCompactQrJson(savedConfig) }
    LaunchedEffect(qrPayload) {
        qrBitmap = withContext(Dispatchers.Default) {
            QrCodeHelper.generateQrBitmap(
                content = qrPayload,
                sizePx = 420
            )
        }
    }

    CmdCard(palette = palette) {
        CmdText(text = s.liveThemePreview, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.pill)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CmdText(
                    text = "● ${AppI18n.themeLabel(savedConfig.themePreset, s)}",
                    color = palette.cmdGreenText,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                CmdText(
                    text = AppI18n.densityLabel(savedConfig.dotDensity, s),
                    color = palette.textMuted,
                    fontSize = 8.sp
                )
            }
            DotMatrixBanner(
                text = previewTitle,
                textColor = palette.textPrimary,
                preserveAccents = savedConfig.preserveDotAccents,
                maxWidthDp = (screenWidthDp - 76f).coerceAtLeast(120f),
                showOffDots = savedConfig.showOffDots,
                dotDensity = savedConfig.dotDensity
            )
            CmdText(text = previewArtist, color = palette.textMuted, fontSize = 10.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    bitmap = progressBmp.asImageBitmap(),
                    contentDescription = s.liveThemePreview,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.Low,
                    modifier = Modifier
                        .weight(1f)
                        .height(with(density) { progressBmp.height.toDp() })
                )
                Spacer(modifier = Modifier.width(6.dp))
                CmdText(text = "2:18/3:42", color = palette.textMuted, fontSize = 8.sp)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                CmdPillButton(text = "<<", bg = palette.cardSurface, fg = palette.textPrimary, modifier = Modifier.weight(1f), height = 28.dp, fontSize = 9.sp, onClick = {})
                CmdPillButton(text = "PAUSE", bg = palette.cmdGreen, fg = Color.Black, modifier = Modifier.weight(1.2f), height = 28.dp, fontSize = 9.sp, onClick = {})
                CmdPillButton(text = ">>", bg = palette.cardSurface, fg = palette.textPrimary, modifier = Modifier.weight(1f), height = 28.dp, fontSize = 9.sp, onClick = {})
            }
        }
    }

    CmdCard(palette = palette) {
        CmdText(text = s.accentColor, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(7.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ThemePreset.values().forEach { preset ->
                val selected = savedConfig.themePreset == preset
                val swatch = Color(preset.accentArgb)
                val themeName = AppI18n.themeLabel(preset, s)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) swatch else palette.pill)
                        .border(1.dp, if (selected) swatch else palette.border, RoundedCornerShape(9.dp))
                        .clickable {
                            onUpdateThemeConfig(
                                savedConfig.copy(themePreset = preset),
                                String.format(Locale.ROOT, s.themeAppliedFmt, themeName)
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) Color.Black else swatch)
                    )
                    CmdText(
                        text = themeName,
                        color = if (selected) Color.Black else palette.textPrimary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    CmdCard(palette = palette) {
        CmdText(text = s.dotMatrixTitle, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(7.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            DotDensity.values().forEach { densityOpt ->
                val selected = savedConfig.dotDensity == densityOpt
                val densityName = AppI18n.densityLabel(densityOpt, s)
                CmdPillButton(
                    text = densityName,
                    bg = if (selected) palette.cmdGreen else palette.pill,
                    fg = if (selected) Color.Black else palette.textMuted,
                    modifier = Modifier.weight(1f),
                    height = 32.dp,
                    fontSize = 9.sp,
                    onClick = {
                        onUpdateThemeConfig(
                            savedConfig.copy(dotDensity = densityOpt),
                            String.format(Locale.ROOT, s.dotDensityAppliedFmt, densityName)
                        )
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            CmdPillButton(
                text = s.offDotsOn,
                bg = if (savedConfig.showOffDots) palette.cmdGreen else palette.pill,
                fg = if (savedConfig.showOffDots) Color.Black else palette.textMuted,
                modifier = Modifier.weight(1f),
                height = 30.dp,
                fontSize = 9.sp,
                onClick = {
                    onUpdateThemeConfig(savedConfig.copy(showOffDots = true), s.offDotsShownMsg)
                }
            )
            CmdPillButton(
                text = s.offDotsPure,
                bg = if (!savedConfig.showOffDots) palette.cmdGreen else palette.pill,
                fg = if (!savedConfig.showOffDots) Color.Black else palette.textMuted,
                modifier = Modifier.weight(1f),
                height = 30.dp,
                fontSize = 9.sp,
                onClick = {
                    onUpdateThemeConfig(savedConfig.copy(showOffDots = false), s.offDotsHiddenMsg)
                }
            )
        }
        Spacer(modifier = Modifier.height(7.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            CmdPillButton(
                text = s.accentsModeOn,
                bg = if (savedConfig.preserveDotAccents) palette.cmdGreen else palette.pill,
                fg = if (savedConfig.preserveDotAccents) Color.Black else palette.textMuted,
                modifier = Modifier.weight(1f),
                height = 30.dp,
                fontSize = 9.sp,
                onClick = {
                    onUpdateThemeConfig(savedConfig.copy(preserveDotAccents = true), s.accentsOnMsg)
                }
            )
            CmdPillButton(
                text = s.accentsModeOff,
                bg = if (!savedConfig.preserveDotAccents) palette.cmdGreen else palette.pill,
                fg = if (!savedConfig.preserveDotAccents) Color.Black else palette.textMuted,
                modifier = Modifier.weight(1f),
                height = 30.dp,
                fontSize = 9.sp,
                onClick = {
                    onUpdateThemeConfig(savedConfig.copy(preserveDotAccents = false), s.accentsOffMsg)
                }
            )
        }
    }

    CmdCard(palette = palette) {
        CmdText(text = s.quickShareTitle, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        CmdText(
            text = s.quickShareDesc,
            color = palette.textMuted.copy(alpha = 0.8f),
            fontSize = 9.sp,
            maxLines = 2
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.pill)
                .padding(14.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = qrBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = s.quickShareTitle,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier
                        .size(180.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .padding(6.dp)
                )
            } else {
                CmdText(
                    text = s.qrTooLargeMsg,
                    color = palette.textMuted,
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 3
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CmdPillButton(
                text = s.copyJsonBtn,
                bg = palette.pill,
                fg = palette.cmdGreenText,
                modifier = Modifier.weight(1f),
                height = 32.dp,
                fontSize = 9.sp,
                onClick = onCopyConfigJson
            )
            CmdPillButton(
                text = s.pasteJsonBtn,
                bg = palette.pill,
                fg = palette.textPrimary,
                modifier = Modifier.weight(1f),
                height = 32.dp,
                fontSize = 9.sp,
                onClick = onPasteConfigJson
            )
        }
    }
}

@Composable
private fun SystemTabContent(
    savedConfig: WidgetConfig,
    palette: CmdPalette,
    listenerEnabled: Boolean,
    batteryOk: Boolean,
    backupStatus: BackupFolderStatus,
    onOpenListenerSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onRefreshStatus: () -> Unit,
    onPickBackupFolder: () -> Unit,
    onSyncBackupNow: () -> Unit,
    onRestoreBackupFolder: () -> Unit,
    onClearBackupFolder: () -> Unit,
    onUpdatePlayerSource: (PlayerSourceMode, Set<String>, String) -> Unit,
    onSelectLaunchPackage: (String, String) -> Unit,
    onReschedulePeriodic: () -> Unit,
    onToggleAccents: (Boolean) -> Unit,
    onPinWidget: () -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onResetAll: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenUserGuide: () -> Unit
) {
    val s = LocalAppStrings.current
    var confirmReset by remember { mutableStateOf(false) }

    CmdCard(palette = palette) {
        CmdText(text = s.homeWidgetTitle, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        if (listenerEnabled) {
            CmdText(
                text = s.homeWidgetDesc,
                color = palette.textMuted.copy(alpha = 0.8f),
                fontSize = 9.sp,
                maxLines = 2
            )
            Spacer(modifier = Modifier.height(7.dp))
            CmdPillButton(
                text = s.addWidgetFullBtn,
                bg = palette.cmdGreen,
                fg = Color.Black,
                modifier = Modifier.fillMaxWidth(),
                height = 36.dp,
                fontSize = 10.sp,
                onClick = onPinWidget
            )
        } else {
            CmdText(
                text = s.notifRequiredTitle,
                color = palette.danger,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(3.dp))
            CmdText(
                text = s.notifRequiredDesc,
                color = palette.textMuted.copy(alpha = 0.85f),
                fontSize = 9.sp,
                maxLines = 2
            )
            Spacer(modifier = Modifier.height(7.dp))
            CmdPillButton(
                text = s.allowNotifBtn,
                bg = palette.cmdGreen,
                fg = Color.Black,
                modifier = Modifier.fillMaxWidth(),
                height = 36.dp,
                fontSize = 10.sp,
                onClick = onOpenListenerSettings
            )
        }
    }

    CmdCard(palette = palette) {
        CmdText(text = s.notifAccessTitle, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(5.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CmdText(
                text = if (listenerEnabled) s.notifActive else s.notifInactive,
                color = if (listenerEnabled) palette.cmdGreenText else palette.danger,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            CmdPillButton(
                text = s.syncBtn,
                bg = palette.pill,
                fg = palette.textMuted,
                width = 30.dp,
                height = 30.dp,
                fontSize = 12.sp,
                onClick = onRefreshStatus
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        CmdPillButton(
            text = s.openAndroidSettingsBtn,
            bg = palette.pill,
            fg = palette.textPrimary,
            modifier = Modifier.fillMaxWidth(),
            height = 34.dp,
            fontSize = 10.sp,
            onClick = onOpenListenerSettings
        )
    }

    CmdCard(palette = palette) {
        CmdText(text = s.batteryTitle, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(5.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CmdText(
                text = if (batteryOk) s.batteryExempt else s.batteryLimited,
                color = if (batteryOk) palette.cmdGreenText else palette.danger,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            CmdPillButton(
                text = s.syncBtn,
                bg = palette.pill,
                fg = palette.textMuted,
                width = 30.dp,
                height = 30.dp,
                fontSize = 12.sp,
                onClick = onRefreshStatus
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        CmdText(
            text = s.batteryDesc,
            color = palette.textMuted.copy(alpha = 0.8f),
            fontSize = 8.sp,
            maxLines = 2
        )
        Spacer(modifier = Modifier.height(6.dp))
        CmdPillButton(
            text = if (batteryOk) s.viewBatterySettingsBtn else s.excludeBatteryBtn,
            bg = if (batteryOk) palette.pill else palette.cmdGreen,
            fg = if (batteryOk) palette.textPrimary else Color.Black,
            modifier = Modifier.fillMaxWidth(),
            height = 34.dp,
            fontSize = 10.sp,
            onClick = onOpenBatterySettings
        )
    }

    CmdCard(palette = palette) {
        CmdText(text = s.streamingServicesTitle, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        CmdText(
            text = s.streamingServicesDesc,
            color = palette.textMuted.copy(alpha = 0.8f),
            fontSize = 9.sp,
            maxLines = 3
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            PlayerSourceMode.values().forEach { mode ->
                val selected = savedConfig.playerMode == mode
                val modeName = AppI18n.playerModeLabel(mode, s)
                CmdPillButton(
                    text = modeName,
                    bg = if (selected) palette.cmdGreen else palette.pill,
                    fg = if (selected) Color.Black else palette.textMuted,
                    modifier = Modifier.weight(1f),
                    height = 32.dp,
                    fontSize = 8.sp,
                    onClick = {
                        val nextSet = savedConfig.allowedPackages.ifEmpty { setOf(TrackConstants.YTM_PACKAGE) }
                        onUpdatePlayerSource(
                            mode,
                            nextSet,
                            String.format(Locale.ROOT, s.playerModeChangedFmt, modeName)
                        )
                    }
                )
            }
        }
        if (savedConfig.playerMode == PlayerSourceMode.CUSTOM) {
            Spacer(modifier = Modifier.height(7.dp))
            WidgetConfigStore.KNOWN_PLAYERS.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    pair.forEach { player ->
                        val active = player.packageName in savedConfig.allowedPackages
                        CmdPillButton(
                            text = "${if (active) "● " else "○ "}${player.label}",
                            bg = if (active) palette.cmdGreen else palette.pill,
                            fg = if (active) Color.Black else palette.textMuted,
                            modifier = Modifier.weight(1f),
                            height = 30.dp,
                            fontSize = 9.sp,
                            onClick = {
                                val next = savedConfig.allowedPackages.toMutableSet()
                                if (active && next.size > 1) {
                                    next.remove(player.packageName)
                                } else {
                                    next.add(player.packageName)
                                }
                                onUpdatePlayerSource(
                                    PlayerSourceMode.CUSTOM,
                                    next,
                                    String.format(Locale.ROOT, s.activePlayersUpdatedFmt, next.size)
                                )
                            }
                        )
                    }
                }
            }
        }
        val targetPlayers = savedConfig.availableTargetPlayers()
        if (targetPlayers.size > 1) {
            val activeLaunchPkg = savedConfig.effectiveLaunchPackage()
            Spacer(modifier = Modifier.height(8.dp))
            CmdText(
                text = s.defaultLaunchTitle,
                color = palette.textMuted,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            targetPlayers.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    row.forEach { player ->
                        val selected = player.packageName == activeLaunchPkg
                        CmdPillButton(
                            text = "${if (selected) "● " else ""}${TrackUtils.shortSourceLabel(player.packageName)}",
                            bg = if (selected) palette.cmdGreen else palette.pill,
                            fg = if (selected) Color.Black else palette.textMuted,
                            modifier = Modifier.weight(1f),
                            height = 28.dp,
                            fontSize = 8.sp,
                            onClick = { onSelectLaunchPackage(player.packageName, player.label) }
                        )
                    }
                }
            }
        }
    }

    CmdCard(palette = palette) {
        CmdText(text = s.autoRefreshTitle, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CmdText(
                text = s.autoRefreshActive,
                color = palette.cmdGreenText,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            CmdPillButton(
                text = s.syncBtn,
                bg = palette.pill,
                fg = palette.cmdGreenText,
                width = 30.dp,
                height = 28.dp,
                fontSize = 12.sp,
                onClick = onReschedulePeriodic
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        CmdText(
            text = s.autoRefreshDesc,
            color = palette.textMuted.copy(alpha = 0.8f),
            fontSize = 8.sp,
            maxLines = 2
        )
    }

    CmdCard(palette = palette) {
        CmdText(text = s.dotMatrixPreviewTitle, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.pill)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            DotMatrixBanner(
                text = "DÉSENCHANTÉE ÇA",
                textColor = palette.textPrimary,
                preserveAccents = savedConfig.preserveDotAccents,
                maxWidthDp = LocalConfiguration.current.screenWidthDp.toFloat() - 80f
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            CmdPillButton(
                text = s.accentsModeOn,
                bg = if (savedConfig.preserveDotAccents) palette.cmdGreen else palette.pill,
                fg = if (savedConfig.preserveDotAccents) Color.Black else palette.textMuted,
                modifier = Modifier.weight(1f),
                height = 32.dp,
                fontSize = 9.sp,
                onClick = { onToggleAccents(true) }
            )
            CmdPillButton(
                text = s.accentsModeOff,
                bg = if (!savedConfig.preserveDotAccents) palette.cmdGreen else palette.pill,
                fg = if (!savedConfig.preserveDotAccents) Color.Black else palette.textMuted,
                modifier = Modifier.weight(1f),
                height = 32.dp,
                fontSize = 9.sp,
                onClick = { onToggleAccents(false) }
            )
        }
    }

    CmdCard(palette = palette) {
        CmdText(text = s.autoBackupTitle, color = palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(5.dp))
        CmdText(
            text = s.autoBackupActive,
            color = palette.cmdGreenText,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        CmdText(
            text = s.autoBackupDesc,
            color = palette.textMuted.copy(alpha = 0.8f),
            fontSize = 8.sp,
            maxLines = 3
        )
        Spacer(modifier = Modifier.height(7.dp))
        if (backupStatus.isConfigured) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.pill)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                CmdText(
                    text = String.format(Locale.ROOT, s.mirrorLabelFmt, backupStatus.displayLabel, BackupSyncManager.BACKUP_FILE_NAME),
                    color = palette.cmdGreenText,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
                CmdText(
                    text = backupStatus.formattedLastSync(s),
                    color = palette.textMuted,
                    fontSize = 8.sp
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                CmdPillButton(
                    text = s.saveBtn,
                    bg = palette.cmdGreen,
                    fg = Color.Black,
                    modifier = Modifier.weight(1f),
                    height = 30.dp,
                    fontSize = 9.sp,
                    onClick = onSyncBackupNow
                )
                CmdPillButton(
                    text = s.restoreBtn,
                    bg = palette.pill,
                    fg = palette.textPrimary,
                    modifier = Modifier.weight(1f),
                    height = 30.dp,
                    fontSize = 9.sp,
                    onClick = onRestoreBackupFolder
                )
            }
            Spacer(modifier = Modifier.height(5.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                CmdPillButton(
                    text = s.changeFolderBtn,
                    bg = palette.pill,
                    fg = palette.textMuted,
                    modifier = Modifier.weight(1f),
                    height = 28.dp,
                    fontSize = 8.sp,
                    onClick = onPickBackupFolder
                )
                CmdPillButton(
                    text = s.disableBtn,
                    bg = palette.pill,
                    fg = palette.danger,
                    modifier = Modifier.weight(1f),
                    height = 28.dp,
                    fontSize = 8.sp,
                    onClick = onClearBackupFolder
                )
            }
        } else {
            CmdPillButton(
                text = s.pickMirrorFolderBtn,
                bg = palette.cmdGreen,
                fg = Color.Black,
                modifier = Modifier.fillMaxWidth(),
                height = 34.dp,
                fontSize = 9.sp,
                onClick = onPickBackupFolder
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        CmdText(text = s.manualBackupTitle, color = palette.textMuted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(5.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CmdPillButton(
                text = s.exportJsonBtn,
                bg = palette.pill,
                fg = palette.textPrimary,
                modifier = Modifier.weight(1f),
                height = 34.dp,
                fontSize = 9.sp,
                onClick = onExportJson
            )
            CmdPillButton(
                text = s.importJsonBtn,
                bg = palette.pill,
                fg = palette.textPrimary,
                modifier = Modifier.weight(1f),
                height = 34.dp,
                fontSize = 9.sp,
                onClick = onImportJson
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (confirmReset) {
            InlineConfirmBar(
                label = s.resetAllConfirm,
                confirmText = s.reset,
                palette = palette,
                onCancel = { confirmReset = false },
                onConfirm = {
                    confirmReset = false
                    onResetAll()
                }
            )
        } else {
            CmdPillButton(
                text = s.resetConfigBtn,
                bg = palette.pill,
                fg = palette.danger,
                modifier = Modifier.fillMaxWidth(),
                height = 34.dp,
                fontSize = 9.sp,
                onClick = { confirmReset = true }
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        CmdPillButton(
            text = s.restartOnboardingBtn,
            bg = palette.pill,
            fg = palette.cmdGreenText,
            modifier = Modifier.fillMaxWidth(),
            height = 34.dp,
            fontSize = 9.sp,
            onClick = onOpenOnboarding
        )
        Spacer(modifier = Modifier.height(6.dp))
        CmdPillButton(
            text = s.howItWorksOffline,
            bg = palette.cmdGreen,
            fg = Color.Black,
            modifier = Modifier.fillMaxWidth(),
            height = 34.dp,
            fontSize = 9.sp,
            onClick = onOpenUserGuide
        )
    }
}

@Composable
internal fun CmdCard(palette: CmdPalette, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(palette.cardSurface)
            .border(1.dp, palette.border, RoundedCornerShape(22.dp))
            .padding(horizontal = 11.dp, vertical = 10.dp)
    ) {
        content()
    }
}

@Composable
internal fun CmdPillButton(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp = 32.dp,
    horizontalPadding: Dp = 6.dp,
    fontSize: TextUnit = 10.sp,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .then(if (width != null) Modifier.width(width) else Modifier)
            .height(height)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center
    ) {
        CmdText(text = text, color = fg, fontSize = fontSize, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun CmdTextInput(
    value: String,
    placeholder: String,
    palette: CmdPalette,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minHeight: Dp = 38.dp,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: () -> Unit = {},
    onFocusChanged: (Boolean) -> Unit = {},
    onValueChange: (String) -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(RoundedCornerShape(9.dp))
            .background(palette.pill)
            .border(1.dp, palette.border, RoundedCornerShape(9.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
    ) {
        if (value.isEmpty()) {
            CmdText(
                text = placeholder,
                color = palette.textMuted.copy(alpha = 0.6f),
                fontSize = 11.sp,
                maxLines = if (singleLine) 1 else 3
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            cursorBrush = SolidColor(palette.cmdGreenText),
            textStyle = TextStyle(color = palette.textPrimary, fontSize = 11.sp, fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(imeAction = imeAction),
            keyboardActions = KeyboardActions(onSearch = { onImeAction() }, onDone = { onImeAction() }),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { onFocusChanged(it.isFocused) }
                .heightIn(min = if (singleLine) 0.dp else (minHeight - 16.dp).coerceAtLeast(0.dp))
        )
    }
}

@Composable
private fun InlineConfirmBar(
    label: String,
    confirmText: String,
    palette: CmdPalette,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    val s = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.pill)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CmdText(text = label, color = palette.cmdGreenText, fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
        Spacer(modifier = Modifier.height(7.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CmdPillButton(text = s.cancel, bg = Color(0xFF262626), fg = palette.textMuted, modifier = Modifier.weight(1f), height = 32.dp, fontSize = 10.sp, onClick = onCancel)
            CmdPillButton(text = confirmText, bg = palette.cmdGreen, fg = Color.Black, modifier = Modifier.weight(1f), height = 32.dp, fontSize = 10.sp, onClick = onConfirm)
        }
    }
}

@Composable
private fun CoverThumbnail(bmp: Bitmap?, palette: CmdPalette, size: Dp) {
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(palette.cardSurface),
            contentAlignment = Alignment.Center
        ) {
            CmdText(text = "♪", color = palette.cmdGreenText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun DotMatrixBanner(
    text: String,
    textColor: Color,
    preserveAccents: Boolean,
    maxWidthDp: Float,
    showOffDots: Boolean = true,
    dotDensity: DotDensity = DotDensity.NORMAL
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val argb = textColor.toArgb()
    val offDotArgb = if (showOffDots) 0x1AFFFFFF else 0x00000000
    val bitmap = remember(text, argb, preserveAccents, maxWidthDp, offDotArgb, dotDensity) {
        DotMatrixRenderer.renderTitleBitmap(
            context = context,
            rawText = text,
            maxWidthDp = maxWidthDp.coerceAtLeast(100f),
            textColor = argb,
            offDotColor = offDotArgb,
            preserveAccents = preserveAccents,
            dotDensity = dotDensity
        )
    }
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = text,
        contentScale = ContentScale.Fit,
        filterQuality = FilterQuality.Low,
        modifier = Modifier
            .width(with(density) { bitmap.width.toDp() })
            .height(with(density) { bitmap.height.toDp() })
    )
}

@Composable
internal fun CmdDottedLine(palette: CmdPalette) {
    CmdText(
        text = "········································································",
        color = palette.cmdGreenText,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
internal fun CmdText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 11.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    textAlign: TextAlign = TextAlign.Start,
    maxLines: Int = 1
) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = FontFamily.Monospace,
            textAlign = textAlign
        )
    )
}
