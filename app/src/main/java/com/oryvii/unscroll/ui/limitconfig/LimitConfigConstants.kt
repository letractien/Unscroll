package com.oryvii.unscroll.ui.limitconfig

/**
 * Constants for LimitConfig feature
 * All magic numbers and configuration values are stored here
 */
object LimitConfigConstants {
    // Slider ranges
    const val MIN_DAILY_LIMIT_MINUTES = 0
    const val MAX_DAILY_LIMIT_MINUTES = 360 // 6 hours
    
    const val MIN_PERIOD_LIMIT_MINUTES = 0

    // Time validation
    const val MIN_HOUR = 0
    const val MAX_HOUR = 23
    const val MIN_MINUTE = 0
    const val MAX_MINUTE = 59
    const val MAX_TIME_INPUT_LENGTH = 2
    
    // Default values
    const val DEFAULT_DAILY_LIMIT_MINUTES = 30
    const val DEFAULT_DAILY_LIMIT_MS = DEFAULT_DAILY_LIMIT_MINUTES * 60 * 1000L
    /** Timed pauses (limits with auto-resume) allowed per app per local day. */
    const val MAX_PAUSES_PER_DAY = 3
    const val DEFAULT_PERIOD_LIMIT_MINUTES = 0
    const val DAILY_LIMIT_STEP_MINUTES = 5
    
    // Preset time values (in minutes)
    const val PRESET_30_MINUTES = 30
    const val PRESET_1_HOUR = 60
    const val PRESET_2_HOURS = 120
    const val PRESET_3_HOURS = 180
    
    // Time conversion constants
    const val SECONDS_PER_MINUTE = 60
    const val SECONDS_PER_HOUR = 3600
    const val SECONDS_PER_DAY = 86400
    const val MINUTES_PER_HOUR = 60
    
    // Time period ranges (in minutes from midnight)
    const val MORNING_START = 360    // 6:00 AM
    const val MORNING_END = 720      // 12:00 PM (noon)
    const val AFTERNOON_START = 720  // 12:00 PM (noon) - starts exactly when morning ends
    const val AFTERNOON_END = 1080   // 6:00 PM
    const val EVENING_START = 1080   // 6:00 PM - starts exactly when afternoon ends
    const val EVENING_END = 1320     // 10:00 PM
    const val NIGHT_START = 1320     // 10:00 PM - starts exactly when evening ends
    const val NIGHT_END = 360        // 6:00 AM (next day) - ends exactly when morning starts
    
    // Week days (Calendar.DAY_OF_WEEK: 1=Sunday .. 7=Saturday). Display order: Mon=2..Sun=1.
    val WEEK_DAY_ORDER = listOf(2, 3, 4, 5, 6, 7, 1) // Mon..Sat, Sun

    // UI Constants
    const val ALPHA_DISABLED = 0.7f
    const val ALPHA_MEDIUM = 0.5f
    const val ALPHA_LIGHT = 0.3f
    const val ALPHA_VERY_LIGHT = 0.8f
    const val ALPHA_VERY_LOW = 0.1f
    
    // UI Dimensions (in dp)
    const val DAY_TOGGLE_SIZE = 40
    const val SLIDER_LABEL_WIDTH = 70
    const val SLIDER_VALUE_WIDTH = 30
    const val HOURLY_CARD_ICON_SIZE = 24
    const val HOURLY_CARD_ICON_SIZE_SMALL = 16
    const val SWITCH_SCALE_HOURLY = 0.7f
    
    // Border widths (in dp)
    const val BORDER_WIDTH_NORMAL = 1
    const val BORDER_WIDTH_SELECTED = 2
    const val CARD_ELEVATION_NONE = 0
    
    // Corner radius (in dp or percent)
    const val CORNER_RADIUS_PILL = 50 // For fully rounded pill-shaped buttons
    
    // Realtime update interval (in milliseconds)
    const val REALTIME_UPDATE_INTERVAL_MS = 5000L
    
    // Usage Monitor Service Constants
    const val NOTIFICATION_CHANNEL_ID = "UsageMonitorChannel"
    const val USAGE_CHECK_DELAY_MS = 500L
    const val USAGE_CHECK_DELAY_NORMAL_APP_MS = 2000L
    const val USAGE_CHECK_DELAY_SCREEN_OFF_MS = 60000L // 60 sec (Screen OFF - Sleep)
    const val USAGE_CHECK_DELAY_SAFE_APP_MS = 2000L
    // A safety net only: every entry into a limited app and every day, period or limit change re-reads
    // usage at once, and the stopwatch in between is exact while the app stays in front. Each re-read
    // parcels 24-48 hours of events, so doing it every minute cost far more than it protected.
    const val USAGE_SYNC_INTERVAL_MS = 300000L
    const val NO_LIMITS_IDLE_TIMEOUT_MS = 60000L
    const val THRESHOLD_HIGH_ALERT_SECONDS = 10
    
    // Block Reasons
    const val REASON_DAILY_LIMIT_REACHED = "Daily limit reached"
    const val REASON_PERIOD_LIMIT_REACHED = "Period limit reached"
    const val REASON_RESTRICTED_SESSION = "Restricted session"
    const val USAGE_LOOKBACK_MS = 86400000L // 24 hours lookback to handle cross-day sessions
    
    // Security and Validation Constants
    const val MIN_DAY_OF_WEEK = 1 // Sunday
    const val MAX_DAY_OF_WEEK = 7 // Saturday
    const val MIN_MINUTES_FROM_MIDNIGHT = 0
    const val MAX_MINUTES_FROM_MIDNIGHT = 1439 // 23:59
    const val MIN_USAGE_VALUE = 0L
    const val MAX_REASONABLE_DAILY_USAGE_MS = 86400000L // 24 hours in milliseconds
    
    // UI Dimensions (Dashboard)
    const val PADDING_LARGE = 32
    const val PADDING_MEDIUM = 20
    const val PADDING_NORMAL = 16
    const val PADDING_SMALL = 8
    const val PADDING_VERY_SMALL = 4
    
    const val ICON_SIZE_LARGE = 48
    const val ICON_SIZE_MEDIUM = 24
    const val ICON_SIZE_SELECTOR = 40
    
    const val RADIUS_CARD = 20
    const val RADIUS_APP_ITEM = 12
    const val RADIUS_ICON = 10
    const val RADIUS_CHIP = 16
    
    const val SELECTOR_COLUMN_WIDTH = 64
    const val CHIP_WIDTH_RECENT = 140
    const val FAB_ELEVATION = 8
    const val PADDING_RADIUS_LARGE = 12
    const val PADDING_EXTRA_LARGE = 32
    
    const val EMPTY_STATE_ICON_SIZE = 48
    const val EMPTY_STATE_BOX_SIZE = 120
    
    const val SELECTOR_ICON_SIZE_INNER = 40
    const val SELECTOR_INDICATOR_SIZE = 4
    
    const val ALPHA_SELECTOR_SELECTED = 0.2f
    const val ALPHA_SUBTLE = 0.6f
    const val ALPHA_VERY_SUBTLE = 0.5f
    
    // Additional UI Spacing & Sizes
    const val PADDING_BOTTOM_SPACER = 80
    const val PADDING_TINY = 4
    const val PADDING_DEFAULT = 16
    const val PADDING_WIDER = 20
    const val PADDING_EMPTY_CHART = 32
    
    const val RADIUS_LARGE_CARD = 24
    const val RADIUS_MEDIUM = 12
    
    const val SCALE_SWITCH = 0.9f
    const val SCALE_PRESSED = 0.95f
    
    const val ANIM_DURATION_TWEEN = 300
    const val MS_PER_SECOND = 1000L
    
    // Logic Configuration
    const val MAX_RECENT_APPS = 10
    const val FLOW_STOP_TIMEOUT_MS = 5000L
    const val LETTER_SPACING_TITLE = 2
    
    // Default Block Schedule Times
    const val DEFAULT_BLOCK_START_HOUR = "09"
    const val DEFAULT_BLOCK_START_MINUTE = "00"
    const val DEFAULT_BLOCK_END_HOUR = "12"
    const val DEFAULT_BLOCK_END_MINUTE = "00"
    
    const val FULL_DAY_PERIOD = "Full Day"
    
    // Log Tags
    const val TAG_USAGE_MONITOR = "UsageMonitorService"
    const val TAG_LIMIT_CONFIG = "LimitConfigViewModel"
    const val TAG_DASHBOARD = "DashboardViewModel"
    
    // Intent Extras
    const val EXTRA_APP_NAME = "APP_NAME"
    const val EXTRA_PACKAGE_NAME = "PACKAGE_NAME"
    const val EXTRA_REDIRECT_PACKAGE_NAME = "REDIRECT_PACKAGE_NAME"
    const val EXTRA_REWARD_BLOCKED = "REWARD_BLOCKED"
    const val EXTRA_BLOCK_REASON = "BLOCK_REASON"
    
    // Monitoring Messages (English)
    const val MSG_ERROR_MONITORING = "Error in monitoring loop"
    const val MSG_ERROR_FOREGROUND_APP = "Error getting foreground app"
    const val MSG_ERROR_USAGE_TIME = "Error getting usage time"
    const val MSG_INVALID_APP_LIMIT = "Attempted to save invalid AppLimit"
    const val MSG_SYNCING_STATS = "Syncing stats for: %1\$s (Changed: %2\$b, Period: %3\$b, Sync: %4\$b)"
    const val MSG_LOST_TRACK = "Lost track of app: %s"
    const val MSG_SWITCHED_NON_LIMITED = "Switched to non-limited app: %s"
    // The app name (%1$s) is deliberately not printed: release logs end up in bug reports.
    const val MSG_BLOCKING_APP = "BLOCKING: %2\$s (Usage: %3\$d s, Limit: %4\$d + %5\$d s)"
    const val MSG_FAILED_AUTO_START = "Failed to auto-start service"
}
