package com.garmin.pixeldashboard.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.garmin.pixeldashboard.data.DashboardRepository
import java.util.concurrent.TimeUnit

class DashboardSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val forceLive = inputData.getBoolean(KEY_FORCE_LIVE, false)
        val syncResult = DashboardRepository.syncAndRefreshWidgets(applicationContext, forceLive)
        return if (syncResult.isSuccess) Result.success() else Result.retry()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "garmin_dashboard_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "garmin_dashboard_immediate_sync"
        const val KEY_FORCE_LIVE = "force_live"

        fun schedulePeriodic(context: Context, intervalMinutes: Int = 30) {
            val safeMinutes = intervalMinutes.coerceIn(15, 180).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<DashboardSyncWorker>(
                safeMinutes, TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun enqueueImmediate(context: Context, forceLive: Boolean = true) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<DashboardSyncWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_FORCE_LIVE to forceLive))
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
