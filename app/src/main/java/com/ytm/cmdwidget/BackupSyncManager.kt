package com.ytm.cmdwidget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupFolderStatus(
    val treeUri: Uri? = null,
    val displayLabel: String = "",
    val lastSyncedAtMs: Long = 0L
) {
    val isConfigured: Boolean get() = treeUri != null

    fun formattedLastSync(strings: AppStrings? = null): String {
        if (lastSyncedAtMs <= 0L) return strings?.neverSynced ?: "Jamais synchronisé"
        val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE)
        val dateText = fmt.format(Date(lastSyncedAtMs))
        return strings?.let { String.format(Locale.ROOT, it.savedOnFmt, dateText) }
            ?: "Sauvegardé le $dateText"
    }
}

data class PlaybackPrefsSnapshot(
    val activeStyle: String,
    val likedKeys: Set<String>,
    val dislikedKeys: Set<String>
)

/**
 * Gère la sauvegarde complète (config, thèmes, seeds, likes/dislikes, style actif, onboarding)
 * et la synchronisation automatique vers un dossier miroir choisi via SAF (`ctrl_music_config.json`),
 * sans compte externe ni dépendance supplémentaire.
 */
object BackupSyncManager {
    const val BACKUP_FILE_NAME = "ctrl_music_config.json"
    private const val PREFS_NAME = "ytm_cmd_backup_prefs"
    private const val KEY_TREE_URI = "backup_tree_uri"
    private const val KEY_TREE_LABEL = "backup_tree_label"
    private const val KEY_LAST_SYNC_MS = "backup_last_sync_ms"
    private const val MAX_BACKUP_BYTES = 2 * 1024 * 1024

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val syncMutex = Mutex()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getStatus(context: Context): BackupFolderStatus {
        val p = prefs(context)
        val rawUri = p.getString(KEY_TREE_URI, null)?.takeIf { it.isNotBlank() } ?: return BackupFolderStatus()
        val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return BackupFolderStatus()
        val label = p.getString(KEY_TREE_LABEL, null).orEmpty().ifBlank { formatTreeLabel(uri) }
        val lastSync = p.getLong(KEY_LAST_SYNC_MS, 0L)
        return BackupFolderStatus(treeUri = uri, displayLabel = label, lastSyncedAtMs = lastSync)
    }

    fun formatTreeLabel(uri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull().orEmpty()
        val cleaned = docId.substringAfter(':', docId).trim('/').ifBlank { uri.lastPathSegment.orEmpty() }
        return cleaned.ifBlank { "Dossier choisi" }.take(36)
    }

    fun setBackupFolder(context: Context, treeUri: Uri): Boolean {
        val appCtx = context.applicationContext
        return runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            appCtx.contentResolver.takePersistableUriPermission(treeUri, flags)
            prefs(appCtx).edit()
                .putString(KEY_TREE_URI, treeUri.toString())
                .putString(KEY_TREE_LABEL, formatTreeLabel(treeUri))
                .apply()
            true
        }.getOrDefault(false)
    }

    fun clearBackupFolder(context: Context) {
        val appCtx = context.applicationContext
        val current = getStatus(appCtx).treeUri
        if (current != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                appCtx.contentResolver.releasePersistableUriPermission(current, flags)
            }
        }
        prefs(appCtx).edit()
            .remove(KEY_TREE_URI)
            .remove(KEY_TREE_LABEL)
            .remove(KEY_LAST_SYNC_MS)
            .apply()
    }

    fun scheduleAutoSync(context: Context) {
        val appCtx = context.applicationContext
        if (!getStatus(appCtx).isConfigured) return
        syncScope.launch {
            syncNow(appCtx)
        }
    }

    /** Exporte un JSON complet (version 2) incluant config widget, préférences d'écoute et état onboarding. */
    suspend fun exportFullBackupJson(context: Context): String = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val baseJson = JSONObject(WidgetConfigStore.exportToJsonString(appCtx))
        val playbackPrefs = runCatching {
            MusicRepository.exportPlaybackPrefsSnapshot(appCtx)
        }.getOrNull()
        baseJson.put("backupVersion", 2)
        baseJson.put("onboardingDone", OnboardingPrefs.isDone(appCtx))
        if (playbackPrefs != null) {
            baseJson.put("activeStyle", playbackPrefs.activeStyle)
            baseJson.put("likedKeys", JSONArray().apply {
                playbackPrefs.likedKeys.sorted().forEach { put(it) }
            })
            baseJson.put("dislikedKeys", JSONArray().apply {
                playbackPrefs.dislikedKeys.sorted().forEach { put(it) }
            })
        }
        baseJson.toString(2)
    }

    /** Restaure un JSON complet (rétrocompatible avec l'ancien format) et applique immédiatement les seeds. */
    suspend fun importFullBackupJson(
        context: Context,
        rawJson: String,
        markOnboardingDone: Boolean = true
    ): Result<WidgetConfig> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        runCatching {
            val obj = JSONObject(rawJson)
            val imported = WidgetConfigStore.importFromJsonString(appCtx, rawJson).getOrThrow()

            val enabledIds = imported.enabledStyles().map { it.id }
            val activeStyle = obj.optString("activeStyle").takeIf { it in enabledIds }
                ?: enabledIds.first()
            val liked = readStringSet(obj.optJSONArray("likedKeys"))
            val disliked = readStringSet(obj.optJSONArray("dislikedKeys"))

            if (obj.has("likedKeys") || obj.has("dislikedKeys") || obj.has("activeStyle")) {
                MusicRepository.importPlaybackPrefsSnapshot(
                    context = appCtx,
                    activeStyle = activeStyle,
                    likedKeys = liked,
                    dislikedKeys = disliked
                )
            } else {
                MusicRepository.switchStyleLocally(appCtx, activeStyle)
            }

            if (markOnboardingDone) {
                OnboardingPrefs.setDone(appCtx, true)
            }
            DeezerRecommendationEngine.applyConfigSeeds(appCtx, imported.seeds)
            imported
        }
    }

    suspend fun syncNow(context: Context): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val status = getStatus(appCtx)
        val treeUri = status.treeUri ?: return@withContext false

        syncMutex.withLock {
            runCatching {
                val jsonBytes = exportFullBackupJson(appCtx).toByteArray(Charsets.UTF_8)
                val targetUri = findOrCreateBackupFile(appCtx, treeUri) ?: return@runCatching false
                appCtx.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                    out.write(jsonBytes)
                    out.flush()
                } ?: return@runCatching false
                prefs(appCtx).edit()
                    .putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis())
                    .apply()
                true
            }.getOrDefault(false)
        }
    }

    suspend fun restoreFromFolder(context: Context): Result<WidgetConfig> = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val treeUri = getStatus(appCtx).treeUri
            ?: return@withContext Result.failure(IllegalStateException("Aucun dossier configuré"))
        runCatching {
            val fileUri = findBackupFile(appCtx, treeUri)
                ?: error("Fichier $BACKUP_FILE_NAME introuvable dans ce dossier")
            val raw = appCtx.contentResolver.openInputStream(fileUri)?.use { stream ->
                SecurityUtils.readBytesWithLimit(stream, MAX_BACKUP_BYTES)
                    ?.toString(Charsets.UTF_8)
                    ?: error("Fichier trop volumineux (max 2 Mo)")
            } ?: error("Impossible de lire le fichier")
            importFullBackupJson(appCtx, raw, markOnboardingDone = true).getOrThrow()
        }
    }

    private fun findOrCreateBackupFile(context: Context, treeUri: Uri): Uri? {
        findBackupFile(context, treeUri)?.let { return it }
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        return runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                "application/json",
                BACKUP_FILE_NAME
            )
        }.getOrNull()
    }

    private fun findBackupFile(context: Context, treeUri: Uri): Uri? {
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        return runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIdx) == BACKUP_FILE_NAME) {
                        val docId = cursor.getString(idIdx)
                        return@use DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun readStringSet(arr: JSONArray?): Set<String> {
        if (arr == null) return emptySet()
        return buildSet {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i).trim()
                if (value.isNotBlank()) add(value)
            }
        }
    }
}
