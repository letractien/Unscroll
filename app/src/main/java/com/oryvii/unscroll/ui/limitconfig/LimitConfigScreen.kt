package com.oryvii.unscroll.ui.limitconfig

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.Session
import com.oryvii.unscroll.data.TimePeriod
import com.oryvii.unscroll.data.TimePeriodLimit
import com.oryvii.unscroll.data.LimitDistributionMode
import com.oryvii.unscroll.data.InstalledApp
import com.oryvii.unscroll.ui.components.AppIcon
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.platform.LocalContext
import com.oryvii.unscroll.util.QuotaPolicy
import com.oryvii.unscroll.util.TimePeriodUtils
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LimitConfigScreen(
    viewModel: LimitConfigViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val usageState by viewModel.usageState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val saveErrorMessage = stringResource(R.string.save_error)
    var periodsExpanded by rememberSaveable { mutableStateOf(false) }
    var blockedTimesExpanded by rememberSaveable { mutableStateOf(false) }
    var showUnsavedDialog by rememberSaveable { mutableStateOf(false) }
    val save = {
        viewModel.saveConfig(
            onSaved = onNavigateBack,
            onError = {
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(message = saveErrorMessage)
                }
            }
        )
    }
    // Leaving silently used to drop edits such as switching auto-resume off.
    val requestBack = {
        if (viewModel.hasUnsavedChanges()) showUnsavedDialog = true else onNavigateBack()
    }
    BackHandler(enabled = !uiState.isSaving) { requestBack() }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = { Text(stringResource(R.string.unsaved_changes_title)) },
            text = { Text(stringResource(R.string.unsaved_changes_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showUnsavedDialog = false
                    save()
                }) { Text(stringResource(R.string.save_button)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showUnsavedDialog = false
                    onNavigateBack()
                }) { Text(stringResource(R.string.discard_button)) }
            }
        )
    }

    val distributionMode = uiState.distributionMode
    val filteredLimits = remember(uiState.timePeriodLimits, distributionMode) {
        when (distributionMode) {
            LimitDistributionMode.SESSIONS -> uiState.timePeriodLimits.filter { it.period.isSession() }
            LimitDistributionMode.HOURLY -> uiState.timePeriodLimits.filter { it.period.isHourly() }
            LimitDistributionMode.FULL_DAY -> emptyList()
        }
    }
    
    // Calculate total used seconds ONCE
    val totalUsedSeconds = remember(filteredLimits) {
        filteredLimits.filter { it.enabled }.sumOf { it.limitSeconds }
    }
    
    val chunks = remember(filteredLimits) { filteredLimits.chunked(2) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { 
                    Text(
                        stringResource(R.string.app_settings_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    ) 
                },
                navigationIcon = {
                    IconButton(onClick = requestBack, enabled = !uiState.isSaving) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack, 
                            contentDescription = stringResource(R.string.back_content_description)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimensionResource(R.dimen.spacing_normal))
                    .padding(top = dimensionResource(R.dimen.spacing_small), bottom = dimensionResource(R.dimen.spacing_normal))
            ) {
                Button(
                    onClick = { save() },
                    enabled = !uiState.isLoading && !uiState.isSaving &&
                        (!uiState.autoResumeEnabled || uiState.autoResumeMinutes in 1..1440),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dimensionResource(R.dimen.button_height_large)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium))
                ) {
                    if (uiState.isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(
                            stringResource(R.string.save_button),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = dimensionResource(R.dimen.spacing_normal)),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_normal))
        ) {
            if (uiState.isLoading) {
                item {
                    Box(
                        modifier = Modifier.fillParentMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else {
            item {
                AppLimitSummaryCard(
                    appName = uiState.appName,
                    packageName = uiState.packageName,
                    dailyLimitSeconds = uiState.dailyLimitSeconds,
                    usageState = usageState
                )
            }

            // Daily Limit Section
            item {
                val mode = uiState.distributionMode
                val enabledPeriods = uiState.timePeriodLimits.filter { limit: TimePeriodLimit -> 
                    limit.enabled && when (mode) {
                        LimitDistributionMode.SESSIONS -> limit.period.isSession()
                        LimitDistributionMode.HOURLY -> limit.period.isHourly()
                        LimitDistributionMode.FULL_DAY -> false
                    }
                }
                val totalAllocatedSeconds = enabledPeriods.sumOf { it.limitSeconds }
                val maxAllocatable = if (mode == LimitDistributionMode.HOURLY) {
                    minOf(uiState.dailyLimitSeconds, enabledPeriods.size * LimitConfigConstants.SECONDS_PER_HOUR)
                } else {
                    uiState.dailyLimitSeconds
                }
                val needsDistribute = enabledPeriods.isNotEmpty() &&
                    mode != LimitDistributionMode.FULL_DAY &&
                    (maxAllocatable - totalAllocatedSeconds >= LimitConfigConstants.SECONDS_PER_MINUTE)

                DailyLimitCard(
                    dailyLimitSeconds = uiState.dailyLimitSeconds,
                    onLimitChange = { viewModel.updateDailyLimit(it) },
                    onDistributeTime = {
                        if (enabledPeriods.isNotEmpty()) {
                            viewModel.distributeTimeEvenly()
                        }
                    },
                    hasEnabledPeriods = enabledPeriods.isNotEmpty(),
                    showDistributeAction = false,
                    needsDistribute = needsDistribute
                )
            }

            // Weekly schedule - which days to apply limit
            item {
                WeeklyScheduleCard(
                    enabledDays = uiState.enabledDays,
                    onToggleDay = { viewModel.toggleDay(it) },
                    onPresetAllDays = { viewModel.setEnabledDays(emptyList()) },
                    onPresetWeekdays = { viewModel.setEnabledDays(listOf(2, 3, 4, 5, 6)) },
                    onPresetWeekends = { viewModel.setEnabledDays(listOf(1, 7)) }
                )
            }
            
            // Time Period Settings Section
            // Variables are now hoisted to the top level Composable scope
            
            // 1. Header & Mode Switch & Period List - All in one Card for "Grouped" look
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(
                        defaultElevation = dimensionResource(R.dimen.card_elevation_medium)
                    ),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large))
                    // Animation removed to improve performance with many items
                ) {
                    Column(
                        modifier = Modifier.padding(dimensionResource(R.dimen.spacing_large))
                    ) {
                        // Title - Centered
                        Text(
                            text = stringResource(R.string.time_period_settings_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().padding(bottom = dimensionResource(R.dimen.spacing_medium)),
                            textAlign = TextAlign.Start
                        )
                        
                        // Mode Switch
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = dimensionResource(R.dimen.spacing_normal)),
                            horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
                        ) {
                            FilterChip(
                                selected = uiState.distributionMode == LimitDistributionMode.FULL_DAY,
                                onClick = { viewModel.setDistributionMode(LimitDistributionMode.FULL_DAY) },
                                label = {
                                    Text(
                                        stringResource(R.string.mode_full_day),
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(LimitConfigConstants.CORNER_RADIUS_PILL)
                            )
                            FilterChip(
                                selected = uiState.distributionMode == LimitDistributionMode.SESSIONS,
                                onClick = { viewModel.setDistributionMode(LimitDistributionMode.SESSIONS) },
                                label = { 
                                    Text(
                                        stringResource(R.string.mode_sessions),
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    ) 
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(LimitConfigConstants.CORNER_RADIUS_PILL)
                            )
                            FilterChip(
                                selected = uiState.distributionMode == LimitDistributionMode.HOURLY,
                                onClick = { viewModel.setDistributionMode(LimitDistributionMode.HOURLY) },
                                label = { 
                                    Text(
                                        stringResource(R.string.mode_hourly),
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    ) 
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(LimitConfigConstants.CORNER_RADIUS_PILL)
                            )
                        }

                        if (filteredLimits.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { periodsExpanded = !periodsExpanded },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium))
                            ) {
                                Text(
                                    text = stringResource(
                                        if (periodsExpanded) R.string.hide_period_details else R.string.customize_periods
                                    ),
                                    modifier = Modifier.weight(1f),
                                    textAlign = TextAlign.Start,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = if (periodsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = null
                                )
                            }
                            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_small)))
                        }
                         
                        // Enable/Disable All Button
                        if (filteredLimits.isNotEmpty() && periodsExpanded) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = dimensionResource(R.dimen.spacing_small)),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val anyEnabled = filteredLimits.any { it.enabled }

                                TextButton(
                                    onClick = { viewModel.distributeTimeEvenly() },
                                    enabled = anyEnabled,
                                    contentPadding = PaddingValues(
                                        horizontal = 0.dp,
                                        vertical = 0.dp
                                    ),
                                    modifier = Modifier.heightIn(min = 32.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.distribute_time),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (anyEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                    )
                                }

                                TextButton(
                                    onClick = { viewModel.toggleAllPeriods(!anyEnabled) },
                                    contentPadding = PaddingValues(
                                        horizontal = 0.dp,
                                        vertical = 0.dp
                                    ),
                                    modifier = Modifier.heightIn(min = 32.dp)
                                ) {
                                    Text(
                                        text = if (anyEnabled) stringResource(R.string.disable_all) else stringResource(R.string.enable_all),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                        
                        // Unused time of a period either rolls into the next one or is dropped.
                        if (filteredLimits.isNotEmpty() && periodsExpanded) {
                            val enabledPeriods = filteredLimits.filter { it.enabled }
                            val carriesOver = enabledPeriods.isNotEmpty() && enabledPeriods.none { it.autoSkipIfNotUsed }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = dimensionResource(R.dimen.spacing_small)),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.carry_over_unused),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = carriesOver,
                                    enabled = enabledPeriods.isNotEmpty(),
                                    onCheckedChange = { carry -> viewModel.toggleAllAutoSkip(!carry) }
                                )
                            }
                        }

                        // Limits List (Column based - optimized with keys)
                        if (filteredLimits.isNotEmpty() && periodsExpanded) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
                            ) {
                                if (distributionMode == LimitDistributionMode.SESSIONS) {
                                    filteredLimits.forEach { periodLimit ->
                                        key(periodLimit.period) {
                                            val otherPeriodsSum = if (periodLimit.enabled) totalUsedSeconds - periodLimit.limitSeconds else totalUsedSeconds
                                            val safeMaxSeconds = (uiState.dailyLimitSeconds - otherPeriodsSum).coerceAtLeast(0)
                                            
                                            TimePeriodCard(
                                                periodLimit = periodLimit,
                                                maxSecondsPerPeriod = safeMaxSeconds,
                                                onUpdate = { viewModel.updateTimePeriodLimit(it) }
                                            )
                                        }
                                    }
                                } else if (distributionMode == LimitDistributionMode.HOURLY) {
                                    // Use chunked loop for manual grid
                                    chunks.forEach { rowLimits ->
                                        key(rowLimits.map { it.period }) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))) {
                                                rowLimits.forEach { periodLimit ->
                                                    val otherHourlySum = if (periodLimit.enabled) totalUsedSeconds - periodLimit.limitSeconds else totalUsedSeconds
                                                    val safeMaxHourlySeconds = minOf(
                                                        (uiState.dailyLimitSeconds - otherHourlySum).coerceAtLeast(0),
                                                        LimitConfigConstants.SECONDS_PER_HOUR
                                                    )
                                                    
                                                    Box(modifier = Modifier.weight(1f)) {
                                                        HourlyPeriodCard(
                                                            periodLimit = periodLimit,
                                                            maxSecondsPerPeriod = safeMaxHourlySeconds,
                                                            onUpdate = { viewModel.updateTimePeriodLimit(it) }
                                                        )
                                                    }
                                                }
                                                if (rowLimits.size < 2) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            
            // Block Schedules Section
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(
                        defaultElevation = dimensionResource(R.dimen.card_elevation_medium)
                    ),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large))
                ) {
                    Column(modifier = Modifier.padding(dimensionResource(R.dimen.spacing_large))) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { blockedTimesExpanded = !blockedTimesExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.block_schedules_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.sessions.isNotEmpty()) {
                                Text(
                                    text = uiState.sessions.size.toString(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_small)))
                            }
                            Icon(
                                imageVector = if (blockedTimesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (blockedTimesExpanded) {
                            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))

                            AddBlockScheduleCard(
                                existingSessions = uiState.sessions,
                                onAdd = { start, end -> viewModel.addSession(start, end) }
                            )

                            if (uiState.sessions.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))
                                uiState.sessions.forEach { session ->
                                    BlockScheduleItem(
                                        session = session,
                                        onDelete = { viewModel.removeSession(session) }
                                    )
                                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_small)))
                                }
                            }
                        }
                    }
                }
            }

            item {
                RedirectAppCard(
                    selectedPackageName = uiState.redirectPackageName,
                    availableApps = uiState.availableRedirectApps,
                    onSelect = viewModel::selectRedirectApp
                )
            }

            // Pausing is a secondary option, so it comes after the limit itself.
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(
                        defaultElevation = dimensionResource(R.dimen.card_elevation_medium)
                    ),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimensionResource(R.dimen.spacing_large))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = dimensionResource(R.dimen.spacing_medium))
                            ) {
                                Text(
                                    text = stringResource(R.string.auto_resume_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.auto_resume_desc,
                                        LimitConfigConstants.MAX_PAUSES_PER_DAY,
                                        LimitConfigConstants.MAX_PAUSES_PER_DAY
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.autoResumeEnabled,
                                onCheckedChange = { viewModel.updateAutoResume(it) }
                            )
                        }

                        AnimatedVisibility(visible = uiState.autoResumeEnabled) {
                            Column(
                                modifier = Modifier.padding(top = dimensionResource(R.dimen.spacing_normal)),
                                verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
                            ) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(bottom = dimensionResource(R.dimen.spacing_small)),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.resume_after),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val currentMin = uiState.autoResumeMinutes.coerceIn(1, 120)
                                    val displayDuration = if (currentMin >= 60) {
                                        val h = currentMin / 60
                                        val m = currentMin % 60
                                        if (m == 0) "${h}h" else "${h}h ${m}m"
                                    } else {
                                        "${currentMin} min"
                                    }
                                    Text(
                                        text = displayDuration,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = uiState.autoResumeMinutes.coerceIn(1, 120).toFloat(),
                                    onValueChange = { viewModel.updateAutoResume(true, it.roundToInt()) },
                                    valueRange = 1f..120f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
                                ) {
                                    listOf(5, 15, 30, 60).forEach { preset ->
                                        val label = if (preset >= 60) "${preset / 60}h" else "${preset}m"
                                        QuickPresetChip(
                                            label = label,
                                            isSelected = uiState.autoResumeMinutes == preset,
                                            onClick = { viewModel.updateAutoResume(true, preset) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
             
            item { Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_large))) }
            }
        }
    }
}

@Composable
private fun AppLimitSummaryCard(
    appName: String,
    packageName: String,
    dailyLimitSeconds: Int,
    usageState: UsageState
) {
    val usedSeconds = (usageState.totalUsageToday / LimitConfigConstants.MS_PER_SECOND).toInt()
    val hasDailyLimit = dailyLimitSeconds > 0
    val remainingSeconds = (dailyLimitSeconds - usedSeconds).coerceAtLeast(0)
    val progress = if (hasDailyLimit) {
        (usedSeconds.toFloat() / dailyLimitSeconds).coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dimensionResource(R.dimen.spacing_large))
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(
                    packageName = packageName,
                    contentDescription = appName,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_normal)))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (!hasDailyLimit) {
                            stringResource(R.string.no_daily_limit)
                        } else if (remainingSeconds == 0) {
                            stringResource(R.string.quota_exceeded)
                        } else {
                            stringResource(R.string.remaining_summary, formatDuration(remainingSeconds))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (hasDailyLimit && remainingSeconds == 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dimensionResource(R.dimen.progress_bar_height)),
                color = if (progress >= 1f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
            )
            if (!hasDailyLimit) {
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_small)))
                Text(
                    text = stringResource(R.string.used_today_summary, formatDuration(usedSeconds)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                )
            }
        }
    }
}

@Composable
private fun RedirectAppCard(
    selectedPackageName: String?,
    availableApps: List<InstalledApp>,
    onSelect: (String?) -> Unit
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val selectedApp = remember(selectedPackageName, availableApps) {
        availableApps.find { it.packageName == selectedPackageName }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(
            defaultElevation = dimensionResource(R.dimen.card_elevation_medium)
        ),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large))
    ) {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.spacing_large))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_small)))
                Text(
                    text = stringResource(R.string.redirect_app_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))

            if (selectedPackageName != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimensionResource(R.dimen.spacing_medium)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(
                            packageName = selectedPackageName,
                            contentDescription = null,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(MaterialTheme.shapes.small)
                        )
                        Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_medium)))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedApp?.label
                                    ?: stringResource(R.string.redirect_app_unavailable),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onSelect(null) }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.clear_redirect_app)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_small)))
            }

            OutlinedButton(
                onClick = { showPicker = true },
                modifier = Modifier.fillMaxWidth(),
                enabled = availableApps.isNotEmpty()
            ) {
                Text(
                    stringResource(
                        if (selectedPackageName == null) R.string.choose_redirect_app
                        else R.string.change_redirect_app
                    )
                )
            }
        }
    }

    if (showPicker) {
        RedirectAppPickerDialog(
            apps = availableApps,
            selectedPackageName = selectedPackageName,
            onSelect = {
                onSelect(it)
                showPicker = false
            },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun RedirectAppPickerDialog(
    apps: List<InstalledApp>,
    selectedPackageName: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filteredApps = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter { it.label.contains(query, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_redirect_app)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.search_placeholder)) },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null)
                    },
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_small)))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(app.packageName) }
                                .padding(vertical = dimensionResource(R.dimen.spacing_small)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(
                                packageName = app.packageName,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(MaterialTheme.shapes.small)
                            )
                            Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_medium)))
                            Text(
                                text = app.label,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            RadioButton(
                                selected = app.packageName == selectedPackageName,
                                onClick = { onSelect(app.packageName) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun DailyLimitCard(
    dailyLimitSeconds: Int,
    onLimitChange: (Int) -> Unit,
    onDistributeTime: () -> Unit,
    hasEnabledPeriods: Boolean,
    showDistributeAction: Boolean,
    needsDistribute: Boolean = false
) {
    var showNoPeriodWarning by remember { mutableStateOf(false) }
    
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = dimensionResource(R.dimen.card_elevation_medium)
        ),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large))
    ) {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.spacing_large))) {
            // Header
            Text(
                text = stringResource(R.string.daily_usage_limit),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start
            )
            
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))
            
            // Time display with presets on same line
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                ),
                shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(dimensionResource(R.dimen.spacing_normal))
                ) {
                    // Time and /day
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = formatDuration(dailyLimitSeconds),
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.per_day),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(bottom = dimensionResource(R.dimen.spacing_tiny))
                        )
                    }
                    
                    Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_small)))
                    
                    // Quick preset buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
                    ) {
                        QuickPresetChip(
                            label = stringResource(R.string.preset_30m),
                            isSelected = dailyLimitSeconds == LimitConfigConstants.PRESET_30_MINUTES * LimitConfigConstants.SECONDS_PER_MINUTE,
                            onClick = { onLimitChange(LimitConfigConstants.PRESET_30_MINUTES * LimitConfigConstants.SECONDS_PER_MINUTE) },
                            modifier = Modifier.weight(1f)
                        )
                        QuickPresetChip(
                            label = stringResource(R.string.preset_1h),
                            isSelected = dailyLimitSeconds == LimitConfigConstants.PRESET_1_HOUR * LimitConfigConstants.SECONDS_PER_MINUTE,
                            onClick = { onLimitChange(LimitConfigConstants.PRESET_1_HOUR * LimitConfigConstants.SECONDS_PER_MINUTE) },
                            modifier = Modifier.weight(1f)
                        )
                        QuickPresetChip(
                            label = stringResource(R.string.preset_2h),
                            isSelected = dailyLimitSeconds == LimitConfigConstants.PRESET_2_HOURS * LimitConfigConstants.SECONDS_PER_MINUTE,
                            onClick = { onLimitChange(LimitConfigConstants.PRESET_2_HOURS * LimitConfigConstants.SECONDS_PER_MINUTE) },
                            modifier = Modifier.weight(1f)
                        )
                        QuickPresetChip(
                            label = stringResource(R.string.preset_3h),
                            isSelected = dailyLimitSeconds == LimitConfigConstants.PRESET_3_HOURS * LimitConfigConstants.SECONDS_PER_MINUTE,
                            onClick = { onLimitChange(LimitConfigConstants.PRESET_3_HOURS * LimitConfigConstants.SECONDS_PER_MINUTE) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))
            
            Slider(
                value = (dailyLimitSeconds.toFloat() / LimitConfigConstants.SECONDS_PER_MINUTE)
                    .coerceIn(
                        LimitConfigConstants.MIN_DAILY_LIMIT_MINUTES.toFloat(),
                        LimitConfigConstants.MAX_DAILY_LIMIT_MINUTES.toFloat()
                    ),
                onValueChange = { rawMinutes ->
                    val minutes = (
                        rawMinutes / LimitConfigConstants.DAILY_LIMIT_STEP_MINUTES
                    ).roundToInt() * LimitConfigConstants.DAILY_LIMIT_STEP_MINUTES
                    onLimitChange(minutes * LimitConfigConstants.SECONDS_PER_MINUTE)
                },
                valueRange = LimitConfigConstants.MIN_DAILY_LIMIT_MINUTES.toFloat()..
                    LimitConfigConstants.MAX_DAILY_LIMIT_MINUTES.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                )
            )
            
            if (showDistributeAction) {
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))

                Button(
                    onClick = {
                        if (hasEnabledPeriods) {
                            onDistributeTime()
                        } else {
                            showNoPeriodWarning = true
                        }
                    },
                    enabled = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dimensionResource(R.dimen.button_height_medium)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (needsDistribute) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = if (needsDistribute) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium))
                ) {
                    Icon(
                        Icons.Default.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(dimensionResource(R.dimen.icon_size_small))
                    )
                    Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_small)))
                    Text(
                        stringResource(R.string.distribute_time),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (needsDistribute) {
                        Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_small)))
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "!",
                                color = MaterialTheme.colorScheme.onError,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Black
                                ),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
    
    // Warning dialog for no enabled periods
    if (showNoPeriodWarning) {
        AlertDialog(
            onDismissRequest = { showNoPeriodWarning = false },
            icon = {
                Icon(
                    Icons.Default.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    stringResource(R.string.enable_periods_first),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(stringResource(R.string.no_period_warning_message))
            },
            confirmButton = {
                TextButton(onClick = { showNoPeriodWarning = false }) {
                    Text(stringResource(R.string.ok), fontWeight = FontWeight.SemiBold)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large))
        )
    }

}

@Composable
fun CurrentPeriodInfoCard(
    packageName: String,
    timePeriodLimits: List<TimePeriodLimit>,
    distributionMode: LimitDistributionMode,
    dailyLimitSeconds: Int,
    usageState: UsageState
) {
    val context = LocalContext.current
    val isHourlyMode = distributionMode == LimitDistributionMode.HOURLY
    
    // Use values from UsageState which are calculated on background thread
    val currentPeriod = usageState.currentPeriod
    
    val currentPeriodLimit = remember(currentPeriod, timePeriodLimits, distributionMode) {
        if (distributionMode == LimitDistributionMode.FULL_DAY) null
        else timePeriodLimits.find { it.period == currentPeriod && it.enabled }
    }
    
    val usageSoFar = usageState.usageSoFar
    val totalUsageTodayMs = usageState.totalUsageToday
    val totalUsageTodaySeconds = (totalUsageTodayMs / 1000).toInt()
    
    // Period end time is static for a period, can be calculated here safely
    val periodEndTime = remember(currentPeriod, isHourlyMode) {
        TimePeriodUtils.getCurrentPeriodEndTime(isHourlyMode)
    }
    
    val timeUntilEnd = usageState.timeUntilEnd
    
    val nextPeriodLimit = usageState.nextPeriodLimit
    val nextPeriodStartTime = usageState.nextPeriodStartTime
    
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_MEDIUM)
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = dimensionResource(R.dimen.card_elevation_medium)
        ),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dimensionResource(R.dimen.spacing_large))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(dimensionResource(R.dimen.icon_size_medium))
                )
                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_small)))
                Text(
                    text = stringResource(R.string.current_period_info_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_medium)))
            
            // Current Period Info
            if (currentPeriodLimit != null) {
                InfoRow(
                    label = stringResource(R.string.current_period_label),
                    value = if (isHourlyMode) {
                        TimePeriodUtils.getPeriodDisplayName(currentPeriod)
                    } else {
                        when (currentPeriod) {
                            TimePeriod.MORNING -> stringResource(R.string.morning_period)
                            TimePeriod.AFTERNOON -> stringResource(R.string.afternoon_period)
                            TimePeriod.EVENING -> stringResource(R.string.evening_period)
                            TimePeriod.NIGHT -> stringResource(R.string.night_period)
                            else -> ""
                        }
                    }
                )
                
                // Calculate accumulated carry over from previous periods
                val accumulatedCarryOver = usageState.accumulatedCarryOver

                val effectiveLimit = currentPeriodLimit.limitSeconds + accumulatedCarryOver
                
                InfoRow(
                    label = stringResource(R.string.period_limit_label),
                    value = if (accumulatedCarryOver > 0) {
                        stringResource(R.string.limit_with_carryover, formatDuration(currentPeriodLimit.limitSeconds), formatDuration(accumulatedCarryOver))
                    } else {
                        formatDuration(currentPeriodLimit.limitSeconds)
                    }
                )
                
                InfoRow(
                    label = stringResource(R.string.usage_so_far_label),
                    value = formatDuration(usageSoFar)
                )
                
                val remainingQuota = (effectiveLimit - usageSoFar).coerceAtLeast(0)
                val remainingDailyQuota = QuotaPolicy
                    .dailyRemaining(dailyLimitSeconds, totalUsageTodaySeconds).coerceAtLeast(0)
                
                // Effective remaining time is the minimum of two quotas
                val effectiveRemaining = min(remainingQuota, remainingDailyQuota)
                val quotaExceeded = usageSoFar >= effectiveLimit ||
                    QuotaPolicy.dailyRemaining(dailyLimitSeconds, totalUsageTodaySeconds) <= 0
                
                InfoRow(
                    label = stringResource(R.string.time_remaining_label),
                    value = if (quotaExceeded) {
                        stringResource(R.string.quota_exceeded)
                    } else {
                        formatDuration(effectiveRemaining)
                    },
                    valueColor = if (quotaExceeded) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
                
            } else {
                // Default to Full Day if no period enabled
                InfoRow(
                    label = stringResource(R.string.current_period_label),
                    value = stringResource(R.string.full_day_period)
                )

                InfoRow(
                    label = stringResource(R.string.daily_usage_limit),
                    value = formatDuration(dailyLimitSeconds)
                )

                InfoRow(
                    label = stringResource(R.string.usage_so_far_label),
                    value = formatDuration(usageSoFar)
                )

                val remainingQuota = (dailyLimitSeconds - usageSoFar).coerceAtLeast(0)
                val quotaExceeded = usageSoFar >= dailyLimitSeconds && dailyLimitSeconds > 0

                InfoRow(
                    label = stringResource(R.string.time_remaining_label),
                    value = if (quotaExceeded) {
                        stringResource(R.string.quota_exceeded)
                    } else {
                        formatDuration(remainingQuota)
                    },
                    valueColor = if (quotaExceeded) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
            
            // Next Period Info
            if (nextPeriodLimit != null) {
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_medium)))
                
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = dimensionResource(R.dimen.spacing_small)),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                )
                
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_small)))
                
                InfoRow(
                    label = stringResource(R.string.next_period_label),
                    value = if (isHourlyMode) {
                        TimePeriodUtils.getPeriodDisplayName(nextPeriodLimit.period)
                    } else {
                        when (nextPeriodLimit.period) {
                            TimePeriod.MORNING -> stringResource(R.string.morning_period)
                            TimePeriod.AFTERNOON -> stringResource(R.string.afternoon_period)
                            TimePeriod.EVENING -> stringResource(R.string.evening_period)
                            TimePeriod.NIGHT -> stringResource(R.string.night_period)
                            else -> nextPeriodLimit.period.name
                        }
                    }
                )
                
                InfoRow(
                    label = stringResource(R.string.next_period_starts_at_label),
                    value = TimePeriodUtils.formatTimeFromSeconds(nextPeriodStartTime)
                )
                
                InfoRow(
                    label = stringResource(R.string.next_period_limit_label),
                    value = formatDuration(nextPeriodLimit.limitSeconds)
                )
            }
        }
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = dimensionResource(R.dimen.spacing_tiny)),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }

}

@Composable
fun WeeklyScheduleCard(
    enabledDays: Set<Int>,
    onToggleDay: (Int) -> Unit,
    onPresetAllDays: () -> Unit,
    onPresetWeekdays: () -> Unit,
    onPresetWeekends: () -> Unit
) {
    val allDays = LimitConfigConstants.WEEK_DAY_ORDER
    val isAllDays = enabledDays.isEmpty()
    fun isDaySelected(day: Int) = isAllDays || enabledDays.contains(day)

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = dimensionResource(R.dimen.card_elevation_medium)
        ),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large))
    ) {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.spacing_large))) {
            Text(
                text = stringResource(R.string.weekly_schedule_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start
            )
            
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))
            
            // Presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
            ) {
                FilterChip(
                    selected = isAllDays,
                    onClick = onPresetAllDays,
                    label = { 
                        Text(
                            stringResource(R.string.apply_all_days), 
                            style = MaterialTheme.typography.labelSmall, 
                            textAlign = TextAlign.Center, 
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        ) 
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(LimitConfigConstants.CORNER_RADIUS_PILL)
                )
                FilterChip(
                    selected = !isAllDays && enabledDays == setOf(2, 3, 4, 5, 6),
                    onClick = onPresetWeekdays,
                    label = { 
                        Text(
                            stringResource(R.string.apply_weekdays), 
                            style = MaterialTheme.typography.labelSmall, 
                            textAlign = TextAlign.Center, 
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        ) 
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(LimitConfigConstants.CORNER_RADIUS_PILL)
                )
                FilterChip(
                    selected = !isAllDays && enabledDays == setOf(1, 7),
                    onClick = onPresetWeekends,
                    label = { 
                        Text(
                            stringResource(R.string.apply_weekends), 
                            style = MaterialTheme.typography.labelSmall, 
                            textAlign = TextAlign.Center, 
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        ) 
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(LimitConfigConstants.CORNER_RADIUS_PILL)
                )
            }
            
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))
            
            // Days Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val dayLabels = mapOf(
                    1 to R.string.day_sun,
                    2 to R.string.day_mon,
                    3 to R.string.day_tue,
                    4 to R.string.day_wed,
                    5 to R.string.day_thu,
                    6 to R.string.day_fri,
                    7 to R.string.day_sat
                )
                
                allDays.forEach { day ->
                     DayToggle(
                        label = stringResource(dayLabels[day]!!),
                        isSelected = isDaySelected(day),
                        onClick = { onToggleDay(day) }
                     )
                }
            }
        }
    }
}

@Composable
private fun DayToggle(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backgroundColor = if (isSelected) 
        MaterialTheme.colorScheme.primary 
    else 
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_MEDIUM)
    
    val contentColor = if (isSelected) 
        MaterialTheme.colorScheme.onPrimary 
    else 
        MaterialTheme.colorScheme.onSurfaceVariant
        
    Box(
        modifier = modifier
            .size(LimitConfigConstants.DAY_TOGGLE_SIZE.dp)
            .clip(CircleShape)
            .background(backgroundColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (label.length > 2) label.take(2) else label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            textAlign = TextAlign.Center
        )
    }
}



@Composable
fun QuickPresetChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        contentColor = if (isSelected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            }
        ),
        modifier = modifier.height(34.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun TimePeriodCard(
    periodLimit: TimePeriodLimit,
    maxSecondsPerPeriod: Int,
    onUpdate: (TimePeriodLimit) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    
    val (periodName, timeRange, bgColor, textColor) = when (periodLimit.period) {
        TimePeriod.MORNING -> listOf(
            stringResource(R.string.morning_period),
            stringResource(R.string.morning_time_range),
            colorResource(R.color.morning_background),
            colorResource(R.color.morning_color)
        )
        TimePeriod.AFTERNOON -> listOf(
            stringResource(R.string.afternoon_period),
            stringResource(R.string.afternoon_time_range),
            colorResource(R.color.afternoon_background),
            colorResource(R.color.afternoon_color)
        )
        TimePeriod.EVENING -> listOf(
            stringResource(R.string.evening_period),
            stringResource(R.string.evening_time_range),
            colorResource(R.color.evening_background),
            colorResource(R.color.evening_color)
        )
        TimePeriod.NIGHT -> listOf(
            stringResource(R.string.night_period),
            stringResource(R.string.night_time_range),
            colorResource(R.color.night_background),
            colorResource(R.color.night_color)
        )
        else -> listOf("", "", Color.Transparent, Color.Transparent)
    }
    
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = LimitConfigConstants.CARD_ELEVATION_NONE.dp
        ),
        border = BorderStroke(
            LimitConfigConstants.BORDER_WIDTH_NORMAL.dp, 
            if (periodLimit.enabled) (textColor as Color) else MaterialTheme.colorScheme.outline.copy(alpha = LimitConfigConstants.ALPHA_MEDIUM)
        ),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
        modifier = Modifier.clickable { onUpdate(periodLimit.copy(enabled = !periodLimit.enabled)) }
    )
 {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.spacing_normal))) {
            // Title Row: Period Name + Auto Skip (When enabled)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = periodName as String,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (periodLimit.enabled) textColor as Color else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                
            }

            // Time Range
            Text(
                text = timeRange as String,
                style = MaterialTheme.typography.bodySmall,
                color = if (periodLimit.enabled) 
                    (textColor as Color).copy(alpha = LimitConfigConstants.ALPHA_DISABLED) 
                else 
                    MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Limit Row: Limit Text + Edit Icon
            if (periodLimit.enabled) {
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_tiny)))
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.limit_per_period, formatDuration(periodLimit.limitSeconds)),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = textColor as Color,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    
                    IconButton(
                        onClick = { showDialog = true },
                        modifier = Modifier.size(dimensionResource(R.dimen.icon_size_medium))
                    ) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = stringResource(R.string.edit_period_limit),
                            tint = textColor,
                            modifier = Modifier.size(dimensionResource(R.dimen.icon_size_small))
                        )
                    }
                }
            }
        }
    }
    
    if (showDialog) {
        TimePeriodLimitDialog(
            periodName = periodName as String,
            currentLimitSeconds = periodLimit.limitSeconds,
            maxSecondsPerPeriod = maxSecondsPerPeriod,
            textColor = textColor as Color,
            onDismiss = { showDialog = false },
            onConfirm = { newLimit ->
                onUpdate(periodLimit.copy(limitSeconds = newLimit))
                showDialog = false
            }
        )
    }
}

@Composable
fun TimePeriodLimitDialog(
    periodName: String,
    currentLimitSeconds: Int,
    maxSecondsPerPeriod: Int,
    textColor: Color,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val maxSeconds = maxOf(maxSecondsPerPeriod, LimitConfigConstants.MIN_PERIOD_LIMIT_MINUTES * LimitConfigConstants.SECONDS_PER_MINUTE)
    var totalSeconds by remember(currentLimitSeconds, maxSeconds) { 
        mutableIntStateOf(currentLimitSeconds.coerceIn(LimitConfigConstants.MIN_PERIOD_LIMIT_MINUTES * LimitConfigConstants.SECONDS_PER_MINUTE, maxSeconds))
    }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.period_limit_dialog_title, periodName),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = formatDuration(totalSeconds),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = textColor
                )
                
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_medium)))
                
                HoursMinutesDurationSlider(
                    totalSeconds = totalSeconds,
                    minSeconds = 0,
                    maxSeconds = maxSeconds,
                    onSecondsChange = { totalSeconds = it },
                    sliderColor = textColor
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = dimensionResource(R.dimen.spacing_small)),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(R.string.limit_per_period, formatDuration(maxSeconds)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(totalSeconds) },
                colors = ButtonDefaults.buttonColors(containerColor = textColor)
            ) {
                Text(stringResource(R.string.apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = textColor)
            }
        }
    )
}

/**
 * Duration slider with hours, minutes, and seconds controls.
 * Used for Daily limit and Period limit.
 */
@Composable
fun HoursMinutesDurationSlider(
    totalSeconds: Int,
    minSeconds: Int,
    maxSeconds: Int,
    onSecondsChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    sliderColor: Color = MaterialTheme.colorScheme.primary
) {
    val safeMax = if (maxSeconds < minSeconds) minSeconds else maxSeconds
    val clampedTotal = totalSeconds.coerceIn(minSeconds, safeMax)
    
    val hours = clampedTotal / LimitConfigConstants.SECONDS_PER_HOUR
    val minutes = (clampedTotal % LimitConfigConstants.SECONDS_PER_HOUR) / LimitConfigConstants.SECONDS_PER_MINUTE
    val seconds = clampedTotal % LimitConfigConstants.SECONDS_PER_MINUTE
    
    val maxHours = maxSeconds / LimitConfigConstants.SECONDS_PER_HOUR
    val maxMinutes = 59
    val maxSecondsRange = 59

    Column(modifier = modifier) {
        // Hours Slider
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.hours_label), modifier = Modifier.width(LimitConfigConstants.SLIDER_LABEL_WIDTH.dp), style = MaterialTheme.typography.labelMedium)
            Slider(
                value = hours.toFloat(),
                onValueChange = { onSecondsChange((it.toInt() * LimitConfigConstants.SECONDS_PER_HOUR + minutes * LimitConfigConstants.SECONDS_PER_MINUTE + seconds).coerceIn(minSeconds, maxSeconds)) },
                valueRange = 0f..maxHours.toFloat(),
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = sliderColor, activeTrackColor = sliderColor)
            )
            Text("$hours", modifier = Modifier.width(LimitConfigConstants.SLIDER_VALUE_WIDTH.dp), textAlign = TextAlign.End)
        }
        // Minutes Slider
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.minutes_label), modifier = Modifier.width(LimitConfigConstants.SLIDER_LABEL_WIDTH.dp), style = MaterialTheme.typography.labelMedium)
            Slider(
                value = minutes.toFloat(),
                onValueChange = { onSecondsChange((hours * LimitConfigConstants.SECONDS_PER_HOUR + it.toInt() * LimitConfigConstants.SECONDS_PER_MINUTE + seconds).coerceIn(minSeconds, maxSeconds)) },
                valueRange = 0f..59f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = sliderColor, activeTrackColor = sliderColor)
            )
            Text("$minutes", modifier = Modifier.width(LimitConfigConstants.SLIDER_VALUE_WIDTH.dp), textAlign = TextAlign.End)
        }
        // Seconds Slider
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.duration_s).uppercase(), modifier = Modifier.width(LimitConfigConstants.SLIDER_LABEL_WIDTH.dp), style = MaterialTheme.typography.labelMedium)
            Slider(
                value = seconds.toFloat(),
                onValueChange = { onSecondsChange((hours * LimitConfigConstants.SECONDS_PER_HOUR + minutes * LimitConfigConstants.SECONDS_PER_MINUTE + it.toInt()).coerceIn(minSeconds, maxSeconds)) },
                valueRange = 0f..59f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = sliderColor, activeTrackColor = sliderColor)
            )
            Text("$seconds", modifier = Modifier.width(LimitConfigConstants.SLIDER_VALUE_WIDTH.dp), textAlign = TextAlign.End)
        }
    }
}

@Composable
fun AddBlockScheduleCard(
    existingSessions: List<Session> = emptyList(),
    onAdd: (Int, Int) -> Unit
) {
    var startMinutes by remember { mutableStateOf(LimitConfigConstants.DEFAULT_BLOCK_START_HOUR.toInt() * 60 + LimitConfigConstants.DEFAULT_BLOCK_START_MINUTE.toInt()) }
    var endMinutes by remember { mutableStateOf(LimitConfigConstants.DEFAULT_BLOCK_END_HOUR.toInt() * 60 + LimitConfigConstants.DEFAULT_BLOCK_END_MINUTE.toInt()) }
    var error by remember { mutableStateOf<String?>(null) }
    val invalidTimeError = stringResource(R.string.invalid_time_error)
    val duplicateError = stringResource(R.string.duplicate_schedule_error)
    val overlapError = stringResource(R.string.overlapping_schedule_error)

    fun formatMinutesToClock(totalMin: Int): String {
        val h = totalMin / 60
        val m = totalMin % 60
        return String.format(Locale.getDefault(), "%02d:%02d", h, m)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
    ) {
        Text(
            text = stringResource(R.string.add_schedule_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_tiny)))

        // Start Time Slider
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.start_time_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatMinutesToClock(startMinutes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = startMinutes.toFloat(),
                onValueChange = { startMinutes = (it / 15).roundToInt() * 15 },
                valueRange = 0f..1425f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // End Time Slider
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.end_time_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (endMinutes >= 1440) "24:00" else formatMinutesToClock(endMinutes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = endMinutes.toFloat(),
                onValueChange = { endMinutes = (it / 15).roundToInt() * 15 },
                valueRange = 15f..1440f,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (error != null) {
            Text(
                text = error ?: "",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }

        // Add Button
        Button(
            onClick = {
                if (startMinutes != endMinutes) {
                    val isDuplicate = existingSessions.any { 
                        it.startTime == startMinutes && it.endTime == endMinutes 
                    }
                    val isOverlapping = existingSessions.any { existing ->
                        Session(startMinutes, endMinutes).overlaps(existing)
                    }
                    if (isDuplicate) {
                        error = duplicateError
                    } else if (isOverlapping) {
                        error = overlapError
                    } else {
                        onAdd(startMinutes, endMinutes)
                        error = null
                    }
                } else {
                    error = invalidTimeError
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium))
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(dimensionResource(R.dimen.icon_size_small))
            )
            Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_small)))
            Text(stringResource(R.string.add_schedule_button))
        }
    }
}

@Composable
fun BlockScheduleItem(session: Session, onDelete: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = dimensionResource(R.dimen.card_elevation_low)
        ),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = dimensionResource(R.dimen.spacing_normal), 
                    vertical = dimensionResource(R.dimen.spacing_medium)
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    Icons.Default.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(dimensionResource(R.dimen.icon_size_medium))
                )
                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_medium)))
                Column {
                    Text(
                        text = stringResource(R.string.time_range_format, formatTime(session.startTime), formatTime(session.endTime)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                    val duration = (session.endTime - session.startTime).let { if (it < 0) it + 1440 else it }
                    val h = duration / LimitConfigConstants.MINUTES_PER_HOUR
                    val m = duration % LimitConfigConstants.MINUTES_PER_HOUR
                    val durationText = when {
                        h > 0 && m > 0 -> stringResource(R.string.blocked_duration_mixed, h, m)
                        h > 0 -> pluralStringResource(R.plurals.blocked_duration_hours, h, h)
                        else -> pluralStringResource(R.plurals.blocked_duration_minutes, m, m)
                    }

                    Text(
                        text = durationText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = stringResource(R.string.delete_schedule_button),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// Helper functions
/** Compact duration without zero units: "1h", "1h 30m", "2m 30s", "0s". */
fun formatDuration(seconds: Int): String = TimePeriodUtils.formatDuration(seconds)

fun formatTime(minutesFromMidnight: Int): String {
    val h = minutesFromMidnight / LimitConfigConstants.MINUTES_PER_HOUR
    val m = minutesFromMidnight % LimitConfigConstants.MINUTES_PER_HOUR
    return String.format(Locale.getDefault(), "%02d:%02d", h, m)
}

@Composable
fun HourlyPeriodCard(
    periodLimit: TimePeriodLimit,
    maxSecondsPerPeriod: Int,
    onUpdate: (TimePeriodLimit) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    
    val hour = try { 
        periodLimit.period.name.removePrefix("HOUR_").toInt() 
    } catch (e: Exception) { 0 }
    val periodName = stringResource(R.string.hour_range_format, hour, (hour + 1) % 24)
    
    val textColor = MaterialTheme.colorScheme.primary
    val bgColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = LimitConfigConstants.ALPHA_VERY_LOW)
    
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = LimitConfigConstants.CARD_ELEVATION_NONE.dp
        ),
        border = BorderStroke(
            LimitConfigConstants.BORDER_WIDTH_NORMAL.dp, 
            if (periodLimit.enabled) textColor else MaterialTheme.colorScheme.outline.copy(alpha = LimitConfigConstants.ALPHA_MEDIUM)
        ),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
        modifier = Modifier.clickable { onUpdate(periodLimit.copy(enabled = !periodLimit.enabled)) }
    ) {
        Column(
            modifier = Modifier
                .padding(dimensionResource(R.dimen.spacing_small))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = periodName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (periodLimit.enabled) textColor else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                
            }
            
            if (periodLimit.enabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDuration(periodLimit.limitSeconds),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = textColor,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    
                    IconButton(
                        onClick = { showDialog = true },
                        modifier = Modifier.size(LimitConfigConstants.HOURLY_CARD_ICON_SIZE.dp)
                    ) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(LimitConfigConstants.HOURLY_CARD_ICON_SIZE_SMALL.dp)
                        )
                    }
                }
            }
        }
    }
    
    if (showDialog) {
        TimePeriodLimitDialog(
            periodName = periodName,
            currentLimitSeconds = periodLimit.limitSeconds,
            maxSecondsPerPeriod = maxSecondsPerPeriod,
            textColor = textColor,
            onDismiss = { showDialog = false },
            onConfirm = { newLimit ->
                onUpdate(periodLimit.copy(limitSeconds = newLimit))
                showDialog = false
            }
        )
    }
}
