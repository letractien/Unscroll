package com.oryvii.unscroll.ui.appselection

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oryvii.unscroll.R
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.oryvii.unscroll.service.UsageMonitorService
import com.oryvii.unscroll.ui.components.AppPickerScreen
import com.oryvii.unscroll.ui.components.PauseRejectedToast
import com.oryvii.unscroll.ui.components.MonitorPermission
import com.oryvii.unscroll.ui.components.rememberMonitorPermissions
import com.oryvii.unscroll.ui.components.rememberPermissionRequester
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants

@Composable
fun AppSelectionScreen(
    viewModel: AppSelectionViewModel,
    onAppClick: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    PauseRejectedToast(viewModel.pauseRejected)
    val context = LocalContext.current
    
    val permissions by rememberMonitorPermissions()
    val requestPermission = rememberPermissionRequester()
    val hasUsagePermission = permissions?.usage ?: true
    val hasOverlayPermission = permissions?.overlay ?: true
    LaunchedEffect(permissions?.usage) {
        if (permissions?.usage == true) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, UsageMonitorService::class.java))
            }.onFailure { error ->
                Log.e(LimitConfigConstants.TAG_USAGE_MONITOR, LimitConfigConstants.MSG_FAILED_AUTO_START, error)
            }
        }
    }

    AppPickerScreen(
        title = stringResource(R.string.select_app),
        apps = uiState.apps,
        selectedPackages = uiState.selectedPackageNames,
        isLoading = uiState.isLoading,
        onNavigateBack = onNavigateBack,
        onToggle = { app, checked -> viewModel.toggleAppSelection(app, checked) },
        onAppClick = { onAppClick(it.packageName) },
        header = {
            if (!hasUsagePermission || !hasOverlayPermission) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!hasUsagePermission) PermissionCard(
                        stringResource(R.string.permission_usage_title), stringResource(R.string.grant_permission_button),
                        onClick = { requestPermission(MonitorPermission.USAGE_ACCESS) })
                    if (!hasOverlayPermission) PermissionCard(
                        stringResource(R.string.permission_overlay_title), stringResource(R.string.grant_permission_button),
                        onClick = { requestPermission(MonitorPermission.OVERLAY) })
                }
            }
        }
    )
}

@Composable
fun PermissionCard(
    title: String,
    buttonText: String,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(dimensionResource(R.dimen.spacing_normal))) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.spacing_medium)))
            Button(
                onClick = onClick,
                modifier = Modifier.heightIn(min = 40.dp),
                contentPadding = PaddingValues(horizontal = dimensionResource(R.dimen.spacing_normal), vertical = 6.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                shape = MaterialTheme.shapes.medium
            ) {
                Text(buttonText, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
