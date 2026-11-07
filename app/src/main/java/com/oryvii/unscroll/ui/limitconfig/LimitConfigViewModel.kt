package com.oryvii.unscroll.ui.limitconfig

import com.oryvii.unscroll.util.launchGuarded
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.oryvii.unscroll.data.AppLimit
import com.oryvii.unscroll.data.AppLimitRepository
import com.oryvii.unscroll.data.Session
import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.data.TimePeriodLimit
import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.InstalledApp
import com.oryvii.unscroll.data.InstalledAppsRepository
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import com.oryvii.unscroll.util.BulkUsageCache
import com.oryvii.unscroll.util.QuotaPolicy
import com.oryvii.unscroll.util.TimePeriodUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.util.Log

private const val LOAD_RETRY_MS = 3_000L

data class LimitConfigUiState(
    val appName: String = "",
    val packageName: String = "",
    val dailyLimitSeconds: Int = LimitConfigConstants.DEFAULT_DAILY_LIMIT_MINUTES * LimitConfigConstants.SECONDS_PER_MINUTE,
    val sessions: List<Session> = emptyList(),
    val distributionMode: LimitDistributionMode = LimitDistributionMode.SESSIONS,
    val timePeriodLimits: List<TimePeriodLimit> = TimePeriod.values().map { 
        TimePeriodLimit(
            period = it,
            enabled = it.isSession(),
            limitSeconds = LimitConfigConstants.DEFAULT_PERIOD_LIMIT_MINUTES * LimitConfigConstants.SECONDS_PER_MINUTE
        )
    },
    /** Days when limit applies. Calendar.SUNDAY=1..SATURDAY=7. Empty = all days. */
    val enabledDays: Set<Int> = emptySet(),
    val redirectPackageName: String? = null,
    val availableRedirectApps: List<InstalledApp> = emptyList(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val autoResumeEnabled: Boolean = false,
    val autoResumeMinutes: Int = 5
)

data class UsageState(
    val usageSoFar: Int = 0,
    val totalUsageToday: Long = 0,
    val timeUntilEnd: Int = 0,
    val currentPeriod: TimePeriod = TimePeriod.MORNING,
    val nextPeriodLimit: TimePeriodLimit? = null,
    val nextPeriodStartTime: Int = 0,
    val accumulatedCarryOver: Int = 0,
    /** The monitor's decision for the settings as they are on screen (Int.MAX_VALUE = nothing enforced). */
    val minRemainingSeconds: Int = Int.MAX_VALUE,
    val blockReason: String? = null,
    /** false on a day the limit is not enabled for. */
    val appliesNow: Boolean = true,
    /** 0..1: how much of the binding quota is used. */
    val progress: Float = 0f
)

class LimitConfigViewModel(
    application: Application,
    private val packageName: String,
    private val appLimitRepository: AppLimitRepository
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(LimitConfigUiState(packageName = packageName))
    val uiState: StateFlow<LimitConfigUiState> = _uiState.asStateFlow()

    private val _usageState = MutableStateFlow(UsageState())
    val usageState: StateFlow<UsageState> = _usageState.asStateFlow()

    /** Settings as last loaded or saved. */
    private var savedSettings: LimitConfigUiState? = null

    private val installedAppsRepository = InstalledAppsRepository(application)
    private val usageCache = BulkUsageCache()

    init {
        // Fill the screen synchronously when the data is already in memory, so it is complete in
        // the frame it opens instead of re-composing in the middle of the slide-in.
        appLimitRepository.cachedLimit(packageName)?.let(::applyLimit)
        installedAppsRepository.cached()?.let { apps ->
            _uiState.value = _uiState.value.copy(availableRedirectApps = redirectCandidates(apps))
        }
        loadLimit()
        loadRedirectApps()
        startUsageMonitoring()
    }

    private fun redirectCandidates(apps: List<InstalledApp>): List<InstalledApp> {
        val ownPackage = getApplication<Application>().packageName
        return apps.filter { it.packageName != packageName && it.packageName != ownPackage }
    }

    private fun loadRedirectApps() {
        launchGuarded {
            val apps = redirectCandidates(installedAppsRepository.getInstalledApps())
            _uiState.value = _uiState.value.copy(availableRedirectApps = apps)
        }
    }

    private fun startUsageMonitoring() {
        launchGuarded {
            _usageState.subscriptionCount
                .map { it > 0 }
                .distinctUntilChanged()
                .collectLatest { isObserved ->
                    if (isObserved) {
                        // Usage may have grown while the screen was not shown.
                        usageCache.invalidate()
                        while (currentCoroutineContext().isActive) {
                            try {
                                updateUsageStats()
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Log.e("LimitConfigViewModel", "Could not read usage; trying again", error)
                            }
                            delay(LimitConfigConstants.REALTIME_UPDATE_INTERVAL_MS)
                        }
                    }
                }
            }
    }

    private suspend fun updateUsageStats() {
        withContext(Dispatchers.IO) {
            val state = _uiState.value
            val context = getApplication<Application>()
            val isHourlyMode = state.distributionMode == LimitDistributionMode.HOURLY
            
            val currentPeriod = TimePeriodUtils.getCurrentPeriodForMode(isHourlyMode)
            
            // Read UsageEvents once (reused while fresh), then derive every value from it.
            val (usageByPeriod, totalUsageToday) = usageCache.get(context, packageName, isHourlyMode, currentPeriod)

            val currentPeriodLimit = if (state.distributionMode == LimitDistributionMode.FULL_DAY) null
            else state.timePeriodLimits.find { it.period == currentPeriod && it.enabled }
            
            val usageSoFar = if (currentPeriodLimit != null) {
                usageByPeriod[currentPeriod] ?: 0
            } else {
                (totalUsageToday / LimitConfigConstants.MS_PER_SECOND).toInt()
            }
            val timeUntilEnd = TimePeriodUtils.getTimeRemainingInCurrentPeriod(isHourlyMode)
            
            val nextPeriodInfo = TimePeriodUtils.getNextEnabledPeriod(
                state.timePeriodLimits,
                isHourlyMode
            )
            
            val accumulatedCarryOver = if (state.distributionMode == LimitDistributionMode.FULL_DAY) 0
            else TimePeriodUtils.calculateCarryOverFromUsageMap(
                currentPeriod,
                state.timePeriodLimits,
                usageByPeriod,
                isHourlyMode
            )

            // The monitor's own decision function applied to the settings on screen (a preview of what a save enforces).
            val now = java.util.Calendar.getInstance()
            val dayOfWeek = now.get(java.util.Calendar.DAY_OF_WEEK)
            val secondOfDay = now.get(java.util.Calendar.HOUR_OF_DAY) * LimitConfigConstants.SECONDS_PER_HOUR +
                now.get(java.util.Calendar.MINUTE) * LimitConfigConstants.SECONDS_PER_MINUTE +
                now.get(java.util.Calendar.SECOND)
            val totalSeconds = (totalUsageToday / LimitConfigConstants.MS_PER_SECOND).toInt()
            val periodSeconds = usageByPeriod[currentPeriod] ?: 0
            val preview = com.oryvii.unscroll.data.AppLimit(
                packageName = packageName,
                appName = state.appName.ifBlank { packageName },
                dailyLimitDuration = state.dailyLimitSeconds * 1000L,
                restrictedSessions = state.sessions,
                enabledDays = state.enabledDays.toList(),
                timePeriodLimits = state.timePeriodLimits,
                distributionMode = state.distributionMode,
                enabled = true
            )
            val decision = QuotaPolicy.decide(
                preview, currentPeriod, dayOfWeek, secondOfDay, totalSeconds, periodSeconds, accumulatedCarryOver
            )
            val progress = decision.progress

            _usageState.value = UsageState(
                minRemainingSeconds = decision.minRemainingSeconds,
                blockReason = decision.blockReason,
                appliesNow = QuotaPolicy.dayRules(preview, currentPeriod, dayOfWeek, secondOfDay).appliesNow,
                progress = progress,
                usageSoFar = usageSoFar,
                totalUsageToday = totalUsageToday,
                timeUntilEnd = timeUntilEnd,
                currentPeriod = currentPeriod,
                nextPeriodLimit = nextPeriodInfo.first,
                nextPeriodStartTime = nextPeriodInfo.second,
                accumulatedCarryOver = accumulatedCarryOver
            )
        }
    }

    private fun applyLimit(limit: AppLimit) {
        val storedPeriodLimits = limit.timePeriodLimits.map { periodLimit ->
            if (periodLimit.period.isHourly()) {
                periodLimit.copy(
                    limitSeconds = periodLimit.limitSeconds.coerceIn(
                        0,
                        LimitConfigConstants.SECONDS_PER_HOUR
                    )
                )
            } else {
                periodLimit
            }
        }
        _uiState.value = _uiState.value.copy(
            appName = limit.appName,
            autoResumeEnabled = limit.autoResumeDelayMs > 0,
            autoResumeMinutes = if (limit.autoResumeDelayMs > 0) (limit.autoResumeDelayMs / 60000).toInt() else 5,
            dailyLimitSeconds = (limit.dailyLimitDuration / 1000).toInt(),
            sessions = limit.restrictedSessions,
            enabledDays = limit.enabledDays.toSet(),
            distributionMode = limit.distributionMode,
            redirectPackageName = limit.redirectPackageName,
            // A row without period quotas (an app just ticked in the picker) enforces none: showing the
            // defaults as enabled with 0 s would turn the next save into "blocked in every period".
            timePeriodLimits = if (storedPeriodLimits.isNotEmpty()) storedPeriodLimits
            else _uiState.value.timePeriodLimits.map { it.copy(enabled = false) },
            isLoading = false
        )
        savedSettings = _uiState.value.settings()
    }

    private fun loadLimit() {
        launchGuarded {
            // Retry rather than show the defaults as if they were this app's settings: saving them would overwrite
            // the real configuration. Until the read works the screen stays on its loading state (Save disabled).
            var limit: AppLimit? = null
            while (true) {
                try {
                    limit = appLimitRepository.getLimit(packageName)
                    break
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.e("LimitConfigViewModel", "Could not read the limit; trying again", error)
                    delay(LOAD_RETRY_MS)
                }
            }
            if (limit != null) {
                // Confirms the cached copy; never overwrite edits made since it was shown.
                if (!hasUnsavedChanges()) applyLimit(limit)
            } else {
                // Fetch app name if limit doesn't exist
                val pm = getApplication<Application>().packageManager
                val appName = try {
                    val appInfo = pm.getApplicationInfo(packageName, 0)
                    pm.getApplicationLabel(appInfo).toString().ifBlank { packageName }
                } catch (e: Exception) {
                    packageName
                }
                
                // App mới chưa có config → tự enable + distribute đều theo mode mặc định
                val defaultState = _uiState.value
                val defaultDistributed = distributeAllPeriods(
                    limits = defaultState.timePeriodLimits,
                    dailyLimitSeconds = defaultState.dailyLimitSeconds,
                    mode = defaultState.distributionMode
                )
                _uiState.value = defaultState.copy(
                    appName = appName,
                    timePeriodLimits = defaultDistributed,
                    isLoading = false
                )
                savedSettings = _uiState.value.settings()
            }
            // Trigger an immediate update after loading limit
            updateUsageStats()
        }
    }

    /** Only the fields that [saveConfig] persists. */
    private fun LimitConfigUiState.settings() = copy(
        appName = "", packageName = "", availableRedirectApps = emptyList(), isLoading = false, isSaving = false
    )

    fun hasUnsavedChanges(): Boolean {
        val saved = savedSettings ?: return false
        return _uiState.value.settings() != saved
    }

    fun updateAutoResume(enabled: Boolean, minutes: Int = _uiState.value.autoResumeMinutes) {
        _uiState.value = _uiState.value.copy(autoResumeEnabled = enabled, autoResumeMinutes = minutes.coerceIn(1, 120))
    }

    /** Daily limit before the current drag started; null when no drag is in progress. */
    private var dailyLimitBeforeDrag: Int? = null

    /** A slider drag step: only the number moves. The period quotas follow once, in [finishDailyLimitChange]. */
    fun updateDailyLimit(seconds: Int) {
        val state = _uiState.value
        if (dailyLimitBeforeDrag == null) dailyLimitBeforeDrag = state.dailyLimitSeconds
        _uiState.value = state.copy(
            dailyLimitSeconds = seconds.coerceIn(
                LimitConfigConstants.MIN_DAILY_LIMIT_MINUTES * LimitConfigConstants.SECONDS_PER_MINUTE,
                LimitConfigConstants.MAX_DAILY_LIMIT_MINUTES * LimitConfigConstants.SECONDS_PER_MINUTE
            )
        )
    }

    /**
     * The drag ended (or a preset was tapped): compare with the value before it started. Redistributing at every
     * step would shrink the quotas on the way down, so dragging to 0 ("no daily limit") would leave tiny ones.
     */
    fun finishDailyLimitChange() {
        val before = dailyLimitBeforeDrag ?: return
        dailyLimitBeforeDrag = null
        val state = _uiState.value
        // Chỉ tự động redistribute khi GIẢM daily limit, khi TĂNG thì giữ nguyên
        _uiState.value = state.copy(
            timePeriodLimits = LimitDistributionPolicy.afterDailyLimitChange(
                limits = state.timePeriodLimits,
                previousDailyLimitSeconds = before,
                newDailyLimitSeconds = state.dailyLimitSeconds,
                mode = state.distributionMode
            )
        )
    }

    fun setDailyLimit(seconds: Int) {
        updateDailyLimit(seconds)
        finishDailyLimitChange()
    }

    fun addSession(startMinute: Int, endMinute: Int) {
        val newSession = Session(startMinute, endMinute)
        if (!newSession.isValid()) return
        if (_uiState.value.sessions.any { existing ->
                newSession.overlaps(existing)
            }
        ) return
        val currentSessions = (_uiState.value.sessions + newSession).sortedBy { it.startTime }
        _uiState.value = _uiState.value.copy(sessions = currentSessions)
    }
    
    fun removeSession(session: Session) {
        val currentSessions = _uiState.value.sessions - session
        _uiState.value = _uiState.value.copy(sessions = currentSessions)
    }
    
    fun updateTimePeriodLimit(updatedLimit: TimePeriodLimit) {
        val state = _uiState.value
        val previousLimit = state.timePeriodLimits.find { it.period == updatedLimit.period }
        // Setting an enabled period's quota to 0 in the dialog would block the app for the whole period:
        // it means "no quota", i.e. off.
        if (updatedLimit.enabled && updatedLimit.limitSeconds == 0 && previousLimit?.enabled == true) {
            updateTimePeriodLimit(updatedLimit.copy(enabled = false))
            return
        }
        
        // Khi bật period (false → true) và limitSeconds = 0, tự động gán phần thời gian còn lại
        val limitWithAutoFill = if (
            updatedLimit.enabled &&
            previousLimit?.enabled == false &&
            updatedLimit.limitSeconds == 0
        ) {
            val mode = state.distributionMode
            val otherEnabledSum = state.timePeriodLimits
                .filter { it.period != updatedLimit.period && it.enabled && it.matchesMode(mode) }
                .sumOf { it.limitSeconds }
            val remaining = if (state.dailyLimitSeconds <= 0) LimitDistributionPolicy.QUOTA_WITHOUT_DAILY_LIMIT_SECONDS
                else (state.dailyLimitSeconds - otherEnabledSum).coerceAtLeast(0)
            val autoSeconds = if (updatedLimit.period.isHourly()) {
                remaining.coerceAtMost(LimitConfigConstants.SECONDS_PER_HOUR)
            } else {
                remaining
            }
            updatedLimit.copy(limitSeconds = autoSeconds)
        } else {
            updatedLimit
        }

        val otherAllocated = state.timePeriodLimits
            .filter { it.period != updatedLimit.period && it.enabled && it.matchesMode(state.distributionMode) }
            .sumOf { it.limitSeconds.toLong() }
        val normalizedLimit = limitWithAutoFill.copy(limitSeconds = LimitDistributionPolicy.clampPeriodSeconds(
            limitWithAutoFill.limitSeconds, state.dailyLimitSeconds, otherAllocated,
            limitWithAutoFill.period.isHourly()
        ))
        val updatedLimits = state.timePeriodLimits.map { 
            if (it.period == normalizedLimit.period) normalizedLimit else it
        }
        // Switching a period on when the others already use the whole daily limit would store it as enabled
        // with 0 seconds, which the monitor enforces as "blocked for the whole period": share the limit out again.
        val switchedOnWithoutRoom = normalizedLimit.enabled && previousLimit?.enabled == false &&
            normalizedLimit.limitSeconds == 0 && state.dailyLimitSeconds > 0
        _uiState.value = state.copy(
            timePeriodLimits = if (switchedOnWithoutRoom) makeRoomFor(normalizedLimit.period, updatedLimits, state)
            else updatedLimits
        )
    }

    /**
     * The daily limit is fully used and [period] was just switched on: take half of the largest other quota for it,
     * leaving the user's other splits alone. With nothing big enough to halve, share the limit out evenly.
     */
    private fun makeRoomFor(
        period: TimePeriod,
        limits: List<TimePeriodLimit>,
        state: LimitConfigUiState
    ): List<TimePeriodLimit> {
        val donor = limits.filter { it.period != period && it.enabled && it.matchesMode(state.distributionMode) }
            .maxByOrNull { it.limitSeconds }
        if (donor == null || donor.limitSeconds < 2 * LimitConfigConstants.SECONDS_PER_MINUTE) {
            return LimitDistributionPolicy.distribute(limits, state.dailyLimitSeconds, state.distributionMode)
        }
        val share = donor.limitSeconds / 2
        return limits.map {
            when (it.period) {
                period -> it.copy(limitSeconds = share)
                donor.period -> it.copy(limitSeconds = donor.limitSeconds - share)
                else -> it
            }
        }
    }

    private fun TimePeriodLimit.matchesMode(mode: LimitDistributionMode): Boolean {
        return when (mode) {
            LimitDistributionMode.SESSIONS -> period.isSession()
            LimitDistributionMode.HOURLY -> period.isHourly()
            LimitDistributionMode.FULL_DAY -> false
        }
    }
    
    /** Toggle a day (Calendar.SUNDAY=1 .. SATURDAY=7). Empty set = all days. */
    fun toggleDay(day: Int) {
        val current = _uiState.value.enabledDays
        val allDays = LimitConfigConstants.WEEK_DAY_ORDER.toSet()
        val newSet = when {
            current.isEmpty() -> current + allDays - day // "all days" -> deselect this day
            current.contains(day) -> if (current.size == 1) current else current - day
            else -> {
                val added = current + day
                if (added.size == 7) emptySet() else added // all 7 -> treat as "all days"
            }
        }
        _uiState.value = _uiState.value.copy(enabledDays = newSet)
    }

    /** Set enabled days from preset: empty = all, or list of Calendar day-of-week. */
    fun setEnabledDays(days: List<Int>) {
        _uiState.value = _uiState.value.copy(
            enabledDays = if (days.size == 7) emptySet() else days.toSet()
        )
    }

    fun setDistributionMode(mode: LimitDistributionMode) {
        val state = _uiState.value
        // Tapping the chip of the mode already selected must not switch every period on and wipe the custom quotas.
        if (mode == state.distributionMode) return
        val updatedLimits = if (mode != LimitDistributionMode.FULL_DAY) {
            // Tự động enable tất cả period và chia đều ngay khi chọn mode
            distributeAllPeriods(state.timePeriodLimits, state.dailyLimitSeconds, mode)
        } else {
            state.timePeriodLimits
        }
        _uiState.value = state.copy(
            distributionMode = mode,
            timePeriodLimits = updatedLimits
        )
    }

    /** Enable tất cả period phù hợp với mode và phân phối đều daily limit */
    private fun distributeAllPeriods(
        limits: List<TimePeriodLimit>,
        dailyLimitSeconds: Int,
        mode: LimitDistributionMode
    ): List<TimePeriodLimit> {
        val allEnabled = limits.map { limit ->
            if (limit.period.matchesMode(mode)) limit.copy(enabled = true) else limit
        }
        return LimitDistributionPolicy.distribute(allEnabled, dailyLimitSeconds, mode)
    }

    fun selectRedirectApp(packageName: String?) {
        _uiState.value = _uiState.value.copy(redirectPackageName = packageName)
    }

    fun toggleAllPeriods(enable: Boolean) {
        val state = _uiState.value
        val mode = state.distributionMode
        val enabledLimits = state.timePeriodLimits.map { limit ->
            if (limit.period.matchesMode(mode)) {
                limit.copy(enabled = enable)
            } else {
                limit
            }
        }
        val finalLimits = if (enable) {
            // Phân phối đều daily limit cho các period vừa bật
            LimitDistributionPolicy.distribute(enabledLimits, state.dailyLimitSeconds, mode)
        } else {
            enabledLimits
        }
        _uiState.value = state.copy(timePeriodLimits = finalLimits)
    }

    fun toggleAllAutoSkip(enable: Boolean) {
        val mode = _uiState.value.distributionMode
        val updatedLimits = _uiState.value.timePeriodLimits.map { limit ->
            if (limit.period.matchesMode(mode)) {
                limit.copy(autoSkipIfNotUsed = enable)
            } else {
                limit
            }
        }
        _uiState.value = _uiState.value.copy(timePeriodLimits = updatedLimits)
    }

    fun distributeTimeEvenly() {
        val state = _uiState.value
        if (state.distributionMode == LimitDistributionMode.FULL_DAY) return
        val updatedLimits = LimitDistributionPolicy.distribute(
            state.timePeriodLimits,
            state.dailyLimitSeconds,
            state.distributionMode
        )
        
        _uiState.value = _uiState.value.copy(timePeriodLimits = updatedLimits)
    }

    private fun TimePeriod.matchesMode(mode: LimitDistributionMode): Boolean {
        return when (mode) {
            LimitDistributionMode.SESSIONS -> this.isSession()
            LimitDistributionMode.HOURLY -> this.isHourly()
            LimitDistributionMode.FULL_DAY -> false
        }
    }

    fun saveConfig(onSaved: () -> Unit, onError: () -> Unit) {
        if (_uiState.value.isSaving) return
        finishDailyLimitChange() // a drag still in progress (or cancelled) must not leave the quotas behind
        _uiState.value = _uiState.value.copy(isSaving = true)
        launchGuarded {
            try {
                val state = _uiState.value
                val currentLimit = appLimitRepository.getLimit(packageName)

                val updatedLimit = if (currentLimit != null) {
                    currentLimit.copy(
                        autoResumeDelayMs = if (state.autoResumeEnabled) state.autoResumeMinutes * 60_000L else 0,
                        resumeAt = if (!currentLimit.enabled && state.autoResumeEnabled) {
                            if (currentLimit.autoResumeDelayMs == state.autoResumeMinutes * 60_000L) {
                                currentLimit.resumeAt ?: (System.currentTimeMillis() + state.autoResumeMinutes * 60_000L)
                            } else System.currentTimeMillis() + state.autoResumeMinutes * 60_000L
                        } else null,
                        dailyLimitDuration = state.dailyLimitSeconds * 1000L,
                        restrictedSessions = state.sessions,
                        enabledDays = state.enabledDays.toList(),
                        timePeriodLimits = state.timePeriodLimits,
                        distributionMode = state.distributionMode,
                        redirectPackageName = state.redirectPackageName,
                        lastModified = System.currentTimeMillis()
                    )
                } else {
                    AppLimit(
                        packageName = packageName,
                        appName = state.appName,
                        autoResumeDelayMs = if (state.autoResumeEnabled) state.autoResumeMinutes * 60_000L else 0,
                        dailyLimitDuration = state.dailyLimitSeconds * 1000L,
                        restrictedSessions = state.sessions,
                        enabledDays = state.enabledDays.toList(),
                        timePeriodLimits = state.timePeriodLimits,
                        distributionMode = state.distributionMode,
                        redirectPackageName = state.redirectPackageName,
                        lastModified = System.currentTimeMillis()
                    )
                }

                if (!updatedLimit.isValid()) {
                    Log.e(
                        LimitConfigConstants.TAG_LIMIT_CONFIG,
                        "${LimitConfigConstants.MSG_INVALID_APP_LIMIT}: $updatedLimit"
                    )
                    onError()
                    return@launchGuarded
                }

                appLimitRepository.upsertLimit(updatedLimit)
                _uiState.value = _uiState.value.copy(isSaving = false)
                savedSettings = _uiState.value.settings()
                onSaved()
            } catch (error: Exception) {
                Log.e(LimitConfigConstants.TAG_LIMIT_CONFIG, "Failed to save app limit", error)
                onError()
            } finally {
                _uiState.value = _uiState.value.copy(isSaving = false)
            }
        }
    }
}

class LimitConfigViewModelFactory(
    private val application: Application,
    private val packageName: String,
    private val appLimitRepository: AppLimitRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(LimitConfigViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return LimitConfigViewModel(application, packageName, appLimitRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
