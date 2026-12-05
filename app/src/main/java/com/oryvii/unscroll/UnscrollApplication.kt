package com.oryvii.unscroll

import android.app.Application
import android.content.ComponentCallbacks2
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.VocabularyReference
import com.oryvii.unscroll.service.MonitorWorker
import com.oryvii.unscroll.ui.components.trimAppIconCache
import com.oryvii.unscroll.ui.learning.PhraseSpeaker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class UnscrollApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // Remove the legacy 15-minute heartbeat. The foreground service is sticky and
        // already restarts after boot, so periodic wake-ups only waste battery.
        MonitorWorker.cancel(this)
        appScope.launch {
            if (LearningSettingsStore(this@UnscrollApplication).isEnabled()) {
                runCatching { PhraseCatalog.load(this@UnscrollApplication) }
                    .onFailure { if (it is CancellationException) throw it }
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Keep only recent icons for app switches. Release all decoded icons when the process goes on the LRU list.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            trimAppIconCache(keepRecent = level < ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
            VocabularyReference.clearCache()
            PhraseSpeaker.clearRecordingCache()
        }
    }
}
