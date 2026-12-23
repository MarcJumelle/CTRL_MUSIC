package com.ytm.cmdwidget

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class AppLanguage(
    val code: String,
    val nativeName: String,
    val shortLabel: String
) {
    FR("fr", "Français", "FR"),
    EN("en", "English", "EN"),
    ES("es", "Español", "ES"),
    ZH("zh", "简体中文", "中文")
}

data class AppStrings(
    // Header & global
    val appBadge: String,
    val subtitle: String,
    val howItWorks: String,
    val howItWorksOffline: String,
    val addWidgetShort: String,
    val widgetLockedShort: String,
    val syncBtn: String,
    val ok: String,
    val cancel: String,
    val close: String,
    val delete: String,
    val remove: String,
    val reset: String,
    val autoLabel: String,
    val languageTitle: String,
    val syncSentMsg: String,
    val needNotifToPinMsg: String,
    val needNotifFirstMsg: String,
    val pinUnsupportedMsg: String,
    val pinRequestedMsg: String,
    val pinFailedMsg: String,
    val backupExportedMsg: String,
    val backupExportFailedMsg: String,
    val backupRestoredMsg: String,
    val backupInvalidJsonMsg: String,
    val backupFileTooLargeMsg: String,
    val backupFileEmptyMsg: String,
    val backupAutoEnabledFmt: String,
    val backupWriteFailedMsg: String,
    val clipboardCopiedMsg: String,
    val clipboardEmptyMsg: String,
    val clipboardAppliedMsg: String,
    val clipboardInvalidMsg: String,
    val mirrorUpdatedFmt: String,
    val mirrorRestoredFmt: String,
    val mirrorRemovedMsg: String,
    val restoreFailedMsg: String,
    val launchServiceChangedFmt: String,
    val periodicSyncActiveMsg: String,
    val accentsOnMsg: String,
    val accentsOffMsg: String,
    val configResetMsg: String,
    val activeStylesCountFmt: String,
    val neverSynced: String,
    val savedOnFmt: String,

    // Tabs
    val tabGenres: String,
    val tabInspirations: String,
    val tabThemes: String,
    val tabSystem: String,
    val subTabInspirations: String,
    val subTabFeedback: String,

    // Genres tab
    val widgetPreview: String,
    val activeCountFmt: String,
    val addGenreBtn: String,
    val newGenreBadge: String,
    val genreAddedMsg: String,
    val maxActiveGenresMsg: String,
    val minActiveGenresMsg: String,
    val maxFiveGenresMsg: String,
    val genreEnabledFmt: String,
    val genreDisabledFmt: String,
    val deezerLineFmt: String,
    val chipLabelField: String,
    val chipPlaceholder: String,
    val badgeLabelField: String,
    val badgePlaceholder: String,
    val deezerTagField: String,
    val loadingShort: String,
    val deezerTagPlaceholder: String,
    val recsInitializedFmt: String,
    val deezerTagSelectedFmt: String,
    val quickPresets: String,
    val deleteGenreConfirmFmt: String,
    val cannotDeleteLastGenreMsg: String,
    val keepOneGenreMsg: String,
    val genreDeletedMsg: String,
    val resetGenresConfirm: String,
    val genresResetMsg: String,
    val resetDefaultGenresBtn: String,

    // Inspirations & Feedback tab
    val targetGenreAutoFmt: String,
    val targetGenreStyleFmt: String,
    val searchTrackPlaceholder: String,
    val typeMinTwoCharsMsg: String,
    val noDeezerResultsFmt: String,
    val addCurrentTrackBtn: String,
    val noCurrentTrackMsg: String,
    val limitReachedFmt: String,
    val alreadySavedMsg: String,
    val inspirationAddedFmt: String,
    val inspirationRemovedFmt: String,
    val closeListBtn: String,
    val pasteListBtn: String,
    val batchHint: String,
    val resolveAndAddBtn: String,
    val pasteValidLineMsg: String,
    val batchSearchingFmt: String,
    val unknownArtist: String,
    val batchIgnoredFmt: String,
    val batchAddedFmt: String,
    val deezerResultsFmt: String,
    val clearBtn: String,
    val inspirationsAllTitleFmt: String,
    val inspirationsStyleTitleFmt: String,
    val inspirationsAllDescFmt: String,
    val inspirationsStyleDescFmt: String,
    val inspirationsAllEmpty: String,
    val inspirationsStyleEmptyFmt: String,
    val removeConfirmFmt: String,
    val widgetFeedbackTitleFmt: String,
    val allFilterFmt: String,
    val feedbackHint: String,
    val loadingTracks: String,
    val feedbackAllEmpty: String,
    val feedbackLikedEmpty: String,
    val feedbackDislikedEmpty: String,
    val markedLikedFmt: String,
    val markedDislikedFmt: String,
    val likeRemovedFmt: String,
    val dislikeRemovedFmt: String,

    // Themes tab
    val liveThemePreview: String,
    val livePreviewArtist: String,
    val accentColor: String,
    val themeAppliedFmt: String,
    val dotMatrixTitle: String,
    val dotDensityAppliedFmt: String,
    val offDotsOn: String,
    val offDotsPure: String,
    val offDotsShownMsg: String,
    val offDotsHiddenMsg: String,
    val accentsModeOn: String,
    val accentsModeOff: String,
    val quickShareTitle: String,
    val quickShareDesc: String,
    val qrTooLargeMsg: String,
    val copyJsonBtn: String,
    val pasteJsonBtn: String,
    val themeCtrlGreen: String,
    val themeCrtAmber: String,
    val themeNothingWhite: String,
    val themeCyan: String,
    val themeCrimson: String,
    val densityCompact: String,
    val densityNormal: String,
    val densitySpaced: String,

    // System tab
    val homeWidgetTitle: String,
    val homeWidgetDesc: String,
    val addWidgetFullBtn: String,
    val notifRequiredTitle: String,
    val notifRequiredDesc: String,
    val allowNotifBtn: String,
    val notifAccessTitle: String,
    val notifActive: String,
    val notifInactive: String,
    val openAndroidSettingsBtn: String,
    val batteryTitle: String,
    val batteryExempt: String,
    val batteryLimited: String,
    val batteryDesc: String,
    val viewBatterySettingsBtn: String,
    val excludeBatteryBtn: String,
    val streamingServicesTitle: String,
    val streamingServicesDesc: String,
    val playerModeChangedFmt: String,
    val activePlayersUpdatedFmt: String,
    val defaultLaunchTitle: String,
    val playerModeYtmOnly: String,
    val playerModeStreaming: String,
    val playerModeCustom: String,
    val autoRefreshTitle: String,
    val autoRefreshActive: String,
    val autoRefreshDesc: String,
    val dotMatrixPreviewTitle: String,
    val autoBackupTitle: String,
    val autoBackupActive: String,
    val autoBackupDesc: String,
    val mirrorLabelFmt: String,
    val saveBtn: String,
    val restoreBtn: String,
    val changeFolderBtn: String,
    val disableBtn: String,
    val pickMirrorFolderBtn: String,
    val manualBackupTitle: String,
    val exportJsonBtn: String,
    val importJsonBtn: String,
    val resetAllConfirm: String,
    val resetConfigBtn: String,
    val restartOnboardingBtn: String,

    // User guide dialog
    val guideCloseBtn: String,
    val guideLoading: String,
    val guidePromptBadge: String,
    val guidePromptTitle: String,
    val guidePromptDesc: String,
    val guidePromptLater: String,
    val guidePromptOpen: String,

    // Onboarding
    val stepFmt: String,
    val skipBtn: String,
    val welcomeBanner: String,
    val backBtn: String,
    val nextBtn: String,
    val finishBtn: String,
    val onbLoadingDeezer: String,
    val onbLoadedFmt: String,
    val onbOfflineMsg: String,
    val onbFetchingEmpty: String,
    val onbTotalFmt: String,
    val onbStep1Title: String,
    val onbStep1Desc: String,
    val onbPackEclecticTitle: String,
    val onbPackEclecticSub: String,
    val onbPackChillTitle: String,
    val onbPackChillSub: String,
    val onbPackClubTitle: String,
    val onbPackClubSub: String,
    val onbPackFrTitle: String,
    val onbPackFrSub: String,
    val onbKeepCurrent: String,
    val onbLoadingTopsBtn: String,
    val onbRestoreJsonBtn: String,
    val onbStep2TitleFmt: String,
    val onbStep2Desc: String,
    val onbFillTopsFmt: String,
    val onbLimitReachedFmt: String,
    val onbStep3Title: String,
    val onbNotifActive: String,
    val onbNotifRequired: String,
    val onbNotifDesc: String,
    val onbEnableSettingsBtn: String,
    val onbBatteryUnrestricted: String,
    val onbBatteryRecommended: String,
    val onbBatteryDesc: String,
    val onbAllowBgBtn: String,
    val onbStep4Title: String,
    val onbPinBlockedDesc: String,
    val onbPinReadyDesc: String,
    val onbPinManualDesc: String,
    val onbPinBtn: String,
    val onbPinNotifNeeded: String,
    val onbPinSent: String,
    val onbPinUnsupported: String
)

val LocalAppLanguage = compositionLocalOf { AppLanguage.EN }
val LocalAppStrings = compositionLocalOf { AppI18n.strings(AppLanguage.EN) }

object AppI18n {
    private const val PREFS_NAME = "ytm_cmd_i18n"
    private const val KEY_LANGUAGE = "app_language"

    private val lock = Any()

    @Volatile
    private var loaded = false
    private val stateFlow = MutableStateFlow(resolveSystemLanguage())

    /** Resolves the default app language from the device locale, falling back to English. */
    fun resolveSystemLanguage(locale: Locale = Locale.getDefault()): AppLanguage {
        val code = locale.language.lowercase(Locale.ROOT)
        return when {
            code == "fr" -> AppLanguage.FR
            code == "en" -> AppLanguage.EN
            code == "es" -> AppLanguage.ES
            code == "zh" -> AppLanguage.ZH
            else -> AppLanguage.EN
        }
    }

    /** Parses a saved language code into an [AppLanguage], or null if unrecognized. */
    fun fromCode(raw: String?): AppLanguage? {
        val clean = raw?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.substringBefore('_')
            ?: return null
        return AppLanguage.values().firstOrNull { it.code == clean }
    }

    fun observe(context: Context): StateFlow<AppLanguage> {
        ensureLoaded(context.applicationContext)
        return stateFlow.asStateFlow()
    }

    fun get(context: Context): AppLanguage {
        ensureLoaded(context.applicationContext)
        return stateFlow.value
    }

    fun setLanguage(context: Context, language: AppLanguage) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANGUAGE, language.code)
                .apply()
            loaded = true
            stateFlow.value = language
        }
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_LANGUAGE, null)
            stateFlow.value = fromCode(saved) ?: resolveSystemLanguage()
            loaded = true
        }
    }

    fun strings(language: AppLanguage): AppStrings = when (language) {
        AppLanguage.FR -> FRENCH
        AppLanguage.EN -> ENGLISH
        AppLanguage.ES -> SPANISH
        AppLanguage.ZH -> CHINESE_SIMPLIFIED
    }

    fun themeLabel(preset: ThemePreset, s: AppStrings): String = when (preset) {
        ThemePreset.CTRL_GREEN -> s.themeCtrlGreen
        ThemePreset.CRT_AMBER -> s.themeCrtAmber
        ThemePreset.NOTHING_WHITE -> s.themeNothingWhite
        ThemePreset.MATRIX_CYAN -> s.themeCyan
        ThemePreset.CRIMSON_RED -> s.themeCrimson
    }

    fun densityLabel(density: DotDensity, s: AppStrings): String = when (density) {
        DotDensity.COMPACT -> s.densityCompact
        DotDensity.NORMAL -> s.densityNormal
        DotDensity.SPACED -> s.densitySpaced
    }

    fun playerModeLabel(mode: PlayerSourceMode, s: AppStrings): String = when (mode) {
        PlayerSourceMode.YTM_ONLY -> s.playerModeYtmOnly
        PlayerSourceMode.ALL_MEDIA -> s.playerModeStreaming
        PlayerSourceMode.CUSTOM -> s.playerModeCustom
    }

    private val FRENCH = AppStrings(
        appBadge = "● CTRL_MUSIC",
        subtitle = "Genres, inspirations & rendu dot-matrix",
        howItWorks = "COMMENT ÇA MARCHE",
        howItWorksOffline = "COMMENT ÇA MARCHE (HORS-LIGNE)",
        addWidgetShort = "+ WIDGET",
        widgetLockedShort = "WIDGET 🔒",
        syncBtn = "↻",
        ok = "OK",
        cancel = "ANNULER",
        close = "FERMER",
        delete = "SUPPRIMER",
        remove = "RETIRER",
        reset = "RESET",
        autoLabel = "AUTO",
        languageTitle = "LANGUE",
        syncSentMsg = "Synchronisation envoyée au widget.",
        needNotifToPinMsg = "Active d'abord l'accès aux notifications pour ajouter le widget.",
        needNotifFirstMsg = "Active d'abord l'accès aux notifications (onglet SYST.) avant d'ajouter le widget.",
        pinUnsupportedMsg = "Non supporté par ce launcher : fais un appui long sur l'accueil → Widgets → CTRL_MUSIC.",
        pinRequestedMsg = "Demande d'ajout du widget envoyée au launcher.",
        pinFailedMsg = "Ajout impossible : fais un appui long sur l'accueil → Widgets → CTRL_MUSIC.",
        backupExportedMsg = "Sauvegarde complète JSON exportée.",
        backupExportFailedMsg = "Échec de l'export JSON.",
        backupRestoredMsg = "Config complète restaurée et synchronisée.",
        backupInvalidJsonMsg = "JSON invalide : import annulé.",
        backupFileTooLargeMsg = "Fichier trop volumineux (max 2 Mo)",
        backupFileEmptyMsg = "Fichier vide",
        backupAutoEnabledFmt = "Sauvegarde auto activée (%s).",
        backupWriteFailedMsg = "Impossible d'écrire dans ce dossier.",
        clipboardCopiedMsg = "Config JSON copiée dans le presse-papiers.",
        clipboardEmptyMsg = "Presse-papiers vide.",
        clipboardAppliedMsg = "Config collée et appliquée.",
        clipboardInvalidMsg = "JSON invalide dans le presse-papiers.",
        mirrorUpdatedFmt = "Miroir %s mis à jour.",
        mirrorRestoredFmt = "Config restaurée depuis %s.",
        mirrorRemovedMsg = "Dossier miroir retiré.",
        restoreFailedMsg = "Échec de la restauration.",
        launchServiceChangedFmt = "Lecture des recommandations sur %s.",
        periodicSyncActiveMsg = "Sync auto 6h active (4G/5G/Wi-Fi).",
        accentsOnMsg = "Accents dot-matrix activés (É, È, Ç).",
        accentsOffMsg = "Mode ASCII activé (E, C).",
        configResetMsg = "Configuration réinitialisée par défaut.",
        activeStylesCountFmt = "%s (%d actif%s)",
        neverSynced = "Jamais synchronisé",
        savedOnFmt = "Sauvegardé le %s",
        tabGenres = "GENRES",
        tabInspirations = "INSPIRATIONS",
        tabThemes = "THÈMES",
        tabSystem = "SYST.",
        subTabInspirations = "INSPIRATIONS",
        subTabFeedback = "LIKÉS / DISLIKÉS",
        widgetPreview = "APERÇU WIDGET",
        activeCountFmt = "ACTIFS : %d / %d",
        addGenreBtn = "+ AJOUTER GENRE",
        newGenreBadge = "NOUVEAU GENRE",
        genreAddedMsg = "Genre ajouté et initialisé",
        maxActiveGenresMsg = "5 genres actifs max : désactivez-en un pour activer le nouveau.",
        minActiveGenresMsg = "Gardez au moins 1 genre actif.",
        maxFiveGenresMsg = "Maximum 5 genres actifs sur le widget.",
        genreEnabledFmt = "%s activé",
        genreDisabledFmt = "%s désactivé (inspirations conservées)",
        deezerLineFmt = "Deezer: %s · %d/%d insp.",
        chipLabelField = "TEXTE PASTILLE BAS (MAX %d CAR.)",
        chipPlaceholder = "EX: FR",
        badgeLabelField = "TEXTE BADGE HAUT",
        badgePlaceholder = "EX: VARIÉTÉ FRANÇAISE",
        deezerTagField = "TAG / GENRE DEEZER (AUTO-COMPLÉTION)",
        loadingShort = "CHARGEMENT...",
        deezerTagPlaceholder = "Tapez un genre (ex: jazz, electro, chanson...)",
        recsInitializedFmt = "Recommandations initialisées : %s",
        deezerTagSelectedFmt = "Tag Deezer : %s",
        quickPresets = "PRESETS RAPIDES",
        deleteGenreConfirmFmt = "[ SUPPRIMER %s ? ]",
        cannotDeleteLastGenreMsg = "Impossible de supprimer le dernier genre.",
        keepOneGenreMsg = "Gardez au moins 1 genre.",
        genreDeletedMsg = "Genre supprimé",
        resetGenresConfirm = "[ REMETTRE LES 5 GENRES PAR DÉFAUT ? ]",
        genresResetMsg = "Genres réinitialisés",
        resetDefaultGenresBtn = "RÉINITIALISER LES GENRES PAR DÉFAUT",
        targetGenreAutoFmt = "GENRE CIBLE · AUTO (TOUTES : %d)",
        targetGenreStyleFmt = "GENRE CIBLE · %s (%d / %d)",
        searchTrackPlaceholder = "Artiste ou titre (Deezer)...",
        typeMinTwoCharsMsg = "Tapez au moins 2 caractères.",
        noDeezerResultsFmt = "Aucun résultat Deezer pour « %s ».",
        addCurrentTrackBtn = "+ PISTE EN COURS",
        noCurrentTrackMsg = "Aucune piste en cours détectée.",
        limitReachedFmt = "Limite de %d inspirations atteinte pour %s.",
        alreadySavedMsg = "Cette piste est déjà enregistrée.",
        inspirationAddedFmt = "Inspiration ajoutée : %s",
        inspirationRemovedFmt = "Inspiration retirée : %s",
        closeListBtn = "FERMER LISTE",
        pasteListBtn = "+ COLLER LISTE",
        batchHint = "1 ligne = Artiste - Titre",
        resolveAndAddBtn = "RÉSOUDRE & AJOUTER",
        pasteValidLineMsg = "Collez au moins une ligne valide.",
        batchSearchingFmt = "RECHERCHE %d/%d...",
        unknownArtist = "Inconnu",
        batchIgnoredFmt = " (%d ignorée(s), max %d/style)",
        batchAddedFmt = "%d inspiration(s) ajoutée(s)%s.",
        deezerResultsFmt = "RÉSULTATS DEEZER (%d)",
        clearBtn = "EFFACER",
        inspirationsAllTitleFmt = "INSPIRATIONS · TOUTES (%d)",
        inspirationsStyleTitleFmt = "INSPIRATIONS · %s (%d / %d)",
        inspirationsAllDescFmt = "Toutes tes inspirations (tous genres confondus). Quota AUTO non classé : %d / %d.",
        inspirationsStyleDescFmt = "Inspirations enregistrées uniquement pour le genre %s.",
        inspirationsAllEmpty = "Aucune inspiration enregistrée. Ajoute des morceaux ci-dessus pour orienter les recommandations.",
        inspirationsStyleEmptyFmt = "Aucune inspiration pour %s. Ajoute un morceau ci-dessus pour orienter ce genre.",
        removeConfirmFmt = "[ RETIRER %s ? ]",
        widgetFeedbackTitleFmt = "AVIS WIDGET (%d)",
        allFilterFmt = "TOUS (%d)",
        feedbackHint = "Touchez le statut actif pour le retirer, ou l'autre bouton pour inverser.",
        loadingTracks = "Chargement des titres...",
        feedbackAllEmpty = "Aucun titre liké ou disliké pour l'instant. Utilisez ♥ ou ✕ sur le widget.",
        feedbackLikedEmpty = "Aucun titre liké.",
        feedbackDislikedEmpty = "Aucun titre disliké.",
        markedLikedFmt = "Passé en liké : %s",
        markedDislikedFmt = "Passé en disliké : %s",
        likeRemovedFmt = "Like retiré : %s",
        dislikeRemovedFmt = "Dislike retiré : %s",
        liveThemePreview = "APERÇU DU THÈME EN DIRECT",
        livePreviewArtist = "Aperçu en direct",
        accentColor = "COULEUR D'ACCENT",
        themeAppliedFmt = "Thème %s appliqué au widget.",
        dotMatrixTitle = "MATRICE DE POINTS",
        dotDensityAppliedFmt = "Densité dot-matrix : %s.",
        offDotsOn = "POINTS ÉTEINTS ON",
        offDotsPure = "OFF (PUR)",
        offDotsShownMsg = "Matrice éteinte affichée.",
        offDotsHiddenMsg = "Matrice éteinte masquée.",
        accentsModeOn = "ACCENTS (É, Ç)",
        accentsModeOff = "ASCII (E, C)",
        quickShareTitle = "PARTAGE RAPIDE (QR CODE & JSON)",
        quickShareDesc = "Scanne ou copie ce profil (thème, densité, styles, source lecteur) vers un autre appareil.",
        qrTooLargeMsg = "Configuration trop volumineuse pour un QR code : utilise COPIER JSON.",
        copyJsonBtn = "COPIER JSON",
        pasteJsonBtn = "COLLER JSON",
        themeCtrlGreen = "CTRL VERT",
        themeCrtAmber = "AMBRE CRT",
        themeNothingWhite = "NOTHING",
        themeCyan = "CYAN",
        themeCrimson = "CRAMOISI",
        densityCompact = "DENSE",
        densityNormal = "NORMAL",
        densitySpaced = "AÉRÉ",
        homeWidgetTitle = "WIDGET ÉCRAN D'ACCUEIL",
        homeWidgetDesc = "Ajoute CTRL_MUSIC sur ton écran d'accueil, puis étire-le vers le bas pour afficher les 4 pochettes de recommandations.",
        addWidgetFullBtn = "+ AJOUTER LE WIDGET SUR L'ACCUEIL",
        notifRequiredTitle = "● ACCÈS AUX NOTIFICATIONS REQUIS",
        notifRequiredDesc = "L'ajout du widget est bloqué tant que l'accès aux notifications n'est pas accordé.",
        allowNotifBtn = "AUTORISER LES NOTIFICATIONS",
        notifAccessTitle = "ACCÈS AUX NOTIFICATIONS",
        notifActive = "● ACTIF (LECTURE DÉTECTÉE)",
        notifInactive = "● INACTIF",
        openAndroidSettingsBtn = "OUVRIR PARAMÈTRES ANDROID",
        batteryTitle = "OPTIMISATION BATTERIE",
        batteryExempt = "● EXEMPTÉE (ARRIÈRE-PLAN LIBRE)",
        batteryLimited = "● LIMITÉE (RECOMMANDÉ : EXCLURE)",
        batteryDesc = "Empêche Android de mettre en pause le suivi temps réel et le rafraîchissement des pochettes.",
        viewBatterySettingsBtn = "VOIR RÉGLAGES BATTERIE",
        excludeBatteryBtn = "EXCLURE DE L'OPTIMISATION",
        streamingServicesTitle = "SERVICES DE STREAMING",
        streamingServicesDesc = "Choisis quel(s) service(s) le widget affiche, contrôle et utilise pour lancer les lectures (modifiable aussi depuis l'en-tête du widget).",
        playerModeChangedFmt = "Mode lecteur : %s.",
        activePlayersUpdatedFmt = "Lecteurs actifs mis à jour (%d).",
        defaultLaunchTitle = "LANCEMENT PAR DÉFAUT (SWITCHABLE DANS LE WIDGET)",
        playerModeYtmOnly = "YTM SEUL",
        playerModeStreaming = "STREAMING",
        playerModeCustom = "SÉLECTION",
        autoRefreshTitle = "RAFRAÎCHISSEMENT AUTOMATIQUE",
        autoRefreshActive = "● ACTIF · TOUTES LES 6H (4G/5G/WI-FI)",
        autoRefreshDesc = "Aucune restriction Wi-Fi. Se met simplement en pause si la batterie est faible.",
        dotMatrixPreviewTitle = "RENDU DOT-MATRIX (APERÇU ACCENTS)",
        autoBackupTitle = "SAUVEGARDE AUTO (RÉINSTALLATION)",
        autoBackupActive = "● AUTO BACKUP ANDROID ACTIF (GOOGLE DRIVE)",
        autoBackupDesc = "Conserve config, thèmes, genres, inspirations et likes/dislikes. Pour un fichier local garanti même après désinstallation complète :",
        mirrorLabelFmt = "● MIROIR : %s/%s",
        saveBtn = "SAUVER",
        restoreBtn = "RESTAURER",
        changeFolderBtn = "CHANGER DOSSIER",
        disableBtn = "DÉSACTIVER",
        pickMirrorFolderBtn = "CHOISIR UN DOSSIER MIROIR AUTO",
        manualBackupTitle = "EXPORT / IMPORT MANUEL",
        exportJsonBtn = "EXPORTER JSON",
        importJsonBtn = "IMPORTER JSON",
        resetAllConfirm = "[ TOUT RÉINITIALISER (GENRES + INSPIRATIONS) ? ]",
        resetConfigBtn = "RÉINITIALISER LA CONFIGURATION",
        restartOnboardingBtn = "RELANCER LE GUIDE DE DÉMARRAGE",
        guideCloseBtn = "FERMER ✕",
        guideLoading = "Chargement du guide...",
        guidePromptBadge = "● NOUVELLE INSTALLATION",
        guidePromptTitle = "Consulter le guide utilisateur ?",
        guidePromptDesc = "Découvrez en 2 minutes comment ajouter le widget, choisir vos styles et régler vos Inspirations. Le guide reste disponible hors-ligne à tout moment via le bouton « Comment ça marche ».",
        guidePromptLater = "PLUS TARD",
        guidePromptOpen = "OUVRIR LE GUIDE",
        stepFmt = "● ÉTAPE %d / 4",
        skipBtn = "PASSER",
        welcomeBanner = "BIENVENUE",
        backBtn = "← RETOUR",
        nextBtn = "SUIVANT →",
        finishBtn = "TERMINER ✓",
        onbLoadingDeezer = "Chargement des titres les plus écoutés sur Deezer...",
        onbLoadedFmt = "%d inspiration(s) chargée(s) depuis les tops Deezer.",
        onbOfflineMsg = "Hors ligne : vous pourrez charger les tops Deezer à l'étape suivante.",
        onbFetchingEmpty = "Récupération des tops Deezer pour les styles vides...",
        onbTotalFmt = "%d inspiration(s) au total.",
        onbStep1Title = "1. CHOISISSEZ UN PROFIL DE DÉPART",
        onbStep1Desc = "Remplace les 5 pastilles et charge les 3 titres les plus écoutés sur Deezer pour chaque style.",
        onbPackEclecticTitle = "ÉCLECTIQUE",
        onbPackEclecticSub = "Pop · Rock · Électro · Hip-Hop · Jazz",
        onbPackChillTitle = "CHILL & FOCUS",
        onbPackChillSub = "Lo-Fi · Ambient · Indie · Acoustique · Jazz",
        onbPackClubTitle = "CLUB & ÉLECTRO",
        onbPackClubSub = "House · Techno · Synthwave · Disco · DnB",
        onbPackFrTitle = "100 % FRANÇAIS",
        onbPackFrSub = "Variété · Rap FR · Pop FR · Rock FR · French Touch",
        onbKeepCurrent = "GARDER LA CONFIG ACTUELLE",
        onbLoadingTopsBtn = "CHARGEMENT TOPS DEEZER...",
        onbRestoreJsonBtn = "↺ RESTAURER MA CONFIG (JSON)",
        onbStep2TitleFmt = "2. INSPIRATIONS DE DÉPART (%d)",
        onbStep2Desc = "Les tops Deezer ont été ajoutés pour chaque style. Ajustez la sélection si besoin.",
        onbFillTopsFmt = "↻ CHARGER LES TOPS DEEZER (%d STYLE(S))",
        onbLimitReachedFmt = "Limite de %d inspirations atteinte.",
        onbStep3Title = "3. AUTORISATIONS RECOMMANDÉES",
        onbNotifActive = "● ACCÈS NOTIFICATIONS : ACTIF",
        onbNotifRequired = "● ACCÈS NOTIFICATIONS : REQUIS",
        onbNotifDesc = "Lit le titre en cours et autorise le contrôle de votre session de streaming (selon le service, l'application peut s'ouvrir si elle refuse la lecture en arrière-plan).",
        onbEnableSettingsBtn = "ACTIVER DANS LES RÉGLAGES",
        onbBatteryUnrestricted = "● BATTERIE : NON RESTREINTE",
        onbBatteryRecommended = "● BATTERIE : RECOMMANDÉ",
        onbBatteryDesc = "Évite que Samsung, Xiaomi ou Pixel ne coupent la mise à jour du widget en arrière-plan.",
        onbAllowBgBtn = "AUTORISER L'ARRIÈRE-PLAN",
        onbStep4Title = "4. AJOUTER LE WIDGET",
        onbPinBlockedDesc = "L'ajout du widget est bloqué tant que l'accès aux notifications n'est pas activé.",
        onbPinReadyDesc = "Épinglez directement le widget sur votre écran d'accueil. Ensuite, lancez votre service de streaming une première fois pour activer le suivi en direct.",
        onbPinManualDesc = "Appui long sur votre écran d'accueil → Widgets → CTRL_MUSIC pour placer le widget.",
        onbPinBtn = "+ ÉPINGLER LE WIDGET SUR L'ACCUEIL",
        onbPinNotifNeeded = "Accès aux notifications requis avant d'ajouter le widget.",
        onbPinSent = "Demande envoyée au launcher.",
        onbPinUnsupported = "Non supporté par ce launcher : ajoutez le widget via un appui long sur l'accueil."
    )

    private val ENGLISH = AppStrings(
        appBadge = "● CTRL_MUSIC",
        subtitle = "Genres, inspirations & dot-matrix display",
        howItWorks = "HOW IT WORKS",
        howItWorksOffline = "HOW IT WORKS (OFFLINE)",
        addWidgetShort = "+ WIDGET",
        widgetLockedShort = "WIDGET 🔒",
        syncBtn = "↻",
        ok = "OK",
        cancel = "CANCEL",
        close = "CLOSE",
        delete = "DELETE",
        remove = "REMOVE",
        reset = "RESET",
        autoLabel = "AUTO",
        languageTitle = "LANGUAGE",
        syncSentMsg = "Sync sent to widget.",
        needNotifToPinMsg = "Enable notification access first to add the widget.",
        needNotifFirstMsg = "Enable notification access first (SYS tab) before adding the widget.",
        pinUnsupportedMsg = "Not supported by this launcher: long-press home screen → Widgets → CTRL_MUSIC.",
        pinRequestedMsg = "Widget pin request sent to launcher.",
        pinFailedMsg = "Unable to add: long-press home screen → Widgets → CTRL_MUSIC.",
        backupExportedMsg = "Full JSON backup exported.",
        backupExportFailedMsg = "JSON export failed.",
        backupRestoredMsg = "Full config restored and synced.",
        backupInvalidJsonMsg = "Invalid JSON: import cancelled.",
        backupFileTooLargeMsg = "File too large (max 2 MB)",
        backupFileEmptyMsg = "Empty file",
        backupAutoEnabledFmt = "Auto backup enabled (%s).",
        backupWriteFailedMsg = "Unable to write to this folder.",
        clipboardCopiedMsg = "Config JSON copied to clipboard.",
        clipboardEmptyMsg = "Clipboard is empty.",
        clipboardAppliedMsg = "Config pasted and applied.",
        clipboardInvalidMsg = "Invalid JSON in clipboard.",
        mirrorUpdatedFmt = "Mirror %s updated.",
        mirrorRestoredFmt = "Config restored from %s.",
        mirrorRemovedMsg = "Mirror folder removed.",
        restoreFailedMsg = "Restore failed.",
        launchServiceChangedFmt = "Launching recommendations on %s.",
        periodicSyncActiveMsg = "6h auto sync active (4G/5G/Wi-Fi).",
        accentsOnMsg = "Dot-matrix accents enabled (É, È, Ç).",
        accentsOffMsg = "ASCII mode enabled (E, C).",
        configResetMsg = "Configuration reset to defaults.",
        activeStylesCountFmt = "%s (%d active%s)",
        neverSynced = "Never synced",
        savedOnFmt = "Saved on %s",
        tabGenres = "GENRES",
        tabInspirations = "INSPIRATIONS",
        tabThemes = "THEMES",
        tabSystem = "SYS",
        subTabInspirations = "INSPIRATIONS",
        subTabFeedback = "LIKED / DISLIKED",
        widgetPreview = "WIDGET PREVIEW",
        activeCountFmt = "ACTIVE: %d / %d",
        addGenreBtn = "+ ADD GENRE",
        newGenreBadge = "NEW GENRE",
        genreAddedMsg = "Genre added and initialized",
        maxActiveGenresMsg = "Max 5 active genres: disable one to enable the new one.",
        minActiveGenresMsg = "Keep at least 1 active genre.",
        maxFiveGenresMsg = "Maximum 5 active genres on the widget.",
        genreEnabledFmt = "%s enabled",
        genreDisabledFmt = "%s disabled (inspirations kept)",
        deezerLineFmt = "Deezer: %s · %d/%d insp.",
        chipLabelField = "BOTTOM CHIP TEXT (MAX %d CHARS)",
        chipPlaceholder = "E.G. FR",
        badgeLabelField = "TOP BADGE TEXT",
        badgePlaceholder = "E.G. CLASSIC ROCK",
        deezerTagField = "DEEZER TAG / GENRE (AUTOCOMPLETE)",
        loadingShort = "LOADING...",
        deezerTagPlaceholder = "Type a genre (e.g. jazz, electro, rock...)",
        recsInitializedFmt = "Recommendations initialized: %s",
        deezerTagSelectedFmt = "Deezer tag: %s",
        quickPresets = "QUICK PRESETS",
        deleteGenreConfirmFmt = "[ DELETE %s? ]",
        cannotDeleteLastGenreMsg = "Cannot delete the last genre.",
        keepOneGenreMsg = "Keep at least 1 genre.",
        genreDeletedMsg = "Genre deleted",
        resetGenresConfirm = "[ RESET TO THE 5 DEFAULT GENRES? ]",
        genresResetMsg = "Genres reset",
        resetDefaultGenresBtn = "RESET TO DEFAULT GENRES",
        targetGenreAutoFmt = "TARGET GENRE · AUTO (ALL: %d)",
        targetGenreStyleFmt = "TARGET GENRE · %s (%d / %d)",
        searchTrackPlaceholder = "Artist or track (Deezer)...",
        typeMinTwoCharsMsg = "Type at least 2 characters.",
        noDeezerResultsFmt = "No Deezer results for \"%s\".",
        addCurrentTrackBtn = "+ CURRENT TRACK",
        noCurrentTrackMsg = "No active track detected.",
        limitReachedFmt = "Limit of %d inspirations reached for %s.",
        alreadySavedMsg = "This track is already saved.",
        inspirationAddedFmt = "Inspiration added: %s",
        inspirationRemovedFmt = "Inspiration removed: %s",
        closeListBtn = "CLOSE LIST",
        pasteListBtn = "+ PASTE LIST",
        batchHint = "1 line = Artist - Title",
        resolveAndAddBtn = "RESOLVE & ADD",
        pasteValidLineMsg = "Paste at least one valid line.",
        batchSearchingFmt = "SEARCHING %d/%d...",
        unknownArtist = "Unknown",
        batchIgnoredFmt = " (%d skipped, max %d/style)",
        batchAddedFmt = "%d inspiration(s) added%s.",
        deezerResultsFmt = "DEEZER RESULTS (%d)",
        clearBtn = "CLEAR",
        inspirationsAllTitleFmt = "INSPIRATIONS · ALL (%d)",
        inspirationsStyleTitleFmt = "INSPIRATIONS · %s (%d / %d)",
        inspirationsAllDescFmt = "All your inspirations across genres. Unassigned AUTO quota: %d / %d.",
        inspirationsStyleDescFmt = "Inspirations saved exclusively for %s.",
        inspirationsAllEmpty = "No inspirations saved yet. Add tracks above to guide recommendations.",
        inspirationsStyleEmptyFmt = "No inspirations for %s. Add a track above to guide this genre.",
        removeConfirmFmt = "[ REMOVE %s? ]",
        widgetFeedbackTitleFmt = "WIDGET FEEDBACK (%d)",
        allFilterFmt = "ALL (%d)",
        feedbackHint = "Tap the active status to clear it, or the other button to flip it.",
        loadingTracks = "Loading tracks...",
        feedbackAllEmpty = "No liked or disliked tracks yet. Use ♥ or ✕ on the widget.",
        feedbackLikedEmpty = "No liked tracks.",
        feedbackDislikedEmpty = "No disliked tracks.",
        markedLikedFmt = "Marked liked: %s",
        markedDislikedFmt = "Marked disliked: %s",
        likeRemovedFmt = "Like removed: %s",
        dislikeRemovedFmt = "Dislike removed: %s",
        liveThemePreview = "LIVE THEME PREVIEW",
        livePreviewArtist = "Live preview",
        accentColor = "ACCENT COLOR",
        themeAppliedFmt = "Theme %s applied to widget.",
        dotMatrixTitle = "DOT MATRIX",
        dotDensityAppliedFmt = "Dot-matrix density: %s.",
        offDotsOn = "OFF DOTS ON",
        offDotsPure = "OFF (PURE)",
        offDotsShownMsg = "Off dots shown.",
        offDotsHiddenMsg = "Off dots hidden.",
        accentsModeOn = "ACCENTS (É, Ç)",
        accentsModeOff = "ASCII (E, C)",
        quickShareTitle = "QUICK SHARE (QR CODE & JSON)",
        quickShareDesc = "Scan or copy this profile (theme, density, styles, player source) to another device.",
        qrTooLargeMsg = "Config too large for a QR code: use COPY JSON.",
        copyJsonBtn = "COPY JSON",
        pasteJsonBtn = "PASTE JSON",
        themeCtrlGreen = "CTRL GREEN",
        themeCrtAmber = "CRT AMBER",
        themeNothingWhite = "NOTHING",
        themeCyan = "CYAN",
        themeCrimson = "CRIMSON",
        densityCompact = "DENSE",
        densityNormal = "NORMAL",
        densitySpaced = "AIRY",
        homeWidgetTitle = "HOME SCREEN WIDGET",
        homeWidgetDesc = "Add CTRL_MUSIC to your home screen, then resize downward to reveal the 4 recommendation covers.",
        addWidgetFullBtn = "+ ADD WIDGET TO HOME SCREEN",
        notifRequiredTitle = "● NOTIFICATION ACCESS REQUIRED",
        notifRequiredDesc = "Adding the widget is blocked until notification access is granted.",
        allowNotifBtn = "ALLOW NOTIFICATIONS",
        notifAccessTitle = "NOTIFICATION ACCESS",
        notifActive = "● ACTIVE (PLAYBACK DETECTED)",
        notifInactive = "● INACTIVE",
        openAndroidSettingsBtn = "OPEN ANDROID SETTINGS",
        batteryTitle = "BATTERY OPTIMIZATION",
        batteryExempt = "● EXEMPT (BACKGROUND FREE)",
        batteryLimited = "● LIMITED (RECOMMENDED: EXCLUDE)",
        batteryDesc = "Prevents Android from pausing live tracking and cover art updates.",
        viewBatterySettingsBtn = "VIEW BATTERY SETTINGS",
        excludeBatteryBtn = "EXCLUDE FROM OPTIMIZATION",
        streamingServicesTitle = "STREAMING SERVICES",
        streamingServicesDesc = "Pick which service(s) the widget displays, controls, and uses to launch playback (also switchable from the widget header).",
        playerModeChangedFmt = "Player mode: %s.",
        activePlayersUpdatedFmt = "Active players updated (%d).",
        defaultLaunchTitle = "DEFAULT LAUNCH (SWITCHABLE IN WIDGET)",
        playerModeYtmOnly = "YTM ONLY",
        playerModeStreaming = "STREAMING",
        playerModeCustom = "CUSTOM",
        autoRefreshTitle = "AUTO REFRESH",
        autoRefreshActive = "● ACTIVE · EVERY 6H (4G/5G/WI-FI)",
        autoRefreshDesc = "No Wi-Fi restriction. Simply pauses when battery is low.",
        dotMatrixPreviewTitle = "DOT-MATRIX RENDERING (ACCENTS PREVIEW)",
        autoBackupTitle = "AUTO BACKUP (REINSTALL)",
        autoBackupActive = "● ANDROID AUTO BACKUP ACTIVE (GOOGLE DRIVE)",
        autoBackupDesc = "Keeps config, themes, genres, inspirations, and likes/dislikes. For a guaranteed local file even after full uninstall:",
        mirrorLabelFmt = "● MIRROR: %s/%s",
        saveBtn = "SAVE",
        restoreBtn = "RESTORE",
        changeFolderBtn = "CHANGE FOLDER",
        disableBtn = "DISABLE",
        pickMirrorFolderBtn = "PICK AUTO MIRROR FOLDER",
        manualBackupTitle = "MANUAL EXPORT / IMPORT",
        exportJsonBtn = "EXPORT JSON",
        importJsonBtn = "IMPORT JSON",
        resetAllConfirm = "[ RESET EVERYTHING (GENRES + INSPIRATIONS)? ]",
        resetConfigBtn = "RESET CONFIGURATION",
        restartOnboardingBtn = "RESTART SETUP GUIDE",
        guideCloseBtn = "CLOSE ✕",
        guideLoading = "Loading guide...",
        guidePromptBadge = "● FRESH INSTALL",
        guidePromptTitle = "Open the user guide?",
        guidePromptDesc = "Learn in 2 minutes how to add the widget, pick your styles, and tune your Inspirations. The guide is always available offline via \"How it works\".",
        guidePromptLater = "LATER",
        guidePromptOpen = "OPEN GUIDE",
        stepFmt = "● STEP %d / 4",
        skipBtn = "SKIP",
        welcomeBanner = "WELCOME",
        backBtn = "← BACK",
        nextBtn = "NEXT →",
        finishBtn = "DONE ✓",
        onbLoadingDeezer = "Loading top tracks from Deezer...",
        onbLoadedFmt = "%d inspiration(s) loaded from Deezer charts.",
        onbOfflineMsg = "Offline: you can load Deezer charts in the next step.",
        onbFetchingEmpty = "Fetching Deezer charts for empty styles...",
        onbTotalFmt = "%d inspiration(s) total.",
        onbStep1Title = "1. PICK A STARTER PROFILE",
        onbStep1Desc = "Replaces the 5 chips and loads the top 3 Deezer tracks for each style.",
        onbPackEclecticTitle = "ECLECTIC",
        onbPackEclecticSub = "Pop · Rock · Electro · Hip-Hop · Jazz",
        onbPackChillTitle = "CHILL & FOCUS",
        onbPackChillSub = "Lo-Fi · Ambient · Indie · Acoustic · Jazz",
        onbPackClubTitle = "CLUB & ELECTRO",
        onbPackClubSub = "House · Techno · Synthwave · Disco · DnB",
        onbPackFrTitle = "100% FRENCH",
        onbPackFrSub = "Chanson · French Rap · French Pop · Rock · French Touch",
        onbKeepCurrent = "KEEP CURRENT CONFIG",
        onbLoadingTopsBtn = "LOADING DEEZER CHARTS...",
        onbRestoreJsonBtn = "↺ RESTORE MY CONFIG (JSON)",
        onbStep2TitleFmt = "2. STARTER INSPIRATIONS (%d)",
        onbStep2Desc = "Deezer top tracks were added for each style. Fine-tune if needed.",
        onbFillTopsFmt = "↻ LOAD DEEZER CHARTS (%d STYLE(S))",
        onbLimitReachedFmt = "Limit of %d inspirations reached.",
        onbStep3Title = "3. RECOMMENDED PERMISSIONS",
        onbNotifActive = "● NOTIFICATION ACCESS: ACTIVE",
        onbNotifRequired = "● NOTIFICATION ACCESS: REQUIRED",
        onbNotifDesc = "Reads the current track and controls your streaming session (depending on the service, the app may open if background playback is unsupported).",
        onbEnableSettingsBtn = "ENABLE IN SETTINGS",
        onbBatteryUnrestricted = "● BATTERY: UNRESTRICTED",
        onbBatteryRecommended = "● BATTERY: RECOMMENDED",
        onbBatteryDesc = "Prevents Samsung, Xiaomi, or Pixel from killing widget updates in the background.",
        onbAllowBgBtn = "ALLOW BACKGROUND",
        onbStep4Title = "4. ADD THE WIDGET",
        onbPinBlockedDesc = "Adding the widget is blocked until notification access is enabled.",
        onbPinReadyDesc = "Pin the widget right onto your home screen. Then open your streaming app once to activate live tracking.",
        onbPinManualDesc = "Long-press your home screen → Widgets → CTRL_MUSIC to place the widget.",
        onbPinBtn = "+ PIN WIDGET TO HOME SCREEN",
        onbPinNotifNeeded = "Notification access required before adding the widget.",
        onbPinSent = "Pin request sent to launcher.",
        onbPinUnsupported = "Not supported by this launcher: add the widget via long-press on home screen."
    )

    private val SPANISH = AppStrings(
        appBadge = "● CTRL_MUSIC",
        subtitle = "Géneros, inspiraciones y matriz de puntos",
        howItWorks = "CÓMO FUNCIONA",
        howItWorksOffline = "CÓMO FUNCIONA (SIN CONEXIÓN)",
        addWidgetShort = "+ WIDGET",
        widgetLockedShort = "WIDGET 🔒",
        syncBtn = "↻",
        ok = "OK",
        cancel = "CANCELAR",
        close = "CERRAR",
        delete = "ELIMINAR",
        remove = "QUITAR",
        reset = "RESET",
        autoLabel = "AUTO",
        languageTitle = "IDIOMA",
        syncSentMsg = "Sincronización enviada al widget.",
        needNotifToPinMsg = "Activa primero el acceso a notificaciones para añadir el widget.",
        needNotifFirstMsg = "Activa primero el acceso a notificaciones (pestaña SIST.) antes de añadir el widget.",
        pinUnsupportedMsg = "No compatible con este launcher: mantén pulsado el inicio → Widgets → CTRL_MUSIC.",
        pinRequestedMsg = "Solicitud para añadir el widget enviada al launcher.",
        pinFailedMsg = "No se pudo añadir: mantén pulsado el inicio → Widgets → CTRL_MUSIC.",
        backupExportedMsg = "Copia JSON completa exportada.",
        backupExportFailedMsg = "Error al exportar JSON.",
        backupRestoredMsg = "Configuración completa restaurada y sincronizada.",
        backupInvalidJsonMsg = "JSON inválido: importación cancelada.",
        backupFileTooLargeMsg = "Archivo demasiado grande (máx. 2 MB)",
        backupFileEmptyMsg = "Archivo vacío",
        backupAutoEnabledFmt = "Copia automática activada (%s).",
        backupWriteFailedMsg = "No se puede escribir en esta carpeta.",
        clipboardCopiedMsg = "Config JSON copiada al portapapeles.",
        clipboardEmptyMsg = "Portapapeles vacío.",
        clipboardAppliedMsg = "Config pegada y aplicada.",
        clipboardInvalidMsg = "JSON inválido en el portapapeles.",
        mirrorUpdatedFmt = "Espejo %s actualizado.",
        mirrorRestoredFmt = "Config restaurada desde %s.",
        mirrorRemovedMsg = "Carpeta espejo eliminada.",
        restoreFailedMsg = "Error al restaurar.",
        launchServiceChangedFmt = "Lanzando recomendaciones en %s.",
        periodicSyncActiveMsg = "Sincronización auto 6h activa (4G/5G/Wi-Fi).",
        accentsOnMsg = "Acentos dot-matrix activados (É, È, Ç).",
        accentsOffMsg = "Modo ASCII activado (E, C).",
        configResetMsg = "Configuración restablecida por defecto.",
        activeStylesCountFmt = "%s (%d activo%s)",
        neverSynced = "Nunca sincronizado",
        savedOnFmt = "Guardado el %s",
        tabGenres = "GÉNEROS",
        tabInspirations = "INSPIRACIONES",
        tabThemes = "TEMAS",
        tabSystem = "SIST.",
        subTabInspirations = "INSPIRACIONES",
        subTabFeedback = "GUSTOS / DESCART.",
        widgetPreview = "VISTA PREVIA DEL WIDGET",
        activeCountFmt = "ACTIVOS: %d / %d",
        addGenreBtn = "+ AÑADIR GÉNERO",
        newGenreBadge = "NUEVO GÉNERO",
        genreAddedMsg = "Género añadido e inicializado",
        maxActiveGenresMsg = "Máx. 5 géneros activos: desactiva uno para activar el nuevo.",
        minActiveGenresMsg = "Mantén al menos 1 género activo.",
        maxFiveGenresMsg = "Máximo 5 géneros activos en el widget.",
        genreEnabledFmt = "%s activado",
        genreDisabledFmt = "%s desactivado (inspiraciones conservadas)",
        deezerLineFmt = "Deezer: %s · %d/%d insp.",
        chipLabelField = "TEXTO BOTÓN INFERIOR (MÁX. %d CAR.)",
        chipPlaceholder = "EJ: FR",
        badgeLabelField = "TEXTO INSIGNIA SUPERIOR",
        badgePlaceholder = "EJ: ROCK CLÁSICO",
        deezerTagField = "ETIQUETA / GÉNERO DEEZER (AUTOCOMPLETAR)",
        loadingShort = "CARGANDO...",
        deezerTagPlaceholder = "Escribe un género (ej: jazz, electro, rock...)",
        recsInitializedFmt = "Recomendaciones inicializadas: %s",
        deezerTagSelectedFmt = "Etiqueta Deezer: %s",
        quickPresets = "PREAJUSTES RÁPIDOS",
        deleteGenreConfirmFmt = "[ ¿ELIMINAR %s? ]",
        cannotDeleteLastGenreMsg = "No se puede eliminar el último género.",
        keepOneGenreMsg = "Mantén al menos 1 género.",
        genreDeletedMsg = "Género eliminado",
        resetGenresConfirm = "[ ¿RESTABLECER LOS 5 GÉNEROS POR DEFECTO? ]",
        genresResetMsg = "Géneros restablecidos",
        resetDefaultGenresBtn = "RESTABLECER GÉNEROS POR DEFECTO",
        targetGenreAutoFmt = "GÉNERO DESTINO · AUTO (TODAS: %d)",
        targetGenreStyleFmt = "GÉNERO DESTINO · %s (%d / %d)",
        searchTrackPlaceholder = "Artista o canción (Deezer)...",
        typeMinTwoCharsMsg = "Escribe al menos 2 caracteres.",
        noDeezerResultsFmt = "Sin resultados de Deezer para «%s».",
        addCurrentTrackBtn = "+ PISTA ACTUAL",
        noCurrentTrackMsg = "No se detectó ninguna pista en reproducción.",
        limitReachedFmt = "Límite de %d inspiraciones alcanzado para %s.",
        alreadySavedMsg = "Esta pista ya está guardada.",
        inspirationAddedFmt = "Inspiración añadida: %s",
        inspirationRemovedFmt = "Inspiración quitada: %s",
        closeListBtn = "CERRAR LISTA",
        pasteListBtn = "+ PEGAR LISTA",
        batchHint = "1 línea = Artista - Título",
        resolveAndAddBtn = "RESOLVER Y AÑADIR",
        pasteValidLineMsg = "Pega al menos una línea válida.",
        batchSearchingFmt = "BUSCANDO %d/%d...",
        unknownArtist = "Desconocido",
        batchIgnoredFmt = " (%d omitida(s), máx. %d/estilo)",
        batchAddedFmt = "%d inspiración(es) añadida(s)%s.",
        deezerResultsFmt = "RESULTADOS DEEZER (%d)",
        clearBtn = "BORRAR",
        inspirationsAllTitleFmt = "INSPIRACIONES · TODAS (%d)",
        inspirationsStyleTitleFmt = "INSPIRACIONES · %s (%d / %d)",
        inspirationsAllDescFmt = "Todas tus inspiraciones de todos los géneros. Cuota AUTO sin asignar: %d / %d.",
        inspirationsStyleDescFmt = "Inspiraciones guardadas solo para el género %s.",
        inspirationsAllEmpty = "Aún no hay inspiraciones. Añade canciones arriba para guiar las recomendaciones.",
        inspirationsStyleEmptyFmt = "No hay inspiraciones para %s. Añade una canción arriba para guiar este género.",
        removeConfirmFmt = "[ ¿QUITAR %s? ]",
        widgetFeedbackTitleFmt = "VALORACIONES WIDGET (%d)",
        allFilterFmt = "TODAS (%d)",
        feedbackHint = "Toca el estado activo para quitarlo o el otro botón para cambiarlo.",
        loadingTracks = "Cargando canciones...",
        feedbackAllEmpty = "Aún no hay canciones con me gusta o descartadas. Usa ♥ o ✕ en el widget.",
        feedbackLikedEmpty = "Ninguna canción con me gusta.",
        feedbackDislikedEmpty = "Ninguna canción descartada.",
        markedLikedFmt = "Marcada con me gusta: %s",
        markedDislikedFmt = "Marcada como descartada: %s",
        likeRemovedFmt = "Me gusta quitado: %s",
        dislikeRemovedFmt = "Descarte quitado: %s",
        liveThemePreview = "VISTA PREVIA DEL TEMA EN VIVO",
        livePreviewArtist = "Vista previa en vivo",
        accentColor = "COLOR DE ACENTO",
        themeAppliedFmt = "Tema %s aplicado al widget.",
        dotMatrixTitle = "MATRIZ DE PUNTOS",
        dotDensityAppliedFmt = "Densidad dot-matrix: %s.",
        offDotsOn = "PUNTOS OFF ON",
        offDotsPure = "OFF (PURO)",
        offDotsShownMsg = "Puntos apagados visibles.",
        offDotsHiddenMsg = "Puntos apagados ocultos.",
        accentsModeOn = "ACENTOS (É, Ç)",
        accentsModeOff = "ASCII (E, C)",
        quickShareTitle = "COMPARTIR RÁPIDO (QR Y JSON)",
        quickShareDesc = "Escanea o copia este perfil (tema, densidad, estilos, reproductor) en otro dispositivo.",
        qrTooLargeMsg = "Configuración demasiado grande para QR: usa COPIAR JSON.",
        copyJsonBtn = "COPIAR JSON",
        pasteJsonBtn = "PEGAR JSON",
        themeCtrlGreen = "CTRL VERDE",
        themeCrtAmber = "ÁMBAR CRT",
        themeNothingWhite = "NOTHING",
        themeCyan = "CIAN",
        themeCrimson = "CARMESÍ",
        densityCompact = "DENSO",
        densityNormal = "NORMAL",
        densitySpaced = "AMPLIO",
        homeWidgetTitle = "WIDGET DE PANTALLA DE INICIO",
        homeWidgetDesc = "Añade CTRL_MUSIC a tu pantalla de inicio y estíralo hacia abajo para ver las 4 carátulas recomendadas.",
        addWidgetFullBtn = "+ AÑADIR WIDGET AL INICIO",
        notifRequiredTitle = "● ACCESO A NOTIFICACIONES REQUERIDO",
        notifRequiredDesc = "Añadir el widget está bloqueado hasta que concedas acceso a las notificaciones.",
        allowNotifBtn = "PERMITIR NOTIFICACIONES",
        notifAccessTitle = "ACCESO A NOTIFICACIONES",
        notifActive = "● ACTIVO (REPRODUCCIÓN DETECTADA)",
        notifInactive = "● INACTIVO",
        openAndroidSettingsBtn = "ABRIR AJUSTES ANDROID",
        batteryTitle = "OPTIMIZACIÓN DE BATERÍA",
        batteryExempt = "● EXENTA (SEGUNDO PLANO LIBRE)",
        batteryLimited = "● LIMITADA (RECOMENDADO: EXCLUIR)",
        batteryDesc = "Evita que Android pause el seguimiento en tiempo real y la actualización de carátulas.",
        viewBatterySettingsBtn = "VER AJUSTES BATERÍA",
        excludeBatteryBtn = "EXCLUIR DE OPTIMIZACIÓN",
        streamingServicesTitle = "SERVICIOS DE STREAMING",
        streamingServicesDesc = "Elige qué servicio(s) muestra, controla y usa el widget para reproducir (también cambiable desde la cabecera del widget).",
        playerModeChangedFmt = "Modo reproductor: %s.",
        activePlayersUpdatedFmt = "Reproductores activos actualizados (%d).",
        defaultLaunchTitle = "INICIO POR DEFECTO (CAMBIABLE EN EL WIDGET)",
        playerModeYtmOnly = "SOLO YTM",
        playerModeStreaming = "STREAMING",
        playerModeCustom = "SELECCIÓN",
        autoRefreshTitle = "ACTUALIZACIÓN AUTOMÁTICA",
        autoRefreshActive = "● ACTIVO · CADA 6H (4G/5G/WI-FI)",
        autoRefreshDesc = "Sin restricción de Wi-Fi. Solo se pausa si la batería está baja.",
        dotMatrixPreviewTitle = "RENDER DOT-MATRIX (VISTA PREVIA ACENTOS)",
        autoBackupTitle = "COPIA AUTOMÁTICA (REINSTALACIÓN)",
        autoBackupActive = "● COPIA ANDROID ACTIVA (GOOGLE DRIVE)",
        autoBackupDesc = "Guarda config, temas, géneros, inspiraciones y valoraciones. Para un archivo local garantizado tras desinstalar:",
        mirrorLabelFmt = "● ESPEJO: %s/%s",
        saveBtn = "GUARDAR",
        restoreBtn = "RESTAURAR",
        changeFolderBtn = "CAMBIAR CARPETA",
        disableBtn = "DESACTIVAR",
        pickMirrorFolderBtn = "ELEGIR CARPETA ESPEJO AUTO",
        manualBackupTitle = "EXPORTACIÓN / IMPORTACIÓN MANUAL",
        exportJsonBtn = "EXPORTAR JSON",
        importJsonBtn = "IMPORTAR JSON",
        resetAllConfirm = "[ ¿RESTABLECER TODO (GÉNEROS + INSPIRACIONES)? ]",
        resetConfigBtn = "RESTABLECER CONFIGURACIÓN",
        restartOnboardingBtn = "REINICIAR GUÍA DE INICIO",
        guideCloseBtn = "CERRAR ✕",
        guideLoading = "Cargando guía...",
        guidePromptBadge = "● NUEVA INSTALACIÓN",
        guidePromptTitle = "¿Abrir la guía de usuario?",
        guidePromptDesc = "Descubre en 2 minutos cómo añadir el widget, elegir tus estilos y ajustar tus Inspiraciones. Disponible sin conexión en «Cómo funciona».",
        guidePromptLater = "MÁS TARDE",
        guidePromptOpen = "ABRIR GUÍA",
        stepFmt = "● PASO %d / 4",
        skipBtn = "OMITIR",
        welcomeBanner = "BIENVENIDO",
        backBtn = "← ATRÁS",
        nextBtn = "SIGUIENTE →",
        finishBtn = "LISTO ✓",
        onbLoadingDeezer = "Cargando las canciones más escuchadas de Deezer...",
        onbLoadedFmt = "%d inspiración(es) cargada(s) desde los tops de Deezer.",
        onbOfflineMsg = "Sin conexión: podrás cargar los tops de Deezer en el siguiente paso.",
        onbFetchingEmpty = "Obteniendo tops de Deezer para los estilos vacíos...",
        onbTotalFmt = "%d inspiración(es) en total.",
        onbStep1Title = "1. ELIGE UN PERFIL INICIAL",
        onbStep1Desc = "Reemplaza los 5 botones y carga las 3 canciones principales de Deezer para cada estilo.",
        onbPackEclecticTitle = "ECLÉCTICO",
        onbPackEclecticSub = "Pop · Rock · Electro · Hip-Hop · Jazz",
        onbPackChillTitle = "CHILL & FOCUS",
        onbPackChillSub = "Lo-Fi · Ambient · Indie · Acústico · Jazz",
        onbPackClubTitle = "CLUB & ELECTRO",
        onbPackClubSub = "House · Techno · Synthwave · Disco · DnB",
        onbPackFrTitle = "100% FRANCÉS",
        onbPackFrSub = "Chanson · Rap FR · Pop FR · Rock FR · French Touch",
        onbKeepCurrent = "MANTENER CONFIG ACTUAL",
        onbLoadingTopsBtn = "CARGANDO TOPS DEEZER...",
        onbRestoreJsonBtn = "↺ RESTAURAR MI CONFIG (JSON)",
        onbStep2TitleFmt = "2. INSPIRACIONES INICIALES (%d)",
        onbStep2Desc = "Se añadieron los tops de Deezer para cada estilo. Ajusta si lo necesitas.",
        onbFillTopsFmt = "↻ CARGAR TOPS DEEZER (%d ESTILO(S))",
        onbLimitReachedFmt = "Límite de %d inspiraciones alcanzado.",
        onbStep3Title = "3. PERMISOS RECOMENDADOS",
        onbNotifActive = "● ACCESO NOTIFICACIONES: ACTIVO",
        onbNotifRequired = "● ACCESO NOTIFICACIONES: REQUERIDO",
        onbNotifDesc = "Lee la pista actual y controla tu sesión de streaming (según el servicio, la app puede abrirse si no admite reproducción en segundo plano).",
        onbEnableSettingsBtn = "ACTIVAR EN AJUSTES",
        onbBatteryUnrestricted = "● BATERÍA: SIN RESTRICCIÓN",
        onbBatteryRecommended = "● BATERÍA: RECOMENDADO",
        onbBatteryDesc = "Evita que Samsung, Xiaomi o Pixel detengan las actualizaciones del widget en segundo plano.",
        onbAllowBgBtn = "PERMITIR SEGUNDO PLANO",
        onbStep4Title = "4. AÑADIR EL WIDGET",
        onbPinBlockedDesc = "Añadir el widget está bloqueado hasta activar el acceso a notificaciones.",
        onbPinReadyDesc = "Fija el widget directamente en tu pantalla de inicio. Luego abre tu app de streaming una vez para activar el seguimiento.",
        onbPinManualDesc = "Mantén pulsada la pantalla de inicio → Widgets → CTRL_MUSIC para colocar el widget.",
        onbPinBtn = "+ FIJAR WIDGET EN EL INICIO",
        onbPinNotifNeeded = "Se requiere acceso a notificaciones antes de añadir el widget.",
        onbPinSent = "Solicitud enviada al launcher.",
        onbPinUnsupported = "No compatible con este launcher: añade el widget manteniendo pulsado el inicio."
    )

    private val CHINESE_SIMPLIFIED = AppStrings(
        appBadge = "● CTRL_MUSIC",
        subtitle = "曲风、灵感与点阵显示",
        howItWorks = "使用指南",
        howItWorksOffline = "使用指南（离线）",
        addWidgetShort = "+ 组件",
        widgetLockedShort = "组件 🔒",
        syncBtn = "↻",
        ok = "确定",
        cancel = "取消",
        close = "关闭",
        delete = "删除",
        remove = "移除",
        reset = "重置",
        autoLabel = "自动",
        languageTitle = "语言",
        syncSentMsg = "已向小组件发送同步。",
        needNotifToPinMsg = "请先开启通知读取权限，再添加小组件。",
        needNotifFirstMsg = "请先在“系统”标签开启通知读取权限，再添加小组件。",
        pinUnsupportedMsg = "当前桌面不支持一键添加：请长按主屏幕 → 小组件 → CTRL_MUSIC。",
        pinRequestedMsg = "已向桌面发送添加小组件请求。",
        pinFailedMsg = "无法添加：请长按主屏幕 → 小组件 → CTRL_MUSIC。",
        backupExportedMsg = "完整 JSON 备份已导出。",
        backupExportFailedMsg = "JSON 导出失败。",
        backupRestoredMsg = "完整配置已恢复并同步。",
        backupInvalidJsonMsg = "无效的 JSON：已取消导入。",
        backupFileTooLargeMsg = "文件过大（最大 2 MB）",
        backupFileEmptyMsg = "空文件",
        backupAutoEnabledFmt = "自动备份已开启（%s）。",
        backupWriteFailedMsg = "无法写入此文件夹。",
        clipboardCopiedMsg = "配置 JSON 已复制到剪贴板。",
        clipboardEmptyMsg = "剪贴板为空。",
        clipboardAppliedMsg = "配置已粘贴并应用。",
        clipboardInvalidMsg = "剪贴板中的 JSON 无效。",
        mirrorUpdatedFmt = "镜像文件 %s 已更新。",
        mirrorRestoredFmt = "已从 %s 恢复配置。",
        mirrorRemovedMsg = "已移除镜像文件夹。",
        restoreFailedMsg = "恢复失败。",
        launchServiceChangedFmt = "将在 %s 上播放推荐曲目。",
        periodicSyncActiveMsg = "每 6 小时自动同步已开启（4G/5G/Wi-Fi）。",
        accentsOnMsg = "点阵变音符已开启（É, È, Ç）。",
        accentsOffMsg = "已切换为 ASCII 模式（E, C）。",
        configResetMsg = "配置已恢复默认。",
        activeStylesCountFmt = "%s（%d 个已启用%s）",
        neverSynced = "从未同步",
        savedOnFmt = "保存于 %s",
        tabGenres = "曲风",
        tabInspirations = "灵感",
        tabThemes = "主题",
        tabSystem = "系统",
        subTabInspirations = "灵感",
        subTabFeedback = "喜欢 / 屏蔽",
        widgetPreview = "小组件预览",
        activeCountFmt = "已启用：%d / %d",
        addGenreBtn = "+ 添加曲风",
        newGenreBadge = "新曲风",
        genreAddedMsg = "已添加并初始化曲风",
        maxActiveGenresMsg = "最多启用 5 个曲风：请先停用一个。",
        minActiveGenresMsg = "请至少保留 1 个启用曲风。",
        maxFiveGenresMsg = "小组件最多启用 5 个曲风。",
        genreEnabledFmt = "已启用 %s",
        genreDisabledFmt = "已停用 %s（已保留灵感）",
        deezerLineFmt = "Deezer: %s · %d/%d 灵感",
        chipLabelField = "底部标签文字（最多 %d 字符）",
        chipPlaceholder = "例如：FR",
        badgeLabelField = "顶部徽章文字",
        badgePlaceholder = "例如：经典摇滚",
        deezerTagField = "DEEZER 标签 / 曲风（自动补全）",
        loadingShort = "加载中...",
        deezerTagPlaceholder = "输入曲风（例如：jazz, electro, rock...）",
        recsInitializedFmt = "已初始化推荐：%s",
        deezerTagSelectedFmt = "Deezer 标签：%s",
        quickPresets = "快速预设",
        deleteGenreConfirmFmt = "[ 删除 %s？ ]",
        cannotDeleteLastGenreMsg = "无法删除最后一个曲风。",
        keepOneGenreMsg = "请至少保留 1 个曲风。",
        genreDeletedMsg = "曲风已删除",
        resetGenresConfirm = "[ 恢复默认的 5 个曲风？ ]",
        genresResetMsg = "曲风已重置",
        resetDefaultGenresBtn = "恢复默认曲风",
        targetGenreAutoFmt = "目标曲风 · 自动（全部：%d）",
        targetGenreStyleFmt = "目标曲风 · %s（%d / %d）",
        searchTrackPlaceholder = "艺人或歌曲（Deezer）...",
        typeMinTwoCharsMsg = "请至少输入 2 个字符。",
        noDeezerResultsFmt = "Deezer 未找到“%s”相关结果。",
        addCurrentTrackBtn = "+ 当前歌曲",
        noCurrentTrackMsg = "未检测到正在播放的歌曲。",
        limitReachedFmt = "%2\$s 的灵感已达上限 %1\$d 条。",
        alreadySavedMsg = "该歌曲已保存。",
        inspirationAddedFmt = "已添加灵感：%s",
        inspirationRemovedFmt = "已移除灵感：%s",
        closeListBtn = "收起列表",
        pasteListBtn = "+ 粘贴列表",
        batchHint = "每行一条：艺人 - 歌曲",
        resolveAndAddBtn = "解析并添加",
        pasteValidLineMsg = "请至少粘贴一行有效内容。",
        batchSearchingFmt = "正在搜索 %d/%d...",
        unknownArtist = "未知",
        batchIgnoredFmt = "（已跳过 %d 条，每个曲风最多 %d 条）",
        batchAddedFmt = "已添加 %d 条灵感%s。",
        deezerResultsFmt = "DEEZER 结果（%d）",
        clearBtn = "清空",
        inspirationsAllTitleFmt = "灵感 · 全部（%d）",
        inspirationsStyleTitleFmt = "灵感 · %s（%d / %d）",
        inspirationsAllDescFmt = "所有曲风的灵感。未分类自动配额：%d / %d。",
        inspirationsStyleDescFmt = "仅用于 %s 曲风的灵感。",
        inspirationsAllEmpty = "暂无灵感。在上方添加歌曲以引导推荐。",
        inspirationsStyleEmptyFmt = "%s 暂无灵感。在上方添加歌曲以引导该曲风。",
        removeConfirmFmt = "[ 移除 %s？ ]",
        widgetFeedbackTitleFmt = "小组件反馈（%d）",
        allFilterFmt = "全部（%d）",
        feedbackHint = "点击当前状态可清除，点击另一按钮可切换。",
        loadingTracks = "正在加载歌曲...",
        feedbackAllEmpty = "暂无喜欢或屏蔽的歌曲。请在小组件上使用 ♥ 或 ✕。",
        feedbackLikedEmpty = "暂无喜欢的歌曲。",
        feedbackDislikedEmpty = "暂无屏蔽的歌曲。",
        markedLikedFmt = "已设为喜欢：%s",
        markedDislikedFmt = "已设为屏蔽：%s",
        likeRemovedFmt = "已取消喜欢：%s",
        dislikeRemovedFmt = "已取消屏蔽：%s",
        liveThemePreview = "主题实时预览",
        livePreviewArtist = "实时预览",
        accentColor = "强调色",
        themeAppliedFmt = "已将主题 %s 应用到小组件。",
        dotMatrixTitle = "点阵样式",
        dotDensityAppliedFmt = "点阵密度：%s。",
        offDotsOn = "显示暗点",
        offDotsPure = "纯黑背景",
        offDotsShownMsg = "已显示暗点。",
        offDotsHiddenMsg = "已隐藏暗点。",
        accentsModeOn = "变音符 (É, Ç)",
        accentsModeOff = "ASCII (E, C)",
        quickShareTitle = "快速分享（二维码与 JSON）",
        quickShareDesc = "扫描或复制此配置（主题、密度、曲风、播放器）至其他设备。",
        qrTooLargeMsg = "配置过大无法生成二维码，请使用“复制 JSON”。",
        copyJsonBtn = "复制 JSON",
        pasteJsonBtn = "粘贴 JSON",
        themeCtrlGreen = "CTRL 绿",
        themeCrtAmber = "CRT 琥珀",
        themeNothingWhite = "NOTHING 白",
        themeCyan = "青色",
        themeCrimson = "绯红",
        densityCompact = "紧凑",
        densityNormal = "标准",
        densitySpaced = "宽松",
        homeWidgetTitle = "主屏幕小组件",
        homeWidgetDesc = "将 CTRL_MUSIC 添加到主屏幕，向下拉伸即可显示 4 张推荐封面。",
        addWidgetFullBtn = "+ 添加小组件到主屏幕",
        notifRequiredTitle = "● 需要通知读取权限",
        notifRequiredDesc = "在授予通知读取权限之前，无法添加小组件。",
        allowNotifBtn = "授予通知权限",
        notifAccessTitle = "通知读取权限",
        notifActive = "● 已开启（已检测到播放）",
        notifInactive = "● 未开启",
        openAndroidSettingsBtn = "打开系统设置",
        batteryTitle = "电池优化",
        batteryExempt = "● 已豁免（后台自由运行）",
        batteryLimited = "● 受限（建议豁免）",
        batteryDesc = "防止 Android 暂停实时播放同步和封面更新。",
        viewBatterySettingsBtn = "查看电池设置",
        excludeBatteryBtn = "从电池优化中豁免",
        streamingServicesTitle = "流媒体服务",
        streamingServicesDesc = "选择小组件显示、控制及用于启动播放的流媒体服务（也可在小组件顶部直接切换）。",
        playerModeChangedFmt = "播放器模式：%s。",
        activePlayersUpdatedFmt = "已更新启用的播放器（%d）。",
        defaultLaunchTitle = "默认启动（可在小组件中切换）",
        playerModeYtmOnly = "仅 YTM",
        playerModeStreaming = "全部流媒体",
        playerModeCustom = "自定义",
        autoRefreshTitle = "自动刷新",
        autoRefreshActive = "● 已开启 · 每 6 小时（4G/5G/Wi-Fi）",
        autoRefreshDesc = "无 Wi-Fi 限制，仅在电量低时暂停。",
        dotMatrixPreviewTitle = "点阵渲染（变音符预览）",
        autoBackupTitle = "自动备份（重装恢复）",
        autoBackupActive = "● ANDROID 自动备份已开启（GOOGLE DRIVE）",
        autoBackupDesc = "保留配置、主题、曲风、灵感及喜欢/屏蔽。如需彻底卸载后仍可恢复本地文件：",
        mirrorLabelFmt = "● 镜像：%s/%s",
        saveBtn = "保存",
        restoreBtn = "恢复",
        changeFolderBtn = "更换文件夹",
        disableBtn = "停用",
        pickMirrorFolderBtn = "选择自动镜像文件夹",
        manualBackupTitle = "手动导出 / 导入",
        exportJsonBtn = "导出 JSON",
        importJsonBtn = "导入 JSON",
        resetAllConfirm = "[ 恢复全部默认设置（曲风 + 灵感）？ ]",
        resetConfigBtn = "重置配置",
        restartOnboardingBtn = "重新运行新手引导",
        guideCloseBtn = "关闭 ✕",
        guideLoading = "正在加载指南...",
        guidePromptBadge = "● 全新安装",
        guidePromptTitle = "查看使用指南？",
        guidePromptDesc = "2 分钟了解如何添加小组件、选择曲风以及调整“灵感”。可随时点击“使用指南”离线查看。",
        guidePromptLater = "稍后",
        guidePromptOpen = "打开指南",
        stepFmt = "● 步骤 %d / 4",
        skipBtn = "跳过",
        welcomeBanner = "欢迎",
        backBtn = "← 上一步",
        nextBtn = "下一步 →",
        finishBtn = "完成 ✓",
        onbLoadingDeezer = "正在加载 Deezer 热门歌曲...",
        onbLoadedFmt = "已从 Deezer 榜单加载 %d 条灵感。",
        onbOfflineMsg = "当前离线：可在下一步加载 Deezer 榜单。",
        onbFetchingEmpty = "正在为空曲风获取 Deezer 榜单...",
        onbTotalFmt = "共 %d 条灵感。",
        onbStep1Title = "1. 选择初始配置",
        onbStep1Desc = "替换 5 个标签并为每个曲风加载 3 首 Deezer 热门歌曲。",
        onbPackEclecticTitle = "多元精选",
        onbPackEclecticSub = "流行 · 摇滚 · 电子 · 嘻哈 · 爵士",
        onbPackChillTitle = "放松专注",
        onbPackChillSub = "Lo-Fi · 环境 · 独立 · 原声 · 爵士",
        onbPackClubTitle = "电音派对",
        onbPackClubSub = "House · Techno · Synthwave · Disco · DnB",
        onbPackFrTitle = "纯正法语",
        onbPackFrSub = "香颂 · 法语说唱 · 法语流行 · 法语摇滚 · French Touch",
        onbKeepCurrent = "保留当前配置",
        onbLoadingTopsBtn = "正在加载 DEEZER 榜单...",
        onbRestoreJsonBtn = "↺ 恢复我的配置（JSON）",
        onbStep2TitleFmt = "2. 初始灵感（%d）",
        onbStep2Desc = "已为每个曲风添加 Deezer 热门歌曲，可按需微调。",
        onbFillTopsFmt = "↻ 加载 DEEZER 榜单（%d 个曲风）",
        onbLimitReachedFmt = "灵感已达上限 %d 条。",
        onbStep3Title = "3. 推荐权限",
        onbNotifActive = "● 通知权限：已开启",
        onbNotifRequired = "● 通知权限：必需",
        onbNotifDesc = "读取当前曲目并控制流媒体播放（视具体服务而定，若不支持后台切歌可能会打开应用）。",
        onbEnableSettingsBtn = "前往设置开启",
        onbBatteryUnrestricted = "● 电池：无限制",
        onbBatteryRecommended = "● 电池：建议设置",
        onbBatteryDesc = "防止系统在后台终止小组件更新。",
        onbAllowBgBtn = "允许后台运行",
        onbStep4Title = "4. 添加小组件",
        onbPinBlockedDesc = "请先开启通知读取权限后再添加小组件。",
        onbPinReadyDesc = "直接将小组件固定到主屏幕，然后打开一次流媒体应用即可激活实时同步。",
        onbPinManualDesc = "长按主屏幕 → 小组件 → CTRL_MUSIC 放置小组件。",
        onbPinBtn = "+ 固定小组件到主屏幕",
        onbPinNotifNeeded = "添加小组件前需要先开启通知权限。",
        onbPinSent = "已向桌面发送添加请求。",
        onbPinUnsupported = "当前桌面不支持：请长按主屏幕手动添加小组件。"
    )
}

/** Draws a crisp vector mini-flag that renders identically across every Android ROM. */
@Composable
internal fun LanguageFlagBadge(
    language: AppLanguage,
    width: Dp = 18.dp,
    height: Dp = 12.dp
) {
    Canvas(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(2.dp))
            .border(0.5.dp, Color(0x66FFFFFF), RoundedCornerShape(2.dp))
    ) {
        val w = size.width
        val h = size.height
        when (language) {
            AppLanguage.FR -> {
                val third = w / 3f
                drawRect(color = Color(0xFF0055A4), topLeft = Offset.Zero, size = Size(third, h))
                drawRect(color = Color(0xFFFFFFFF), topLeft = Offset(third, 0f), size = Size(third, h))
                drawRect(color = Color(0xFFEF4135), topLeft = Offset(third * 2f, 0f), size = Size(w - third * 2f, h))
            }

            AppLanguage.EN -> {
                drawRect(color = Color(0xFF012169), topLeft = Offset.Zero, size = Size(w, h))
                val whiteDiag = h * 0.24f
                val redDiag = h * 0.12f
                drawLine(Color.White, Offset(0f, 0f), Offset(w, h), strokeWidth = whiteDiag)
                drawLine(Color.White, Offset(w, 0f), Offset(0f, h), strokeWidth = whiteDiag)
                drawLine(Color(0xFFC8102E), Offset(0f, 0f), Offset(w, h), strokeWidth = redDiag)
                drawLine(Color(0xFFC8102E), Offset(w, 0f), Offset(0f, h), strokeWidth = redDiag)
                drawRect(Color.White, Offset(w * 0.39f, 0f), Size(w * 0.22f, h))
                drawRect(Color.White, Offset(0f, h * 0.34f), Size(w, h * 0.32f))
                drawRect(Color(0xFFC8102E), Offset(w * 0.435f, 0f), Size(w * 0.13f, h))
                drawRect(Color(0xFFC8102E), Offset(0f, h * 0.40f), Size(w, h * 0.20f))
            }

            AppLanguage.ES -> {
                drawRect(Color(0xFFAA151B), Offset.Zero, Size(w, h * 0.25f))
                drawRect(Color(0xFFF1BF00), Offset(0f, h * 0.25f), Size(w, h * 0.50f))
                drawRect(Color(0xFFAA151B), Offset(0f, h * 0.75f), Size(w, h * 0.25f))
                drawRect(Color(0xFFC60B1E), Offset(w * 0.24f, h * 0.38f), Size(w * 0.10f, h * 0.24f))
            }

            AppLanguage.ZH -> {
                drawRect(Color(0xFFDE2910), Offset.Zero, Size(w, h))
                val gold = Color(0xFFFFDE00)
                drawPath(buildStarPath(w * 0.22f, h * 0.36f, h * 0.22f, h * 0.09f), color = gold)
                drawCircle(gold, radius = h * 0.055f, center = Offset(w * 0.42f, h * 0.18f))
                drawCircle(gold, radius = h * 0.055f, center = Offset(w * 0.50f, h * 0.32f))
                drawCircle(gold, radius = h * 0.055f, center = Offset(w * 0.50f, h * 0.50f))
                drawCircle(gold, radius = h * 0.055f, center = Offset(w * 0.42f, h * 0.64f))
            }
        }
    }
}

private fun buildStarPath(cx: Float, cy: Float, outerR: Float, innerR: Float): Path {
    val path = Path()
    for (i in 0 until 10) {
        val angle = -PI / 2.0 + i * PI / 5.0
        val r = if (i % 2 == 0) outerR else innerR
        val x = cx + (cos(angle) * r).toFloat()
        val y = cy + (sin(angle) * r).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

/** Compact top-right flag pill with dark OLED dropdown selector for FR / EN / ES / ZH. */
@Composable
internal fun LanguageSwitcherButton(
    current: AppLanguage,
    palette: CmdPalette,
    height: Dp = 30.dp,
    onSelect: (AppLanguage) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val popupOffsetY = remember(height, density) { with(density) { (height + 4.dp).roundToPx() } }

    Box {
        Row(
            modifier = Modifier
                .height(height)
                .clip(RoundedCornerShape(9.dp))
                .background(if (expanded) palette.cmdGreen.copy(alpha = 0.22f) else palette.pill)
                .border(
                    width = 1.dp,
                    color = if (expanded) palette.cmdGreen else palette.border,
                    shape = RoundedCornerShape(9.dp)
                )
                .clickable { expanded = !expanded }
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LanguageFlagBadge(language = current, width = 16.dp, height = 11.dp)
            CmdText(
                text = current.shortLabel,
                color = palette.textPrimary,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            )
            CmdText(
                text = if (expanded) "▴" else "▾",
                color = palette.cmdGreenText,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (expanded) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(0, popupOffsetY),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true)
            ) {
                Column(
                    modifier = Modifier
                        .width(148.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.cardSurface)
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .padding(5.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    AppLanguage.values().forEach { lang ->
                        val selected = lang == current
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) palette.cmdGreen.copy(alpha = 0.20f) else palette.pill)
                                .clickable {
                                    expanded = false
                                    onSelect(lang)
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LanguageFlagBadge(language = lang, width = 18.dp, height = 12.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            CmdText(
                                text = lang.nativeName,
                                color = if (selected) palette.cmdGreenText else palette.textPrimary,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                CmdText(
                                    text = "●",
                                    color = palette.cmdGreenText,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
