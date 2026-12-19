package com.example.cloud

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.FunColApplication
import java.util.concurrent.TimeUnit

/**
 * Reliable WorkManager background worker for FunCol commercial cloud sync.
 * - Requires NetworkType.CONNECTED so it runs only when connectivity returns.
 * - Uses exponential backoff on transient server downtime.
 * - Automatically survives app restarts and device reboots via WorkManager persistence.
 */
class FunColCloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FunColApplication ?: return Result.success()
        return when (app.container.cloudSyncEngine.syncAllPendingCloudEvents()) {
            is CloudSyncRunResult.Success,
            is CloudSyncRunResult.SkippedDemoOrSignedOut -> Result.success()
            is CloudSyncRunResult.RetryableError -> Result.retry()
        }
    }
}

object CloudSyncScheduler {
    const val IMMEDIATE_WORK_NAME = "funcol_cloud_sync_immediate"
    const val PERIODIC_WORK_NAME = "funcol_cloud_sync_periodic"

    private val connectedConstraints: Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun enqueueImmediateSync(context: Context) {
        val request = OneTimeWorkRequestBuilder<FunColCloudSyncWorker>()
            .setConstraints(connectedConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    fun ensurePeriodicSync(context: Context) {
        val request = PeriodicWorkRequestBuilder<FunColCloudSyncWorker>(
            15, TimeUnit.MINUTES
        )
            .setConstraints(connectedConstraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
