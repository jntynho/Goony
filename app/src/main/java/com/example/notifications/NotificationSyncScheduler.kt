package com.example.notifications

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

object NotificationSyncScheduler {
    private const val TAG = "NotificationSyncSched"
    const val UNIQUE_PERIODIC_WORK_NAME = "goony_periodic_scene_monitor"
    const val UNIQUE_MANUAL_WORK_NAME = "goony_manual_scene_monitor"
    const val PERIODIC_INTERVAL_MINUTES = 15L

    fun ensurePeriodicSyncScheduled(context: Context, updateExisting: Boolean = false) {
        runCatching {
            NotificationSyncMetadata.initialize(context)
            val usePowerGuard = NotificationSyncMetadata.state.value.smartPowerGuardEnabled
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(usePowerGuard)
                .build()

            val periodicRequest = PeriodicWorkRequestBuilder<NotificationSyncWorker>(
                PERIODIC_INTERVAL_MINUTES,
                TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1L, TimeUnit.MINUTES)
                .setInputData(
                    workDataOf(
                        NotificationSyncWorker.KEY_TRIGGER_SOURCE to NotificationSyncWorker.SOURCE_PERIODIC
                    )
                )
                .addTag(UNIQUE_PERIODIC_WORK_NAME)
                .build()

            val policy = if (updateExisting) {
                ExistingPeriodicWorkPolicy.UPDATE
            } else {
                ExistingPeriodicWorkPolicy.KEEP
            }
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK_NAME,
                policy,
                periodicRequest
            )
        }.onFailure { err ->
            Log.e(TAG, "Failed to enqueue periodic notification sync", err)
        }
    }

    fun triggerImmediateBackgroundCheck(context: Context) {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val oneTimeRequest = OneTimeWorkRequestBuilder<NotificationSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        NotificationSyncWorker.KEY_TRIGGER_SOURCE to NotificationSyncWorker.SOURCE_MANUAL
                    )
                )
                .addTag(UNIQUE_MANUAL_WORK_NAME)
                .build()

            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_MANUAL_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                oneTimeRequest
            )
        }.onFailure { err ->
            Log.e(TAG, "Failed to trigger immediate background notification check", err)
        }
    }

    fun observePeriodicWorkScheduled(context: Context): Flow<Boolean> {
        return WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(UNIQUE_PERIODIC_WORK_NAME)
            .map { infos ->
                infos.any { info ->
                    info.state == WorkInfo.State.ENQUEUED ||
                        info.state == WorkInfo.State.RUNNING ||
                        info.state == WorkInfo.State.BLOCKED
                }
            }
    }
}
