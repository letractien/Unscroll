package com.oryvii.unscroll

import android.app.Application
import com.oryvii.unscroll.service.MonitorWorker

class UnscrollApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Remove the legacy 15-minute heartbeat. The foreground service is sticky and
        // already restarts after boot, so periodic wake-ups only waste battery.
        MonitorWorker.cancel(this)
    }
}
