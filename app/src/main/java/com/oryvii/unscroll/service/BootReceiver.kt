package com.oryvii.unscroll.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.oryvii.unscroll.util.PermissionManager

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            // Only start if we have the necessary permission
            if (PermissionManager.hasUsageStatsPermission(context)) {
                val serviceIntent = Intent(context, UsageMonitorService::class.java)
                try {
                    context.startForegroundService(serviceIntent)
                } catch (e: Exception) {
                    Log.e("BootReceiver", "Failed to restart service on $action", e)
                }
            }
        }
    }
}

