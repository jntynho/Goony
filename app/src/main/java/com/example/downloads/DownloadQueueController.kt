package com.example.downloads

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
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
 * Coordinates the direct [SequentialDownloadService] Foreground Service (primary runner)
 * with a clean WorkManager fallback if Android 12+ blocks starting a foreground service
 * from a restricted background state.
 */
object DownloadQueueController {

    private const val TAG = "DownloadQueueCtrl"
    const val UNIQUE_WORK_NAME = "goony_sequential_scene_downloads"

    fun startDownloadService(context: Context) {
        val appContext = context.applicationContext
        DownloadNotificationHelper.ensureChannelCreated(appContext)
        val serviceIntent = Intent(appContext, SequentialDownloadService::class.java).apply {
            action = SequentialDownloadService.ACTION_START_OR_KICK
        }
        try {
            ContextCompat.startForegroundService(appContext, serviceIntent)
        } catch (t: Throwable) {
            // Android 12+ ForegroundServiceStartNotAllowedException when launched from background
            Log.w(TAG, "Direct ForegroundService start blocked (${t.javaClass.simpleName}), falling back to WorkManager", t)
            enqueueWorkManagerFallback(appContext)
        }
    }

    /**
     * Primary entry point used across ViewModel actions (enqueue, resume, retry, reorder).
     */
    fun enqueueWorkerIfNeeded(context: Context) {
        startDownloadService(context)
    }

    private fun enqueueWorkManagerFallback(appContext: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SequentialDownloadWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag(UNIQUE_WORK_NAME)
            .build()

        // Use REPLACE (never APPEND_OR_REPLACE) so a previously stalled/backoff worker never blocks new downloads
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun recoverInterruptedDownloadsOnLaunch(context: Context) {
        val appContext = context.applicationContext
        com.example.GoonyApplication.appScope.launch {
            runCatching {
                DownloadNotificationHelper.ensureChannelCreated(appContext)
                val dao = AppDatabase.getInstance(appContext).downloadDao()
                val recovered = dao.recoverInterruptedDownloads()
                val nextQueued = dao.getNextQueuedOnce()
                if (recovered > 0 || nextQueued != null) {
                    startDownloadService(appContext)
                }
            }
        }
    }
}
