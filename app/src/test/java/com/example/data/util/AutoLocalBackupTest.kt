package com.example.data.util

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.local.entity.ActorEntity
import com.example.data.local.entity.LinkEntity
import com.example.data.local.entity.StudioEntity
import com.example.util.BackupEncodingResult
import com.example.util.CloudBackupCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutoLocalBackupTest {

    private lateinit var app: Application
    private val testTreeUri: Uri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FVaultBackups")

    private class FakeFolderDriver(
        var permissionGranted: Boolean = true,
        var failOnWrite: Boolean = false,
        var simulateZeroByteVerification: Boolean = false
    ) : LocalBackupFolderDriver {

        private data class StoredFile(
            val meta: DetectedLocalBackupFile,
            val bytes: ByteArray
        )

        private val files = LinkedHashMap<String, StoredFile>()
        var createCount = 0
        var deleteCount = 0

        fun seedFile(name: String, content: String, lastModifiedMs: Long = 1_700_000_000_000L): DetectedLocalBackupFile {
            val bytes = content.toByteArray(Charsets.UTF_8)
            val id = "doc_$name"
            val meta = DetectedLocalBackupFile(
                documentId = id,
                documentUri = "content://fake/tree/doc/$name",
                displayName = name,
                lastModifiedMs = lastModifiedMs,
                sizeBytes = bytes.size.toLong()
            )
            files[id] = StoredFile(meta, bytes)
            return meta
        }

        fun currentFileNames(): Set<String> = files.values.map { it.meta.displayName }.toSet()

        override fun hasValidPermission(treeUri: Uri): Boolean = permissionGranted

        override fun listFiles(treeUri: Uri): List<DetectedLocalBackupFile> =
            files.values.map { it.meta }

        override fun createAndWriteFile(
            treeUri: Uri,
            displayName: String,
            contentBytes: ByteArray
        ): DetectedLocalBackupFile {
            createCount++
            if (failOnWrite) {
                throw IOException("Simulated disk write failure")
            }
            val id = "doc_${displayName}_$createCount"
            val meta = DetectedLocalBackupFile(
                documentId = id,
                documentUri = "content://fake/tree/doc/$id",
                displayName = displayName,
                lastModifiedMs = System.currentTimeMillis(),
                sizeBytes = contentBytes.size.toLong()
            )
            files[id] = StoredFile(meta, contentBytes.copyOf())
            return meta
        }

        override fun verifyFileSize(treeUri: Uri, file: DetectedLocalBackupFile): Long {
            if (simulateZeroByteVerification) return 0L
            return files[file.documentId]?.bytes?.size?.toLong() ?: 0L
        }

        override fun readFileUtf8(treeUri: Uri, file: DetectedLocalBackupFile): String {
            val stored = files[file.documentId] ?: throw IOException("File not found")
            return stored.bytes.toString(Charsets.UTF_8)
        }

        override fun deleteFile(treeUri: Uri, file: DetectedLocalBackupFile): Boolean {
            deleteCount++
            return files.remove(file.documentId) != null
        }
    }

    private fun encodeSampleVault(sceneTitle: String, actorName: String = "Elena"): BackupEncodingResult {
        return CloudBackupCodec.encode(
            links = listOf(
                LinkEntity(
                    id = "user-scene-${sceneTitle.hashCode()}",
                    title = sceneTitle,
                    createdAt = 1_750_000_000_000L
                )
            ),
            actors = listOf(
                ActorEntity(
                    id = "user-actor-${actorName.hashCode()}",
                    name = actorName,
                    createdAt = 1_750_000_000_000L
                )
            ),
            studios = listOf(
                StudioEntity(
                    id = "user-studio-1",
                    name = "Studio One",
                    createdAt = 1_750_000_000_000L
                )
            ),
            bookmarkedIds = setOf("user-scene-${sceneTitle.hashCode()}"),
            savedCatalogScenes = emptyList(),
            savedChaturbateModels = emptyList(),
            compress = true
        )
    }

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(app, config)
        AutoLocalBackupEngine.clearAllPrefs(app)
        AutoLocalBackupEngine.persistFolderSelection(app, testTreeUri, takeSystemPermission = false)
        AutoLocalBackupEngine.setEnabled(app, true)
    }

    @Test
    fun writeVerifyThenDelete_replacesPreviousAutoBackupAndPreservesUnrelatedFiles() = runBlocking {
        val driver = FakeFolderDriver()
        driver.seedFile("goony_auto_backup_20260101_090000.json", "{\"old\":1}", 1_767_258_000_000L)
        driver.seedFile("my_notes.txt", "keep me safe")
        driver.seedFile("manual_backup_export.json", "{\"manual\":true}")

        val encodedV1 = encodeSampleVault("First Real Scene")
        val res1 = AutoLocalBackupEngine.performAutoLocalBackup(
            context = app,
            force = false,
            encodedOverride = encodedV1,
            realUserItemsOverride = 4,
            driverOverride = driver,
            nowMsProvider = { 1_770_000_000_000L }
        )

        assertTrue(res1 is AutoLocalBackupResult.Success)
        val success1 = res1 as AutoLocalBackupResult.Success
        assertEquals(1, success1.deletedPreviousCount)
        assertTrue(success1.fileName.startsWith(AutoLocalBackupEngine.FILE_PREFIX))
        assertTrue(success1.fileName.endsWith(AutoLocalBackupEngine.FILE_SUFFIX))
        assertTrue(success1.bytesWritten > 0)

        // Old auto-backup was deleted, new one exists, unrelated user files are untouched
        val namesAfterFirst = driver.currentFileNames()
        assertFalse(namesAfterFirst.contains("goony_auto_backup_20260101_090000.json"))
        assertTrue(namesAfterFirst.contains(success1.fileName))
        assertTrue(namesAfterFirst.contains("my_notes.txt"))
        assertTrue(namesAfterFirst.contains("manual_backup_export.json"))
        assertEquals(3, namesAfterFirst.size)

        // Second backup after data changes removes the first auto-backup and keeps only the latest
        val encodedV2 = encodeSampleVault("Updated Real Scene", "Sofia")
        val res2 = AutoLocalBackupEngine.performAutoLocalBackup(
            context = app,
            force = false,
            encodedOverride = encodedV2,
            realUserItemsOverride = 5,
            driverOverride = driver,
            nowMsProvider = { 1_770_000_060_000L }
        )

        assertTrue(res2 is AutoLocalBackupResult.Success)
        val success2 = res2 as AutoLocalBackupResult.Success
        assertEquals(1, success2.deletedPreviousCount)
        val namesAfterSecond = driver.currentFileNames()
        assertFalse(namesAfterSecond.contains(success1.fileName))
        assertTrue(namesAfterSecond.contains(success2.fileName))
        assertTrue(namesAfterSecond.contains("my_notes.txt"))
        assertTrue(namesAfterSecond.contains("manual_backup_export.json"))
        assertEquals(3, namesAfterSecond.size)
    }

    @Test
    fun midWriteFailure_andZeroByteVerification_neverDeletePreviousAutoBackup() = runBlocking {
        val driver = FakeFolderDriver(failOnWrite = true)
        val existingName = "goony_auto_backup_20260201_120000.json"
        driver.seedFile(existingName, encodeSampleVault("Safe Previous Vault").payload)

        // 1. Mid-write I/O exception
        val failRes = AutoLocalBackupEngine.performAutoLocalBackup(
            context = app,
            force = true,
            encodedOverride = encodeSampleVault("New Vault"),
            realUserItemsOverride = 4,
            driverOverride = driver,
            nowMsProvider = { 1_770_100_000_000L }
        )
        assertTrue(failRes is AutoLocalBackupResult.Failure)
        assertTrue(driver.currentFileNames().contains(existingName))
        assertEquals(0, driver.deleteCount)

        // 2. Zero-byte verification failure deletes broken new file only, preserving existing backup
        driver.failOnWrite = false
        driver.simulateZeroByteVerification = true
        val zeroRes = AutoLocalBackupEngine.performAutoLocalBackup(
            context = app,
            force = true,
            encodedOverride = encodeSampleVault("Another New Vault"),
            realUserItemsOverride = 4,
            driverOverride = driver,
            nowMsProvider = { 1_770_200_000_000L }
        )
        assertTrue(zeroRes is AutoLocalBackupResult.Failure)
        assertEquals(setOf(existingName), driver.currentFileNames())
    }

    @Test
    fun hashDeduplication_skipsDiskWriteWhenVaultIsUnchanged() = runBlocking {
        val driver = FakeFolderDriver()
        val encoded = encodeSampleVault("Static Vault")

        val first = AutoLocalBackupEngine.performAutoLocalBackup(
            context = app,
            force = false,
            encodedOverride = encoded,
            realUserItemsOverride = 4,
            driverOverride = driver,
            nowMsProvider = { 1_770_000_000_000L }
        )
        assertTrue(first is AutoLocalBackupResult.Success)
        assertEquals(1, driver.createCount)

        val second = AutoLocalBackupEngine.performAutoLocalBackup(
            context = app,
            force = false,
            encodedOverride = encoded,
            realUserItemsOverride = 4,
            driverOverride = driver,
            nowMsProvider = { 1_770_000_050_000L }
        )
        assertTrue(second is AutoLocalBackupResult.SkippedUnchanged)
        assertEquals(1, driver.createCount)
        assertEquals(0, driver.deleteCount)
    }

    @Test
    fun antiEmptyGuard_blocksOverwritingExistingBackupWhenVaultHasZeroRealItems() = runBlocking {
        val driver = FakeFolderDriver()
        val existingName = "goony_auto_backup_20260301_100000.json"
        driver.seedFile(existingName, encodeSampleVault("Valuable Data").payload)

        val emptyEncoded = CloudBackupCodec.encode(
            links = emptyList(),
            actors = emptyList(),
            studios = emptyList(),
            bookmarkedIds = emptySet(),
            savedCatalogScenes = emptyList(),
            savedChaturbateModels = emptyList(),
            compress = true
        )

        val blocked = AutoLocalBackupEngine.performAutoLocalBackup(
            context = app,
            force = false,
            encodedOverride = emptyEncoded,
            realUserItemsOverride = 0,
            driverOverride = driver
        )

        assertTrue(blocked is AutoLocalBackupResult.BlockedEmptyVault)
        assertEquals(existingName, (blocked as AutoLocalBackupResult.BlockedEmptyVault).existingBackupFileName)
        assertEquals(0, driver.createCount)
        assertEquals(setOf(existingName), driver.currentFileNames())
    }

    @Test
    fun quickRestore_detectsNewestAutoBackupEvenAfterFreshInstallPrefsClear() = runBlocking {
        val driver = FakeFolderDriver()
        val olderEncoded = encodeSampleVault("Older Scene")
        val newestEncoded = encodeSampleVault("Newest Scene", "Luna")

        driver.seedFile("goony_auto_backup_20260110_080000.json", olderEncoded.payload, 1_768_032_000_000L)
        driver.seedFile("goony_auto_backup_20260415_213000.json", newestEncoded.payload, 1_776_288_600_000L)
        driver.seedFile("other_file.json", "{\"ignore\":true}", 1_790_000_000_000L)

        // Simulate fresh reinstall: clear prefs, then reconnect folder
        AutoLocalBackupEngine.clearAllPrefs(app)
        AutoLocalBackupEngine.persistFolderSelection(app, testTreeUri, takeSystemPermission = false)

        val uiState = AutoLocalBackupEngine.loadUiState(app, driverOverride = driver)
        assertNotNull(uiState.latestDetectedFile)
        assertEquals("goony_auto_backup_20260415_213000.json", uiState.latestDetectedFile?.displayName)

        val readRes = AutoLocalBackupEngine.readLatestAutoBackupPayload(app, driverOverride = driver)
        assertTrue(readRes.isSuccess)
        val (fileMeta, payload) = readRes.getOrThrow()
        assertEquals("goony_auto_backup_20260415_213000.json", fileMeta.displayName)

        val decoded = CloudBackupCodec.decode(payload).getOrThrow()
        assertEquals(1, decoded.links.size)
        assertEquals("Newest Scene", decoded.links.first().title)
        assertEquals("Luna", decoded.actors.first().name)
    }

    @Test
    fun dailyWorker_schedulesWithBatteryNotLowConstraintAndCancelsCleanly() {
        val wm = WorkManager.getInstance(app)

        AutoLocalBackupEngine.setEnabled(app, true)
        val scheduledInfos = wm.getWorkInfosForUniqueWork(AutoLocalBackupEngine.DAILY_WORK_NAME).get()
        assertEquals(1, scheduledInfos.size)
        val info = scheduledInfos.first()
        assertTrue(info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.RUNNING)
        assertTrue(info.constraints.requiresBatteryNotLow())

        AutoLocalBackupEngine.setEnabled(app, false)
        val cancelledInfos = wm.getWorkInfosForUniqueWork(AutoLocalBackupEngine.DAILY_WORK_NAME).get()
        assertTrue(cancelledInfos.all { it.state == WorkInfo.State.CANCELLED })
    }
}
