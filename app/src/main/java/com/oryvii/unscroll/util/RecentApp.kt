package com.oryvii.unscroll.util

import androidx.compose.runtime.Immutable

@Immutable
data class RecentApp(
    val packageName: String,
    val appName: String,
    val lastUsedTime: Long,
    val isEnabled: Boolean = false,
    val resumeAt: Long? = null,
    /** Timed pauses left today, or null when the limit does not auto-resume. */
    val pausesLeft: Int? = null
)
