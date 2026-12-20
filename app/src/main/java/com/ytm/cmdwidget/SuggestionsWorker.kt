package com.ytm.cmdwidget

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Worker WorkManager gérant le rafraîchissement et le préchargement des recommandations :
 * - mise à jour normale par style (+ remplissage du cache de 5 sets),
 * - remplissage silencieux en arrière-plan (`enqueueRefill`),
 * - préchargement de tous les genres actifs (`enqueuePreloadAllStyles`),
 * - Radio similaire (`≈`) autour du morceau actif, et tâche périodique 6 h.
 */
class SuggestionsWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val preloadAll = inputData.getBoolean(KEY_PRELOAD_ALL, false)
        val refillOnly = inputData.getBoolean(KEY_REFILL_ONLY, false)
        val style = inputData.getString(KEY_STYLE)
            ?: MusicRepository.getActiveStyle(applicationContext)
        val forceNetwork = inputData.getBoolean(KEY_FORCE_NETWORK, false)
        val radioMode = inputData.getBoolean(KEY_RADIO_MODE, false)
        val radioTitle = inputData.getString(KEY_RADIO_TITLE).orEmpty()
        val radioArtist = inputData.getString(KEY_RADIO_ARTIST).orEmpty()

        if (preloadAll) {
            return try {
                MusicRepository.preloadAllEnabledStyles(
                    context = applicationContext,
                    forceRefreshPool = forceNetwork,
                    isCancelled = { isStopped },
                    onActiveSlotsUpdated = {
                        runCatching { YtmGlanceWidget().updateAll(applicationContext) }
                    }
                )
                Result.success()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                Result.success()
            }
        }

        if (refillOnly) {
            return try {
                MusicRepository.ensureCachedSetsForStyle(
                    context = applicationContext,
                    style = style,
                    targetSets = MusicRepository.TARGET_CACHED_SETS,
                    forceRefreshPool = forceNetwork,
                    isCancelled = { isStopped },
                    onActiveSlotsUpdated = {
                        runCatching { YtmGlanceWidget().updateAll(applicationContext) }
                    }
                )
                Result.success()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                Result.success()
            }
        }

        return try {
            MusicRepository.setRefreshing(applicationContext, style, true)
            YtmGlanceWidget().updateAll(applicationContext)

            if (radioMode && radioTitle.isNotBlank() && radioArtist.isNotBlank()) {
                val ok = MusicRepository.refreshSimilarRadio(
                    context = applicationContext,
                    style = style,
                    seedTitle = radioTitle,
                    seedArtist = radioArtist,
                    isCancelled = { isStopped }
                )
                if (!ok) {
                    MusicRepository.refreshSuggestionsAndCovers(
                        context = applicationContext,
                        style = style,
                        forceNetwork = true,
                        isCancelled = { isStopped }
                    )
                }
            } else {
                MusicRepository.refreshSuggestionsAndCovers(
                    context = applicationContext,
                    style = style,
                    forceNetwork = forceNetwork,
                    isCancelled = { isStopped }
                )
                // Complète immédiatement la file de 5 sets prêts pour que les prochains rafraîchissements soient instantanés
                MusicRepository.ensureCachedSetsForStyle(
                    context = applicationContext,
                    style = style,
                    targetSets = MusicRepository.TARGET_CACHED_SETS,
                    forceRefreshPool = false,
                    isCancelled = { isStopped }
                )
            }
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            Result.success()
        } finally {
            MusicRepository.setRefreshing(applicationContext, style, false)
            try {
                YtmGlanceWidget().updateAll(applicationContext)
            } catch (_: Exception) { }
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "ytm_suggestions_fetch"
        private const val UNIQUE_PRELOAD_WORK_NAME = "ytm_suggestions_preload_all"
        private const val UNIQUE_REFILL_PREFIX = "ytm_suggestions_refill_"
        private const val UNIQUE_PERIODIC_WORK_NAME = "ytm_suggestions_periodic"
        const val KEY_STYLE = "style"
        const val KEY_FORCE_NETWORK = "force_network"
        const val KEY_RADIO_MODE = "radio_mode"
        const val KEY_RADIO_TITLE = "radio_title"
        const val KEY_RADIO_ARTIST = "radio_artist"
        const val KEY_PRELOAD_ALL = "preload_all"
        const val KEY_REFILL_ONLY = "refill_only"

        /** Planifie une mise à jour immédiate des 4 suggestions pour le [style] donné. */
        fun enqueue(context: Context, style: String, forceNetwork: Boolean) {
            val request = OneTimeWorkRequestBuilder<SuggestionsWorker>()
                .setInputData(
                    workDataOf(
                        KEY_STYLE to style,
                        KEY_FORCE_NETWORK to forceNetwork,
                        KEY_RADIO_MODE to false
                    )
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        /** Complète silencieusement la file d'avance de 5 sets pour [style] sans bloquer le widget. */
        fun enqueueRefill(context: Context, style: String, forceNetwork: Boolean = false) {
            val safeName = style.lowercase().replace(Regex("[^a-z0-9]"), "_")
            val request = OneTimeWorkRequestBuilder<SuggestionsWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setInputData(
                    workDataOf(
                        KEY_STYLE to style,
                        KEY_REFILL_ONLY to true,
                        KEY_FORCE_NETWORK to forceNetwork
                    )
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "$UNIQUE_REFILL_PREFIX$safeName",
                if (forceNetwork) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request
            )
        }

        /**
         * Précharge les 5 sets de recommandations (pochettes + IDs) pour tous les genres actifs.
         * Lancé automatiquement à l'installation du widget et à l'ouverture de l'application.
         */
        fun enqueuePreloadAllStyles(context: Context, forceNetwork: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<SuggestionsWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setInputData(
                    workDataOf(
                        KEY_PRELOAD_ALL to true,
                        KEY_FORCE_NETWORK to forceNetwork
                    )
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_PRELOAD_WORK_NAME,
                if (forceNetwork) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request
            )
        }

        /** Lance une session Radio similaire (`≈`) basée sur le morceau actuellement joué. */
        fun enqueueSimilarRadio(
            context: Context,
            style: String,
            seedTitle: String,
            seedArtist: String
        ) {
            val request = OneTimeWorkRequestBuilder<SuggestionsWorker>()
                .setInputData(
                    workDataOf(
                        KEY_STYLE to style,
                        KEY_RADIO_MODE to true,
                        KEY_RADIO_TITLE to seedTitle,
                        KEY_RADIO_ARTIST to seedArtist,
                        KEY_FORCE_NETWORK to true
                    )
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        /**
         * Rafraîchissement périodique (toutes les 6 h) autorisé sur tous les réseaux
         * (données mobiles 4G/5G incluses, sans restriction Wi-Fi), tant que la batterie
         * n'est pas critique. Maintient les 5 sets prêts sur chaque genre actif.
         */
        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val periodicRequest = PeriodicWorkRequestBuilder<SuggestionsWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInputData(
                    workDataOf(
                        KEY_PRELOAD_ALL to true,
                        KEY_FORCE_NETWORK to true
                    )
                )
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodicRequest
            )
        }
    }
}
