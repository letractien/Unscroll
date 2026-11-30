package com.oryvii.unscroll.ui.reward

import com.oryvii.unscroll.util.launchGuarded
import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FilterCenterFocus
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.*
import com.oryvii.unscroll.ui.components.AppIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import com.oryvii.unscroll.ui.components.AppPickerScreen
import com.oryvii.unscroll.ui.components.MonitorPermissionWarning
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import kotlinx.coroutines.CancellationException

class RewardViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = RewardRepository(application)
    val snapshot = MutableStateFlow(repository.snapshot())
    val apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val appsLoading = MutableStateFlow(true)
    /** Resource id of the message to show, or null. */
    val error = MutableStateFlow<Int?>(null)
    val saving = MutableStateFlow(false)

    init {
        launchGuarded {
            try {
                apps.value = InstalledAppsRepository(application).getInstalledApps()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error.value = R.string.reward_error_load_apps
            } finally { appsLoading.value = false }
        }
        launchGuarded {
            snapshot.subscriptionCount.collectLatest { count ->
                if (count > 0) while (true) {
                    try {
                        snapshot.value = withContext(Dispatchers.IO) { repository.settle() }
                        if (error.value == R.string.reward_error_read_usage) error.value = null // it worked this time
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error.value = R.string.reward_error_read_usage
                    }
                    // Our own screen is in front, so nothing earns or spends meanwhile: a slow refresh is enough
                    // (each settle reads the events since the last persisted state).
                    delay(5000)
                }
            }
        }
    }

    fun save(config: RewardConfig, done: () -> Unit) {
        if (saving.value) return
        saving.value = true
        launchGuarded {
            try {
                withContext(Dispatchers.IO) { repository.save(config) }
                done()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error.value = R.string.reward_error_save
            } finally { saving.value = false }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewardScreen(onBack: () -> Unit, model: RewardViewModel = viewModel()) {
    val snapshot by model.snapshot.collectAsStateWithLifecycle()
    val apps by model.apps.collectAsStateWithLifecycle()
    val appsLoading by model.appsLoading.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val saving by model.saving.collectAsStateWithLifecycle()
    var sources by rememberSaveable { mutableStateOf<List<String>>(snapshot.config.sources.toList()) }
    var draftSources by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var percent by rememberSaveable { mutableIntStateOf(if (snapshot.config.percent in 1..100) snapshot.config.percent else 20) }
    var mode by rememberSaveable { mutableStateOf(snapshot.config.mode) }
    var milestone by rememberSaveable { mutableIntStateOf(if (snapshot.config.milestoneMinutes in 1..1440) snapshot.config.milestoneMinutes else 25) }
    var reward by rememberSaveable { mutableIntStateOf(if (snapshot.config.rewardMinutes in 1..1440) snapshot.config.rewardMinutes else 5) }
    var enabled by rememberSaveable { mutableStateOf(snapshot.config.enabled) }
    var countTowardsDailyLimit by rememberSaveable { mutableStateOf(snapshot.config.countTowardsDailyLimit) }
    var targets by rememberSaveable { mutableStateOf<List<String>>(snapshot.config.targets.toList()) }
    val formListState = rememberLazyListState()
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var showUnsavedDialog by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    var draftTargets by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val config = RewardConfig(
        sources = sources.toSet(),
        targets = targets.toSet(),
        percent = percent,
        enabled = enabled,
        mode = mode,
        milestoneMinutes = milestone,
        rewardMinutes = reward,
        countTowardsDailyLimit = countTowardsDailyLimit
    )
    // The stored rule, normalised the way the form initialises itself, so an untouched form is not "changed".
    val savedConfig = remember {
        val c = snapshot.config
        c.copy(
            percent = if (c.percent in 1..100) c.percent else 20,
            milestoneMinutes = if (c.milestoneMinutes in 1..1440) c.milestoneMinutes else 25,
            rewardMinutes = if (c.rewardMinutes in 1..1440) c.rewardMinutes else 5
        )
    }
    val requestBack = { if (config != savedConfig) showUnsavedDialog = true else onBack() }
    val focusPickerApps = remember(apps, targets) { apps.filter { it.packageName !in targets } }
    val rewardPickerApps = remember(apps, sources) { apps.filter { it.packageName !in sources } }

    BackHandler(enabled = picker != null || !saving) {
        if (picker != null) {
            draftSources = sources
            draftTargets = targets
            picker = null
        } else {
            requestBack()
        }
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = { Text(stringResource(R.string.unsaved_changes_title)) },
            text = { Text(stringResource(R.string.reward_unsaved_changes_message)) },
            confirmButton = {
                TextButton(
                    onClick = { showUnsavedDialog = false; model.save(config, onBack) },
                    enabled = !enabled || config.isValid()
                ) { Text(stringResource(R.string.save_button)) }
            },
            dismissButton = {
                TextButton(onClick = { showUnsavedDialog = false; onBack() }) { Text(stringResource(R.string.discard_button)) }
            }
        )
    }

    AnimatedContent(
        targetState = picker,
        transitionSpec = {
            val slideSpec = tween<IntOffset>(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic)
            if (targetState != null) {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Left, animationSpec = slideSpec) togetherWith
                    slideOutOfContainer(
                        AnimatedContentTransitionScope.SlideDirection.Left,
                        animationSpec = slideSpec,
                        targetOffset = { it / 4 }
                    )
            } else {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Right,
                    animationSpec = slideSpec,
                    initialOffset = { it / 4 }
                ) togetherWith
                    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Right, animationSpec = slideSpec)
            }
        },
        label = "rewardPickerTransition"
    ) { activePicker ->
        if (activePicker != null) {
            val focusPicker = activePicker == "focus"
            AppPickerScreen(
                title = stringResource(if (focusPicker) R.string.reward_focus_apps else R.string.reward_reward_apps),
                apps = if (focusPicker) focusPickerApps else rewardPickerApps,
                selectedPackages = if (focusPicker) draftSources.toSet() else draftTargets.toSet(),
                isLoading = appsLoading,
                singleSelection = false,
                onNavigateBack = {
                    draftSources = sources
                    draftTargets = targets
                    picker = null
                },
                onToggle = { app, selected ->
                    if (focusPicker) {
                        draftSources = if (selected) (draftSources + app.packageName).distinct() else draftSources - app.packageName
                    } else {
                        draftTargets = if (selected) (draftTargets + app.packageName).distinct() else draftTargets - app.packageName
                    }
                },
                onAppClick = { app ->
                    if (focusPicker) {
                        draftSources = if (app.packageName in draftSources) draftSources - app.packageName else draftSources + app.packageName
                    } else {
                        draftTargets = if (app.packageName in draftTargets) draftTargets - app.packageName else draftTargets + app.packageName
                    }
                },
                onDone = {
                    if (focusPicker) {
                        sources = draftSources
                        targets = targets.filter { it !in sources }
                    } else {
                        targets = draftTargets
                        sources = sources.filter { it !in targets }
                    }
                    if (!savedConfig.enabled && savedConfig.sources.isEmpty() && savedConfig.targets.isEmpty() &&
                        sources.isNotEmpty() && targets.isNotEmpty()
                    ) {
                        enabled = true
                    }
                    picker = null
                },
                header = { error?.let { Text(stringResource(it), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error) } }
            )
            return@AnimatedContent
        }

        Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.reward_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = requestBack, enabled = !saving) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_content_description)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showHelp = true }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.help_content_description)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = dimensionResource(R.dimen.spacing_normal))
                    .padding(top = dimensionResource(R.dimen.spacing_small), bottom = dimensionResource(R.dimen.spacing_normal))
            ) {
                Button(
                    onClick = { model.save(config, onBack) },
                    enabled = !saving && (!enabled || config.isValid()),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dimensionResource(R.dimen.button_height_large)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium))
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.save_button),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = dimensionResource(R.dimen.spacing_normal)),
            state = formListState,
            contentPadding = PaddingValues(
                top = dimensionResource(R.dimen.spacing_normal),
                bottom = dimensionResource(R.dimen.spacing_large)
            ),
            verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_normal))
        ) {
            item(key = "permission_warning", contentType = "permission_warning") { MonitorPermissionWarning() }

            // Available Reward Time Card
            item(key = "available_time", contentType = "available_time") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimensionResource(R.dimen.spacing_large))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.HourglassTop,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_normal)))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.reward_available_time),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                )
                                val availableMinutes = snapshot.remainingMs / 60000
                                val availableSeconds = (snapshot.remainingMs / 1000) % 60
                                Text(
                                    text = "${availableMinutes}m ${availableSeconds}s",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (snapshot.config.mode == RewardMode.MILESTONE && snapshot.config.milestoneMinutes > 0) {
                            val milestoneMs = snapshot.config.milestoneMinutes * 60_000L
                            val progress = (snapshot.milestoneProgressMs.toFloat() / milestoneMs).coerceIn(0f, 1f)
                            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(dimensionResource(R.dimen.progress_bar_height)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                            )
                            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_small)))
                            Text(
                                text = stringResource(
                                    R.string.reward_progress,
                                    (snapshot.milestoneProgressMs / 60000).toInt(),
                                    ((snapshot.milestoneProgressMs / 1000) % 60).toInt(),
                                    snapshot.config.milestoneMinutes
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                            )
                        }
                    }
                }
            }

            // Enable Switch Card
            item(key = "enable_switch", contentType = "switch_card") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = enabled, role = Role.Switch, onValueChange = { enabled = it })
                            .padding(dimensionResource(R.dimen.spacing_large))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.reward_enable),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = enabled,
                                onCheckedChange = null // the row toggles
                            )
                        }
                        if (enabled && !config.isValid()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.reward_setup_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Focus Apps Card
            item(key = "focus_apps", contentType = "app_choice_card") {
                AppChoiceCard(
                    title = stringResource(R.string.reward_focus_apps),
                    value = when {
                        sources.isEmpty() -> stringResource(R.string.reward_select_apps)
                        sources.size == 1 -> apps.find { it.packageName == sources.first() }?.label ?: sources.first()
                        else -> pluralStringResource(R.plurals.reward_apps_selected, sources.size, sources.size)
                    },
                    packageName = sources.firstOrNull().takeIf { sources.size == 1 },
                    defaultIcon = Icons.Default.FilterCenterFocus,
                    onClick = {
                        draftSources = sources
                        picker = "focus"
                    }
                )
            }

            // Reward Apps Card
            item(key = "reward_apps", contentType = "app_choice_card") {
                AppChoiceCard(
                    title = stringResource(R.string.reward_reward_apps),
                    value = if (targets.isEmpty()) stringResource(R.string.reward_select_apps)
                        else pluralStringResource(R.plurals.reward_apps_selected, targets.size, targets.size),
                    defaultIcon = Icons.Default.Apps,
                    onClick = { draftTargets = targets; picker = "rewards" }
                )
            }

            // Reward Type & Configuration Card
            item(key = "reward_config", contentType = "reward_config") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(dimensionResource(R.dimen.spacing_large)),
                        verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_normal))
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_small)))
                            Text(
                                text = stringResource(R.string.reward_type),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
                        ) {
                            RewardPresetChip(
                                label = stringResource(R.string.reward_mode_percentage),
                                isSelected = mode == RewardMode.PERCENT,
                                onClick = { mode = RewardMode.PERCENT },
                                modifier = Modifier.weight(1f)
                            )
                            RewardPresetChip(
                                label = stringResource(R.string.reward_mode_milestone),
                                isSelected = mode == RewardMode.MILESTONE,
                                onClick = { mode = RewardMode.MILESTONE },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        if (mode == RewardMode.PERCENT) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_small))
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.reward_rate),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "$percent%",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = percent.toFloat(),
                                    onValueChange = { percent = (it / 5).roundToInt() * 5 },
                                    valueRange = 5f..100f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = MaterialTheme.colorScheme.primary,
                                        activeTrackColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(10, 20, 30, 50).forEach { preset ->
                                        RewardPresetChip(
                                            label = "$preset%",
                                            isSelected = percent == preset,
                                            onClick = { percent = preset },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.reward_rate_description, percent),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(dimensionResource(R.dimen.spacing_normal))
                            ) {
                                // Focus goal slider
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.reward_focus_goal),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val displayGoal = if (milestone >= 60) {
                                            val h = milestone / 60
                                            val m = milestone % 60
                                            if (m == 0) "${h}h" else "${h}h ${m}m"
                                        } else {
                                            "$milestone min"
                                        }
                                        Text(
                                            text = displayGoal,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Slider(
                                        value = milestone.toFloat(),
                                        onValueChange = { milestone = ((it / 5).roundToInt() * 5).coerceIn(5, 180) },
                                        valueRange = 5f..180f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = MaterialTheme.colorScheme.primary,
                                            activeTrackColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(15, 25, 30, 45, 60).forEach { preset ->
                                            val label = if (preset >= 60) "${preset / 60}h" else "${preset}m"
                                            RewardPresetChip(
                                                label = label,
                                                isSelected = milestone == preset,
                                                onClick = { milestone = preset },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                // Reward slider
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.reward_amount),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "$reward min",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Slider(
                                        value = reward.toFloat(),
                                        onValueChange = { reward = it.roundToInt().coerceIn(1, 60) },
                                        valueRange = 1f..60f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = MaterialTheme.colorScheme.primary,
                                            activeTrackColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(2, 5, 10, 15, 20).forEach { preset ->
                                            RewardPresetChip(
                                                label = "${preset}m",
                                                isSelected = reward == preset,
                                                onClick = { reward = preset },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = stringResource(R.string.reward_milestone_description, milestone, reward),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        if (snapshot.milestoneProgressMs > 0 && !config.keepsProgressFrom(snapshot.config)) {
                            Text(
                                text = stringResource(R.string.reward_saving_resets_progress),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // Daily Limit Inclusion Card
            item(key = "daily_inclusion", contentType = "switch_card") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = countTowardsDailyLimit,
                                role = Role.Switch,
                                onValueChange = { countTowardsDailyLimit = it }
                            )
                            .padding(dimensionResource(R.dimen.spacing_large)),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.reward_count_towards_daily),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (countTowardsDailyLimit)
                                    stringResource(R.string.reward_count_towards_daily_on)
                                else
                                    stringResource(R.string.reward_count_towards_daily_off),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_small)))
                        Switch(
                            checked = countTowardsDailyLimit,
                            onCheckedChange = null // the row toggles
                        )
                    }
                }
            }

            error?.let { messageRes ->
                item(key = "error_card", contentType = "error_card") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(messageRes),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(dimensionResource(R.dimen.spacing_normal))
                        )
                    }
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") {
                Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_normal)))
            }
        }
    }
    }
    if (showHelp) AlertDialog(
        onDismissRequest = { showHelp = false },
        title = {
            Text(
                text = stringResource(R.string.reward_help_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.reward_help_earn),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    stringResource(R.string.reward_help_modes),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    stringResource(R.string.reward_help_persistence),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    stringResource(R.string.reward_help_schedules),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { showHelp = false }) {
                Text(stringResource(R.string.got_it), fontWeight = FontWeight.Bold)
            }
        },
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large))
    )
}

@Composable
private fun AppChoiceCard(
    title: String,
    value: String,
    packageName: String? = null,
    defaultIcon: ImageVector,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_large)),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(dimensionResource(R.dimen.spacing_large)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (packageName != null) {
                AppIcon(
                    packageName = packageName,
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)))
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = defaultIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(dimensionResource(R.dimen.spacing_normal)))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RewardPresetChip(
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
