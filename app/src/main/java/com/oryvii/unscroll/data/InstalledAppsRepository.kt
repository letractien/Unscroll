package com.oryvii.unscroll.data

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledApp(
    val packageName: String,
    val label: String
)

class InstalledAppsRepository(private val context: Context) {
    /** Last loaded list, available synchronously so a screen's first frame is already complete. */
    fun cached(): List<InstalledApp>? = cachedApps

    suspend fun getInstalledApps(forceRefresh: Boolean = false): List<InstalledApp> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedApps?.let { return@withContext it }
        }

        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null)
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER)

        val resolvedInfos = pm.queryIntentActivities(mainIntent, 0)
        
        val apps = resolvedInfos.map { resolveInfo ->
            val activityInfo = resolveInfo.activityInfo
            val packageName = activityInfo.packageName
            val label = activityInfo.loadLabel(pm).toString()
            InstalledApp(packageName, label)
        }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
        
        cachedApps = apps
        apps
    }

    private companion object {
        // Shared by every instance: the list is the same for the whole process.
        @Volatile
        var cachedApps: List<InstalledApp>? = null
    }
}
