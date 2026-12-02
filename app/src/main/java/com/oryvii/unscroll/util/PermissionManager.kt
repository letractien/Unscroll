package com.oryvii.unscroll.util

import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.net.toUri

object PermissionManager {

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        // MODE_DEFAULT means "use the permission grant" (managed devices, `pm grant`): not the same as denied.
        if (mode == AppOpsManager.MODE_DEFAULT) {
            return context.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun requestUsageStatsPermission(context: Context) {
        openSettings(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    fun hasOverlayPermission(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun requestOverlayPermission(context: Context) {
        openSettings(
            context,
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())
        )
    }

    /** Notifications denied or switched off (any Android version), so the status notification and warnings are hidden. */
    fun notificationsBlocked(context: Context): Boolean =
        !NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** The app's notification settings: works after the runtime prompt was denied twice. */
    fun openNotificationSettings(context: Context) {
        openSettings(
            context,
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }

    /** Device-local UI hint (not backed up: the permission state does not travel with a backup). */
    fun isNotificationRowHidden(context: Context): Boolean =
        context.getSharedPreferences(HINT_PREFS, Context.MODE_PRIVATE).getBoolean(KEY_NOTIFICATION_ROW_HIDDEN, false)

    /** "Hide" lasts only while the denial lasts: once notifications work again the hint is forgotten. */
    fun forgetNotificationRowHidden(context: Context) {
        val prefs = context.getSharedPreferences(HINT_PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_NOTIFICATION_ROW_HIDDEN)) {
            prefs.edit { remove(KEY_NOTIFICATION_ROW_HIDDEN) }
        }
    }

    fun hideNotificationRow(context: Context) {
        context.getSharedPreferences(HINT_PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_NOTIFICATION_ROW_HIDDEN, true) }
    }

    private const val HINT_PREFS = "ui_hints"
    private const val KEY_NOTIFICATION_ROW_HIDDEN = "notification_row_hidden"

    /**
     * Some builds (Android Go, a few OEM skins) have no screen for these special permissions, and
     * startActivity then throws. Fall back to the app's own details page so the tap never crashes.
     */
    private fun openSettings(context: Context, intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(details)
            } catch (_: ActivityNotFoundException) {
                // Nothing on this device can show the setting; there is nothing more to do.
            }
        }
    }

}

