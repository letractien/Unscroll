package com.oryvii.unscroll.data

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Immutable
data class InstalledApp(
    val packageName: String,
    val label: String
)

class InstalledAppsRepository(context: Context) {
    private val appContext = context.applicationContext

    /** Last loaded list, available synchronously so a screen's first frame is already complete. */
    fun cached(): List<InstalledApp>? = cachedApps

    /**
     * Refreshes the launcher app list only when it is missing or older than [maxAgeMs], so rapid
     * foreground bounces (permission dialogs, notification shade) do not repeat 100+ PackageManager IPCs.
     */
    suspend fun refreshIfStale(maxAgeMs: Long = REFRESH_INTERVAL_MS): List<InstalledApp> {
        val existing = cachedApps
        if (existing != null && SystemClock.elapsedRealtime() - cachedAtElapsed < maxAgeMs) {
            return existing
        }
        return getInstalledApps(forceRefresh = true)
    }

    suspend fun getInstalledApps(forceRefresh: Boolean = false): List<InstalledApp> {
        if (!forceRefresh) {
            cachedApps?.let { return it }
        }
        return loadLock.withLock {
            if (!forceRefresh) {
                cachedApps?.let { return@withLock it }
            }
            withContext(Dispatchers.IO) {
                val pm = appContext.packageManager
                val mainIntent = Intent(Intent.ACTION_MAIN, null)
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER)

                val resolvedInfos = pm.queryIntentActivities(mainIntent, 0)

                val apps = resolvedInfos.map { resolveInfo ->
                    val activityInfo = resolveInfo.activityInfo
                    val packageName = activityInfo.packageName
                    val label = activityInfo.loadLabel(pm).toString()
                    InstalledApp(packageName, label)
                }
                    .filter { it.packageName != appContext.packageName }
                    .distinctBy { it.packageName }
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

                cachedApps = apps
                cachedLabels = apps.associate { it.packageName to it.label }
                cachedAtElapsed = SystemClock.elapsedRealtime()
                apps
            }
        }
    }

    companion object {
        private const val REFRESH_INTERVAL_MS = 15_000L
        private val loadLock = Mutex()

        // Shared by every instance: the list is the same for the whole process.
        @Volatile
        private var cachedApps: List<InstalledApp>? = null

        @Volatile
        private var cachedLabels: Map<String, String> = emptyMap()

        @Volatile
        private var cachedAtElapsed: Long = 0L

        /** Synchronous in-memory lookup so BlockActivity / monitor never need a PackageManager IPC on the hot path. */
        fun cachedLabel(packageName: String): String? = cachedLabels[packageName]
    }
}
