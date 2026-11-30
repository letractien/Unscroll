# Architecture

This document describes the architecture, processing flow and operational logic of **Unscroll**, an Android app that limits the time spent in chosen apps.

## 1. System Overview

The application is built on the modern **MVVM (Model-View-ViewModel)** architecture, using **Jetpack Compose** for the UI and **Kotlin Coroutines** for asynchronous processing.

The core of the system is a background service (`UsageMonitorService`) that continuously monitors user activity through `UsageStatsManager` and enforces configured limits.

## 2. System Lifecycle & Startup

To ensure continuity, the system is designed to automatically run and maintain activity:

### A. Boot Process
1.  **Trigger**: When the device finishes booting, the system sends the `ACTION_BOOT_COMPLETED` broadcast.
2.  **Receiver**: `BootReceiver` receives this signal.
3.  **Check**: The receiver checks for usage history access permission (`USAGE_STATS`).
4.  **Action**: If permitted, it starts `UsageMonitorService` as a **Foreground Service**.

### B. Service Persistence
*   **Service Type**: `Foreground Service` (with a persistent notification) to avoid being killed by the Android system to free up memory.
*   **Revival Mechanism**: The service returns `START_STICKY` in `onStartCommand`. If killed, the system will attempt to restart the service as soon as resources are available.
*   **Permissions**: Requires `FOREGROUND_SERVICE_SPECIAL_USE` (Android 14+) to comply with new Google policies.

## 3. Data Storage Structure (Room Database)

Configuration data is stored locally using **Room Database**.

*   **Database**: `app_limit_database` (Version 13)
*   **Tables**: `app_limits` (limits) and `phrase_progress` (language learning progress, see [LEARNING_CONTENT.md](LEARNING_CONTENT.md))
*   **Migrations**: every step from version 7 is explicit (`AppDatabase.migrations()`); a gap fails loudly instead of wiping limits. `AppDatabaseSchemaTest` checks the chain and the SQL against the schemas exported in `app/schemas`.

### `AppLimit` Schema
| Field | Type | Meaning |
| :--- | :--- | :--- |
| `packageName` | String (PK) | App ID (e.g., `com.tiktok.katana`) |
| `dailyLimitDuration` | Long | Total allowed time per day (ms) |
| `restrictedSessions` | JSON | List of absolute blocked time windows |
| `enabledDays` | JSON | Days of application (Mon - Sun) |
| `timePeriodLimits` | JSON | Limit configuration for each period (Morning/Afternoon/...) |
| `distributionMode` | Enum | Mode: `SESSIONS`, `HOURLY`, `FULL_DAY` |
| `enabled` | Boolean | Whether the limit is currently enforced |
| `redirectPackageName` | String? | Optional app to open after the configured limit is reached |
| `appName` | String | Label shown in the lists |
| `pauseDay` / `pauseCount` | Long / Int | Local day and number of timed pauses used that day (at most 3) |
| `autoResumeDelayMs` | Long | Delay before a paused limit turns itself back on (0 = never) |
| `resumeAt` | Long? | Timestamp when a paused limit will be re-enabled |
| `lastModified` | Long | Last update timestamp |

### `PhraseProgress` Schema (`phrase_progress`)
| Field | Type | Meaning |
| :--- | :--- | :--- |
| `phraseId` + `language` | String, String (composite PK) | Sentence id and the BCP 47 tag of the language it is studied in |
| `firstSeenAt` / `lastSeenAt` | Long | First and latest time the sentence was shown |
| `seenCount` | Int | Times shown |
| `reviewStage` | Int | Position in the 1-3-7-14-30 day review schedule |
| `nextReviewAt` | Long | When the sentence is due for review |
| `favorite` | Boolean | Saved by the user |

## 4. Core Logic Flow

### A. Configuration Flow
1.  **Input**: Users set limits via the UI (`LimitConfigViewModel`).
2.  **Validation**: The system checks for validity (a blocked session needs start != end and may wrap midnight, sessions must not overlap, quotas stay within 0..360 min, hourly within 60 min).
3.  **Persistence**: Saved to the database via `AppLimitRepository` -> `AppLimitDao`.
4.  **Synchronization**: `UsageMonitorService` listens for changes from the DB via `Flow` and updates the in-memory configuration immediately (Real-time update).
5.  **Optional redirect**: Users can choose a launcher app in the limit configuration. When the limit is reached, the block screen opens that app after its short pause (not during a blocked time window, and a second redirect within 15 seconds goes Home to avoid loops); if no app is selected or it is unavailable, the existing Home-screen behavior is used.

### B. Monitoring Loop
The service uses an adaptive coroutine loop: 500 ms near a limit or while blocked, 1 second on a limited app with time left, 2 seconds on other apps. It reads only new events each tick, and sleeps without polling while the screen is off or nothing is enabled. See [USAGE_SCANNING.md](USAGE_SCANNING.md) for the details.

1.  **App Detection**:
    *   Uses `UsageStatsManager.queryEvents()` to determine the foreground application (Top-most activity).
    *   The Unscroll app itself is ignored; time spent in system packages is not counted as usage.

2.  **Limit Verification** is one pure function, `util/QuotaPolicy.decide` (covered by `QuotaDecisionTest` and `QuotaPolicyTest`). The monitor, the dashboard and the limit screen all call it, so they show exactly what blocks. `QuotaPolicy.dayRules` decides which day's settings apply: the night period before 06:00 and restricted sessions that wrap midnight belong to the day they began on. In order:
    *   **Restricted session in force** -> block (the monitor does this before any usage scan).
    *   **Daily limit** (only if today is enabled; 0 = no daily ceiling): usage today >= limit -> block.
    *   **Period quota** (SESSIONS/HOURLY, enabled period, the period's own day enabled): usage in the period >= quota + carry-over -> block.
    *   A quota found used up is remembered for the day and period, so returning to a blocked app does not scan the usage log again.
    *   Change blocking rules only in `QuotaPolicy`.

3.  **Blocking Mechanism**:
    *   If a violation occurs, the Service calls `startActivity` to open `BlockActivity`.
    *   `BlockActivity` is configured as `singleInstance` to ensure only one blocking screen exists.

## 5. Blocking Mechanism & UI/UX

To ensure users cannot continue using the blocked app:

1.  **Overlay**: `BlockActivity` displays over the entire screen.
2.  **Interaction Blocking**: The Back button is disabled or redirects to the Home screen.
3.  **Auto Close**:
    *   After 30 seconds without any touch or key press (`BlockConstants.AUTO_CLOSE_DELAY_MS`), `BlockActivity` triggers an auto-close flow. Every interaction (`onUserInteraction`) restarts the countdown, and it is paused while a sentence is being read aloud. It is not used while TalkBack (touch exploration) is on: the user leaves with the button.
    *   The system sends an `Intent` with `ACTION_MAIN` & `CATEGORY_HOME` (simulating the Home button).
    *   Result: The user is taken back to the main screen, and the blocked app is hidden in the background.
4.  **Language learning card**: the block screen shows one multiple-choice question about a complete sentence (English and/or Traditional Chinese) in a card that fills the screen (only the Close button is below it); after the answer the card shows the sentence, always fully open: the user can read, listen (play / pause button next to each sentence) and save it, and the answer is recorded as the rating. With *Bonus time from learning* on, a right answer adds a few seconds to the blocked app (`BonusLedgerStore`; `QuotaPolicy.decide(bonusSeconds)`), see [LEARNING_CONTENT.md](LEARNING_CONTENT.md) section 11. The service picks the sentence just before it starts the activity (`BlockViewModel.prepareBeforeLaunch`), so the card is already there in the first frame and nothing flashes; the window background matches the app background for the same reason. The user picks the languages in the *Language learning* screen on the dashboard. The languages, categories and every sentence live in data files (`app/src/main/assets/learning`, specified by the JSON Schemas in `app/learning-schema`); no vocabulary is allowed in Kotlin code and a test enforces it. File formats, content rules, the review algorithm and how to add a sentence, category or language are in [LEARNING_CONTENT.md](LEARNING_CONTENT.md).

## 6. Detailed Calculation Formulas

Time calculation logic is the most complex part, handled in `TimePeriodUtils.kt`.

### A. Usage Calculation
Usage comes from **Event History**, so it stays accurate even if the Service is restarted; between syncs the service extrapolates with a monotonic stopwatch (see [USAGE_SCANNING.md](USAGE_SCANNING.md)).

$$Usage = \sum (Event.MoveToBackground - Event.MoveToForeground)$$

### B. Carry Over Logic
Allows carrying over unused time to the next period.

*   Iterate through periods $P_0$ to $P_{current-1}$ (Past):
    *   If $P_i$ is **Disabled**: Reset `CarryOver` = 0.
    *   If $P_i$ is **Enabled**:
        *   $Limit_{total} = Limit_{base} + CarryOver_{prev}$
        *   $Remaining = Max(0, Limit_{total} - Usage_{i})$
        *   If $P_i$ has **Auto-Skip**: `CarryOver` = 0 (Discard remainder).
        *   If NOT **Auto-Skip**: `CarryOver` = $Remaining$ (Accumulate).

### C. Period Logic (Session vs Hourly)
The system supports 3 modes, deciding how to divide the day:
1.  **SESSIONS**: Divided into 4 fixed periods (Morning, Afternoon, Evening, Night).
2.  **HOURLY**: Divided into 24 periods, each 1 hour.
3.  **FULL_DAY**: No divisions, only total daily limit applied.

## 7. Permissions

The system operates based on core permissions:
1.  `PACKAGE_USAGE_STATS`: To read app usage time.
2.  `SYSTEM_ALERT_WINDOW`: To display the blocking screen over other apps.
3.  `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE` (Android 14+): To maintain a stable background Service.
4.  `RECEIVE_BOOT_COMPLETED`: To auto-start when the device is turned on.
5.  `POST_NOTIFICATIONS` (Android 13+): For the service's status notification and the two warning notifications. Denying it does not stop enforcement; the dashboard shows a hint row instead.

The app does not ask for a battery-optimisation exemption.

## 8. Earned time and auto-resume

The earned-time rule and the automatic re-enabling of a paused limit are described in [EARNED_TIME_AND_AUTO_RESUME.md](EARNED_TIME_AND_AUTO_RESUME.md).
