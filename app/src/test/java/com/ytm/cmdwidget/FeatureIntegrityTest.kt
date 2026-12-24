package com.ytm.cmdwidget

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Anti-regression contract guard executed in CI (`testDebugUnitTest`).
 * Fails fast if a push accidentally deletes a core feature, manifest entry,
 * streaming service declaration, localization bundle, or offline guide asset.
 */
class FeatureIntegrityTest {

    private fun resolveAppDir(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/AndroidManifest.xml").exists() -> cwd
            File(cwd, "app/src/main/AndroidManifest.xml").exists() -> File(cwd, "app")
            else -> error("Cannot locate app directory from user.dir=${cwd.absolutePath}")
        }
    }

    private fun readAppFile(relativePath: String): String {
        val file = File(resolveAppDir(), relativePath)
        assertTrue("Missing required file: ${file.absolutePath}", file.exists())
        return file.readText(Charsets.UTF_8)
    }

    @Test
    fun androidManifest_retainsAllCoreComponentsAndSixStreamingQueries() {
        val manifest = readAppFile("src/main/AndroidManifest.xml")
        val requiredSnippets = listOf(
            "android.intent.action.MAIN",
            "android.intent.category.LAUNCHER",
            "android.media.action.MEDIA_PLAY_FROM_SEARCH",
            "android:name=\".YtmWidgetReceiver\"",
            "android:name=\".MusicListenerService\"",
            "android:name=\".CtrlMusicTileService\"",
            "android:name=\".CtrlMusicAutoService\"",
            "android:name=\"com.google.android.gms.car.application\"",
            "android:appCategory=\"audio\"",
            "android:allowBackup=\"true\"",
            "android:fullBackupContent=\"@xml/backup_rules\"",
            "android:dataExtractionRules=\"@xml/data_extraction_rules\"",
            "<package android:name=\"com.google.android.apps.youtube.music\" />",
            "<package android:name=\"com.spotify.music\" />",
            "<package android:name=\"deezer.android.app\" />",
            "<package android:name=\"com.apple.android.music\" />",
            "<package android:name=\"com.aspiro.tidal\" />",
            "<package android:name=\"com.qobuz.music\" />"
        )
        requiredSnippets.forEach { snippet ->
            assertTrue("AndroidManifest.xml missing: $snippet", manifest.contains(snippet))
        }
        assertFalse("Legacy VLC query must remain removed", manifest.contains("org.videolan.vlc"))
        assertFalse("Legacy Poweramp query must remain removed", manifest.contains("com.maxmpz.audioplayer"))
    }

    @Test
    fun coreSourceFiles_andAssetsAndLocalizations_exist() {
        val appDir = resolveAppDir()
        val requiredKotlinFiles = listOf(
            "AppI18n.kt",
            "BackupSyncManager.kt",
            "CtrlMusicAutoService.kt",
            "CtrlMusicTileService.kt",
            "DeezerRecommendationEngine.kt",
            "DotMatrixRenderer.kt",
            "MainActivity.kt",
            "MusicListenerService.kt",
            "MusicRepository.kt",
            "NothingDotRenderer.kt",
            "OnboardingFlow.kt",
            "QrCodeHelper.kt",
            "SecurityUtils.kt",
            "SuggestionsWorker.kt",
            "TrackModels.kt",
            "UserGuideDialog.kt",
            "WidgetConfigStore.kt",
            "YtmGlanceWidget.kt",
            "YtmPlaybackController.kt"
        )
        requiredKotlinFiles.forEach { name ->
            val file = File(appDir, "src/main/java/com/ytm/cmdwidget/$name")
            assertTrue("Missing source file: $name", file.exists())
        }

        val guide = File(appDir, "src/main/assets/guide-utilisateur.html")
        assertTrue("Offline user guide asset missing", guide.exists())
        assertTrue("Offline user guide looks truncated (< 10 KB)", guide.length() > 10_000L)

        listOf("values", "values-en", "values-es", "values-zh-rCN").forEach { qualifier ->
            val stringsXml = File(appDir, "src/main/res/$qualifier/strings.xml")
            assertTrue("Missing localized strings.xml for $qualifier", stringsXml.exists())
        }
    }

    @Test
    fun coreFeatures_andWidgetActions_remainWired() {
        val repo = readAppFile("src/main/java/com/ytm/cmdwidget/MusicRepository.kt")
        assertTrue(repo.contains("pool_v3_"))
        assertTrue(repo.contains("sets_v1_"))
        assertTrue(repo.contains("MAX_CACHE_FILES = 180"))
        assertTrue(repo.contains("servicePickerOpen"))
        assertTrue(repo.contains("fun toggleServicePicker()"))
        assertTrue(repo.contains("fun closeServicePicker()"))

        val widget = readAppFile("src/main/java/com/ytm/cmdwidget/YtmGlanceWidget.kt")
        listOf(
            "ServicePickerPill",
            "ServicePickerDropdownRow",
            "ToggleServicePickerAction",
            "SelectLaunchServiceAction",
            "PlaySlotAction",
            "SimilarRadioAction",
            "ToggleLikeAction",
            "RequestDislikeAction"
        ).forEach { symbol ->
            assertTrue("YtmGlanceWidget.kt missing symbol: $symbol", widget.contains(symbol))
        }

        val main = readAppFile("src/main/java/com/ytm/cmdwidget/MainActivity.kt")
        assertTrue(main.contains("LanguageSwitcherButton"))
        assertTrue(main.contains("UserGuideDialog"))
        assertTrue(main.contains("UserGuidePromptDialog"))
        assertTrue(main.contains("handleVoiceSearchIntent"))

        val onboarding = readAppFile("src/main/java/com/ytm/cmdwidget/OnboardingFlow.kt")
        assertTrue(onboarding.contains("LanguageSwitcherButton"))

        val autoService = readAppFile("src/main/java/com/ytm/cmdwidget/CtrlMusicAutoService.kt")
        assertTrue(autoService.contains("resolveYoutubeVideoId"))
        assertTrue(autoService.contains("awaitBackgroundPlaybackStart"))
        assertTrue(autoService.contains("renderAutoTileIcon"))
        assertTrue(File(resolveAppDir(), "src/main/res/drawable/ic_auto_music.xml").exists())
        assertTrue(File(resolveAppDir(), "src/main/res/drawable/ic_auto_radio.xml").exists())
        assertTrue(File(resolveAppDir(), "src/main/res/drawable/ic_auto_refresh.xml").exists())
    }

    @Test
    fun streamingOnlyList_hasZeroLegacyLocalPlayerReferences() {
        val configStore = readAppFile("src/main/java/com/ytm/cmdwidget/WidgetConfigStore.kt")
        val trackModels = readAppFile("src/main/java/com/ytm/cmdwidget/TrackModels.kt")
        val forbidden = listOf("videolan", "maxmpz", "VLC", "POWERAMP")
        forbidden.forEach { term ->
            assertFalse("Legacy local player '$term' found in WidgetConfigStore.kt", configStore.contains(term, ignoreCase = true))
            assertFalse("Legacy local player '$term' found in TrackModels.kt", trackModels.contains(term, ignoreCase = true))
        }
    }

    @Test
    fun ciWorkflow_runsTestsLintAndDebugBuild() {
        val appDir = resolveAppDir()
        val workflow = File(appDir.parentFile, ".github/workflows/build.yml")
        assertTrue("Missing CI workflow file", workflow.exists())
        val content = workflow.readText(Charsets.UTF_8)
        assertTrue(content.contains("testDebugUnitTest"))
        assertTrue(content.contains("lintDebug"))
        assertTrue(content.contains("assembleDebug"))
    }
}
