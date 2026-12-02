package com.oryvii.unscroll.ui.dashboard

import com.oryvii.unscroll.util.launchGuarded
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.oryvii.unscroll.data.AppLimit
import com.oryvii.unscroll.data.AppLimitRepository
import com.oryvii.unscroll.util.BulkUsageCache
import com.oryvii.unscroll.util.PermissionManager
import com.oryvii.unscroll.util.RecentApp
import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.data.TimePeriodLimit
import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.previousDayOfWeek
import com.oryvii.unscroll.util.QuotaPolicy
import com.oryvii.unscroll.util.TimePeriodUtils
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalDate
import android.os.SystemClock
import android.util.Log
import java.util.Calendar

@Immutable
data class UsageState(
    val usageSoFar: Int = 0,
    val totalUsageToday: Long = 0,
    val timeRemaining: Int = 0,
    val currentPeriod: TimePeriod = TimePeriod.MORNING,
    val nextPeriodLimit: TimePeriodLimit? = null,
    val nextPeriodStartTime: Int = 0,
    val accumulatedCarryOver: Int = 0,
    val quotaExceeded: Boolean = false,
    /** Nothing is enforced right now (no quota applies today / in this period). */
    val notLimited: Boolean = false,
    /** 0..1 of the constraint the remaining time comes from. */
    val progress: Float = 0f,
    val distributionMode: LimitDistributionMode = LimitDistributionMode.FULL_DAY,
    val appName: String = "",
    val currentPeriodLimitSeconds: Int = 0,
    val dailyLimitSeconds: Int = 0,
    val periodEndTime: Int = 0,
    val selectedAppPackage: String? = null
)

@Immutable
data class DashboardUiState(
    val limitedApps: List<AppLimit> = emptyList(),
    val recentApps: List<RecentApp> = emptyList(),
    val isLoading: Boolean = true,
    val selectedAppPackage: String? = null
)

class DashboardViewModel(
    private val appLimitRepository: AppLimitRepository,
    context: Context
) : ViewModel() {

    private val appContext = context.applicationContext

    /**
     * Ranked once when the dashboard starts observing, then kept stable: toggling or using an
     * app must not move rows under the user's finger. Newly added apps go to the end.
     */
    private val rankedLimits = flow {
        // Ranking reads the usage log once per app, so coming back to the dashboard soon after leaving it
        // keeps the order instead of scanning every app again; only a longer absence ranks afresh.
        val now = SystemClock.elapsedRealtime()
        if (now - rankedAtElapsed > RERANK_AFTER_MS) order = emptyList()
        appLimitRepository.allLimits.collect { limits ->
            val packages = limits.mapTo(HashSet()) { it.packageName }
            val kept = order.filter { it in packages }
            val fresh = limits.filter { it.packageName !in kept }
            if (kept.isEmpty() && fresh.isNotEmpty()) {
                // Ranking reads the usage log once per app and can take a while: show the list at once in a
                // plain order (enabled first, then by name) and settle into the ranked order afterwards.
                emit(
                    fresh.sortedWith(
                        compareBy<AppLimit> { !it.enabled }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.appName }
                    )
                )
            }
            val added = rank(fresh)
            order = kept + added.map { it.packageName }
            rankedAtElapsed = SystemClock.elapsedRealtime()
            val position = order.withIndex().associate { (index, packageName) -> packageName to index }
            emit(limits.sortedBy { position[it.packageName] })
        }
    }.flowOn(Dispatchers.IO)
        .catch { error ->
            // A failing database or usage-stats read must not take the process (and the monitor) down.
            Log.e(LimitConfigConstants.TAG_DASHBOARD, "Could not load the limits", error)
            emit(appLimitRepository.cachedLimits().orEmpty())
        }

    private var order = emptyList<String>()
    private var rankedAtElapsed = 0L

    private fun rank(limits: List<AppLimit>): List<AppLimit> {
        if (limits.isEmpty()) return emptyList()
        val hasUsage = PermissionManager.hasUsageStatsPermission(appContext)
        val calendar = Calendar.getInstance()
        val remaining = limits.associate { it.packageName to remainingForOrder(it, hasUsage, calendar) }
        return limits.sortedWith(
            compareBy<AppLimit> { !it.enabled }
                .thenBy { remaining[it.packageName] ?: Int.MAX_VALUE }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.appName }
                .thenBy { it.packageName }
        )
    }

    private fun remainingForOrder(limit: AppLimit, hasUsagePermission: Boolean, calendar: Calendar): Int {
        if (!limit.enabled || (limit.enabledDays.isNotEmpty() &&
                calendar.get(Calendar.DAY_OF_WEEK) !in limit.enabledDays)) return Int.MAX_VALUE
        if (!hasUsagePermission) return Int.MAX_VALUE
        val second = calendar.get(Calendar.HOUR_OF_DAY) * 3600 +
            calendar.get(Calendar.MINUTE) * 60 + calendar.get(Calendar.SECOND)
        if (limit.restrictedSessions.any { it.containsSecond(second) }) return 0
        val hourly = limit.distributionMode == LimitDistributionMode.HOURLY
        val period = TimePeriodUtils.getCurrentPeriodForMode(hourly, calendar)
        val bulk = TimePeriodUtils.getBulkUsageStats(appContext, limit.packageName, hourly)
        usageCache.put(limit.packageName, hourly, period, bulk)
        val (usage, dailyMs) = bulk
        val dailySeconds = (limit.dailyLimitDuration / 1000L).toInt()
        var remaining = if (dailySeconds > 0) (dailySeconds - dailyMs / 1000L).coerceAtLeast(0).toInt() else Int.MAX_VALUE
        if (limit.distributionMode != LimitDistributionMode.FULL_DAY) {
            limit.timePeriodLimits.find { it.period == period && it.enabled }?.let {
                val carry = TimePeriodUtils.calculateCarryOverFromUsageMap(period, limit.timePeriodLimits, usage, hourly)
                remaining = minOf(remaining, (it.limitSeconds + carry - (usage[period] ?: 0)).coerceAtLeast(0))
            }
        }
        return remaining
    }

    private val usageCache = BulkUsageCache()

    private val _selectedPackage = MutableStateFlow<String?>(null)
    
    private val _usageState = MutableStateFlow(UsageState())
    val usageState: StateFlow<UsageState> = _usageState.asStateFlow()

    val uiState: StateFlow<DashboardUiState> = combine(
        rankedLimits,
        _selectedPackage
    ) { limits, selectedPackage ->
        
        val enabledLimits = limits.filter { it.enabled }
        val today = LocalDate.now().toEpochDay()
        
        // Auto-select first enabled app if none selected
        val validSelection = selectedPackage?.takeIf { selected ->
            enabledLimits.any { it.packageName == selected }
        } ?: enabledLimits.firstOrNull()?.packageName

        if (validSelection != selectedPackage) {
            _selectedPackage.value = validSelection
        }

        DashboardUiState(
            limitedApps = enabledLimits,
            recentApps = limits.map {
                RecentApp(
                    it.packageName, it.appName, it.lastModified, it.enabled, it.resumeAt,
                    pausesLeft = if (it.autoResumeDelayMs > 0) {
                        (LimitConfigConstants.MAX_PAUSES_PER_DAY - it.pausesUsedOn(today)).coerceAtLeast(0)
                    } else null
                )
            },
            isLoading = false,
            selectedAppPackage = validSelection
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(LimitConfigConstants.FLOW_STOP_TIMEOUT_MS),
        initialValue = DashboardUiState()
    )

    init {
        startUsageMonitoring()
    }

    private fun startUsageMonitoring() {
        launchGuarded {
            var wasObserved = false
            combine(
                _usageState.subscriptionCount.map { it > 0 }.distinctUntilChanged(),
                _selectedPackage
            ) { isObserved, selected -> isObserved to selected }
                .collectLatest { (isObserved, _) ->
                    if (!isObserved) {
                        wasObserved = false
                        return@collectLatest
                    }
                    if (!wasObserved) {
                        // Usage may have grown while the dashboard was not shown.
                        usageCache.invalidate()
                        wasObserved = true
                    }
                    while (currentCoroutineContext().isActive) {
                        try {
                            updateUsageStats()
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Log.e(LimitConfigConstants.TAG_DASHBOARD, "Could not read usage; trying again", error)
                        }
                        delay(LimitConfigConstants.REALTIME_UPDATE_INTERVAL_MS)
                    }
                }
        }
    }

    private suspend fun updateUsageStats() {
        val packageName = _selectedPackage.value ?: run {
            _usageState.value = UsageState()
            return
        }
        
        withContext(Dispatchers.IO) {
            val appLimit = appLimitRepository.cachedLimit(packageName) ?: appLimitRepository.getLimit(packageName)
            if (appLimit == null || !appLimit.enabled) {
                _usageState.value = UsageState()
                return@withContext
            }

            val distributionMode = appLimit.distributionMode
            val isHourlyMode = distributionMode == LimitDistributionMode.HOURLY
            val now = Calendar.getInstance()
            val currentPeriod = TimePeriodUtils.getCurrentPeriodForMode(isHourlyMode, now)

            // One scan, reused while fresh: the countdowns below still update every tick.
            val (usageByPeriod, totalUsageTodayMs) =
                usageCache.get(appContext, packageName, isHourlyMode, currentPeriod)
            val currentPeriodLimit = if (distributionMode == LimitDistributionMode.FULL_DAY) null
            else appLimit.timePeriodLimits.find { it.period == currentPeriod && it.enabled }
            
            val usageSoFar = if (currentPeriodLimit != null) {
                usageByPeriod[currentPeriod] ?: 0
            } else {
                (totalUsageTodayMs / LimitConfigConstants.MS_PER_SECOND).toInt()
            }
            
            val totalUsageTodaySeconds = (totalUsageTodayMs / LimitConfigConstants.MS_PER_SECOND).toInt()
            
            val nextPeriodInfo = TimePeriodUtils.getNextEnabledPeriod(
                appLimit.timePeriodLimits,
                isHourlyMode,
                now
            )
            
            // 2. Calculate carry over efficiently from the usage map
            val accumulatedCarryOver = if (distributionMode == LimitDistributionMode.FULL_DAY) 0
            else TimePeriodUtils.calculateCarryOverFromUsageMap(
                currentPeriod,
                appLimit.timePeriodLimits,
                usageByPeriod,
                isHourlyMode
            )

            val dailyLimitSeconds = (appLimit.dailyLimitDuration / LimitConfigConstants.MS_PER_SECOND).toInt()
            // The monitor's own decision function, so the numbers shown are the numbers that block.
            val dayOfWeek = now.get(Calendar.DAY_OF_WEEK)
            val secondOfDay = now.get(Calendar.HOUR_OF_DAY) * LimitConfigConstants.SECONDS_PER_HOUR +
                now.get(Calendar.MINUTE) * LimitConfigConstants.SECONDS_PER_MINUTE + now.get(Calendar.SECOND)
            val decision = QuotaPolicy.decide(
                appLimit, currentPeriod, dayOfWeek, secondOfDay,
                totalTodaySeconds = totalUsageTodaySeconds,
                usageInPeriodSeconds = usageByPeriod[currentPeriod] ?: 0,
                carryOverSeconds = accumulatedCarryOver
            )
            val quotaExceeded = decision.blockReason != null
            val notLimited = decision.minRemainingSeconds == Int.MAX_VALUE
            val effectiveRemaining = if (notLimited) 0 else decision.minRemainingSeconds.coerceAtLeast(0)
            val progress = decision.progress

            if (_selectedPackage.value != packageName) return@withContext
            _usageState.value = UsageState(
                usageSoFar = usageSoFar,
                totalUsageToday = totalUsageTodayMs,
                timeRemaining = effectiveRemaining,
                currentPeriod = currentPeriod,
                nextPeriodLimit = nextPeriodInfo.first,
                nextPeriodStartTime = nextPeriodInfo.second,
                accumulatedCarryOver = accumulatedCarryOver,
                quotaExceeded = quotaExceeded,
                notLimited = notLimited,
                progress = progress,
                distributionMode = distributionMode,
                appName = appLimit.appName,
                currentPeriodLimitSeconds = currentPeriodLimit?.limitSeconds ?: 0,
                dailyLimitSeconds = dailyLimitSeconds,
                periodEndTime = TimePeriodUtils.getCurrentPeriodEndTime(isHourlyMode, now),
                selectedAppPackage = packageName
            )
        }
    }

    /** Xóa hẳn app limit khỏi database */
    fun deleteLimit(packageName: String) {
        launchGuarded {
            val limit = appLimitRepository.getLimit(packageName) ?: return@launchGuarded
            appLimitRepository.deleteLimit(limit)
            if (_selectedPackage.value == packageName) {
                _selectedPackage.value = null
            }
        }
    }
    
    fun selectApp(packageName: String) {
        _selectedPackage.value = packageName
    }

    /** Emits the app name when a pause is refused because today's pauses are used up. */
    val pauseRejected = MutableSharedFlow<String>(extraBufferCapacity = 1)

    fun toggleAppLimit(packageName: String, enabled: Boolean) {
        launchGuarded {
            if (!appLimitRepository.setEnabled(packageName, enabled)) {
                val appName = uiState.value.recentApps.find { it.packageName == packageName }?.appName ?: packageName
                pauseRejected.tryEmit(appName)
            }
        }
    }
}

private const val RERANK_AFTER_MS = 10 * 60 * 1000L

class DashboardViewModelFactory(
    private val appLimitRepository: AppLimitRepository,
    context: Context
) : ViewModelProvider.Factory {
    private val appContext = context.applicationContext

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(DashboardViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return DashboardViewModel(appLimitRepository, appContext) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
