# Documentation technique — CTRL_MUSIC (`com.ytm.cmdwidget`)

Documentation concise à destination d'un développeur mobile Android (niveau intermédiaire).
Pour une vue visuelle, voir aussi [`documentation-technique.html`](./documentation-technique.html) et le [`guide-utilisateur.html`](./guide-utilisateur.html).

## 1. Stack technique

| Élément | Valeur |
| --- | --- |
| Package / namespace | `com.ytm.cmdwidget` |
| SDK | `minSdk = 26`, `targetSdk = 34`, `compileSdk = 34` |
| Langage | Kotlin 1.9.24 (JVM 17) |
| UI app | Jetpack Compose + Material 3 |
| UI widget | Jetpack Glance 1.1.0 (`SizeMode.Exact`) |
| Persistance | Jetpack DataStore Preferences 1.1.1 + JSON (`widget_config.json`, `listening_history.json`) |
| Tâches de fond | WorkManager 2.9.0 (`CoroutineWorker`) |
| QR Code | ZXing core 3.5.3 (génération locale hors-ligne) |
| Build / CI | Gradle 8.7 · AGP 8.5.0 · JDK 17 (GitHub Actions) |

## 2. Architecture globale

Source de vérité unique locale (`MusicRepository` + DataStore), sans backend propriétaire.

```mermaid
flowchart LR
  MLS[MusicListenerService<br/>MediaSessions multi-lecteurs] --> REPO[MusicRepository<br/>DataStore + Mutex + LRU]
  SW[SuggestionsWorker<br/>WorkManager 1-shot / Radio / 6h] --> REPO
  UI[MainActivity<br/>Compose 4 onglets] --> CFG[WidgetConfigStore<br/>widget_config.json]
  CFG --> BKP[BackupSyncManager<br/>SAF miroir + JSON v2]
  REPO --> WID[YtmGlanceWidget<br/>Compact / Étendu + DotMatrix]
  REPO --> TILE[CtrlMusicTileService<br/>Quick Settings]
  REPO --> ENG[DeezerRecommendationEngine<br/>Deezer / MusicBrainz / YT]
  ENG --> SEC[SecurityUtils<br/>HTTPS anti-SSRF]
```

## 3. Carte des 16 modules (`app/src/main/java/com/ytm/cmdwidget/`)

| Fichier | Couche | Rôle & symboles clés |
| --- | --- | --- |
| `TrackModels.kt` | Domaine | `TrackSuggestion`, `TrackConstants` (playlists & fallback hors-ligne), `TrackUtils` (nettoyage, normalisation, sélection, interpolation). |
| `WidgetConfigStore.kt` | Config | Lecture/écriture `widget_config.json`, `ThemePreset`, `DotDensity`, `PlayerSourceMode`, tags Deezer, export compact QR. |
| `BackupSyncManager.kt` | Persistance | Export/import JSON v2 (config + likes/dislikes + style actif + onboarding) et sync miroir auto via SAF (`ctrl_music_config.json`). |
| `MusicRepository.kt` | Données | Source de vérité DataStore (`ytm_cmd_prefs`), `Mutex` anti-concurrence, cache pochettes LRU + disque, gestion likes/dislikes et Radio. |
| `DeezerRecommendationEngine.kt` | Moteur | Scoring hybride (Deezer + historique + MusicBrainz avec throttle), `buildPoolForStyle`, `buildSimilarPool`, résolution YT paresseuse. |
| `SecurityUtils.kt` | Sécurité | Validation ID YouTube (`^[A-Za-z0-9_-]{11}$`), `safeCacheFile` (anti-traversal), `openSafeHttpsConnection` (anti-SSRF), `readBytesWithLimit`. |
| `MusicListenerService.kt` | Système | `NotificationListenerService` multi-lecteurs ; choisit la meilleure `MediaSession` via `pickBestController`. |
| `YtmPlaybackController.kt` | Système | Lance un titre en arrière-plan (`playFromUri` puis `playFromSearch`), sinon ouvre YouTube Music. |
| `SuggestionsWorker.kt` | Background | Tâche unique par style, mode Radio similaire (`≈`) et rafraîchissement périodique 6 h (`NetworkType.CONNECTED`). |
| `CtrlMusicTileService.kt` | Système | Tuile Quick Settings affichant le morceau actif et basculant lecture/pause (compatible API 34+). |
| `DotMatrixRenderer.kt` | Rendu | Police matricielle 5×7 (avec accents français) et barre de progression à points avec halo (cache LRU 24 bitmaps). |
| `NothingDotRenderer.kt` | Rendu | Rasteriseur texte monospace secondaire en grille régulière de points (cache LRU 8 bitmaps). |
| `QrCodeHelper.kt` | Utilitaire | Génération de QR code `Bitmap` hors-ligne via ZXing (limite 2600 octets UTF-8). |
| `YtmGlanceWidget.kt` | UI Widget | Widget Glance responsive (`< 195 dp` compact, `≥ 195 dp` étendu) + 11 `ActionCallback`s. |
| `OnboardingFlow.kt` | UI App | Guide initial 4 étapes (Packs, Seeds, Permissions/Batterie, Épinglage) + restauration JSON directe. |
| `MainActivity.kt` | UI App | Écran Compose 4 onglets (`GENRES`, `SEEDS`, `THÈMES`, `SYST.`) et launchers SAF export/import. |

## 4. Extraits commentés des fonctions majeures

### Sélection du contrôleur actif (`MusicListenerService.kt`)
```kotlin
/** Retourne le contrôleur autorisé par [config] ayant le meilleur score. */
fun pickBestController(
    controllers: List<MediaController>?,
    config: WidgetConfig
): MediaController? {
    if (controllers.isNullOrEmpty()) return null
    return controllers
        .filter { config.isPackageAllowed(it.packageName) }
        .maxByOrNull { scoreController(it) }
}
```
Priorité dans `scoreController` : lecture/buffering (`40`) > pause (`30`) > arrêté (`20`), puis capacités `ACTION_PLAY_FROM_URI` / `ACTION_PLAY_FROM_SEARCH` et présence de métadonnées.

### Lecture silencieuse puis repli (`YtmPlaybackController.kt`)
```kotlin
// 1. Lecture silencieuse si YT Music expose une session active
val activeController = findActiveYtmController(context, listenerServiceClass)
if (activeController != null) {
    for (strategy in getAvailableBackgroundStrategies(activeController, videoId)) {
        if (dispatchBackgroundPlay(activeController, strategy, cleanTitle, cleanArtist, videoId)) {
            return YtmPlayResult.SENT_BACKGROUND
        }
    }
}
// 2. Repli : ouverture directe de YouTube Music
return if (openYouTubeMusic(context, cleanTitle, cleanArtist, videoId)) {
    YtmPlayResult.OPENED_APP
} else {
    YtmPlayResult.FAILED
}
```

### Interpolation de position (`TrackModels.kt`)
```kotlin
/** Interpole la position courante depuis le dernier horodatage reçu de la MediaSession. */
fun computeLivePositionMs(
    positionMs: Long,
    durationMs: Long,
    updatedAtMs: Long,
    isPlaying: Boolean,
    nowMs: Long = System.currentTimeMillis()
): Long {
    if (durationMs <= 0L) return 0L
    val safeBase = positionMs.coerceIn(0L, durationMs)
    if (!isPlaying || updatedAtMs <= 0L) return safeBase
    val elapsed = (nowMs - updatedAtMs).coerceAtLeast(0L)
    return (safeBase + elapsed).coerceIn(0L, durationMs)
}
```

### Rafraîchissement périodique 6 h (`SuggestionsWorker.kt`)
```kotlin
val constraints = Constraints.Builder()
    .setRequiredNetworkType(NetworkType.CONNECTED) // Wi-Fi et 4G/5G autorisés
    .setRequiresBatteryNotLow(true)
    .build()

val periodicRequest = PeriodicWorkRequestBuilder<SuggestionsWorker>(6, TimeUnit.HOURS)
    .setConstraints(constraints)
    .setInputData(workDataOf(KEY_FORCE_NETWORK to true))
    .build()
```

### Sauvegarde complète JSON v2 (`BackupSyncManager.kt`)
```kotlin
/** Exporte un JSON v2 (config widget + likes/dislikes + style actif + onboarding). */
suspend fun exportFullBackupJson(context: Context): String = withContext(Dispatchers.IO) {
    val appCtx = context.applicationContext
    val baseJson = JSONObject(WidgetConfigStore.exportToJsonString(appCtx))
    val playbackPrefs = runCatching {
        MusicRepository.exportPlaybackPrefsSnapshot(appCtx)
    }.getOrNull()
    baseJson.put("backupVersion", 2)
    baseJson.put("onboardingDone", OnboardingPrefs.isDone(appCtx))
    // Ajoute activeStyle, likedKeys et dislikedKeys si disponibles
    baseJson.toString(2)
}
```
Chaque `WidgetConfigStore.save(...)` déclenche `BackupSyncManager.scheduleAutoSync(appCtx)` pour maintenir `ctrl_music_config.json` à jour dans le dossier SAF choisi par l'utilisateur.

## 5. Persistance & sauvegarde entre réinstallations

- **Fichiers sauvegardés** (`res/xml/backup_rules.xml` & `res/xml/data_extraction_rules.xml`) :
  - `files/widget_config.json`
  - `files/listening_history.json`
  - `files/datastore/ytm_cmd_prefs.preferences_pb`
  - `shared_prefs/ytm_cmd_onboarding.xml`
  - `shared_prefs/ytm_cmd_seed_meta.xml`
- **Auto Backup Android** : activé (`android:allowBackup="true"`), hors caches d'images.
- **Miroir SAF** : persistant même lors d'une désinstallation/réinstallation avec une clé de signature différente.
- **QR Code compact** : `WidgetConfigStore.exportCompactQrJson` reste distinct du JSON v2 complet afin de tenir sous les 2600 octets.

## 6. Sécurité & tests unitaires

- **IDs YouTube** : validés par `SecurityUtils.isValidYoutubeVideoId`.
- **Réseau HTTPS** : `SecurityUtils.openSafeHttpsConnection` bloque HTTP, hôtes locaux, IP privées/link-local et limite les redirections à 3.
- **Stockage & mémoire** : `safeCacheFile` empêche le path traversal ; `readBytesWithLimit` plafonne la lecture (2 Mo pour JSON, 1 Mo pour images).
- **Tests JVM** (`app/src/test/java/com/ytm/cmdwidget/`) : `TrackUtilsTest.kt` et `SecurityUtilsTest.kt`.

## 7. CI GitHub & signature fixe

- Workflow : `.github/workflows/build.yml` exécute `gradle testDebugUnitTest lintDebug assembleDebug --no-daemon --stacktrace` (JDK 17, Gradle 8.7) et publie `CTRL_MUSIC-apk` (14 jours).
- Secrets optionnels de signature fixe (**Settings → Secrets and variables → Actions**) :
  - `ANDROID_KEYSTORE_BASE64`
  - `ANDROID_KEYSTORE_PASSWORD`
  - `ANDROID_KEY_ALIAS`
  - `ANDROID_KEY_PASSWORD` *(optionnel si identique au mot de passe keystore)*
- Le keystore est décodé dans `$RUNNER_TEMP/ctrl_music.keystore`, configuré dans `app/build.gradle.kts` (`signingConfigs.create("stable")`), puis supprimé via `if: always()`. Sans ces secrets, la signature debug standard est utilisée.
