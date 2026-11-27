package com.example.data.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.AppDatabase
import com.example.data.local.entity.SettingsEntity
import com.example.network.CustomPornhubCatalogue
import com.example.network.CustomXhamsterCatalogue
import com.example.network.XhamsterCatalogScraper
import com.example.network.OnlyhavenCreator
import com.example.network.OnlyhavenMediaItem
import com.example.network.OnlyhavenSavedPost
import com.example.network.PornhubScraper
import com.example.network.StashDbApiService
import com.example.network.StashPerformer
import com.example.network.StashScene
import com.example.network.StashSceneLink
import com.example.notifications.NotificationSyncEngine
import com.example.util.BackupEncodingResult
import com.example.util.CloudBackupCodec
import com.example.util.VaultUiPreferences
import com.example.worker.AutoLocalBackupWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class DetectedLocalBackupFile(
    val documentId: String,
    val documentUri: String,
    val displayName: String,
    val lastModifiedMs: Long,
    val sizeBytes: Long
)

data class AutoLocalBackupUiState(
    val enabled: Boolean = false,
    val folderTreeUri: String = "",
    val folderDisplayName: String = "",
    val hasValidPermission: Boolean = false,
    val lastBackupAtMs: Long = 0L,
    val lastFileName: String = "",
    val lastItemsCount: Int = 0,
    val lastSizeBytes: Int = 0,
    val latestDetectedFile: DetectedLocalBackupFile? = null,
    val isRunningBackup: Boolean = false,
    val isRestoringLocal: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false
)

sealed class AutoLocalBackupResult {
    data class Success(
        val fileName: String,
        val fileUri: String,
        val bytesWritten: Int,
        val itemsCount: Int,
        val deletedPreviousCount: Int,
        val timestampMs: Long
    ) : AutoLocalBackupResult()

    data class SkippedUnchanged(
        val existingFileName: String
    ) : AutoLocalBackupResult()

    data class BlockedEmptyVault(
        val reason: String,
        val existingBackupFileName: String?
    ) : AutoLocalBackupResult()

    object PermissionRevoked : AutoLocalBackupResult()
    object NotConfigured : AutoLocalBackupResult()
    data class Failure(val message: String) : AutoLocalBackupResult()
}

/**
 * Abstraction over SAF folder document operations so production code uses
 * native [DocumentsContract] while JVM/Robolectric unit tests can exercise
 * every write-verify-delete, crash-safety, and rotation edge case deterministically.
 */
interface LocalBackupFolderDriver {
    fun hasValidPermission(treeUri: Uri): Boolean
    fun listFiles(treeUri: Uri): List<DetectedLocalBackupFile>
    fun createAndWriteFile(treeUri: Uri, displayName: String, contentBytes: ByteArray): DetectedLocalBackupFile
    fun verifyFileSize(treeUri: Uri, file: DetectedLocalBackupFile): Long
    fun readFileUtf8(treeUri: Uri, file: DetectedLocalBackupFile): String
    fun deleteFile(treeUri: Uri, file: DetectedLocalBackupFile): Boolean
}

class SafDocumentsContractDriver(
    private val context: Context
) : LocalBackupFolderDriver {

    override fun hasValidPermission(treeUri: Uri): Boolean {
        return try {
            val persisted = context.contentResolver.persistedUriPermissions
            val hasGrant = persisted.any { perm ->
                perm.uri == treeUri && perm.isReadPermission && perm.isWritePermission
            }
            if (!hasGrant) return false
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            context.contentResolver.query(
                parentDocUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    override fun listFiles(treeUri: Uri): List<DetectedLocalBackupFile> {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE
        )
        val result = mutableListOf<DetectedLocalBackupFile>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

            while (cursor.moveToNext()) {
                val docId = if (idCol >= 0) cursor.getString(idCol).orEmpty() else ""
                val displayName = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                val mimeType = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                if (docId.isBlank() || displayName.isBlank()) continue
                if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) continue
                val lastModified = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                val sizeBytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                result.add(
                    DetectedLocalBackupFile(
                        documentId = docId,
                        documentUri = docUri.toString(),
                        displayName = displayName,
                        lastModifiedMs = lastModified,
                        sizeBytes = sizeBytes
                    )
                )
            }
        }
        return result
    }

    override fun createAndWriteFile(
        treeUri: Uri,
        displayName: String,
        contentBytes: ByteArray
    ): DetectedLocalBackupFile {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val createdUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            "application/json",
            displayName
        ) ?: throw IOException("Unable to create backup file in selected folder")

        var wroteSuccessfully = false
        try {
            val outStream = context.contentResolver.openOutputStream(createdUri, "wt")
                ?: context.contentResolver.openOutputStream(createdUri)
                ?: throw IOException("Unable to open output stream for backup file")
            outStream.use { stream ->
                stream.write(contentBytes)
                stream.flush()
            }
            wroteSuccessfully = true
        } finally {
            if (!wroteSuccessfully) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, createdUri) }
            }
        }

        val docId = runCatching { DocumentsContract.getDocumentId(createdUri) }.getOrDefault(createdUri.toString())
        val actualName = queryDisplayName(createdUri) ?: displayName
        val actualSize = queryFileSize(createdUri).takeIf { it > 0L } ?: contentBytes.size.toLong()
        return DetectedLocalBackupFile(
            documentId = docId,
            documentUri = createdUri.toString(),
            displayName = actualName,
            lastModifiedMs = System.currentTimeMillis(),
            sizeBytes = actualSize
        )
    }

    override fun verifyFileSize(treeUri: Uri, file: DetectedLocalBackupFile): Long {
        val docUri = Uri.parse(file.documentUri)
        val metaSize = queryFileSize(docUri)
        if (metaSize > 0L) return metaSize
        return try {
            context.contentResolver.openInputStream(docUri)?.use { input ->
                var total = 0L
                val buf = ByteArray(4096)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                }
                total
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    override fun readFileUtf8(treeUri: Uri, file: DetectedLocalBackupFile): String {
        val docUri = Uri.parse(file.documentUri)
        return context.contentResolver.openInputStream(docUri)?.bufferedReader(Charsets.UTF_8)?.use {
            it.readText()
        } ?: throw IOException("Unable to read backup file ${file.displayName}")
    }

    override fun deleteFile(treeUri: Uri, file: DetectedLocalBackupFile): Boolean {
        return try {
            val docUri = Uri.parse(file.documentUri)
            DocumentsContract.deleteDocument(context.contentResolver, docUri)
        } catch (_: Exception) {
            false
        }
    }

    private fun queryDisplayName(docUri: Uri): String? {
        return try {
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryFileSize(docUri: Uri): Long {
        return try {
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }
}

/**
 * Zero-permission, battery-neutral Automatic Local Backup Engine.
 *
 * Protocol guarantees:
 * 1. Uses SAF `OpenDocumentTree` with persisted Read+Write URI grant (zero storage permissions).
 * 2. Strict Write-Verify-Then-Delete rotation: writes `goony_auto_backup_yyyyMMdd_HHmmss.json`,
 *    verifies written byte length > 0, and ONLY THEN deletes older `goony_auto_backup_*.json`
 *    files inside the folder. Unrelated user files are never touched.
 * 3. SHA-256 hash deduplication skips disk I/O completely when vault data is unchanged.
 * 4. Anti-empty-wipe guard blocks overwriting an existing non-empty local auto-backup when
 *    the device has 0 real user items (e.g., fresh reinstall pointing to an existing folder).
 */
object AutoLocalBackupEngine {

    const val PREFS_NAME = "auto_local_backup_prefs"
    const val FILE_PREFIX = "goony_auto_backup_"
    const val FILE_SUFFIX = ".json"
    const val DAILY_WORK_NAME = "auto_local_backup_daily"

    private const val KEY_ENABLED = "alb_enabled"
    private const val KEY_TREE_URI = "alb_tree_uri"
    private const val KEY_FOLDER_LABEL = "alb_folder_label"
    private const val KEY_LAST_HASH = "alb_last_hash"
    private const val KEY_LAST_AT_MS = "alb_last_at_ms"
    private const val KEY_LAST_FILE_NAME = "alb_last_file_name"
    private const val KEY_LAST_FILE_URI = "alb_last_file_uri"
    private const val KEY_LAST_ITEMS_COUNT = "alb_last_items_count"
    private const val KEY_LAST_BYTES = "alb_last_bytes"
    private const val KEY_IS_DIRTY = "alb_is_dirty"

    private const val MAX_WATCH_HISTORY_SCENES = 250

    private val backupMutex = Mutex()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isManagedAutoBackupFile(displayName: String): Boolean {
        val clean = displayName.trim()
        return clean.startsWith(FILE_PREFIX, ignoreCase = true) &&
            clean.endsWith(FILE_SUFFIX, ignoreCase = true)
    }

    fun generateBackupFileName(timestampMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(timestampMs))
        return "$FILE_PREFIX$stamp$FILE_SUFFIX"
    }

    fun formatTreeUriDisplayName(treeUri: Uri): String {
        return try {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: Uri.decode(treeUri.lastPathSegment.orEmpty())
            val cleaned = Uri.decode(docId)
            when {
                cleaned.startsWith("primary:", ignoreCase = true) -> {
                    val subPath = cleaned.substringAfter(':').trim('/')
                    if (subPath.isBlank()) "Internal Storage" else subPath.replace("/", " / ")
                }
                cleaned.contains(':') -> {
                    val volume = cleaned.substringBefore(':').trim()
                    val subPath = cleaned.substringAfter(':').trim('/')
                    if (subPath.isBlank()) volume else "$volume / ${subPath.replace("/", " / ")}"
                }
                cleaned.isNotBlank() -> cleaned.replace("/", " / ")
                else -> "Selected Folder"
            }
        } catch (_: Exception) {
            "Selected Folder"
        }
    }

    fun persistFolderSelection(
        context: Context,
        treeUri: Uri,
        takeSystemPermission: Boolean = true
    ): String {
        val appContext = context.applicationContext
        if (takeSystemPermission) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                appContext.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
        }
        val label = formatTreeUriDisplayName(treeUri)
        prefs(appContext).edit()
            .putString(KEY_TREE_URI, treeUri.toString())
            .putString(KEY_FOLDER_LABEL, label)
            .putBoolean(KEY_IS_DIRTY, true)
            .commit()
        return label
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        prefs(appContext).edit().putBoolean(KEY_ENABLED, enabled).commit()
        if (enabled) {
            scheduleDailyWorker(appContext)
        } else {
            cancelDailyWorker(appContext)
        }
    }

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun getConfiguredTreeUri(context: Context): Uri? {
        val raw = prefs(context).getString(KEY_TREE_URI, "").orEmpty().trim()
        if (raw.isBlank()) return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    fun markDirty(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean(KEY_IS_DIRTY, false)) {
            p.edit().putBoolean(KEY_IS_DIRTY, true).apply()
        }
    }

    fun isDirty(context: Context): Boolean {
        val p = prefs(context)
        return p.getBoolean(KEY_IS_DIRTY, true) || p.getString(KEY_LAST_HASH, "").isNullOrBlank()
    }

    fun clearAllPrefs(context: Context) {
        prefs(context).edit().clear().commit()
    }

    fun scheduleDailyWorker(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<AutoLocalBackupWorker>(
                24, TimeUnit.HOURS,
                4, TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .addTag(DAILY_WORK_NAME)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                DAILY_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        } catch (_: Exception) {
        }
    }

    fun cancelDailyWorker(context: Context) {
        try {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(DAILY_WORK_NAME)
        } catch (_: Exception) {
        }
    }

    fun scanLatestAutoBackup(
        context: Context,
        treeUri: Uri,
        driverOverride: LocalBackupFolderDriver? = null
    ): DetectedLocalBackupFile? {
        val driver = driverOverride ?: SafDocumentsContractDriver(context.applicationContext)
        if (!driver.hasValidPermission(treeUri)) return null
        val managedFiles = runCatching {
            driver.listFiles(treeUri).filter { isManagedAutoBackupFile(it.displayName) }
        }.getOrDefault(emptyList())
        return selectNewestBackupFile(managedFiles)
    }

    internal fun selectNewestBackupFile(files: List<DetectedLocalBackupFile>): DetectedLocalBackupFile? {
        return files
            .filter { isManagedAutoBackupFile(it.displayName) }
            .maxWithOrNull(
                compareBy<DetectedLocalBackupFile> { it.displayName.lowercase(Locale.US) }
                    .thenBy { it.lastModifiedMs }
            )
    }

    fun loadUiState(
        context: Context,
        driverOverride: LocalBackupFolderDriver? = null
    ): AutoLocalBackupUiState {
        val appContext = context.applicationContext
        val p = prefs(appContext)
        val enabled = p.getBoolean(KEY_ENABLED, false)
        val rawUri = p.getString(KEY_TREE_URI, "").orEmpty().trim()
        val treeUri = rawUri.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val folderLabel = p.getString(KEY_FOLDER_LABEL, "").orEmpty()
            .ifBlank { treeUri?.let { formatTreeUriDisplayName(it) }.orEmpty() }
        val driver = driverOverride ?: SafDocumentsContractDriver(appContext)
        val hasPerm = treeUri != null && driver.hasValidPermission(treeUri)
        val latestFile = if (treeUri != null && hasPerm) {
            scanLatestAutoBackup(appContext, treeUri, driver)
        } else {
            null
        }
        return AutoLocalBackupUiState(
            enabled = enabled,
            folderTreeUri = rawUri,
            folderDisplayName = folderLabel,
            hasValidPermission = hasPerm,
            lastBackupAtMs = p.getLong(KEY_LAST_AT_MS, 0L),
            lastFileName = p.getString(KEY_LAST_FILE_NAME, "").orEmpty(),
            lastItemsCount = p.getInt(KEY_LAST_ITEMS_COUNT, 0),
            lastSizeBytes = p.getInt(KEY_LAST_BYTES, 0),
            latestDetectedFile = latestFile
        )
    }

    /**
     * Reads the newest `goony_auto_backup_*.json` file from the configured folder for one-tap Quick Restore.
     */
    suspend fun readLatestAutoBackupPayload(
        context: Context,
        treeUriOverride: Uri? = null,
        driverOverride: LocalBackupFolderDriver? = null
    ): Result<Pair<DetectedLocalBackupFile, String>> = withContext(Dispatchers.IO) {
        try {
            val appContext = context.applicationContext
            val treeUri = treeUriOverride ?: getConfiguredTreeUri(appContext)
                ?: return@withContext Result.failure(IllegalStateException("No backup folder configured"))
            val driver = driverOverride ?: SafDocumentsContractDriver(appContext)
            if (!driver.hasValidPermission(treeUri)) {
                return@withContext Result.failure(SecurityException("Folder permission expired. Please re-select the folder."))
            }
            val latest = scanLatestAutoBackup(appContext, treeUri, driver)
                ?: return@withContext Result.failure(IllegalStateException("No automatic backup file found in the selected folder"))
            val payload = driver.readFileUtf8(treeUri, latest)
            if (payload.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Backup file is empty"))
            }
            Result.success(latest to payload)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Performs a safe, atomic-feeling auto local backup using the strict
     * Write-Verify-Then-Delete rotation protocol.
     */
    suspend fun performAutoLocalBackup(
        context: Context,
        force: Boolean = false,
        encodedOverride: BackupEncodingResult? = null,
        realUserItemsOverride: Int? = null,
        driverOverride: LocalBackupFolderDriver? = null,
        nowMsProvider: () -> Long = { System.currentTimeMillis() }
    ): AutoLocalBackupResult = withContext(Dispatchers.IO) {
        backupMutex.withLock {
            val appContext = context.applicationContext
            val p = prefs(appContext)
            val treeUri = getConfiguredTreeUri(appContext) ?: return@withLock AutoLocalBackupResult.NotConfigured
            if (!force && !p.getBoolean(KEY_ENABLED, false)) {
                return@withLock AutoLocalBackupResult.NotConfigured
            }

            val driver = driverOverride ?: SafDocumentsContractDriver(appContext)
            if (!driver.hasValidPermission(treeUri)) {
                return@withLock AutoLocalBackupResult.PermissionRevoked
            }

            val existingFiles = try {
                driver.listFiles(treeUri)
            } catch (e: Exception) {
                return@withLock AutoLocalBackupResult.Failure(
                    "Unable to inspect backup folder: ${e.localizedMessage ?: "I/O error"}"
                )
            }
            val existingManaged = existingFiles.filter { isManagedAutoBackupFile(it.displayName) }

            val (encoded, realUserItemsCount) = if (encodedOverride != null && realUserItemsOverride != null) {
                encodedOverride to realUserItemsOverride
            } else {
                try {
                    buildLocalVaultSnapshotFromStorage(appContext)
                } catch (e: Exception) {
                    return@withLock AutoLocalBackupResult.Failure(
                        "Failed to read local vault: ${e.localizedMessage ?: "Unknown error"}"
                    )
                }
            }

            val lastHash = p.getString(KEY_LAST_HASH, "").orEmpty()
            val lastFileName = p.getString(KEY_LAST_FILE_NAME, "").orEmpty()
            val lastItemsCount = p.getInt(KEY_LAST_ITEMS_COUNT, 0)
            val newestExisting = selectNewestBackupFile(existingManaged)
            val existingTrackedFileStillPresent = lastFileName.isNotBlank() &&
                existingManaged.any { it.displayName.equals(lastFileName, ignoreCase = true) }

            // 1. Hash Deduplication: skip zero-change writes (zero disk I/O + zero battery)
            if (!force && lastHash.isNotBlank() && encoded.payloadHash == lastHash && existingTrackedFileStillPresent) {
                p.edit().putBoolean(KEY_IS_DIRTY, false).apply()
                return@withLock AutoLocalBackupResult.SkippedUnchanged(lastFileName)
            }

            // 2. Anti-Empty-Wipe Guard: never overwrite an existing non-empty backup with an empty/fresh vault
            val hasExistingNonEmptyBackup = existingManaged.any { it.sizeBytes > 0L } || lastItemsCount > 0
            if (!force && realUserItemsCount == 0 && hasExistingNonEmptyBackup) {
                return@withLock AutoLocalBackupResult.BlockedEmptyVault(
                    reason = "Auto-backup paused: local vault is empty while an existing backup exists in this folder. Use Quick Restore first.",
                    existingBackupFileName = newestExisting?.displayName
                )
            }

            // 3. Create & write new timestamped file (ensure unique name if triggered within same second)
            val nowMs = nowMsProvider()
            var candidateName = generateBackupFileName(nowMs)
            val existingNamesLower = existingManaged.map { it.displayName.lowercase(Locale.US) }.toSet()
            if (candidateName.lowercase(Locale.US) in existingNamesLower) {
                candidateName = generateBackupFileName(nowMs + 1000L)
            }

            val payloadBytes = encoded.payload.toByteArray(Charsets.UTF_8)
            if (payloadBytes.isEmpty()) {
                return@withLock AutoLocalBackupResult.Failure("Generated backup payload is empty")
            }

            val createdFile = try {
                driver.createAndWriteFile(treeUri, candidateName, payloadBytes)
            } catch (e: Exception) {
                // Previous backup remains 100% untouched!
                return@withLock AutoLocalBackupResult.Failure(
                    "Backup write failed (previous backup kept intact): ${e.localizedMessage ?: "I/O error"}"
                )
            }

            // 4. Verify newly written file on disk before deleting anything
            val verifiedSize = try {
                driver.verifyFileSize(treeUri, createdFile)
            } catch (_: Exception) {
                0L
            }
            if (verifiedSize <= 0L) {
                runCatching { driver.deleteFile(treeUri, createdFile) }
                return@withLock AutoLocalBackupResult.Failure(
                    "Backup verification failed (0 bytes written); previous backup kept intact."
                )
            }

            // 5. ONLY AFTER verified write: delete older `goony_auto_backup_*.json` files in this folder
            var deletedCount = 0
            for (oldFile in existingManaged) {
                val isSameFile = oldFile.documentUri == createdFile.documentUri ||
                    oldFile.documentId == createdFile.documentId ||
                    oldFile.displayName.equals(createdFile.displayName, ignoreCase = true)
                if (!isSameFile) {
                    if (runCatching { driver.deleteFile(treeUri, oldFile) }.getOrDefault(false)) {
                        deletedCount++
                    }
                }
            }

            // 6. Persist updated metadata synchronously
            p.edit()
                .putString(KEY_LAST_HASH, encoded.payloadHash)
                .putLong(KEY_LAST_AT_MS, nowMs)
                .putString(KEY_LAST_FILE_NAME, createdFile.displayName)
                .putString(KEY_LAST_FILE_URI, createdFile.documentUri)
                .putInt(KEY_LAST_ITEMS_COUNT, encoded.totalItemsCount)
                .putInt(KEY_LAST_BYTES, payloadBytes.size)
                .putBoolean(KEY_IS_DIRTY, false)
                .commit()

            AutoLocalBackupResult.Success(
                fileName = createdFile.displayName,
                fileUri = createdFile.documentUri,
                bytesWritten = payloadBytes.size,
                itemsCount = encoded.totalItemsCount,
                deletedPreviousCount = deletedCount,
                timestampMs = nowMs
            )
        }
    }

    /**
     * Standalone Context-based vault snapshot reader used by [AutoLocalBackupWorker]
     * (and when ViewModel is not in memory). Mirrors [MainViewModel.buildCompressedBackup]
     * so daily worker backups produce identical hashes & payloads.
     */
    suspend fun buildLocalVaultSnapshotFromStorage(context: Context): Pair<BackupEncodingResult, Int> =
        withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            val db = AppDatabase.getInstance(appContext)
            val links = db.linkDao().getAllLinks().first()
            val actors = db.actorDao().getAllActors().first()
            val studios = db.studioDao().getAllStudios().first()
            val currentSettings = db.settingsDao().getSettings().first() ?: SettingsEntity()

            val bookmarksPrefs = appContext.getSharedPreferences("vault_bookmarks_prefs", Context.MODE_PRIVATE)
            val bookmarkedIds = bookmarksPrefs.getStringSet("bookmarked_scene_ids", emptySet()).orEmpty().toSet()

            val vaultPrefs = appContext.getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
            val savedCatalogScenes = parseStoredStashScenes(
                rawJson = vaultPrefs.getString("saved_catalog_scenes_v1", null),
                blockMales = currentSettings.blockMalePerformers,
                excludeSampleIds = true
            )
            val historyScenes = parseStoredStashScenes(
                rawJson = vaultPrefs.getString("watch_history_scenes_v1", null),
                blockMales = currentSettings.blockMalePerformers,
                excludeSampleIds = false
            ).take(MAX_WATCH_HISTORY_SCENES)

            val savedOnlyhavenCreators = parseStoredOnlyhavenCreators(appContext)
            val savedOnlyhavenPosts = parseStoredOnlyhavenPosts(appContext)
            val uiPrefs = readStoredUiPreferences(appContext)

            val encoded = CloudBackupCodec.encode(
                links = links,
                actors = actors,
                studios = studios,
                bookmarkedIds = bookmarkedIds,
                savedCatalogScenes = savedCatalogScenes,
                settings = currentSettings,
                compress = true,
                historyScenes = historyScenes,
                savedOnlyhavenCreators = savedOnlyhavenCreators,
                savedOnlyhavenPosts = savedOnlyhavenPosts,
                uiPrefs = uiPrefs
            )

            val realCount = CloudSyncSafetyEngine.computeRealUserItemsCount(
                links = links,
                actors = actors,
                studios = studios,
                bookmarkedIds = bookmarkedIds,
                savedCatalogScenes = savedCatalogScenes,
                historyScenes = historyScenes,
                savedOnlyhavenCreators = savedOnlyhavenCreators,
                savedOnlyhavenPosts = savedOnlyhavenPosts,
                customPornhubCataloguesCount = uiPrefs.customPornhubCatalogues.size,
                customXhamsterCataloguesCount = uiPrefs.customXhamsterCatalogues.size
            )
            encoded to realCount
        }

    private fun readStoredUiPreferences(context: Context): VaultUiPreferences {
        return try {
            val prefs = context.getSharedPreferences("vault_prefs", Context.MODE_PRIVATE)
            val perEntity = mutableMapOf<String, String>()
            prefs.getString("per_entity_scene_sorts_json", null)?.takeIf { it.isNotBlank() }?.let { jsonStr ->
                val obj = JSONObject(jsonStr)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k, "")
                    if (k.isNotBlank() && v.isNotBlank()) perEntity[k] = v
                }
            }
            val catalogues = mutableListOf<CustomPornhubCatalogue>()
            prefs.getString("custom_pornhub_catalogues_json", null)?.takeIf { it.isNotBlank() }?.let { jsonStr ->
                val arr = JSONArray(jsonStr)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val modelName = obj.optString("modelName", "").trim()
                    if (modelName.isBlank()) continue
                    val profileUrl = obj.optString("profileUrl", "").trim()
                    val catId = obj.optString("id", "").trim()
                        .ifBlank { PornhubScraper.buildCustomCatalogueId(modelName, profileUrl) }
                    catalogues.add(
                        CustomPornhubCatalogue(
                            id = catId,
                            modelName = modelName,
                            profileUrl = profileUrl,
                            avatarUrl = obj.optString("avatarUrl", "").trim(),
                            badgeType = obj.optString("badgeType", "Pornstar").ifBlank { "Pornstar" },
                            addedAt = obj.optLong("addedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            val xhCatalogues = mutableListOf<CustomXhamsterCatalogue>()
            prefs.getString("custom_xhamster_catalogues_json", null)?.takeIf { it.isNotBlank() }?.let { jsonStr ->
                val arr = JSONArray(jsonStr)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val modelName = obj.optString("modelName", "").trim()
                    if (modelName.isBlank()) continue
                    val profileUrl = obj.optString("profileUrl", "").trim()
                    val catId = obj.optString("id", "").trim()
                        .ifBlank { XhamsterCatalogScraper.buildCustomCatalogueId(modelName, profileUrl) }
                    xhCatalogues.add(
                        CustomXhamsterCatalogue(
                            id = catId,
                            modelName = modelName,
                            profileUrl = profileUrl,
                            avatarUrl = obj.optString("avatarUrl", "").trim(),
                            badgeType = obj.optString("badgeType", "Pornstar").ifBlank { "Pornstar" },
                            addedAt = obj.optLong("addedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            VaultUiPreferences(
                javHideCompilations = prefs.getBoolean("jav_hide_compilations", false),
                javHideVr = prefs.getBoolean("jav_hide_vr", false),
                actorManagementSort = prefs.getString("actor_mgmt_sort", "NAME_AZ") ?: "NAME_AZ",
                actorManagementJavOnly = prefs.getBoolean("actor_mgmt_jav_only", false),
                studioManagementSort = prefs.getString("studio_mgmt_sort", "NAME_AZ") ?: "NAME_AZ",
                actorSceneSortMode = prefs.getString("actor_scene_sort", "RELEASE_DATE") ?: "RELEASE_DATE",
                studioSceneSortMode = prefs.getString("studio_scene_sort", "RELEASE_DATE") ?: "RELEASE_DATE",
                perEntitySceneSortModes = perEntity,
                vaultSortMode = prefs.getString("vault_sort_mode", "CARD_NEWEST") ?: "CARD_NEWEST",
                bookmarksSortMode = prefs.getString("bookmarks_sort_mode", "CARD_NEWEST") ?: "CARD_NEWEST",
                savedCreatorsSortOption = prefs.getString("saved_sort_option", "RECENTLY_ADDED") ?: "RECENTLY_ADDED",
                customPornhubCatalogues = catalogues.distinctBy { it.id.lowercase(Locale.US) },
                customXhamsterCatalogues = xhCatalogues.distinctBy { it.id.lowercase(Locale.US) }
            )
        } catch (_: Exception) {
            VaultUiPreferences()
        }
    }

    private fun parseStoredStashScenes(
        rawJson: String?,
        blockMales: Boolean,
        excludeSampleIds: Boolean
    ): List<StashScene> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            val sampleIds = if (excludeSampleIds) SampleTestDataset.sampleSceneIds else emptySet()
            val arr = JSONArray(rawJson)
            val result = mutableListOf<StashScene>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val title = obj.optString("title").trim()
                if (id.isEmpty() || title.isEmpty()) continue
                if (id in sampleIds) continue
                val isJav = obj.optBoolean("isJavStash", false)
                val femalePerfs = parsePerformers(obj.optJSONArray("femalePerformers"), isJav)
                val allPerfs = parsePerformers(obj.optJSONArray("allPerformers"), isJav).ifEmpty { femalePerfs }

                val urls = mutableListOf<StashSceneLink>()
                val urlsArr = obj.optJSONArray("sceneUrls")
                if (urlsArr != null) {
                    for (u in 0 until urlsArr.length()) {
                        val uObj = urlsArr.optJSONObject(u) ?: continue
                        val uUrl = uObj.optString("url").trim()
                        if (uUrl.isNotEmpty()) {
                            urls.add(StashSceneLink(url = uUrl, type = uObj.optString("type").trim().ifEmpty { "Video" }))
                        }
                    }
                } else {
                    val legacyVideo = obj.optString("videoUrl").trim()
                    if (legacyVideo.isNotEmpty()) urls.add(StashSceneLink(url = legacyVideo, type = "Video"))
                }

                val tags = mutableListOf<String>()
                val tagsArr = obj.optJSONArray("tagNames")
                if (tagsArr != null) {
                    for (t in 0 until tagsArr.length()) {
                        val tagVal = tagsArr.optString(t).trim()
                        if (tagVal.isNotEmpty()) tags.add(tagVal)
                    }
                }

                val scene = StashScene(
                    id = id,
                    title = title,
                    rawTitle = obj.optString("rawTitle").takeIf { it.isNotBlank() },
                    code = obj.optString("code").takeIf { it.isNotBlank() },
                    details = if (obj.isNull("details")) null else obj.optString("details").trim().takeIf {
                        it.isNotEmpty() && !it.equals("null", ignoreCase = true)
                    },
                    date = obj.optString("date").takeIf { it.isNotBlank() },
                    studioId = obj.optString("studioId").takeIf { it.isNotBlank() },
                    studioName = obj.optString("studioName").takeIf { it.isNotBlank() },
                    studioLogo = obj.optString("studioLogo").takeIf { it.isNotBlank() },
                    parentStudioId = obj.optString("parentStudioId").takeIf { it.isNotBlank() },
                    parentStudioName = obj.optString("parentStudioName").takeIf { it.isNotBlank() },
                    coverUrl = obj.optString("coverUrl").takeIf { it.isNotBlank() },
                    femalePerformers = femalePerfs,
                    allPerformers = allPerfs,
                    durationSeconds = obj.optInt("durationSeconds", -1).takeIf { it > 0 },
                    director = obj.optString("director").takeIf { it.isNotBlank() },
                    studioUrl = obj.optString("studioUrl").takeIf { it.isNotBlank() },
                    sceneUrls = urls,
                    tagNames = tags,
                    isJavStash = isJav
                )
                result.add(StashDbApiService.applyBlockMalePerformersToScene(scene, blockMales))
            }
            result.distinctBy { it.id.lowercase(Locale.US) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parsePerformers(arr: JSONArray?, defaultIsJav: Boolean): List<StashPerformer> {
        if (arr == null) return emptyList()
        val list = mutableListOf<StashPerformer>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            if (name.isEmpty()) continue
            val rawGender = if (obj.isNull("gender")) "" else obj.optString("gender", "").trim()
            val normalizedGender = rawGender.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            list.add(
                StashPerformer(
                    id = obj.optString("id"),
                    name = name,
                    gender = normalizedGender,
                    imageUrl = obj.optString("imageUrl").takeIf { it.isNotBlank() },
                    isJavStash = obj.optBoolean("isJavStash", defaultIsJav)
                )
            )
        }
        return list
    }

    private fun parseStoredOnlyhavenCreators(context: Context): List<OnlyhavenCreator> {
        return try {
            val prefs = context.getSharedPreferences("onlyhaven_saved_creators_prefs", Context.MODE_PRIVATE)
            val raw = prefs.getString("saved_creators_json", null) ?: return emptyList()
            if (raw.isBlank()) return emptyList()
            val arr = JSONArray(raw)
            val list = mutableListOf<OnlyhavenCreator>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    OnlyhavenCreator(
                        id = obj.optString("id"),
                        name = obj.optString("name"),
                        displayName = obj.optString("displayName"),
                        service = obj.optString("service"),
                        profileUrl = obj.optString("profileUrl"),
                        avatarUrl = obj.optString("avatarUrl"),
                        headerUrl = obj.optString("headerUrl"),
                        postCount = obj.optInt("postCount", 0),
                        videoCount = obj.optInt("videoCount", 0),
                        imageCount = obj.optInt("imageCount", 0),
                        savedAt = obj.optLong("savedAt", System.currentTimeMillis() - i * 1000L)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseStoredOnlyhavenPosts(context: Context): List<OnlyhavenSavedPost> {
        return try {
            val prefs = context.getSharedPreferences("onlyhaven_saved_posts_prefs", Context.MODE_PRIVATE)
            val raw = prefs.getString("saved_posts_json", null) ?: return emptyList()
            if (raw.isBlank()) return emptyList()
            val arr = JSONArray(raw)
            val list = mutableListOf<OnlyhavenSavedPost>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val mediaObj = obj.optJSONObject("mediaItem") ?: continue
                val media = parseMediaItem(mediaObj)
                list.add(
                    OnlyhavenSavedPost(
                        id = obj.optString("id", media.id),
                        mediaItem = media,
                        creatorId = obj.optString("creatorId"),
                        creatorName = obj.optString("creatorName"),
                        creatorDisplayName = obj.optString("creatorDisplayName"),
                        creatorService = obj.optString("creatorService"),
                        creatorAvatarUrl = obj.optString("creatorAvatarUrl"),
                        savedAt = obj.optLong("savedAt", System.currentTimeMillis())
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseMediaItem(obj: JSONObject): OnlyhavenMediaItem {
        val attachments = mutableListOf<OnlyhavenMediaItem>()
        val arr = obj.optJSONArray("postAttachments")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                attachments.add(
                    OnlyhavenMediaItem(
                        id = a.optString("id"),
                        sha256 = a.optString("sha256"),
                        kind = a.optString("kind", "image"),
                        mimeType = a.optString("mimeType", "image/jpeg"),
                        originalFilename = a.optString("originalFilename"),
                        width = a.optInt("width", 0),
                        height = a.optInt("height", 0),
                        durationMs = if (a.has("durationMs") && !a.isNull("durationMs")) a.optLong("durationMs") else null,
                        thumbnailUrl = a.optString("thumbnailUrl"),
                        originalUrl = a.optString("originalUrl").replace("e1.cum.st", "cdn.cum.st"),
                        postCaption = if (a.has("postCaption") && !a.isNull("postCaption")) a.optString("postCaption") else null,
                        postId = a.optString("postId"),
                        publishedAt = a.optLong("publishedAt", 0L)
                    )
                )
            }
        }
        return OnlyhavenMediaItem(
            id = obj.optString("id"),
            sha256 = obj.optString("sha256"),
            kind = obj.optString("kind", "image"),
            mimeType = obj.optString("mimeType", "image/jpeg"),
            originalFilename = obj.optString("originalFilename"),
            width = obj.optInt("width", 0),
            height = obj.optInt("height", 0),
            durationMs = if (obj.has("durationMs") && !obj.isNull("durationMs")) obj.optLong("durationMs") else null,
            thumbnailUrl = obj.optString("thumbnailUrl"),
            originalUrl = obj.optString("originalUrl").replace("e1.cum.st", "cdn.cum.st"),
            postCaption = if (obj.has("postCaption") && !obj.isNull("postCaption")) obj.optString("postCaption") else null,
            postId = obj.optString("postId"),
            publishedAt = obj.optLong("publishedAt", 0L),
            postAttachments = attachments
        )
    }
}
