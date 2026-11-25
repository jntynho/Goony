package com.example.downloads

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Coordinates the single unique WorkManager chain responsible for sequential downloads.
 * Guarantees at most one active download worker runs at any moment across the entire app lifecycle.
 */
object DownloadQueueController {

    const val UNIQUE_WORK_NAME = "goony_sequential_scene_downloads"

    fun enqueueWorkerIfNeeded(context: Context) {
        val appContext = context.applicationContext
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SequentialDownloadWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag(UNIQUE_WORK_NAME)
            .build()

        // ExistingWorkPolicy.APPEND_OR_REPLACE guarantees strict 1-at-a-time execution
        // while eliminating the edge-case race where an item is enqueued right as the active worker exits.
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    fun recoverInterruptedDownloadsOnLaunch(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                DownloadNotificationHelper.ensureChannelCreated(appContext)
                val dao = AppDatabase.getInstance(appContext).downloadDao()
                val recovered = dao.recoverInterruptedDownloads()
                val nextQueued = dao.getNextQueuedOnce()
                if (recovered > 0 || nextQueued != null) {
                    enqueueWorkerIfNeeded(appContext)
                }
            }
        }
    }
}
