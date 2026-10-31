# Unscroll System Technical Documentation

This document describes in detail the architecture, processing flow, and operational logic of the **Unscroll** application - an Android app usage management solution.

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

*   **Database**: `app_limit_database` (Version 9)
*   **Main Table**: `app_limits`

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
| `autoResumeDelayMs` | Long | Delay before a paused limit turns itself back on (0 = never) |
| `resumeAt` | Long? | Timestamp when a paused limit will be re-enabled |
| `lastModified` | Long | Last update timestamp |

## 4. Core Logic Flow

### A. Configuration Flow
1.  **Input**: Users set limits via the UI (`LimitConfigViewModel`).
2.  **Validation**: The system checks for validity (e.g., start time < end time).
3.  **Persistence**: Saved to the database via `AppLimitRepository` -> `AppLimitDao`.
4.  **Synchronization**: `UsageMonitorService` listens for changes from the DB via `Flow` and updates the in-memory configuration immediately (Real-time update).
5.  **Optional redirect**: Users can choose a launcher app in the limit configuration. When the limit is reached, the block screen opens that app after its short pause; if no app is selected or it is unavailable, the existing Home-screen behavior is used.

### B. Monitoring Loop
The service uses an adaptive coroutine loop: 500 ms near a limit or while blocked, 1 second on a limited app with time left, 2 seconds on other apps. It reads only new events each tick, and sleeps without polling while the screen is off or nothing is enabled. See `SCAN.md` for the details.

1.  **App Detection**:
    *   Uses `UsageStatsManager.queryEvents()` to determine the foreground application (Top-most activity).
    *   The system filters out system apps and the Unscroll app itself.

2.  **Limit Verification**:
    If the open app is in the monitoring list (`limitsMap`), sequential checks are performed:
    *   **Step 1 - Application Days**: Checks `enabledDays`. If it's not the current day -> Skip.
    *   **Step 2 - Blocked Windows**: Checks `restrictedSessions`. If the current time is within a blocked window -> **BLOCK IMMEDIATELY**.
    *   **Step 3 - Daily Limit**: Compares total usage today with `dailyLimitDuration`. If exceeded -> **BLOCK**.
    *   **Step 4 - Period Limit (Session Limit)**:
        *   Determines the current period (Morning/Afternoon... or Hour 0-1...).
        *   Calculates the `Effective Limit` (Base limit + Accumulated carry-over).
        *   Compares usage *in this period* with the `Effective Limit`. If exceeded -> **BLOCK**.

3.  **Blocking Mechanism**:
    *   If a violation occurs, the Service calls `startActivity` to open `BlockActivity`.
    *   `BlockActivity` is configured as `singleInstance` to ensure only one blocking screen exists.

## 5. Blocking Mechanism & UI/UX

To ensure users cannot continue using the blocked app:

1.  **Overlay**: `BlockActivity` displays over the entire screen.
2.  **Interaction Blocking**: The Back button is disabled or redirects to the Home screen.
3.  **Auto Close**:
    *   After a short period (defined in `BlockConstants`), `BlockActivity` triggers an auto-close flow.
    *   The system sends an `Intent` with `ACTION_MAIN` & `CATEGORY_HOME` (simulating the Home button).
    *   Result: The user is taken back to the main screen, and the blocked app is hidden in the background.

## 6. Detailed Calculation Formulas

Time calculation logic is the most complex part, handled in `TimePeriodUtils.kt`.

### A. Usage Calculation
The system does NOT use a stopwatch but uses **Event History** to ensure accuracy even if the Service is restarted.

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
3.  `FOREGROUND_SERVICE`: To maintain a stable background Service.
4.  `RECEIVE_BOOT_COMPLETED`: To auto-start when the device is turned on.


### Kiếm thời gian sử dụng

Từ Dashboard, mở **Kiếm thời gian sử dụng**, chọn một ứng dụng tạo thời gian,
nhập tỷ lệ 1–100%, chọn các ứng dụng dùng chung số dư, bật chế độ và nhấn **Lưu**.
Ví dụ: học 25 phút với tỷ lệ 20% nhận 5 phút để dùng chung Facebook và các app đã chọn.
Hết số dư, các app trong nhóm bị chặn; màn hình chặn cho phép mở app tạo thời gian.

- Chỉ thời gian sử dụng ở foreground sau khi bật chế độ được tính; không cộng khi tắt màn hình.
- Số dư được lưu, không reset theo ngày. Đổi tỷ lệ chỉ áp dụng cho thời gian kiếm thêm.
- Các app trong nhóm dùng số dư thay cho lịch day/session/hour; app tạo thời gian được miễn các lịch này khi chế độ bật.
- Tắt chế độ giữ số dư và quay lại áp dụng lịch cũ (nếu có).
- Cần quyền Usage Access và hiển thị trên ứng dụng khác, giống chế độ giới hạn hiện có.
- Nếu dịch vụ gián đoạn hơn 24 giờ, giữ số dư đã lưu nhưng bỏ qua khoảng lịch sử không chắc chắn.


Có thể chọn **Đạt mốc** thay cho **Theo tỷ lệ %**: ví dụ mỗi 25 phút sử dụng app học
nhận 5 phút giải trí. Chưa đủ mốc thì chưa cấp phút; đủ nhiều mốc nhận nhiều lần thưởng.
Tiến độ còn lại được lưu qua lần học và khởi động lại. Đổi app tạo thời gian,
cách thưởng hoặc thông số mốc sẽ đặt lại tiến độ, giữ nguyên số dư đã nhận.


### Tự bật lại công tắc giới hạn

Trong cấu hình của từng ứng dụng, bật **Tự bật lại giới hạn**, nhập thời gian chờ
1–1440 phút và lưu. Khi công tắc của ứng dụng bị tắt trên Dashboard, app lưu thời
điểm tự bật lại; Dashboard hiển thị giờ hẹn. Đến hạn, dịch vụ giám sát bật lại công
tắc kể cả khi mọi công tắc đều đang tắt. Bật lại thủ công sẽ hủy hẹn đang chờ.
Thời gian sử dụng trước đó vẫn được tính, không reset quota. Hẹn được lưu trong
cơ sở dữ liệu, được xử lý khi dịch vụ hoặc Dashboard hoạt động trở lại nếu đã quá hạn.
Xóa cấu hình ứng dụng sẽ xóa luôn hẹn. Tính năng này áp dụng cho công tắc giới hạn
của từng app, không phải khởi động lại ứng dụng Android.
