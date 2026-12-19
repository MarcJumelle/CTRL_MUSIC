# CTRL_MUSIC (ytm-cmd-widget)

Widget Android pour YouTube Music inspiré de Nothing OS / CMD (Jetpack Glance).

## Formats supportés (`SizeMode.Exact`)
- **Compact (hauteur < 195 dp)** : lecteur mini + contrôles + onglets de styles.
- **Étendu (hauteur ≥ 195 dp)** : lecteur double-bloc + titre matriciel + 4 pochettes de suggestions.

## Architecture
- `TrackModels.kt` : modèles, constantes et normalisation pure JVM (testée dans `TrackUtilsTest.kt`).
- `SecurityUtils.kt` : validation stricte d'IDs YouTube, chemins de cache bornés, requêtes HTTPS sécurisées et lecture limitée (testée dans `SecurityUtilsTest.kt`).
- `MusicRepository.kt` : source de vérité unique DataStore, cache mémoire LRU + disque (100 pochettes `160×160`), flux réactif `Flow<WidgetUiState>`.
- `MusicListenerService.kt` : écoute temps réel via `OnActiveSessionsChangedListener` et `MediaController.Callback`.
- `DeezerRecommendationEngine.kt` : moteur de recommandations hybride avec résolution de vidéos YouTube Music.
- `SuggestionsWorker.kt` : rafraîchissement des recommandations et pochettes en arrière-plan via `WorkManager`.
- `DotMatrixRenderer.kt` : rendu matriciel à points circulaires anti-aliasés avec cache LRU et support des accents français.
- `YtmGlanceWidget.kt` : interface Jetpack Glance dynamique et actions paramétrées.
- `MainActivity.kt` : application de configuration Compose (genres, inspirations, likés/dislikés, teinte dynamique, import/export JSON).

## Intégration continue
- `.github/workflows/build.yml` : exécute `testDebugUnitTest`, `lintDebug` et `assembleDebug` (JDK 17 / Gradle 8.7) à chaque push ou pull request sur `main` et publie l'APK en artefact (`CTRL_MUSIC-apk`, rétention 14 jours).
