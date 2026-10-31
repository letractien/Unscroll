# Scanning Mechanisms in Unscroll

This document describes how `UsageMonitorService` reads usage data to enforce limits while keeping battery use low. All event reads go through `UsageEventSource`: on Android 15+ the system filters events by type (and package) before handing them over, so the app never receives the thousands of unrelated events a day produces.

## 1. Foreground Detection (Incremental)
*   **Target:** `UsageMonitor.resolveForegroundApp`
*   **Window:** Only the events since the previous scan, re-reading a 2-second overlap (`SCAN_OVERLAP_MS`, capped at 15 seconds back).
*   **Frequency:** Every 2 seconds on a non-limited app, every second on a limited app with time left, every 500ms near a limit or while blocked.
*   **Purpose:** Detect app switches with a tiny query each tick. `ForegroundActivityTracker` keeps the state between scans.

## 2. Rebuilds
*   **After the screen turns on:** Only the events since the screen turned off are read. Leaving the lock screen always produces a fresh `ACTIVITY_RESUMED`, so nothing older is needed. If nothing is found, one deep rebuild follows.
*   **Deep rebuild (24-hour lookback, `USAGE_LOOKBACK_MS`):** Once when the service starts, after a wall-clock change, after permissions return, and when monitoring resumes from idle. It finds an app that was opened long ago and is still in front.
*   **Power cycles:** `DEVICE_SHUTDOWN` / `DEVICE_STARTUP` end every session, so an app that never logged a pause before the phone turned off is not treated as still open.

## 3. Real-time Session Tracking (Internal "Stopwatch")
*   **Mechanism:** Usage = value synced from the system + `elapsedRealtime` since that sync.
*   **Purpose:** Instant blocking decisions without querying the system every tick. `MonitorTiming.quotaDelayMs` schedules the next quota check from the remaining time.

## 4. Usage Synchronization (Full Sync)
*   **Target:** `TimePeriodUtils.getBulkUsageStats` + `calculateCarryOverFromUsageMap`
*   **Cost:** One filtered scan of the app's events yields today's total, the usage of every period and the carry-over. (This used to be three scans, plus one scan per past hour in hourly mode.)
*   **Frequency:** When a limited app comes to the front, when the period or day changes, when the limit is edited, and every 60 seconds (`USAGE_SYNC_INTERVAL_MS`).

## 5. Earned Time (Reward Ledger)
*   **Target:** `RewardRepository.settle`
*   **Frequency:** Every second while a focus or reward app is in front (the balance only moves then), every 30 seconds otherwise. Writes use `apply()`, so they never block on the disk.

## 6. Sleeping Instead of Polling
*   **Screen off:** The loop suspends until the screen turns on (`isScreenOnFlow`); no queries and no periodic wake-ups.
*   **No limits and no reward rule:** The loop suspends until a limit or the reward rule is switched on.
*   **Permissions:** Re-checked every 30 seconds while granted, every 5 seconds while missing.
*   **Auto-resume:** Sleeps until the deadline, re-checking the wall clock at most once a minute.

UI usage summaries update their countdowns every five seconds, and only while a screen is actually observing them. They reuse one usage scan for up to a minute (`BulkUsageCache`): while one of our own screens is in front, another app's usage cannot grow. A fresh scan happens whenever the screen is shown again, for another app, or in a new period. The dashboard stops refreshing while another screen covers it.

---
**Note:** Shared timing constants live in `LimitConfigConstants.kt`; the monitor's own polling intervals are in `UsageMonitorService`'s companion object.
