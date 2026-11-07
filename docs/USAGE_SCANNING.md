# Scanning Mechanisms in Unscroll

This document describes how `UsageMonitorService` reads usage data to enforce limits while keeping battery use low. All event reads go through `UsageEventSource`: on Android 15+ the system filters events by type (and package) before handing them over, so the app never receives the thousands of unrelated events a day produces. Older versions return every event of the window and the app filters them itself, which is why large windows are avoided (sections 2 and 4).

## 1. Foreground Detection (Incremental)
*   **Target:** `UsageMonitor.resolveForegroundApp`
*   **Window:** Only the events since the previous scan, re-reading a 2-second overlap (`SCAN_OVERLAP_MS`). A loop that stalled (a long GC, a slow database call) still reads everything since its previous scan, bounded by the 24-hour deep window, so no app switch is skipped.
*   **Frequency:** Every 2 seconds on a non-limited app, every second on a limited app with time left, every 500ms when a limited app is within 10 seconds of its limit or being blocked. While the block screen (our own app) is in front the loop runs at the 2-second rate: the block is already shown.
*   **Purpose:** Detect app switches with a tiny query each tick. `ForegroundActivityTracker` keeps the state between scans.
*   **Same-class instances:** usage events carry no instance id, so an app that opens a second instance of the same activity class logs `PAUSED(1), RESUMED(2), STOPPED(1)`. A `STOPPED` never ends an activity by itself (the instance's own `PAUSED` already did), in the tracker, in `UsageEventAccumulator` and in `RewardLedger`.
*   **Split screen:** when several activities are resumed at once, an app that is limited (or part of the reward rule) wins over a newer unlimited one.

## 2. Rebuilds
*   **After the screen turns on:** Only the events since the screen turned off are read. While the lock screen (`KeyguardManager.isKeyguardLocked`) is still showing, nothing can be in front and unlocking logs a fresh `ACTIVITY_RESUMED`, so scanning simply continues incrementally. Only if the screen is on and unlocked and still no app is found does one deep rebuild follow.
*   **Deep rebuild (24-hour lookback, `USAGE_LOOKBACK_MS`):** Once when the service starts, after a wall-clock change, after permissions return, when monitoring resumes from idle, and as the fallback above. It finds an app that was opened long ago and is still in front.
*   **Power cycles:** `DEVICE_SHUTDOWN` / `DEVICE_STARTUP` end every session, so an app that never logged a pause before the phone turned off is not treated as still open. These events exist from Android 10; on Android 8 and 9 (minSdk 26) an app that was open when the battery died can be treated as still open after the restart until it is opened once. That known limitation is not handled.

## 3. Real-time Session Tracking (Internal "Stopwatch")
*   **Mechanism:** Usage = value synced from the system + `elapsedRealtime` since that sync.
*   **Purpose:** Instant blocking decisions without querying the system every tick. `MonitorTiming.quotaDelayMs` schedules the next quota check from the remaining time.

## 4. Usage Synchronization (Full Sync)
*   **Target:** `TimePeriodUtils.getBulkUsageStats` + `calculateCarryOverFromUsageMap`
*   **Cost:** One scan of the app's events yields today's total, the usage of every period and the carry-over. The window starts at the earliest period of the running cycle minus 24 hours (`USAGE_LOOKBACK_MS`), so it covers 24 to 48 hours (more before 06:00, below); it is filtered by the system only on Android 15+. Before 06:00 in session mode the cycle began yesterday, so the earliest period starts a day earlier and the window can reach back up to about 48 hours. Events of the system package count only when they are power-cycle events: share sheets and "open with" dialogs are not time spent in the app.
*   **Session cycle before 06:00:** the NIGHT period began at 22:00 yesterday, so the periods before it (morning, afternoon, evening) are taken from yesterday as well, and the night's carry-over does not change at midnight.
*   **Skipped when the answer cannot change:** inside a restricted session the app is blocked whatever was used, and a daily or period quota that was already found used up stays used up for that day and period (usage cannot go down), so returning to a blocked app does not scan again.
*   **Frequency:** When a limited app comes to the front, when the period or day changes, when the limit is edited, and every 5 minutes as a safety net (`USAGE_SYNC_INTERVAL_MS`). Between syncs the stopwatch in section 3 is exact while the app stays in front.
*   **Enabled days:** the night period and restricted sessions that wrap midnight belong to the day they began on (`AppLimit.isRestrictedAt`).

## 5. Earned Time (Reward Ledger)
*   **Target:** `RewardRepository.settle`
*   **Frequency:** Every second while a reward app (one that spends the balance) is in front, every 30 seconds otherwise. A focus app that only earns needs no fast settle: its time is computed from the usage events and credited by the next settle. The loop itself ticks at the normal 2-second rate there.
*   **Disk:** The state is written at most every 15 seconds (`PERSIST_INTERVAL_MS`), at once when a rule is saved or the balance has just run out. A state in which only the cursor moved (nothing earned or spent, same foreground app) is refreshed only every 2 minutes (`IDLE_PERSIST_INTERVAL_MS`, 2 minutes). Each settle re-reads the events since the last persisted cursor, so this also bounds the size of that query. This is safe because the persisted cursor, balance and foreground app are one consistent older state and the events since then are replayed from it with exactly the same result (`RewardPersistenceTest`). `apply()` keeps each write off the calling thread.

## 6. Sleeping Instead of Polling
*   **Nothing to enforce / screen off:** The loop suspends until a limit or the reward rule is switched on, or until the screen turns on (`isScreenOnFlow`); no queries and no periodic wake-ups. Both come before the permission check, so a missing permission cannot keep waking the loop while the screen is off.
*   **Permissions:** Re-checked every 30 seconds while granted, every 5 seconds while missing (only while the screen is on and something is to be enforced).
*   **Auto-resume:** Sleeps until the deadline, re-checking the wall clock at most once a minute. `delay()` stops in deep sleep, so a pause that expired meanwhile is resumed right when the screen turns on (a separate collector of the screen state does this even while the loop is parked because nothing is enforced).
*   **Failures:** a failed database call in the background (a full disk, a locked database) is logged and retried after 5 seconds; the service scope has an exception handler, and so does every screen's ViewModel (`launchGuarded`), because a crash in a screen would also stop the monitor, which shares the process. If Android refuses to let a restarted service enter the foreground, the service posts a dismissible notice ("Limits are paused — tap to resume") and stops instead of crashing; opening the app restarts it.
*   **Block screen refused:** if the same limited app is still in front after 6 block attempts (a vendor setting forbids pop-ups from the background), the retry slows from 0.5 s to 3 s, after 40 attempts to 15 s, and after 20 attempts one dismissible notice points to the app settings.
*   **Screensaver:** `ACTION_DREAMING_STARTED` is treated like screen off, because the device stays "interactive" while a dream runs.

UI usage summaries re-read their data every five seconds, and only while a screen is actually observing them; a state that did not change is not emitted, so nothing is redrawn (the limit configuration screen shows a live countdown to the end of the period, so it redraws every five seconds while open). They reuse one usage scan for up to ten minutes (`BulkUsageCache`): while one of our own screens is in front, another app's usage cannot grow. A fresh scan happens whenever the screen is shown again, for another app, or in a new period. The dashboard keeps its row order when you return within 10 minutes instead of ranking every app again, and stops refreshing while another screen covers it. Decoded app icons are released when no screen is visible (`onTrimMemory`).

---
**Note:** Shared timing constants live in `LimitConfigConstants.kt`; the monitor's own polling intervals are in `UsageMonitorService`'s companion object.
