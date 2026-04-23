package com.kozudigital.tilia.data.health

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Periodic Health Connect sync worker. Runs every 3h when the battery isn't low.
 * Foreground service is only requested during the initial backfill (not here).
 */
@HiltWorker
class HealthSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: HealthSyncRepositoryImpl,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        when (val s = repository.sync()) {
            is HealthSyncRepositoryImpl.SyncState.Success -> Result.success()
            is HealthSyncRepositoryImpl.SyncState.Error -> Result.retry()
            HealthSyncRepositoryImpl.SyncState.PermissionsRequired,
            HealthSyncRepositoryImpl.SyncState.HealthConnectUnavailable -> Result.success()
            else -> Result.success()
        }
    } catch (t: Throwable) {
        Result.retry()
    }

    companion object {
        const val UNIQUE_NAME = "health_sync_periodic"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                .setRequiresBatteryNotLow(true)
                .build()

            val req = PeriodicWorkRequestBuilder<HealthSyncWorker>(3, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }
    }
}
