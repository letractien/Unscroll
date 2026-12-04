package com.oryvii.unscroll.service

import androidx.core.net.toUri
import android.annotation.SuppressLint
import android.app.KeyguardManager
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
import com.oryvii.unscroll.data.InstalledAppsRepository
import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.RewardRepository
import com.oryvii.unscroll.data.RewardSnapshot
import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.data.previousDayOfWeek
import com.oryvii.unscroll.data.learning.BonusBankStore
import com.oryvii.unscroll.data.learning.BonusSpending
import com.oryvii.unscroll.data.learning.BonusSettingsStore
import com.oryvii.unscroll.ui.block.BlockActivity
import com.oryvii.unscroll.ui.block.BlockViewModel
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import com.oryvii.unscroll.util.PermissionManager
import com.oryvii.unscroll.util.QuotaDecision
import com.oryvii.unscroll.util.QuotaPolicy
import com.oryvii.unscroll.util.TimePeriodUtils
import com.oryvii.unscroll.util.UsageEventSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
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
import java.util.TimeZone
import kotlin.math.abs

class UsageMonitorService : Service() {

    private var monitoringJob: Job? = null
    // A failure in a background coroutine (a full disk, a locked database) is logged instead of killing the process.
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
            Log.e(LimitConfigConstants.TAG_USAGE_MONITOR, "Uncaught error in the monitor service", error)
        }
    )
    private lateinit var usageStatsManager: UsageStatsManager
    private lateinit var keyguardManager: KeyguardManager
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        keyguardManager = getSystemService(KeyguardManager::class.java)
        isScreenOnFlow.value = getSystemService(PowerManager::class.java).isInteractive
        registerScreenReceiver()
        foregroundStarted = tryStartForeground()
        if (foregroundStarted) getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_STOPPED_ID)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A later start may come from the foreground (the user opened the app), where entering it works.
        if (!foregroundStarted) {
            foregroundStarted = tryStartForeground()
            if (foregroundStarted) getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_STOPPED_ID)
        }
        if (!foregroundStarted) {
            // The system refused to run us in the foreground (a sticky restart from the background after
            // the process was killed). Stop instead of crash-looping, and tell the user: nothing else would,
            // and a tap on the notification opens the app, which restarts monitoring.
            notifyStopped()
            // Only this start: a newer pending start must not be torn down with it.
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        startMonitoring()
        return START_STICKY
    }

    /** startForeground() throws when Android 12+ restarts a killed service from the background. */
    private fun tryStartForeground(): Boolean = try {
        startForegroundService()
        true
    } catch (e: Exception) {
        Log.e(LimitConfigConstants.TAG_USAGE_MONITOR, "Could not enter the foreground", e)
        false
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy() {
        unregisterScreenReceiver()
        BonusBankStore(applicationContext).flush()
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

    private fun alertChannel(): String {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL_ID, getString(R.string.notification_alert_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
        )
        return ALERT_CHANNEL_ID
    }

    /** A plain, dismissible notice (not the foreground-service one): enforcement is off until the app is opened. */
    private fun notifyStopped() {
        runCatching {
            val openApp = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notice = NotificationCompat.Builder(this, alertChannel())
                .setContentTitle(getString(R.string.notification_title))
                .setContentText(getString(R.string.notification_stopped))
                .setSmallIcon(R.drawable.ic_stat_unscroll)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .build()
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_STOPPED_ID, notice)
        }.onFailure { Log.w(LimitConfigConstants.TAG_USAGE_MONITOR, "Could not post the stopped notice", it) }
    }

    /** The system keeps refusing our break screen (often a vendor "pop-ups from the background" switch). */
    private fun notifyBlockRefused() {
        runCatching {
            val details = PendingIntent.getActivity(
                this, 1,
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notice = NotificationCompat.Builder(this, alertChannel())
                .setContentTitle(getString(R.string.notification_title))
                .setContentText(getString(R.string.notification_block_refused))
                .setSmallIcon(R.drawable.ic_stat_unscroll)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(details)
                .setAutoCancel(true)
                .build()
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_REFUSED_ID, notice)
        }.onFailure { Log.w(LimitConfigConstants.TAG_USAGE_MONITOR, "Could not post the refused notice", it) }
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
            .setSmallIcon(R.drawable.ic_stat_unscroll)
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
            // A screensaver keeps the device "interactive" without anyone using it: treat it like screen off.
            addAction(Intent.ACTION_DREAMING_STARTED)
            addAction(Intent.ACTION_DREAMING_STOPPED)
        }
        screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> {
                        isScreenOnFlow.value = true
                    }
                    Intent.ACTION_SCREEN_OFF, Intent.ACTION_DREAMING_STARTED -> {
                        screenOffAtMs = System.currentTimeMillis()
                        isScreenOnFlow.value = false
                    }
                    Intent.ACTION_DREAMING_STOPPED -> {
                        if (getSystemService(PowerManager::class.java).isInteractive) isScreenOnFlow.value = true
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
            retrying("load limits") { monitor.applyLimits(appLimitDao.getAllLimits().first()) }

            launch { retrying("auto resume") { AppLimitRepository(appLimitDao).monitorAutoResume() } }
            // delay() stops in deep sleep: a pause that expired meanwhile is resumed as soon as the screen is on,
            // also when the loop is parked because nothing is enforced.
            launch {
                retrying("resume on screen on") {
                    isScreenOnFlow.collect { on -> if (on) appLimitDao.resumeDueLimits(System.currentTimeMillis()) }
                }
            }
            launch { retrying("limit updates") { appLimitDao.getAllLimits().collect(monitor::applyLimits) } }

            monitor.run()
        }
    }

    /** Runs [block] again after a pause when it throws, so one failed database call cannot end enforcement. */
    private suspend fun retrying(what: String, block: suspend () -> Unit) {
        while (currentCoroutineContext().isActive) {
            try {
                block()
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(LimitConfigConstants.TAG_USAGE_MONITOR, "$what failed; retrying", e)
                delay(RETRY_DELAY_MS)
            }
        }
    }

    private suspend fun triggerCustomBlock(
        appName: String,
        redirectPackageName: String?,
        rewardBlocked: Boolean = false,
        reason: String? = null,
        blockedPackage: String? = null
    ) {
        BlockViewModel.prepareBeforeLaunch(applicationContext)
        val intent = Intent(this, BlockActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(LimitConfigConstants.EXTRA_REWARD_BLOCKED, rewardBlocked)
            putExtra(LimitConfigConstants.EXTRA_BLOCK_REASON, reason)
            putExtra(LimitConfigConstants.EXTRA_PACKAGE_NAME, blockedPackage)
            putExtra(LimitConfigConstants.EXTRA_APP_NAME, appName)
            putExtra(LimitConfigConstants.EXTRA_REDIRECT_PACKAGE_NAME, redirectPackageName)
        }
        startActivity(intent)
    }

    /**
     * The polling loop, split into small steps. It used to be one coroutine lambda so large that
     * ART refused to compile it ("exceeds compiler instruction limit") and interpreted it on
     * every tick for as long as the service ran.
     */
    private inner class UsageMonitor(private val appLimitDao: AppLimitDao) {
        private val enabledLimits = MutableStateFlow<Map<String, AppLimit>>(emptyMap())
        private val allLimits = MutableStateFlow<Map<String, AppLimit>>(emptyMap())
        private val rewardRepository = RewardRepository(applicationContext)
        private val bonusSettings = BonusSettingsStore(applicationContext)
        private val bonusBank = BonusBankStore(applicationContext)

        // The moment bonus time was last taken out of the bank while a limited app ran past its limit; null when none is being spent.
        private var lastBonusSpendElapsed: Long? = null
        private val foregroundTracker = ForegroundActivityTracker()

        // Foreground scanning. Events are read incrementally; a rebuild re-reads a longer window.
        private val scanWindow = ForegroundScanWindow(
            deepLookbackMs = LimitConfigConstants.USAGE_LOOKBACK_MS,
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
        private var lastRewardChangeSeq = RewardRepository.changes.value
        private var cachedReward = rewardRepository.snapshot()
        // Reused sequentially on the monitor coroutine so 1-second ticks do not allocate GregorianCalendars.
        private val reusableCal = Calendar.getInstance()

        private fun latestRewardSnapshot(): RewardSnapshot {
            val seq = RewardRepository.changes.value
            if (seq != lastRewardChangeSeq) {
                lastRewardChangeSeq = seq
                cachedReward = rewardRepository.snapshot()
            }
            return cachedReward
        }

        private fun stopBonusSpending() {
            if (lastBonusSpendElapsed != null) {
                lastBonusSpendElapsed = null
                bonusBank.flush()
            }
        }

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
                } catch (e: Throwable) {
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
            if (clockChanged) exhausted = null

            // Both sleeps come before the permission check: with nothing to enforce, or with the screen
            // off, there is nothing to poll for, and a missing permission must not keep waking the loop.
            // Nothing to enforce: sleep until a limit or the reward rule is switched on.
            if (enabledLimits.value.isEmpty() && !latestRewardSnapshot().config.enabled) {
                forgetForeground(deep = true)
                combine(enabledLimits, RewardRepository.changes) { limits, _ ->
                    limits.isNotEmpty() || latestRewardSnapshot().config.enabled
                }.first { it }
                return 0
            }

            // Nothing can be used while the screen is off: sleep until it turns on, then only
            // read the events since it went off.
            if (!isScreenOnFlow.value) {
                forgetForeground(deep = clockChanged)
                isScreenOnFlow.first { it }
                // A pause that expired during deep sleep is resumed by the screen-state collector in startMonitoring.
                return 0
            }

            if (!checkPermissions(elapsed)) {
                forgetForeground(deep = true)
                return PERMISSION_MISSING_DELAY_MS
            }
            if (clockChanged) forgetForeground(deep = true)

            val reward = currentReward(now)
            val currentApp = resolveForegroundApp(now)
            if (currentApp.isNullOrBlank() || currentApp == applicationContext.packageName) {
                stopBonusSpending()
                // Our own screen in front means a block worked: forget earlier failed attempts.
                if (currentApp == applicationContext.packageName) {
                    if (refusedNoticePosted) {
                        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_REFUSED_ID)
                        refusedNoticePosted = false
                    }
                    blockStreak = 0
                }
                // Between two activities of one app nothing is resumed for a moment. Forgetting the app on that
                // single tick would cost a full usage sync when it reappears, so forget it only if it stays gone.
                emptyTicks = if (currentApp.isNullOrBlank()) emptyTicks + 1 else EMPTY_TICKS_BEFORE_FORGETTING
                if (emptyTicks >= EMPTY_TICKS_BEFORE_FORGETTING) {
                    if (lastAppPackage != null) {
                        Log.d(LimitConfigConstants.TAG_USAGE_MONITOR, String.format(LimitConfigConstants.MSG_LOST_TRACK, lastAppPackage))
                    }
                    lastAppPackage = null
                }
                return if (lastAppPackage != null) LIMITED_APP_POLL_MS else LimitConfigConstants.USAGE_CHECK_DELAY_NORMAL_APP_MS
            }
            emptyTicks = 0

            if (reward.config.enabled && reward.config.isValid()) {
                rewardRuleDelay(currentApp, reward)?.let { delay ->
                    stopBonusSpending()
                    return delay
                }
            }

            val limit = enabledLimits.value[currentApp]
            if (limit == null) {
                stopBonusSpending()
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
            stopBonusSpending()
            lastAppPackage = null
            foregroundTracker.reset()
            scanWindow.reset(deep, screenOffAtMs)
        }

        private fun resolveForegroundApp(now: Long): String? {
            val start = scanWindow.startFor(now)
            val app = try {
                UsageEventSource.query(usageStatsManager, start, now, FOREGROUND_EVENT_TYPES) { event ->
                    when (event.eventType) {
                        UsageEvents.Event.ACTIVITY_RESUMED -> foregroundTracker.observeEvent(
                            event.packageName, event.className, event.timeStamp, isResumed = true
                        )
                        UsageEvents.Event.ACTIVITY_PAUSED -> foregroundTracker.observeEvent(
                            event.packageName, event.className, event.timeStamp, isResumed = false
                        )
                        UsageEvents.Event.ACTIVITY_STOPPED -> foregroundTracker.observeEvent(
                            event.packageName, event.className, event.timeStamp, isResumed = false, isStop = true
                        )
                        else -> foregroundTracker.observeEvent(
                            event.packageName, null, event.timeStamp, isResumed = false, endsAllActivities = true
                        )
                    }
                }
                foregroundTracker.foregroundPackage(::isEnforced)?.takeIf { it.isNotBlank() }
            } catch (e: Exception) {
                Log.e(LimitConfigConstants.TAG_USAGE_MONITOR, LimitConfigConstants.MSG_ERROR_FOREGROUND_APP, e)
                foregroundTracker.foregroundPackage
            }

            // The lock screen is only asked about when nothing was found (it costs a binder call).
            scanWindow.onScanned(now, foundApp = app != null, keyguardLocked = app == null && isKeyguardLocked())
            lastForegroundApp = app
            return app
        }

        /** With several apps resumed at once (split screen), one that is limited wins over a newer unlimited one. */
        private fun isEnforced(packageName: String): Boolean =
            enabledLimits.value.containsKey(packageName) ||
                cachedReward.config.let { packageName in it.sources || packageName in it.targets }

        private fun isKeyguardLocked(): Boolean = runCatching { keyguardManager.isKeyguardLocked }.getOrDefault(false)

        /**
         * The balance only runs down while a reward app is in front, so the ledger is settled every second
         * there and only occasionally otherwise. A focus app needs no fast settle: what it earns is computed
         * from the usage events, so the next settle (at the latest when a reward app comes to the front)
         * credits all of it.
         */
        private fun currentReward(now: Long): RewardSnapshot {
            val seq = RewardRepository.changes.value
            val configChanged = seq != lastRewardChangeSeq
            val snapshot = if (configChanged) {
                lastRewardChangeSeq = seq
                rewardRepository.snapshot()
            } else {
                cachedReward
            }
            if (!snapshot.config.enabled) {
                cachedReward = snapshot
                return snapshot
            }
            val app = lastForegroundApp
            val inRewardApp = app != null && app in snapshot.config.targets
            val interval = if (inRewardApp) REWARD_SETTLE_ACTIVE_MS else REWARD_SETTLE_IDLE_MS
            // abs(): after the clock is set back, "now - last" would stay negative and freeze the ledger.
            if (configChanged || abs(now - lastRewardSettleMs) >= interval || cachedReward.config != snapshot.config) {
                lastRewardSettleMs = now
                cachedReward = rewardRepository.settle()
            }
            return cachedReward
        }

        /** Returns the next delay when the reward rule decides, or null to apply the app's own limit. */
        private suspend fun rewardRuleDelay(currentApp: String, reward: RewardSnapshot): Long? {
            if (currentApp in reward.config.sources) {
                lastAppPackage = null
                // Nothing runs down here, so the normal rate is enough to notice a switch to another app.
                return LimitConfigConstants.USAGE_CHECK_DELAY_NORMAL_APP_MS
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
            val label = InstalledAppsRepository.cachedLabel(currentApp) ?: runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(currentApp, 0)).toString()
            }.getOrDefault(currentApp)
            // Room's observer can lag behind a switch saved from the UI.
            val latestLimit = appLimitDao.getLimit(currentApp)
            // Settled now, not read from the cache: the cached balance may predate what a focus app just earned.
            val latestReward = rewardRepository.settle()
            if (latestLimit == null && latestReward.config == reward.config && latestReward.remainingMs <= 0) {
                triggerCustomBlock(label, reward.config.sources.firstOrNull(), rewardBlocked = true)
                return delayAfterBlockAttempt(currentApp)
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
            val nowCal = reusableCal.apply {
                timeZone = TimeZone.getDefault()
                timeInMillis = System.currentTimeMillis()
            }
            val isHourly = limit.distributionMode == LimitDistributionMode.HOURLY
            val currentPeriod = TimePeriodUtils.getCurrentPeriodForMode(isHourly, nowCal)
            val dayOfWeek = nowCal.get(Calendar.DAY_OF_WEEK)
            val secondOfDay = nowCal.get(Calendar.HOUR_OF_DAY) * LimitConfigConstants.SECONDS_PER_HOUR +
                nowCal.get(Calendar.MINUTE) * LimitConfigConstants.SECONDS_PER_MINUTE +
                nowCal.get(Calendar.SECOND)
            if (!QuotaPolicy.dayRules(limit, currentPeriod, dayOfWeek, secondOfDay).appliesNow) {
                stopBonusSpending()
                lastAppPackage = null
                return LimitConfigConstants.USAGE_CHECK_DELAY_SAFE_APP_MS
            }
            // A decision that cannot depend on usage needs no usage scan (a 24-48 hour read of the event log):
            // inside a restricted session the app is blocked whatever was used, and a quota that was already used
            // up in this day and period stays used up, because usage cannot go down.
            if (limit.isRestrictedAt(dayOfWeek, secondOfDay)) {
                stopBonusSpending()
                return block(currentApp, limit, reward, QuotaDecision(LimitConfigConstants.REASON_RESTRICTED_SESSION, 0, 0, 0))
            }
            // The night period occurs twice on one calendar date (00:00-06:00 ends the previous night, 22:00-24:00
            // starts the next), so the memo is keyed by the cycle, not just the date.
            val day = QuotaPolicy.dayKey(nowCal)
            val cycleKey = if (!isHourly && currentPeriod == TimePeriod.NIGHT &&
                secondOfDay < LimitConfigConstants.MORNING_START * LimitConfigConstants.SECONDS_PER_MINUTE
            ) "$day-early" else day
            val memo = exhausted
            if (memo != null && !clockChanged && memo.app == currentApp && memo.limit == limit &&
                memo.period == currentPeriod && memo.dayKey == cycleKey
            ) {
                // A used-up quota stays used up, but bonus time in the shared bank pays for the time that is spent now.
                if (bonusBankMs() > 0L) return spendBonus(currentApp, limit, reward, memo.decision)
                stopBonusSpending()
                return block(currentApp, limit, reward, memo.decision)
            }
            syncUsageIfNeeded(currentApp, limit, currentPeriod, isHourly, day, elapsed, clockChanged)

            // The quota check is scheduled from the remaining time (restricted sessions were checked above).
            if (elapsed < nextQuotaCheckElapsed) {
                return minOf(LIMITED_APP_POLL_MS, nextQuotaCheckElapsed - elapsed)
            }

            val decision = evaluateQuota(limit, currentPeriod, dayOfWeek, secondOfDay)
            if (decision.blockReason != null) {
                val usedUp = decision.blockReason == LimitConfigConstants.REASON_DAILY_LIMIT_REACHED ||
                    decision.blockReason == LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED
                exhausted = if (usedUp) ExhaustedQuota(currentApp, limit, currentPeriod, cycleKey, decision) else null
                if (usedUp && bonusBankMs() > 0L) return spendBonus(currentApp, limit, reward, decision)
                stopBonusSpending()
                return block(currentApp, limit, reward, decision)
            }
            stopBonusSpending()
            exhausted = null
            val quotaDelay = MonitorTiming.quotaDelayMs(decision.minRemainingSeconds)
            nextQuotaCheckElapsed = elapsed + quotaDelay
            return minOf(LIMITED_APP_POLL_MS, quotaDelay)
        }

        /** Re-reads usage from the system on app, period or day changes, and once a minute. */
        private fun syncUsageIfNeeded(
            currentApp: String,
            limit: AppLimit,
            currentPeriod: TimePeriod,
            isHourly: Boolean,
            day: String,
            elapsed: Long,
            clockChanged: Boolean
        ) {
            val isAppChanged = currentApp != lastAppPackage
            val isPeriodChanged = currentPeriod != lastCheckedPeriod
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
                currentPeriod, limit.timePeriodLimits, usageByPeriod, isHourly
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
        private fun evaluateQuota(
            limit: AppLimit,
            currentPeriod: TimePeriod,
            dayOfWeek: Int,
            secondOfDay: Int
        ): QuotaDecision {
            val sessionMs = (SystemClock.elapsedRealtime() - sessionStartElapsed).coerceAtLeast(0L)
            return QuotaPolicy.decide(
                limit, currentPeriod, dayOfWeek, secondOfDay,
                totalTodaySeconds = ((baseDailyUsageMs + sessionMs) / 1000).toInt(),
                usageInPeriodSeconds = basePeriodUsage + (sessionMs / 1000).toInt(),
                carryOverSeconds = cachedCarryOver
            )
        }

        /** Bonus time in the shared bank; 0 while "Bonus time from learning" is switched off. */
        private fun bonusBankMs(): Long = if (bonusSettings.anyEnabled()) bonusBank.balanceMs() else 0L

        /**
         * The limit of [currentApp] is used up but the bank has bonus time: let the app run and take the time that passes
         * out of the bank, so the same minutes are not spent twice by two apps. When the bank runs out the app is blocked.
         */
        private suspend fun spendBonus(currentApp: String, limit: AppLimit, reward: RewardSnapshot, decision: QuotaDecision): Long {
            val now = SystemClock.elapsedRealtime()
            // A long gap means the screen was off or another app was in front: that time was not spent here.
            val spent = BonusSpending.spentMs(lastBonusSpendElapsed, now)
            lastBonusSpendElapsed = now
            val left = bonusBank.spend(spent)
            if (left <= 0L) {
                lastBonusSpendElapsed = null
                return block(currentApp, limit, reward, decision)
            }
            return minOf(LIMITED_APP_POLL_MS, left)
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
            triggerCustomBlock(limit.appName, redirectPackageName, reason = decision.blockReason, blockedPackage = currentApp)
            // Blocked state: check fast to prevent bypass. Normally the block screen is in front after a
            // tick or two and this is not reached again. If the same app is still in front after several
            // attempts, the system refuses to show our screen (for example a vendor "pop-ups in background"
            // switch): retrying twice a second would only burn battery, so slow down.
            return delayAfterBlockAttempt(currentApp)
        }

        /** Delay before the next check after a block attempt for [app]; slower once the system keeps refusing it. */
        private fun delayAfterBlockAttempt(app: String): Long {
            val now = SystemClock.elapsedRealtime()
            if (app == lastBlockedApp && now - lastBlockAtElapsed < BLOCK_STREAK_GAP_MS) blockStreak++
            else {
                blockStreak = 1
                if (refusedNoticePosted) {
                    getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_REFUSED_ID)
                    refusedNoticePosted = false
                }
            }
            lastBlockedApp = app
            lastBlockAtElapsed = now
            if (blockStreak == BLOCK_REFUSED_NOTICE_AT && !refusedNoticePosted) {
                refusedNoticePosted = true
                notifyBlockRefused()
            }
            return when {
                blockStreak > BLOCK_VERY_REFUSED_ATTEMPTS -> BLOCK_VERY_REFUSED_DELAY_MS
                blockStreak > BLOCK_FAST_ATTEMPTS -> BLOCK_REFUSED_DELAY_MS
                else -> LimitConfigConstants.USAGE_CHECK_DELAY_MS
            }
        }

        private var exhausted: ExhaustedQuota? = null
        private var lastBlockedApp: String? = null
        private var lastBlockAtElapsed = 0L
        private var blockStreak = 0
        private var refusedNoticePosted = false
        private var emptyTicks = 0
    }

    private companion object {
        const val NOTIFICATION_ID = 1
        const val ALERT_CHANNEL_ID = "UsageMonitorAlerts"
        const val NOTIFICATION_STOPPED_ID = 2
        const val EMPTY_TICKS_BEFORE_FORGETTING = 2
        const val BLOCK_FAST_ATTEMPTS = 6
        // Longer than the longest back-off delay, or the streak would reset after every long wait.
        const val BLOCK_STREAK_GAP_MS = 30_000L
        const val BLOCK_REFUSED_DELAY_MS = 3_000L
        const val BLOCK_VERY_REFUSED_ATTEMPTS = 40
        const val BLOCK_VERY_REFUSED_DELAY_MS = 15_000L
        const val BLOCK_REFUSED_NOTICE_AT = 20
        const val NOTIFICATION_REFUSED_ID = 3
        /** Re-read events this far back so none is lost between two incremental scans. */
        const val SCAN_OVERLAP_MS = 2_000L
        const val PERMISSION_RECHECK_MS = 30_000L
        const val PERMISSION_MISSING_DELAY_MS = 5_000L
        /** Pause before a failed database call in the background is tried again. */
        const val RETRY_DELAY_MS = 5_000L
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

/** A quota found used up for [app] on [dayKey] in [period]; valid until the day, period or limit changes. */
private data class ExhaustedQuota(
    val app: String,
    val limit: AppLimit,
    val period: TimePeriod,
    val dayKey: String,
    val decision: QuotaDecision
)
