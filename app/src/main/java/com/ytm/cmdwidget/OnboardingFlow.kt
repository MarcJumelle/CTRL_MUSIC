package com.ytm.cmdwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Persiste dans SharedPreferences l'état du guide de démarrage initial
 * ainsi que la proposition unique du guide utilisateur lors d'une nouvelle installation.
 */
object OnboardingPrefs {
    private const val PREFS = "ytm_cmd_onboarding"
    private const val KEY_DONE = "done"
    private const val KEY_GUIDE_PROMPTED_INSTALL_TIME = "guide_prompted_install_time"

    fun isDone(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DONE, false)

    fun setDone(context: Context, done: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DONE, done)
            .apply()
    }

    private fun readPackageInfo(context: Context): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0L)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
    }.getOrNull()

    /**
     * Retourne `true` uniquement lorsqu'il s'agit d'une nouvelle installation
     * (et non d'une mise à jour par-dessus une version existante).
     */
    fun shouldPromptUserGuide(context: Context): Boolean {
        val info = readPackageInfo(context) ?: return false
        val isFreshInstall = info.firstInstallTime == info.lastUpdateTime
        if (!isFreshInstall) return false
        val promptedFor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_GUIDE_PROMPTED_INSTALL_TIME, -1L)
        return promptedFor != info.firstInstallTime
    }

    fun markUserGuidePrompted(context: Context) {
        val installTime = readPackageInfo(context)?.firstInstallTime ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_GUIDE_PROMPTED_INSTALL_TIME, installTime)
            .apply()
    }
}

data class OnboardingPresetPack(
    val id: String,
    val title: String,
    val subtitle: String,
    val styles: List<StyleConfig>
)

private val ONBOARDING_PACKS = listOf(
    OnboardingPresetPack(
        id = "eclectic",
        title = "ÉCLECTIQUE",
        subtitle = "Pop · Rock · Électro · Hip-Hop · Jazz",
        styles = listOf(
            StyleConfig(id = "pop", apiQuery = "pop", chipLabel = "POP", badgeLabel = "POP", enabled = true, order = 0),
            StyleConfig(id = "rock", apiQuery = "rock", chipLabel = "ROCK", badgeLabel = "ROCK", enabled = true, order = 1),
            StyleConfig(id = "electro", apiQuery = "electro", chipLabel = "ELEC", badgeLabel = "ÉLECTRO", enabled = true, order = 2),
            StyleConfig(id = "hiphop", apiQuery = "hip hop", chipLabel = "RAP", badgeLabel = "HIP-HOP", enabled = true, order = 3),
            StyleConfig(id = "jazz", apiQuery = "jazz", chipLabel = "JAZZ", badgeLabel = "JAZZ", enabled = true, order = 4)
        )
    ),
    OnboardingPresetPack(
        id = "chill",
        title = "CHILL & FOCUS",
        subtitle = "Lo-Fi · Ambient · Indie · Acoustique · Jazz",
        styles = listOf(
            StyleConfig(id = "lofi", apiQuery = "lofi", chipLabel = "LOFI", badgeLabel = "LO-FI", enabled = true, order = 0),
            StyleConfig(id = "ambient", apiQuery = "ambient", chipLabel = "AMB", badgeLabel = "AMBIENT", enabled = true, order = 1),
            StyleConfig(id = "indie", apiQuery = "indie", chipLabel = "INDIE", badgeLabel = "INDIE", enabled = true, order = 2),
            StyleConfig(id = "acoustic", apiQuery = "acoustic", chipLabel = "ACOU", badgeLabel = "ACOUSTIQUE", enabled = true, order = 3),
            StyleConfig(id = "jazz", apiQuery = "jazz", chipLabel = "JAZZ", badgeLabel = "JAZZ", enabled = true, order = 4)
        )
    ),
    OnboardingPresetPack(
        id = "club",
        title = "CLUB & ÉLECTRO",
        subtitle = "House · Techno · Synthwave · Disco · DnB",
        styles = listOf(
            StyleConfig(id = "house", apiQuery = "house", chipLabel = "HOUS", badgeLabel = "HOUSE", enabled = true, order = 0),
            StyleConfig(id = "techno", apiQuery = "techno", chipLabel = "TECH", badgeLabel = "TECHNO", enabled = true, order = 1),
            StyleConfig(id = "synthwave", apiQuery = "synthwave", chipLabel = "SYNTH", badgeLabel = "SYNTHWAVE", enabled = true, order = 2),
            StyleConfig(id = "disco", apiQuery = "disco", chipLabel = "DISC", badgeLabel = "DISCO", enabled = true, order = 3),
            StyleConfig(id = "dnb", apiQuery = "drum and bass", chipLabel = "DNB", badgeLabel = "DRUM & BASS", enabled = true, order = 4)
        )
    ),
    OnboardingPresetPack(
        id = "fr",
        title = "100 % FRANÇAIS",
        subtitle = "Variété · Rap FR · Pop FR · Rock FR · French Touch",
        styles = listOf(
            StyleConfig(id = "chanson_fr", apiQuery = "chanson francaise", chipLabel = "FR", badgeLabel = "VARIÉTÉ FR", enabled = true, order = 0),
            StyleConfig(id = "rap_fr", apiQuery = "rap francais", chipLabel = "RAP", badgeLabel = "RAP FR", enabled = true, order = 1),
            StyleConfig(id = "pop_fr", apiQuery = "pop francaise", chipLabel = "POP", badgeLabel = "POP FR", enabled = true, order = 2),
            StyleConfig(id = "rock_fr", apiQuery = "rock francais", chipLabel = "ROCK", badgeLabel = "ROCK FR", enabled = true, order = 3),
            StyleConfig(id = "french_touch", apiQuery = "french touch", chipLabel = "ELEC", badgeLabel = "FRENCH TOUCH", enabled = true, order = 4)
        )
    )
)

private enum class OnboardingStep {
    PACKS,
    SEEDS,
    PERMISSIONS,
    PIN
}

internal fun isIgnoringBattery(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

internal fun openBatterySettings(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
    }
    if (runCatching { context.startActivity(direct) }.isSuccess) return
    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
}

@Composable
internal fun OnboardingScreen(
    savedConfig: WidgetConfig,
    palette: CmdPalette,
    onFinished: () -> Unit,
    onRestoreBackup: () -> Unit = {},
    onOpenUserGuide: () -> Unit = {}
) {
    val context = LocalContext.current
    val currentLanguage = LocalAppLanguage.current
    val s = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var step by remember { mutableStateOf(OnboardingStep.PACKS) }
    var selectedPackId by remember { mutableStateOf<String?>(ONBOARDING_PACKS.first().id) }
    var isApplyingPack by remember { mutableStateOf(false) }
    var isLoadingDefaults by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    var targetStyleId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<DeezerTrackHit>>(emptyList()) }

    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var batteryOk by remember { mutableStateOf(isIgnoringBattery(context)) }

    var pinFeedback by remember { mutableStateOf<String?>(null) }
    val canPin = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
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

    val stepNumber = step.ordinal + 1

    fun completeOnboarding() {
        OnboardingPrefs.setDone(context, true)
        onFinished()
    }

    fun applySelectedPackAndAdvance() {
        if (isApplyingPack) return
        val pack = ONBOARDING_PACKS.firstOrNull { it.id == selectedPackId }
        scope.launch {
            isApplyingPack = true
            statusMsg = s.onbLoadingDeezer
            val updated = withContext(Dispatchers.IO) {
                val baseConfig = if (pack != null) {
                    val keptSeeds = savedConfig.seeds.map { seed ->
                        if (seed.styleId != null && pack.styles.none { it.id == seed.styleId }) {
                            seed.copy(styleId = null)
                        } else {
                            seed
                        }
                    }
                    WidgetConfigStore.save(
                        context,
                        savedConfig.copy(
                            styles = WidgetConfigStore.normalizeStyles(pack.styles),
                            seeds = keptSeeds
                        )
                    )
                } else {
                    savedConfig
                }

                val activeStyles = baseConfig.enabledStyles()
                val seeded = WidgetConfigStore.populateDefaultSeedsForMissingStyles(
                    context = context,
                    perStyleLimit = WidgetConfigStore.DEFAULT_SEEDS_PER_STYLE,
                    targetStyles = activeStyles,
                    replacePreviousAutoSeeds = (pack != null)
                )

                val firstId = seeded.enabledStyles().first().id
                MusicRepository.switchStyleLocally(context, firstId)
                DeezerRecommendationEngine.applyConfigSeeds(context, seeded.seeds)
                SuggestionsWorker.enqueue(context, style = firstId, forceNetwork = true)
                YtmGlanceWidget().updateAll(context)
                seeded
            }
            targetStyleId = null
            statusMsg = if (updated.seeds.isNotEmpty()) {
                String.format(java.util.Locale.ROOT, s.onbLoadedFmt, updated.seeds.size)
            } else {
                s.onbOfflineMsg
            }
            isApplyingPack = false
            step = OnboardingStep.SEEDS
        }
    }

    fun fillMissingDefaultsNow() {
        if (isLoadingDefaults) return
        scope.launch {
            isLoadingDefaults = true
            statusMsg = s.onbFetchingEmpty
            val updated = withContext(Dispatchers.IO) {
                val seeded = WidgetConfigStore.populateDefaultSeedsForMissingStyles(
                    context = context,
                    perStyleLimit = WidgetConfigStore.DEFAULT_SEEDS_PER_STYLE,
                    targetStyles = savedConfig.enabledStyles(),
                    replacePreviousAutoSeeds = false
                )
                DeezerRecommendationEngine.applyConfigSeeds(context, seeded.seeds)
                YtmGlanceWidget().updateAll(context)
                seeded
            }
            statusMsg = String.format(java.util.Locale.ROOT, s.onbTotalFmt, updated.seeds.size)
            isLoadingDefaults = false
        }
    }

    fun runSeedSearch() {
        val q = searchQuery.trim()
        if (q.length < 2) {
            statusMsg = s.typeMinTwoCharsMsg
            return
        }
        scope.launch {
            isSearching = true
            statusMsg = null
            searchResults = WidgetConfigStore.searchDeezerTracks(q, limit = 6)
            isSearching = false
            if (searchResults.isEmpty()) {
                statusMsg = String.format(java.util.Locale.ROOT, s.noDeezerResultsFmt, q)
            }
        }
    }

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
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.pill)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        CmdText(
                            text = String.format(java.util.Locale.ROOT, s.stepFmt, stepNumber),
                            color = palette.cmdGreenText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    CmdPillButton(
                        text = s.skipBtn,
                        bg = palette.pill,
                        fg = palette.textMuted,
                        height = 28.dp,
                        horizontalPadding = 9.dp,
                        fontSize = 9.sp,
                        onClick = { completeOnboarding() }
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    LanguageSwitcherButton(
                        current = currentLanguage,
                        palette = palette,
                        height = 28.dp,
                        onSelect = { AppI18n.setLanguage(context, it) }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) {
                        DotMatrixBanner(
                            text = s.welcomeBanner,
                            textColor = palette.textPrimary,
                            preserveAccents = savedConfig.preserveDotAccents,
                            maxWidthDp = LocalConfiguration.current.screenWidthDp.toFloat() - 150f
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    CmdPillButton(
                        text = s.howItWorks,
                        bg = palette.pill,
                        fg = palette.cmdGreenText,
                        height = 26.dp,
                        horizontalPadding = 8.dp,
                        fontSize = 8.sp,
                        onClick = onOpenUserGuide
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                CmdDottedLine(palette)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OnboardingStep.values().forEach { s ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (s.ordinal <= step.ordinal) palette.cmdGreen else palette.pill)
                        )
                    }
                }
            }

            if (statusMsg != null) {
                CmdCard(palette = palette) {
                    CmdText(text = "● $statusMsg", color = palette.cmdGreenText, fontSize = 10.sp, maxLines = 2)
                }
            }

            when (step) {
                OnboardingStep.PACKS -> {
                    CmdCard(palette = palette) {
                        CmdText(
                            text = s.onbStep1Title,
                            color = palette.cmdGreenText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        CmdText(
                            text = s.onbStep1Desc,
                            color = palette.textMuted,
                            fontSize = 9.sp,
                            maxLines = 2
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        ONBOARDING_PACKS.forEachIndexed { idx, pack ->
                            if (idx > 0) Spacer(modifier = Modifier.height(6.dp))
                            val selected = selectedPackId == pack.id
                            val (packTitle, packSub) = when (pack.id) {
                                "eclectic" -> s.onbPackEclecticTitle to s.onbPackEclecticSub
                                "chill" -> s.onbPackChillTitle to s.onbPackChillSub
                                "club" -> s.onbPackClubTitle to s.onbPackClubSub
                                "fr" -> s.onbPackFrTitle to s.onbPackFrSub
                                else -> pack.title to pack.subtitle
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) palette.cmdGreen.copy(alpha = 0.16f) else palette.pill)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) palette.cmdGreen else palette.border,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable(enabled = !isApplyingPack) { selectedPackId = pack.id }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    CmdText(
                                        text = packTitle,
                                        color = if (selected) palette.cmdGreenText else palette.textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    CmdText(text = packSub, color = palette.textMuted, fontSize = 9.sp)
                                }
                                CmdText(
                                    text = if (selected) "●" else "○",
                                    color = if (selected) palette.cmdGreenText else palette.textMuted,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        val keepCurrent = selectedPackId == null
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (keepCurrent) palette.cmdGreen.copy(alpha = 0.16f) else palette.pill)
                                .border(
                                    width = 1.dp,
                                    color = if (keepCurrent) palette.cmdGreen else palette.border,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable(enabled = !isApplyingPack) { selectedPackId = null }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CmdText(
                                text = s.onbKeepCurrent,
                                color = if (keepCurrent) palette.cmdGreenText else palette.textMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            CmdText(
                                text = if (keepCurrent) "●" else "○",
                                color = if (keepCurrent) palette.cmdGreenText else palette.textMuted,
                                fontSize = 12.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        CmdPillButton(
                            text = if (isApplyingPack) s.onbLoadingTopsBtn else s.nextBtn,
                            bg = palette.cmdGreen,
                            fg = Color.Black,
                            modifier = Modifier.fillMaxWidth(),
                            height = 36.dp,
                            fontSize = 10.sp,
                            onClick = { applySelectedPackAndAdvance() }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        CmdPillButton(
                            text = s.onbRestoreJsonBtn,
                            bg = palette.pill,
                            fg = palette.cmdGreenText,
                            modifier = Modifier.fillMaxWidth(),
                            height = 34.dp,
                            fontSize = 9.sp,
                            onClick = onRestoreBackup
                        )
                    }
                }

                OnboardingStep.SEEDS -> {
                    val enabledStyles = savedConfig.enabledStyles()
                    val missingStylesCount = enabledStyles.count { st ->
                        savedConfig.seeds.none { it.styleId == st.id }
                    }

                    CmdCard(palette = palette) {
                        CmdText(
                            text = String.format(java.util.Locale.ROOT, s.onbStep2TitleFmt, savedConfig.seeds.size),
                            color = palette.cmdGreenText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        CmdText(
                            text = s.onbStep2Desc,
                            color = palette.textMuted,
                            fontSize = 9.sp,
                            maxLines = 2
                        )

                        if (missingStylesCount > 0) {
                            Spacer(modifier = Modifier.height(7.dp))
                            CmdPillButton(
                                text = if (isLoadingDefaults) s.loadingShort else String.format(java.util.Locale.ROOT, s.onbFillTopsFmt, missingStylesCount),
                                bg = palette.pill,
                                fg = palette.cmdGreenText,
                                modifier = Modifier.fillMaxWidth(),
                                height = 30.dp,
                                fontSize = 9.sp,
                                onClick = { fillMissingDefaultsNow() }
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            CmdPillButton(
                                text = s.autoLabel,
                                bg = if (targetStyleId == null) palette.cmdGreen else palette.pill,
                                fg = if (targetStyleId == null) Color.Black else palette.textMuted,
                                height = 26.dp,
                                horizontalPadding = 9.dp,
                                fontSize = 9.sp,
                                onClick = { targetStyleId = null }
                            )
                            enabledStyles.forEach { st ->
                                val selected = targetStyleId == st.id
                                CmdPillButton(
                                    text = st.chipLabel,
                                    bg = if (selected) palette.cmdGreen else palette.pill,
                                    fg = if (selected) Color.Black else palette.textMuted,
                                    height = 26.dp,
                                    horizontalPadding = 9.dp,
                                    fontSize = 9.sp,
                                    onClick = { targetStyleId = st.id }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(7.dp))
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
                                onImeAction = { runSeedSearch() },
                                onValueChange = { searchQuery = it }
                            )
                            CmdPillButton(
                                text = if (isSearching) "..." else "⌕",
                                bg = palette.cmdGreen,
                                fg = Color.Black,
                                width = 42.dp,
                                height = 38.dp,
                                fontSize = 14.sp,
                                onClick = { runSeedSearch() }
                            )
                        }

                        if (searchResults.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            searchResults.forEachIndexed { idx, hit ->
                                if (idx > 0) Spacer(modifier = Modifier.height(5.dp))
                                val key = WidgetConfigStore.buildSeedKey(hit.title, hit.artist)
                                val saved = savedConfig.seeds.any { it.key == key }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.pill)
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        CmdText(text = hit.title, color = palette.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        CmdText(text = hit.artist, color = palette.textMuted, fontSize = 9.sp)
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    CmdPillButton(
                                        text = if (saved) "✓" else "+",
                                        bg = if (saved) palette.cardSurface else palette.cmdGreen,
                                        fg = if (saved) palette.cmdGreenText else Color.Black,
                                        width = 32.dp,
                                        height = 30.dp,
                                        fontSize = 13.sp,
                                        onClick = {
                                            if (!saved && !WidgetConfigStore.canAddSeedForStyle(savedConfig, targetStyleId)) {
                                                statusMsg = String.format(java.util.Locale.ROOT, s.onbLimitReachedFmt, WidgetConfigStore.MAX_SEEDS_PER_STYLE)
                                                return@CmdPillButton
                                            }
                                            scope.launch {
                                                statusMsg = null
                                                withContext(Dispatchers.IO) {
                                                    val nextSeeds = if (saved) {
                                                        WidgetConfigStore.forgetAutoSeedKey(context, key)
                                                        savedConfig.seeds.filterNot { it.key == key }
                                                    } else {
                                                        WidgetConfigStore.markSeedAsManual(context, key)
                                                        listOf(
                                                            SeedTrack(
                                                                key = key,
                                                                title = hit.title,
                                                                artist = hit.artist,
                                                                deezerArtistId = hit.deezerArtistId,
                                                                coverUrl = hit.coverUrl,
                                                                styleId = targetStyleId
                                                            )
                                                        ) + savedConfig.seeds
                                                    }
                                                    val next = WidgetConfigStore.save(context, savedConfig.copy(seeds = nextSeeds))
                                                    DeezerRecommendationEngine.applyConfigSeeds(context, next.seeds)
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        if (savedConfig.seeds.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            CmdDottedLine(palette)
                            Spacer(modifier = Modifier.height(6.dp))
                            savedConfig.seeds.forEachIndexed { idx, seed ->
                                if (idx > 0) Spacer(modifier = Modifier.height(4.dp))
                                val chip = seed.styleId?.let { id -> savedConfig.findStyle(id)?.chipLabel } ?: "AUTO"
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(palette.pill)
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(palette.cardSurface)
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        CmdText(
                                            text = chip,
                                            color = palette.cmdGreenText,
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(7.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        CmdText(text = seed.title, color = palette.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        CmdText(text = seed.artist, color = palette.textMuted, fontSize = 9.sp)
                                    }
                                    Spacer(modifier = Modifier.width(5.dp))
                                    CmdPillButton(
                                        text = "✕",
                                        bg = palette.cardSurface,
                                        fg = palette.textMuted,
                                        width = 26.dp,
                                        height = 26.dp,
                                        fontSize = 10.sp,
                                        onClick = {
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    WidgetConfigStore.forgetAutoSeedKey(context, seed.key)
                                                    val next = WidgetConfigStore.save(
                                                        context,
                                                        savedConfig.copy(seeds = savedConfig.seeds.filterNot { it.key == seed.key })
                                                    )
                                                    DeezerRecommendationEngine.applyConfigSeeds(context, next.seeds)
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CmdPillButton(
                                text = s.backBtn,
                                bg = palette.pill,
                                fg = palette.textMuted,
                                modifier = Modifier.weight(1f),
                                height = 36.dp,
                                fontSize = 10.sp,
                                onClick = {
                                    statusMsg = null
                                    step = OnboardingStep.PACKS
                                }
                            )
                            CmdPillButton(
                                text = s.nextBtn,
                                bg = palette.cmdGreen,
                                fg = Color.Black,
                                modifier = Modifier.weight(1f),
                                height = 36.dp,
                                fontSize = 10.sp,
                                onClick = {
                                    statusMsg = null
                                    if (savedConfig.seeds.isNotEmpty()) {
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                val firstId = savedConfig.enabledStyles().first().id
                                                SuggestionsWorker.enqueue(context, style = firstId, forceNetwork = true)
                                            }
                                        }
                                    }
                                    step = OnboardingStep.PERMISSIONS
                                }
                            )
                        }
                    }
                }

                OnboardingStep.PERMISSIONS -> {
                    CmdCard(palette = palette) {
                        CmdText(text = s.onbStep3Title, color = palette.cmdGreenText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.pill)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CmdText(
                                text = if (listenerEnabled) s.onbNotifActive else s.onbNotifRequired,
                                color = if (listenerEnabled) palette.cmdGreenText else palette.danger,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            CmdText(
                                text = s.onbNotifDesc,
                                color = palette.textMuted,
                                fontSize = 9.sp,
                                maxLines = 4
                            )
                            if (!listenerEnabled) {
                                CmdPillButton(
                                    text = s.onbEnableSettingsBtn,
                                    bg = palette.cmdGreen,
                                    fg = Color.Black,
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 32.dp,
                                    fontSize = 9.sp,
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                        }
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.pill)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CmdText(
                                text = if (batteryOk) s.onbBatteryUnrestricted else s.onbBatteryRecommended,
                                color = if (batteryOk) palette.cmdGreenText else palette.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            CmdText(
                                text = s.onbBatteryDesc,
                                color = palette.textMuted,
                                fontSize = 9.sp,
                                maxLines = 3
                            )
                            if (!batteryOk) {
                                CmdPillButton(
                                    text = s.onbAllowBgBtn,
                                    bg = palette.cardSurface,
                                    fg = palette.textPrimary,
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 32.dp,
                                    fontSize = 9.sp,
                                    onClick = { openBatterySettings(context) }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CmdPillButton(
                                text = s.backBtn,
                                bg = palette.pill,
                                fg = palette.textMuted,
                                modifier = Modifier.weight(1f),
                                height = 36.dp,
                                fontSize = 10.sp,
                                onClick = { step = OnboardingStep.SEEDS }
                            )
                            CmdPillButton(
                                text = s.nextBtn,
                                bg = palette.cmdGreen,
                                fg = Color.Black,
                                modifier = Modifier.weight(1f),
                                height = 36.dp,
                                fontSize = 10.sp,
                                onClick = { step = OnboardingStep.PIN }
                            )
                        }
                    }
                }

                OnboardingStep.PIN -> {
                    CmdCard(palette = palette) {
                        CmdText(text = s.onbStep4Title, color = palette.cmdGreenText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        if (!listenerEnabled) {
                            CmdText(
                                text = s.notifRequiredTitle,
                                color = palette.danger,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            CmdText(
                                text = s.onbPinBlockedDesc,
                                color = palette.textMuted,
                                fontSize = 9.sp,
                                maxLines = 3
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            CmdPillButton(
                                text = s.onbEnableSettingsBtn,
                                bg = palette.cmdGreen,
                                fg = Color.Black,
                                modifier = Modifier.fillMaxWidth(),
                                height = 38.dp,
                                fontSize = 10.sp,
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                    }
                                }
                            )
                        } else {
                            CmdText(
                                text = if (canPin) s.onbPinReadyDesc else s.onbPinManualDesc,
                                color = palette.textMuted,
                                fontSize = 9.sp,
                                maxLines = 4
                            )

                            Spacer(modifier = Modifier.height(10.dp))
                            if (canPin) {
                                CmdPillButton(
                                    text = s.onbPinBtn,
                                    bg = palette.cmdGreen,
                                    fg = Color.Black,
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 38.dp,
                                    fontSize = 10.sp,
                                    onClick = {
                                        if (!isNotificationListenerEnabled(context)) {
                                            listenerEnabled = false
                                            pinFeedback = s.onbPinNotifNeeded
                                            return@CmdPillButton
                                        }
                                        scope.launch {
                                            val ok = runCatching {
                                                GlanceAppWidgetManager(context).requestPinGlanceAppWidget(
                                                    receiver = YtmWidgetReceiver::class.java,
                                                    preview = YtmGlanceWidget()
                                                )
                                            }.getOrDefault(false)
                                            pinFeedback = if (ok) s.onbPinSent else s.onbPinUnsupported
                                        }
                                    }
                                )
                            }
                        }

                        if (pinFeedback != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            CmdText(text = "● $pinFeedback", color = palette.cmdGreenText, fontSize = 9.sp, maxLines = 2)
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CmdPillButton(
                                text = s.backBtn,
                                bg = palette.pill,
                                fg = palette.textMuted,
                                modifier = Modifier.weight(1f),
                                height = 36.dp,
                                fontSize = 10.sp,
                                onClick = { step = OnboardingStep.PERMISSIONS }
                            )
                            CmdPillButton(
                                text = s.finishBtn,
                                bg = palette.cmdGreen,
                                fg = Color.Black,
                                modifier = Modifier.weight(1f),
                                height = 36.dp,
                                fontSize = 10.sp,
                                onClick = { completeOnboarding() }
                            )
                        }
                    }
                }
            }
        }
    }
}
