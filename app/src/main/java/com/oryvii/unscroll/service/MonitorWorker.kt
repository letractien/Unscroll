package com.oryvii.unscroll.service

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.oryvii.unscroll.util.PermissionManager

class MonitorWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        Log.d("MonitorWorker", "Heartbeat check: Ensuring UsageMonitorService is running")
        
        if (PermissionManager.hasUsageStatsPermission(applicationContext)) {
            val intent = Intent(applicationContext, UsageMonitorService::class.java)
            try {
                applicationContext.startForegroundService(intent)
            } catch (e: Exception) {
                Log.e("MonitorWorker", "Failed to start service during heartbeat", e)
            }
        }
        
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "UnscrollMonitorWorker"

        /** Removes the legacy heartbeat that older versions enqueued. */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
