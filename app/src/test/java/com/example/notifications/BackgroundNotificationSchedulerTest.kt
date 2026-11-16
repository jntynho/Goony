package com.example.notifications

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.local.entity.SavedCatalogBaselineEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackgroundNotificationSchedulerTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @Test
    fun ensurePeriodicSyncScheduled_enqueuesConnectedAndBatterySafePeriodicWork() {
        NotificationSyncMetadata.setSmartPowerGuardEnabled(context, true)
        NotificationSyncScheduler.ensurePeriodicSyncScheduled(context, updateExisting = true)

        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(NotificationSyncScheduler.UNIQUE_PERIODIC_WORK_NAME)
            .get()

        assertEquals(1, infos.size)
        val info = infos.first()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertTrue(info.constraints.requiresBatteryNotLow())

        NotificationSyncMetadata.setSmartPowerGuardEnabled(context, false)
        val updatedInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(NotificationSyncScheduler.UNIQUE_PERIODIC_WORK_NAME)
            .get()
        assertFalse(updatedInfos.first().constraints.requiresBatteryNotLow())

        NotificationSyncMetadata.setSmartPowerGuardEnabled(context, true)
    }

    @Test
    fun hasUnseenProbeIds_shortCircuitsWhenAllProbedIdsMatchBaseline() {
        val initializedBaseline = SavedCatalogBaselineEntity(
            sourceKey = "ACTOR:test",
            sourceType = "ACTOR",
            sourceName = "Test",
            knownSceneIds = listOf("scene_10", "scene_9", "scene_8"),
            isBaselineInitialized = true,
            updatedAt = 1L
        )
        assertFalse(NotificationSyncEngine.hasUnseenProbeIds(listOf("scene_10", "scene_9"), initializedBaseline))
        assertFalse(NotificationSyncEngine.hasUnseenProbeIds(emptyList(), initializedBaseline))
        assertTrue(NotificationSyncEngine.hasUnseenProbeIds(listOf("scene_11", "scene_10"), initializedBaseline))
        assertTrue(NotificationSyncEngine.hasUnseenProbeIds(listOf("scene_10"), null))
        assertTrue(
            NotificationSyncEngine.hasUnseenProbeIds(
                listOf("scene_10"),
                initializedBaseline.copy(isBaselineInitialized = false)
            )
        )
    }

    @Test
    fun syncMetadata_tracksPauseReasonAndClearsOnCompletion() {
        NotificationSyncMetadata.recordSyncPaused(context, NotificationSyncWorker.SOURCE_PERIODIC, "Battery Saver active")
        assertEquals("Battery Saver active", NotificationSyncMetadata.state.value.lastPauseReason)
        assertTrue(NotificationSyncMetadata.state.value.lastSuccess)

        NotificationSyncMetadata.recordSyncCompleted(context, NotificationSyncWorker.SOURCE_PERIODIC, 2, true)
        assertEquals("", NotificationSyncMetadata.state.value.lastPauseReason)
        assertEquals(2, NotificationSyncMetadata.state.value.lastNewCount)
    }

    @Test
    fun bootCompletedReceiver_reschedulesPeriodicWorkAfterRebootAndUpdate() {
        val receiver = BootCompletedReceiver()
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(NotificationSyncScheduler.UNIQUE_PERIODIC_WORK_NAME).result.get()

        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        val afterBoot = workManager
            .getWorkInfosForUniqueWork(NotificationSyncScheduler.UNIQUE_PERIODIC_WORK_NAME)
            .get()
        assertTrue(afterBoot.any { it.state == WorkInfo.State.ENQUEUED })

        workManager.cancelUniqueWork(NotificationSyncScheduler.UNIQUE_PERIODIC_WORK_NAME).result.get()
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
        val afterUpdate = workManager
            .getWorkInfosForUniqueWork(NotificationSyncScheduler.UNIQUE_PERIODIC_WORK_NAME)
            .get()
        assertTrue(afterUpdate.any { it.state == WorkInfo.State.ENQUEUED })
    }

    @Test
    fun workerWithNoSavedSources_returnsSuccessAndUpdatesMetadata() = runTest {
        val worker = TestListenableWorkerBuilder<NotificationSyncWorker>(context).build()
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        val syncState = NotificationSyncMetadata.state.value
        assertTrue(syncState.lastSyncAtMs > 0L)
        assertTrue(syncState.lastSuccess)
    }
}
