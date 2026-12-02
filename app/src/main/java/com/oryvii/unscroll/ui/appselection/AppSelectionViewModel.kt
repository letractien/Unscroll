package com.oryvii.unscroll.ui.appselection

import com.oryvii.unscroll.util.launchGuarded
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.oryvii.unscroll.data.AppLimit
import com.oryvii.unscroll.data.AppLimitRepository
import com.oryvii.unscroll.data.InstalledApp
import com.oryvii.unscroll.data.InstalledAppsRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.util.Log
import androidx.compose.runtime.Immutable
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants


@Immutable
data class AppSelectionUiState(
    val apps: List<InstalledApp> = emptyList(),
    val selectedPackageNames: Set<String> = emptySet(),
    val isLoading: Boolean = true,
    val totalAppsCount: Int = 0
)

class AppSelectionViewModel(
    private val installedAppsRepository: InstalledAppsRepository,
    private val appLimitRepository: AppLimitRepository
) : ViewModel() {

    private val _installedApps = MutableStateFlow(installedAppsRepository.cached().orEmpty())
    private val _isLoading = MutableStateFlow(installedAppsRepository.cached() == null)
    val uiState: StateFlow<AppSelectionUiState> = combine(
        _installedApps,
        appLimitRepository.allLimits,
        _isLoading
    ) { apps, limits, isLoading ->
        AppSelectionUiState(
            apps = apps,
            selectedPackageNames = limits.filter { it.enabled }.map { it.packageName }.toSet(),
            isLoading = isLoading,
            totalAppsCount = apps.size
        )
    }
    .flowOn(Dispatchers.Default)
    .catch { error ->
        android.util.Log.e("AppSelectionViewModel", "Could not combine the app list", error)
        emit(AppSelectionUiState(apps = _installedApps.value, selectedPackageNames = emptySet(), isLoading = false, totalAppsCount = _installedApps.value.size))
    }
    .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        // Built from the caches so the screen is complete in the frame it opens, not mid-transition.
        initialValue = AppSelectionUiState(
            apps = _installedApps.value,
            selectedPackageNames = appLimitRepository.cachedLimits().orEmpty()
                .filter { it.enabled }.map { it.packageName }.toSet(),
            isLoading = _isLoading.value,
            totalAppsCount = _installedApps.value.size
        )
    )

    init {
        loadInstalledApps()
    }

    private fun loadInstalledApps() {
        launchGuarded {
            try {
                _installedApps.value = runCatching {
                    // Returns the cache refreshed by MainActivity.onStart, or loads it the first time.
                    installedAppsRepository.getInstalledApps()
                }.getOrElse { error ->
                    Log.e("AppSelectionViewModel", "Failed to load installed apps", error)
                    _installedApps.value
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    /** Emits the app name when a pause is refused because today's pauses are used up. */
    val pauseRejected = MutableSharedFlow<String>(extraBufferCapacity = 1)

    fun toggleAppSelection(app: InstalledApp, isSelected: Boolean) {
        launchGuarded {
            val existingLimit = appLimitRepository.getLimit(app.packageName)
            if (existingLimit != null) {
                if (!appLimitRepository.setEnabled(app.packageName, isSelected)) {
                    pauseRejected.tryEmit(app.label)
                }
                return@launchGuarded
            }
            val updatedLimit = if (isSelected) {
                // Add default limit if it doesn't exist
                AppLimit(
                    packageName = app.packageName,
                    appName = app.label.ifBlank { app.packageName },
                    dailyLimitDuration = LimitConfigConstants.DEFAULT_DAILY_LIMIT_MS,
                    enabled = true,
                    lastModified = System.currentTimeMillis()
                )
            } else {
                null
            }

            if (updatedLimit != null) {
                if (updatedLimit.isValid()) {
                    appLimitRepository.upsertLimit(updatedLimit)
                } else {
                    Log.e("AppSelectionViewModel", "Invalid AppLimit during toggle")
                }
            }
        }
    }
}

class AppSelectionViewModelFactory(
    private val installedAppsRepository: InstalledAppsRepository,
    private val appLimitRepository: AppLimitRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AppSelectionViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return AppSelectionViewModel(installedAppsRepository, appLimitRepository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
