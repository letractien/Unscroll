package com.oryvii.unscroll

import android.app.Application
import android.content.ComponentCallbacks2
import com.oryvii.unscroll.service.MonitorWorker
import com.oryvii.unscroll.ui.components.clearAppIconCache

class UnscrollApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Remove the legacy 15-minute heartbeat. The foreground service is sticky and
        // already restarts after boot, so periodic wake-ups only waste battery.
        MonitorWorker.cancel(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // No screen is visible: release the cached icon bitmaps (they are decoded again when needed).
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) clearAppIconCache()
    }
}
