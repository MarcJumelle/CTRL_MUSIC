# CTRL_MUSIC (ytm-cmd-widget)

Widget Android pour YouTube Music (et lecteurs média compatibles) inspiré de Nothing OS / CMD (Jetpack Glance).

## Formats supportés (`SizeMode.Exact`)
- **Compact (hauteur < 195 dp)** : lecteur mini + barre de progression matricielle + contrôles + onglets de styles.
- **Étendu (hauteur ≥ 195 dp)** : lecteur double-bloc + titre matriciel + barre de progression temps réel + 4 pochettes de suggestions.

## Nouveautés majeures
- **Barre de progression dot-matrix & minutage** : rendu matriciel à points circulaires synchronisé sur `PlaybackState.position` / `METADATA_KEY_DURATION`.
- **Mode multi-lecteurs** : configurable dans `SYST.` (`YTM SEUL`, `TOUT LECTEUR`, ou `SÉLECTION` parmi YouTube Music, Spotify, Deezer, VLC, Poweramp, Apple Music). Les suggestions restent lancées dans YouTube Music.
- **Module THÈMES complet** : 5 accents (`CTRL VERT`, `AMBRE CRT`, `NOTHING`, `CYAN`, `CRAMOISI`), 3 densités de points (`DENSE`, `NORMAL`, `AÉRÉ`), points éteints ON/OFF, accents français/ASCII, teinte ambiante dynamique et aperçu en direct.
- **Partage rapide QR code & presse-papiers** : génération hors-ligne via ZXing (`QrCodeHelper.kt`) + copier/coller JSON compact.
- **Rafraîchissement automatique 6 h** : `PeriodicWorkRequest` (`NetworkType.CONNECTED`, 4G/5G et Wi-Fi autorisés, batterie non faible).

## Architecture
- `TrackModels.kt` : modèles, constantes, normalisation, formatage de durée et interpolation de position (testée dans `TrackUtilsTest.kt`).
- `SecurityUtils.kt` : validation stricte d'IDs YouTube, chemins de cache bornés, requêtes HTTPS sécurisées et lecture limitée (testée dans `SecurityUtilsTest.kt`).
- `WidgetConfigStore.kt` : configuration persistée (genres, inspirations, thèmes, densité dot-matrix, mode multi-lecteurs, import/export JSON compact).
- `MusicRepository.kt` : source de vérité unique DataStore, cache mémoire LRU + disque, flux réactif `Flow<WidgetUiState>`.
- `MusicListenerService.kt` : écoute temps réel multi-lecteurs via `OnActiveSessionsChangedListener` et `MediaController.Callback`.
- `YtmPlaybackController.kt` : contrôle de transport multi-lecteurs et lancement ciblé YouTube Music.
- `DeezerRecommendationEngine.kt` : moteur de recommandations hybride avec résolution de vidéos YouTube Music.
- `SuggestionsWorker.kt` : rafraîchissement à la demande et planifié (6 h, tous réseaux).
- `DotMatrixRenderer.kt` : rendu matriciel à points circulaires anti-aliasés (titres + barre de progression) avec cache LRU.
- `QrCodeHelper.kt` : génération hors-ligne de QR code pour le partage de configuration.
- `YtmGlanceWidget.kt` : interface Jetpack Glance dynamique et actions paramétrées.
- `MainActivity.kt` : application Compose (onglets `GENRES`, `SEEDS`, `THÈMES`, `SYST.`).

## Intégration continue
- `.github/workflows/build.yml` : exécute `testDebugUnitTest`, `lintDebug` et `assembleDebug` (JDK 17 / Gradle 8.7) à chaque push ou pull request sur `main` et publie l'APK en artefact (`CTRL_MUSIC-apk`, rétention 14 jours).
