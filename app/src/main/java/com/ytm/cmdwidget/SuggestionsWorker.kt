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
 * Worker WorkManager gérant le rafraîchissement des suggestions musicales en arrière-plan :
 * mise à jour normale par style, Radio similaire (`≈`) autour du morceau actif, et tâche périodique 6 h.
 */
class SuggestionsWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val style = inputData.getString(KEY_STYLE)
            ?: MusicRepository.getActiveStyle(applicationContext)
        val forceNetwork = inputData.getBoolean(KEY_FORCE_NETWORK, false)
        val radioMode = inputData.getBoolean(KEY_RADIO_MODE, false)
        val radioTitle = inputData.getString(KEY_RADIO_TITLE).orEmpty()
        val radioArtist = inputData.getString(KEY_RADIO_ARTIST).orEmpty()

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
        private const val UNIQUE_PERIODIC_WORK_NAME = "ytm_suggestions_periodic"
        const val KEY_STYLE = "style"
        const val KEY_FORCE_NETWORK = "force_network"
        const val KEY_RADIO_MODE = "radio_mode"
        const val KEY_RADIO_TITLE = "radio_title"
        const val KEY_RADIO_ARTIST = "radio_artist"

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
         * n'est pas critique.
         */
        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val periodicRequest = PeriodicWorkRequestBuilder<SuggestionsWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_FORCE_NETWORK to true))
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodicRequest
            )
        }
    }
}
