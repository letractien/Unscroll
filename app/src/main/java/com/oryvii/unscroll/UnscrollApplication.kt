package com.oryvii.unscroll

import android.app.Application
import android.content.ComponentCallbacks2
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.VocabularyReference
import com.oryvii.unscroll.service.MonitorWorker
import com.oryvii.unscroll.ui.components.clearAppIconCache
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
        // No screen is visible: release UI-only caches (decoded icons, vocabulary reference, audio index)
        // so the long-lived monitor service process keeps a minimal memory footprint.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            clearAppIconCache()
            VocabularyReference.clearCache()
            PhraseSpeaker.clearRecordingCache()
        }
    }
}
