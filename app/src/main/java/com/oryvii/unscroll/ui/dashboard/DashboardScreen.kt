package com.oryvii.unscroll.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oryvii.unscroll.util.TimePeriodUtils
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.AppLimit
import com.oryvii.unscroll.ui.components.AppIcon
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import com.oryvii.unscroll.ui.theme.Motion
import com.oryvii.unscroll.util.RecentApp
import androidx.compose.ui.text.style.TextAlign
import com.oryvii.unscroll.ui.components.MonitorPermissionWarning
import com.oryvii.unscroll.ui.components.PauseRejectedToast
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onAddAppClick: () -> Unit,
    onAppClick: (String) -> Unit,
    onRewardClick: () -> Unit,
    onLearningClick: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val usageState by viewModel.usageState.collectAsStateWithLifecycle()
    PauseRejectedToast(viewModel.pauseRejected)

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.dashboard_title),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = LimitConfigConstants.LETTER_SPACING_TITLE.sp
                        )
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddAppClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = CircleShape,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 2.dp,
                    pressedElevation = 4.dp
                )
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.add_app))
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(LimitConfigConstants.PADDING_NORMAL.dp),
                verticalArrangement = Arrangement.spacedBy(LimitConfigConstants.PADDING_MEDIUM.dp)
            ) {
                item(key = "permission_warning", contentType = "permission_warning") { MonitorPermissionWarning() }
                item(key = "reward_card", contentType = "nav_card") {
                    Card(
                        onClick = onRewardClick,
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                        ),
                        shape = MaterialTheme.shapes.large,
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        border = null
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = LimitConfigConstants.PADDING_MEDIUM.dp,
                                    vertical = LimitConfigConstants.PADDING_NORMAL.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.HourglassTop,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(LimitConfigConstants.ICON_SIZE_MEDIUM.dp)
                            )
                            Spacer(modifier = Modifier.width(LimitConfigConstants.PADDING_SMALL.dp))
                            Text(
                                text = stringResource(R.string.reward_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
                item(key = "learning_card", contentType = "nav_card") {
                    Card(
                        onClick = onLearningClick,
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                        ),
                        shape = MaterialTheme.shapes.large,
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        border = null
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = LimitConfigConstants.PADDING_MEDIUM.dp,
                                    vertical = LimitConfigConstants.PADDING_NORMAL.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(LimitConfigConstants.ICON_SIZE_MEDIUM.dp)
                            )
                            Spacer(modifier = Modifier.width(LimitConfigConstants.PADDING_SMALL.dp))
                            Text(
                                text = stringResource(R.string.learning_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
                if (!uiState.isLoading && uiState.recentApps.isEmpty()) {
                    // No app has a limit yet: one clear next step instead of two empty cards.
                    item(key = "empty_dashboard", contentType = "empty_state") { EmptyDashboard(onAddAppClick = onAddAppClick) }
                } else {
                    item(key = "current_period", contentType = "current_period") {
                        DashboardCurrentPeriodCard(
                            usageState = usageState,
                            allEnabledApps = uiState.limitedApps,
                            onAppSelect = { viewModel.selectApp(it) }
                        )
                    }
                    item(key = "recent_apps", contentType = "recent_apps") {
                        RecentAppsSection(
                            recentApps = uiState.recentApps,
                            onAppClick = onAppClick,
                            onAddAppClick = onAddAppClick,
                            onToggleLimit = { pkg, enabled -> viewModel.toggleAppLimit(pkg, enabled) },
                            onDeleteApp = { pkg -> viewModel.deleteLimit(pkg) }
                        )
                    }
                }

                item(key = "bottom_spacer", contentType = "spacer") {
                    Spacer(modifier = Modifier.height(LimitConfigConstants.PADDING_BOTTOM_SPACER.dp))
                }
            }

            if (uiState.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
fun RecentAppsSection(
    recentApps: List<RecentApp>,
    onAppClick: (String) -> Unit,
    onAddAppClick: () -> Unit,
    onToggleLimit: (String, Boolean) -> Unit,
    onDeleteApp: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
        ),
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LimitConfigConstants.PADDING_MEDIUM.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.recently_used_title),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            Spacer(modifier = Modifier.height(LimitConfigConstants.PADDING_NORMAL.dp))

            if (recentApps.isEmpty()) {
                Text(
                    stringResource(R.string.no_recent_apps),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = LimitConfigConstants.ALPHA_SUBTLE)
                )
            } else {
                val timeFormatter = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
                Column(
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    recentApps.forEachIndexed { index, recentApp ->
                        // Keyed by package so per-row state (icon, delete dialog, switch animation)
                        // follows its app when rows are added, removed or reordered.
                        key(recentApp.packageName) {
                            RecentAppItem(
                                recentApp = recentApp,
                                timeFormatter = timeFormatter,
                                onClick = { onAppClick(recentApp.packageName) },
                                onToggleLimit = { onToggleLimit(recentApp.packageName, it) },
                                onDelete = { onDeleteApp(recentApp.packageName) }
                            )
                        }
                        if (index < recentApps.size - 1) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = LimitConfigConstants.PADDING_NORMAL.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = LimitConfigConstants.ALPHA_VERY_LOW)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecentAppItem(
    recentApp: RecentApp,
    timeFormatter: DateFormat = remember { DateFormat.getTimeInstance(DateFormat.SHORT) },
    onClick: () -> Unit,
    onToggleLimit: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        color = Color.Transparent,
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LimitConfigConstants.PADDING_WIDER.dp, vertical = LimitConfigConstants.PADDING_DEFAULT.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                packageName = recentApp.packageName,
                contentDescription = null,
                modifier = Modifier
                    .size(LimitConfigConstants.ICON_SIZE_LARGE.dp)
                    .clip(MaterialTheme.shapes.small)
            )
            Spacer(modifier = Modifier.width(LimitConfigConstants.PADDING_NORMAL.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = recentApp.appName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!recentApp.isEnabled && recentApp.resumeAt != null) {
                    val resumeText = remember(recentApp.resumeAt) {
                        timeFormatter.format(Date(recentApp.resumeAt))
                    }
                    Text(
                        stringResource(R.string.resumes_at, resumeText),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (recentApp.isEnabled && recentApp.pausesLeft != null) {
                    Text(
                        pluralStringResource(R.plurals.pauses_left_today, recentApp.pausesLeft, recentApp.pausesLeft),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (recentApp.pausesLeft == 0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Toggle Switch: the row itself opens the settings, so the switch needs its own label.
            val switchLabel = stringResource(R.string.limit_switch_description, recentApp.appName)
            Switch(
                checked = recentApp.isEnabled,
                onCheckedChange = onToggleLimit,
                modifier = Modifier
                    .scale(LimitConfigConstants.SCALE_SWITCH)
                    .semantics { contentDescription = switchLabel }
            )

            // Delete Button
            IconButton(
                onClick = { showDeleteDialog = true },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = stringResource(R.string.delete_confirm_button),
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f),
                    modifier = Modifier.size(dimensionResource(R.dimen.icon_size_small))
                )
            }
        }
    }

    // Confirm Delete Dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    text = recentApp.appName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    stringResource(R.string.delete_app_confirm_message),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete()
                        showDeleteDialog = false
                    },
                    shape = MaterialTheme.shapes.medium,
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.delete_confirm_button), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
            shape = MaterialTheme.shapes.large
        )
    }
}

@Composable
fun EmptyDashboard(onAddAppClick: () -> Unit) {
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
    val badgeBrush = remember(primaryContainer, secondaryContainer) {
        Brush.linearGradient(colors = listOf(primaryContainer, secondaryContainer))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(LimitConfigConstants.PADDING_EMPTY_CHART.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(LimitConfigConstants.EMPTY_STATE_BOX_SIZE.dp)
                .clip(CircleShape)
                .background(badgeBrush),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Add,
                contentDescription = null,
                modifier = Modifier.size(LimitConfigConstants.EMPTY_STATE_ICON_SIZE.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Spacer(modifier = Modifier.height(LimitConfigConstants.PADDING_EMPTY_CHART.dp))

        Text(
            stringResource(R.string.no_apps_yet),
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(LimitConfigConstants.PADDING_EMPTY_CHART.dp))

        Button(
            onClick = onAddAppClick,
            modifier = Modifier.heightIn(min = dimensionResource(R.dimen.button_height_medium)),
            shape = MaterialTheme.shapes.medium,
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
            contentPadding = PaddingValues(
                horizontal = dimensionResource(R.dimen.spacing_large),
                vertical = dimensionResource(R.dimen.spacing_medium)
            )
        ) {
            Text(
                stringResource(R.string.get_started),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardCurrentPeriodCard(
    usageState: UsageState,
    allEnabledApps: List<AppLimit>,
    onAppSelect: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
        ),
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LimitConfigConstants.PADDING_MEDIUM.dp)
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
                    modifier = Modifier.size(LimitConfigConstants.ICON_SIZE_MEDIUM.dp)
                )
                Spacer(modifier = Modifier.width(LimitConfigConstants.PADDING_SMALL.dp))
                Text(
                    text = stringResource(R.string.current_period_info_title),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }

            Spacer(modifier = Modifier.height(LimitConfigConstants.PADDING_DEFAULT.dp))

            // App Selector - Trượt hẳn theo nhóm 4 icon đầy đủ, không bị cắt nửa
            if (allEnabledApps.isNotEmpty()) {
                val appPages = remember(allEnabledApps) { allEnabledApps.chunked(4) }
                val pagerState = rememberPagerState(pageCount = { appPages.size })

                // Tự động cuộn đến trang chứa app được chọn nếu app đó thay đổi từ bên ngoài
                LaunchedEffect(usageState.selectedAppPackage, appPages) {
                    val selectedIndex = allEnabledApps.indexOfFirst { it.packageName == usageState.selectedAppPackage }
                    if (selectedIndex >= 0) {
                        val targetPage = selectedIndex / 4
                        if (targetPage != pagerState.currentPage && targetPage < appPages.size) {
                            pagerState.animateScrollToPage(targetPage)
                        }
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = LimitConfigConstants.PADDING_SMALL.dp)
                ) { pageIndex ->
                    val pageApps = appPages[pageIndex]
                    val centerSmallGroup = allEnabledApps.size < 4
                    val sideWeight = (4 - pageApps.size) / 2f
                    Row(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (centerSmallGroup) {
                            Spacer(modifier = Modifier.weight(sideWeight))
                        }
                        pageApps.forEach { app ->
                            val isSelected = app.packageName == usageState.selectedAppPackage

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .selectable(
                                        selected = isSelected,
                                        role = Role.Tab,
                                        onClick = { onAppSelect(app.packageName) }
                                    )
                                    .padding(vertical = LimitConfigConstants.PADDING_TINY.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AppIcon(
                                        packageName = app.packageName,
                                        contentDescription = app.appName,
                                        modifier = Modifier
                                            .size(LimitConfigConstants.SELECTOR_ICON_SIZE_INNER.dp)
                                            .clip(MaterialTheme.shapes.small)
                                    )

                                    Spacer(modifier = Modifier.height(LimitConfigConstants.PADDING_VERY_SMALL.dp))

                                    val indicatorColor by animateColorAsState(
                                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        animationSpec = Motion.fastColorSpec,
                                        label = "selectedAppDot"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(LimitConfigConstants.SELECTOR_INDICATOR_SIZE.dp)
                                            .clip(CircleShape)
                                            .background(indicatorColor)
                                    )
                                }
                            }
                        }

                        if (centerSmallGroup) {
                            Spacer(modifier = Modifier.weight(sideWeight))
                        } else {
                            // Preserve the four-slot layout for paged app lists.
                            repeat(4 - pageApps.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Chấm tròn báo trang nếu có nhiều hơn 1 trang (để người dùng nhận biết có trang tiếp theo)
                if (appPages.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = LimitConfigConstants.PADDING_VERY_SMALL.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(appPages.size) { index ->
                            val isCurrentPage = pagerState.currentPage == index
                            val dotSize by animateDpAsState(
                                targetValue = if (isCurrentPage) 6.dp else 4.dp,
                                animationSpec = Motion.fastDpSpec,
                                label = "pagerDotSize"
                            )
                            val dotColor by animateColorAsState(
                                targetValue = if (isCurrentPage) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
                                },
                                animationSpec = Motion.fastColorSpec,
                                label = "pagerDotColor"
                            )
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 3.dp)
                                    .size(dotSize)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                        }
                    }
                }

                // Selected App Name Display
                Text(
                    text = usageState.appName,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(LimitConfigConstants.PADDING_DEFAULT.dp))
            } else {
                // No apps enabled
                Text(
                    text = stringResource(R.string.no_apps_enabled),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = LimitConfigConstants.ALPHA_SUBTLE),
                    modifier = Modifier.fillMaxWidth().padding(vertical = LimitConfigConstants.PADDING_DEFAULT.dp),
                    textAlign = TextAlign.Center
                )
            }

            if (allEnabledApps.isNotEmpty()) {
                val animatedProgress by animateFloatAsState(
                    targetValue = usageState.progress.coerceIn(0f, 1f),
                    animationSpec = Motion.floatSpec,
                    label = "dashboardUsageProgress"
                )

                Text(
                    text = stringResource(R.string.time_remaining_label),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.7f)
                )
                Text(
                    text = if (usageState.quotaExceeded) {
                        stringResource(R.string.quota_exceeded)
                    } else if (usageState.notLimited) {
                        stringResource(R.string.no_limit_now)
                    } else {
                        formatDurationDashboard(usageState.timeRemaining)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = if (usageState.quotaExceeded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(LimitConfigConstants.PADDING_DEFAULT.dp))
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(dimensionResource(R.dimen.progress_bar_height)),
                    color = if (usageState.quotaExceeded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}

/** Same compact format as the rest of the app: "1h", "2m 30s". */
private fun formatDurationDashboard(seconds: Int): String = TimePeriodUtils.formatDuration(seconds)
