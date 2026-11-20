package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.util.AutoLocalBackupEngine

/**
 * Battery-neutral daily background backup check.
 * Scheduled with 24h interval, 4h flex window, and `requiresBatteryNotLow = true`.
 * Exits immediately with 0 I/O when disabled, permission is revoked, or vault hash is unchanged.
 */
class AutoLocalBackupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (!AutoLocalBackupEngine.isEnabled(applicationContext)) {
            return Result.success()
        }
        return try {
            AutoLocalBackupEngine.performAutoLocalBackup(
                context = applicationContext,
                force = false
            )
            Result.success()
        } catch (_: Exception) {
            Result.success()
        }
    }
}
