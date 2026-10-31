package com.oryvii.unscroll.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.oryvii.unscroll.R
import com.oryvii.unscroll.MainActivity
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.AppLimit
import com.oryvii.unscroll.data.AppLimitDao
import com.oryvii.unscroll.data.AppLimitRepository
import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.RewardRepository
import com.oryvii.unscroll.data.RewardSnapshot
import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.ui.block.BlockActivity
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import com.oryvii.unscroll.util.PermissionManager
import com.oryvii.unscroll.util.QuotaPolicy
import com.oryvii.unscroll.util.TimePeriodUtils
import com.oryvii.unscroll.util.UsageEventSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import java.util.Calendar
import kotlin.math.abs

class UsageMonitorService : Service() {

    private var monitoringJob: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var usageStatsManager: UsageStatsManager

    override fun onCreate() {
        super.onCreate()
        usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        isScreenOnFlow.value = getSystemService(PowerManager::class.java).isInteractive
        registerScreenReceiver()
        startForegroundService()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startMonitoring()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy() {
        unregisterScreenReceiver()
        monitoringJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundService() {
        val channel = NotificationChannel(
            LimitConfigConstants.NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        // The specialUse type only exists on Android 14+; older versions take no type.
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(getString(R.string.notification_content)),
            serviceType
        )
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, LimitConfigConstants.NOTIFICATION_CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
    }

    // Screen State Management
    private val isScreenOnFlow = MutableStateFlow(true)
    /** Wall time the screen last turned off; after wake only events since then are read. */
    @Volatile
    private var screenOffAtMs = 0L
    private var screenReceiver: BroadcastReceiver? = null

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> {
                        isScreenOnFlow.value = true
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        screenOffAtMs = System.currentTimeMillis()
                        isScreenOnFlow.value = false
                    }
                }
            }
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun unregisterScreenReceiver() {
        screenReceiver?.let {
            unregisterReceiver(it)
            screenReceiver = null
        }
    }

    private fun startMonitoring() {
        if (monitoringJob?.isActive == true) return

        monitoringJob = serviceScope.launch {
            val appLimitDao = AppDatabase.getDatabase(applicationContext).appLimitDao()
            val monitor = UsageMonitor(appLimitDao)
            // Load persisted switches before evaluating reward-only blocking on startup.
            monitor.applyLimits(appLimitDao.getAllLimits().first())

            launch { AppLimitRepository(appLimitDao).monitorAutoResume() }
            launch { appLimitDao.getAllLimits().collect(monitor::applyLimits) }

            monitor.run()
        }
    }

    private fun triggerCustomBlock(appName: String, redirectPackageName: String?, rewardBlocked: Boolean = false) {
        val intent = Intent(this, BlockActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(LimitConfigConstants.EXTRA_REWARD_BLOCKED, rewardBlocked)
            putExtra(LimitConfigConstants.EXTRA_APP_NAME, appName)
            putExtra(LimitConfigConstants.EXTRA_REDIRECT_PACKAGE_NAME, redirectPackageName)
        }
        startActivity(intent)
    }

    /** Outcome of evaluating a limited app's quotas at one instant. */
    private data class QuotaDecision(
        val blockReason: String?,
        val minRemainingSeconds: Int,
        val usageInPeriodSeconds: Int,
        val periodLimitSeconds: Int
    )

    /**
     * The polling loop, split into small steps. It used to be one coroutine lambda so large that
     * ART refused to compile it ("exceeds compiler instruction limit") and interpreted it on
     * every tick for as long as the service ran.
     */
    private inner class UsageMonitor(private val appLimitDao: AppLimitDao) {
        private val enabledLimits = MutableStateFlow<Map<String, AppLimit>>(emptyMap())
        private val allLimits = MutableStateFlow<Map<String, AppLimit>>(emptyMap())
        private val rewardRepository = RewardRepository(applicationContext)
        private val foregroundTracker = ForegroundActivityTracker()

        // Foreground scanning. Events are read incrementally; a rebuild re-reads a longer window.
        private val scanWindow = ForegroundScanWindow(
            deepLookbackMs = LimitConfigConstants.USAGE_LOOKBACK_MS,
            incrementalLookbackMs = LimitConfigConstants.USAGE_EVENT_LOOKBACK_MS,
            overlapMs = SCAN_OVERLAP_MS
        )
        private var lastForegroundApp: String? = null

        // Usage of the limited app in front, synced from the system and extrapolated in between.
        private var lastAppPackage: String? = null
        private var sessionStartElapsed = 0L
        private var basePeriodUsage = 0
        private var baseDailyUsageMs = 0L
        private var cachedCarryOver = 0
        private var lastCheckedPeriod: TimePeriod? = null
        private var lastSyncElapsed = 0L
        private var lastDay = ""
        private var lastLimit: AppLimit? = null
        private var nextQuotaCheckElapsed = 0L

        private var previousWall = 0L
        private var previousElapsed = 0L
        private var permissionsReady = true
        private var lastPermissionCheckElapsed = Long.MIN_VALUE / 2
        private var lastRewardSettleMs = 0L
        private var cachedReward = rewardRepository.snapshot()

        fun applyLimits(limits: List<AppLimit>) {
            allLimits.value = limits.associateBy { it.packageName }
            enabledLimits.value = limits.filter { it.enabled }.associateBy { it.packageName }
        }

        suspend fun run() {
            while (currentCoroutineContext().isActive) {
                try {
                    val wait = tick()
                    if (wait > 0) delay(wait)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(LimitConfigConstants.TAG_USAGE_MONITOR, LimitConfigConstants.MSG_ERROR_MONITORING, e)
                    delay(LimitConfigConstants.USAGE_CHECK_DELAY_SAFE_APP_MS)
                }
            }
        }

        /** One monitoring step; returns how long to wait before the next one. */
        private suspend fun tick(): Long {
            val now = System.currentTimeMillis()
            val elapsed = SystemClock.elapsedRealtime()
            val clockChanged = detectClockChange(now, elapsed)

            if (!checkPermissions(elapsed)) {
                forgetForeground(deep = true)
                return PERMISSION_MISSING_DELAY_MS
            }
            if (clockChanged) forgetForeground(deep = true)

            // Nothing to enforce: sleep until a limit or the reward rule is switched on.
            if (enabledLimits.value.isEmpty() && !rewardRepository.snapshot().config.enabled) {
                forgetForeground(deep = true)
                combine(enabledLimits, RewardRepository.changes) { limits, _ ->
                    limits.isNotEmpty() || rewardRepository.snapshot().config.enabled
                }.first { it }
                return 0
            }

            // Nothing can be used while the screen is off: sleep until it turns on, then only
            // read the events since it went off.
            if (!isScreenOnFlow.value) {
                forgetForeground(deep = false)
                isScreenOnFlow.first { it }
                return 0
            }

            val reward = currentReward(now)
            val currentApp = resolveForegroundApp(now)
            if (currentApp.isNullOrBlank() || currentApp == applicationContext.packageName) {
                if (lastAppPackage != null) {
                    Log.d(LimitConfigConstants.TAG_USAGE_MONITOR, String.format(LimitConfigConstants.MSG_LOST_TRACK, lastAppPackage))
                }
                lastAppPackage = null
                return LimitConfigConstants.USAGE_CHECK_DELAY_NORMAL_APP_MS
            }

            if (reward.config.enabled && reward.config.isValid()) {
                rewardRuleDelay(currentApp, reward)?.let { return it }
            }

            val limit = enabledLimits.value[currentApp]
            if (limit == null) {
                if (lastAppPackage != null) {
                    Log.v(LimitConfigConstants.TAG_USAGE_MONITOR, String.format(LimitConfigConstants.MSG_SWITCHED_NON_LIMITED, currentApp))
                }
                lastAppPackage = null
                return LimitConfigConstants.USAGE_CHECK_DELAY_NORMAL_APP_MS
            }
            return checkLimit(currentApp, limit, reward, elapsed, clockChanged)
        }

        private fun detectClockChange(now: Long, elapsed: Long): Boolean {
            val changed = previousWall != 0L && abs((now - previousWall) - (elapsed - previousElapsed)) > 1000L
            previousWall = now
            previousElapsed = elapsed
            return changed
        }

        /** Permissions only change in Settings, so a granted state is re-checked twice a minute. */
        private fun checkPermissions(elapsed: Long): Boolean {
            if (permissionsReady && elapsed - lastPermissionCheckElapsed < PERMISSION_RECHECK_MS) return true
            lastPermissionCheckElapsed = elapsed
            val ready = PermissionManager.hasUsageStatsPermission(this@UsageMonitorService) &&
                PermissionManager.hasOverlayPermission(this@UsageMonitorService)
            if (ready != permissionsReady) {
                permissionsReady = ready
                val contentText = getString(
                    if (ready) R.string.notification_content else R.string.notification_permissions_missing
                )
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, buildNotification(contentText))
            }
            return ready
        }

        /**
         * Drops what is known about the foreground. A deep rebuild re-reads a whole day (an app
         * may have been opened long ago); otherwise only the events since the screen went off.
         */
        private fun forgetForeground(deep: Boolean) {
            lastAppPackage = null
            foregroundTracker.reset()
            scanWindow.reset(deep, screenOffAtMs)
        }

        private fun resolveForegroundApp(now: Long): String? {
            val start = scanWindow.startFor(now)
            val app = try {
                val observed = mutableListOf<ObservedActivityEvent>()
                UsageEventSource.query(usageStatsManager, start, now, FOREGROUND_EVENT_TYPES) { event ->
                    observed += when (event.eventType) {
                        UsageEvents.Event.ACTIVITY_RESUMED ->
                            ObservedActivityEvent(event.packageName, event.className, event.timeStamp, isResumed = true)
                        UsageEvents.Event.ACTIVITY_PAUSED,
                        UsageEvents.Event.ACTIVITY_STOPPED ->
                            ObservedActivityEvent(event.packageName, event.className, event.timeStamp, isResumed = false)
                        else -> ObservedActivityEvent(
                            event.packageName, null, event.timeStamp, isResumed = false, endsAllActivities = true
                        )
                    }
                }
                foregroundTracker.observe(observed)
                foregroundTracker.foregroundPackage?.takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                Log.e(LimitConfigConstants.TAG_USAGE_MONITOR, LimitConfigConstants.MSG_ERROR_FOREGROUND_APP, e)
                foregroundTracker.foregroundPackage
            }

            scanWindow.onScanned(now, foundApp = app != null)
            lastForegroundApp = app
            return app
        }

        /**
         * The reward balance only moves while a focus or reward app is in front, so the ledger is
         * settled every second there and only occasionally otherwise.
         */
        private fun currentReward(now: Long): RewardSnapshot {
            val snapshot = rewardRepository.snapshot()
            if (!snapshot.config.enabled) return snapshot
            val app = lastForegroundApp
            val inRewardApp = app != null && (app in snapshot.config.sources || app in snapshot.config.targets)
            val interval = if (inRewardApp) REWARD_SETTLE_ACTIVE_MS else REWARD_SETTLE_IDLE_MS
            if (now - lastRewardSettleMs >= interval || cachedReward.config != snapshot.config) {
                lastRewardSettleMs = now
                cachedReward = rewardRepository.settle()
            }
            return cachedReward
        }

        /** Returns the next delay when the reward rule decides, or null to apply the app's own limit. */
        private suspend fun rewardRuleDelay(currentApp: String, reward: RewardSnapshot): Long? {
            if (currentApp in reward.config.sources) {
                lastAppPackage = null
                return REWARD_POLL_MS
            }
            if (currentApp !in reward.config.targets) return null
            if (reward.remainingMs > 0) {
                // Earned time left: always allowed, regular limits do not apply. Re-check by the
                // time the balance would run out.
                lastAppPackage = null
                return reward.remainingMs.coerceIn(REWARD_MIN_POLL_MS, REWARD_POLL_MS)
            }
            val limitConfig = allLimits.value[currentApp]
            if (limitConfig != null && !limitConfig.enabled) {
                // The user switched this app's limit off: free to use.
                lastAppPackage = null
                return LimitConfigConstants.USAGE_CHECK_DELAY_NORMAL_APP_MS
            }
            // With its own enabled limit the app is checked against that limit instead.
            if (enabledLimits.value[currentApp] != null) return null

            // Only governed by earned time, and none is left.
            lastAppPackage = null
            val label = runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(currentApp, 0)).toString()
            }.getOrDefault(currentApp)
            // Room's observer can lag behind a switch saved from the UI.
            val latestLimit = appLimitDao.getLimit(currentApp)
            val latestReward = rewardRepository.snapshot()
            if (latestLimit == null && latestReward.config == reward.config && latestReward.remainingMs <= 0) {
                triggerCustomBlock(label, reward.config.sources.firstOrNull(), rewardBlocked = true)
            }
            return LimitConfigConstants.USAGE_CHECK_DELAY_MS
        }

        private suspend fun checkLimit(
            currentApp: String,
            limit: AppLimit,
            reward: RewardSnapshot,
            elapsed: Long,
            clockChanged: Boolean
        ): Long {
            val nowCal = Calendar.getInstance()
            if (limit.enabledDays.isNotEmpty() && nowCal.get(Calendar.DAY_OF_WEEK) !in limit.enabledDays) {
                lastAppPackage = null
                return LimitConfigConstants.USAGE_CHECK_DELAY_SAFE_APP_MS
            }

            val isHourly = limit.distributionMode == LimitDistributionMode.HOURLY
            val currentPeriod = TimePeriodUtils.getCurrentPeriodForMode(isHourly)
            syncUsageIfNeeded(currentApp, limit, currentPeriod, isHourly, nowCal, elapsed, clockChanged)

            // The quota check is scheduled from the remaining time; restricted windows are
            // still checked every tick.
            if (elapsed < nextQuotaCheckElapsed && limit.restrictedSessions.isEmpty()) {
                return minOf(LIMITED_APP_POLL_MS, nextQuotaCheckElapsed - elapsed)
            }

            val decision = evaluateQuota(limit, currentPeriod, nowCal)
            if (decision.blockReason != null) return block(currentApp, limit, reward, decision)
            nextQuotaCheckElapsed = elapsed + MonitorTiming.quotaDelayMs(decision.minRemainingSeconds)
            return LIMITED_APP_POLL_MS
        }

        /** Re-reads usage from the system on app, period or day changes, and once a minute. */
        private fun syncUsageIfNeeded(
            currentApp: String,
            limit: AppLimit,
            currentPeriod: TimePeriod,
            isHourly: Boolean,
            nowCal: Calendar,
            elapsed: Long,
            clockChanged: Boolean
        ) {
            val isAppChanged = currentApp != lastAppPackage
            val isPeriodChanged = currentPeriod != lastCheckedPeriod
            val day = QuotaPolicy.dayKey(nowCal)
            val contextChanged = day != lastDay || lastLimit != limit || clockChanged
            val isSyncNeeded = elapsed - lastSyncElapsed >= LimitConfigConstants.USAGE_SYNC_INTERVAL_MS
            if (!(isAppChanged || isPeriodChanged || isSyncNeeded || contextChanged)) return

            Log.d(
                LimitConfigConstants.TAG_USAGE_MONITOR,
                String.format(LimitConfigConstants.MSG_SYNCING_STATS, currentApp, isAppChanged, isPeriodChanged, isSyncNeeded)
            )
            // One scan of the day's events yields today's total, every period's usage and the
            // carry-over (previously one scan each, plus one per past hour in hourly mode).
            val (usageByPeriod, totalTodayMs) = TimePeriodUtils.getBulkUsageStats(applicationContext, limit.packageName, isHourly)
            basePeriodUsage = usageByPeriod[currentPeriod] ?: 0
            baseDailyUsageMs = totalTodayMs
            cachedCarryOver = TimePeriodUtils.calculateCarryOverFromUsageMap(
                currentPeriod, limit.timePeriodLimits, usageByPeriod, isHourly, nowCal.get(Calendar.HOUR_OF_DAY)
            )

            sessionStartElapsed = SystemClock.elapsedRealtime()
            lastAppPackage = currentApp
            lastCheckedPeriod = currentPeriod
            lastSyncElapsed = elapsed
            lastDay = day
            lastLimit = limit
            nextQuotaCheckElapsed = 0L
        }

        /** Usage = synced base + time in front since the sync (no system query needed). */
        private fun evaluateQuota(limit: AppLimit, currentPeriod: TimePeriod, nowCal: Calendar): QuotaDecision {
            val sessionMs = (SystemClock.elapsedRealtime() - sessionStartElapsed).coerceAtLeast(0L)
            val totalTodaySeconds = ((baseDailyUsageMs + sessionMs) / 1000).toInt()
            val usageInPeriodSeconds = basePeriodUsage + (sessionMs / 1000).toInt()
            val dailyLimitSeconds = (limit.dailyLimitDuration / 1000).toInt()
            val periodLimit = limit.timePeriodLimits.find { it.period == currentPeriod }

            var blockReason: String? = null
            var minRemaining = Int.MAX_VALUE

            if (dailyLimitSeconds > 0) {
                val remainingDaily = QuotaPolicy.dailyRemaining(dailyLimitSeconds, totalTodaySeconds)
                minRemaining = minOf(minRemaining, remainingDaily)
                if (remainingDaily <= 0) blockReason = LimitConfigConstants.REASON_DAILY_LIMIT_REACHED
            }

            if (limit.distributionMode != LimitDistributionMode.FULL_DAY && periodLimit != null && periodLimit.enabled) {
                val remainingPeriod = QuotaPolicy.periodRemaining(periodLimit.limitSeconds, cachedCarryOver, usageInPeriodSeconds)
                minRemaining = minOf(minRemaining, remainingPeriod)
                if (usageInPeriodSeconds >= periodLimit.limitSeconds + cachedCarryOver) {
                    blockReason = LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED
                }
            }

            if (limit.restrictedSessions.isNotEmpty()) {
                val secondOfDay = nowCal.get(Calendar.HOUR_OF_DAY) * LimitConfigConstants.SECONDS_PER_HOUR +
                    nowCal.get(Calendar.MINUTE) * LimitConfigConstants.SECONDS_PER_MINUTE +
                    nowCal.get(Calendar.SECOND)
                if (limit.restrictedSessions.any { it.containsSecond(secondOfDay) }) {
                    blockReason = LimitConfigConstants.REASON_RESTRICTED_SESSION
                }
            }
            return QuotaDecision(blockReason, minRemaining, usageInPeriodSeconds, periodLimit?.limitSeconds ?: 0)
        }

        private suspend fun block(currentApp: String, limit: AppLimit, reward: RewardSnapshot, decision: QuotaDecision): Long {
            // Discard a decision computed before a limit was disabled or edited.
            if (appLimitDao.getLimit(currentApp) != limit || rewardRepository.snapshot().config != reward.config) {
                lastAppPackage = null
                return LimitConfigConstants.USAGE_CHECK_DELAY_MS
            }
            Log.w(
                LimitConfigConstants.TAG_USAGE_MONITOR,
                String.format(
                    LimitConfigConstants.MSG_BLOCKING_APP, limit.appName, decision.blockReason,
                    decision.usageInPeriodSeconds, decision.periodLimitSeconds, cachedCarryOver
                )
            )
            val redirectPackageName = limit.redirectPackageName
                .takeUnless { decision.blockReason == LimitConfigConstants.REASON_RESTRICTED_SESSION }
            triggerCustomBlock(limit.appName, redirectPackageName)
            // Blocked state: check fast to prevent bypass.
            return LimitConfigConstants.USAGE_CHECK_DELAY_MS
        }
    }

    private companion object {
        const val NOTIFICATION_ID = 1
        /** Re-read events this far back so none is lost between two incremental scans. */
        const val SCAN_OVERLAP_MS = 2_000L
        const val PERMISSION_RECHECK_MS = 30_000L
        const val PERMISSION_MISSING_DELAY_MS = 5_000L
        /** While a limited app is in front with time left; near the limit MonitorTiming polls faster. */
        const val LIMITED_APP_POLL_MS = 1_000L
        const val REWARD_POLL_MS = 1_000L
        const val REWARD_MIN_POLL_MS = 250L
        const val REWARD_SETTLE_ACTIVE_MS = 1_000L
        const val REWARD_SETTLE_IDLE_MS = 30_000L

        // Compile-time int constants; on Android 8-9 the system simply never emits the newer ones.
        @SuppressLint("InlinedApi")
        val FOREGROUND_EVENT_TYPES = intArrayOf(
            UsageEvents.Event.ACTIVITY_RESUMED,
            UsageEvents.Event.ACTIVITY_PAUSED,
            UsageEvents.Event.ACTIVITY_STOPPED,
            UsageEvents.Event.DEVICE_SHUTDOWN,
            UsageEvents.Event.DEVICE_STARTUP
        )
    }
}
