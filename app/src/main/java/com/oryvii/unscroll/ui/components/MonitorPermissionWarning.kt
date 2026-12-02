package com.oryvii.unscroll.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.oryvii.unscroll.R
import com.oryvii.unscroll.util.PermissionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Usage access and overlay permission; null until the first check completes. */
@Immutable
data class MonitorPermissions(
    val usage: Boolean,
    val overlay: Boolean,
    /** False only on Android 13+ while notifications are blocked and the user has not hidden the row. */
    val notificationsOk: Boolean = true
) {
    val allGranted: Boolean get() = usage && overlay
}

/**
 * Permissions only change while the user is in Settings, so they are re-checked each time the
 * screen resumes. The checks are binder calls and run off the main thread so they never stall
 * the frame that builds the screen during a navigation transition.
 */
@Composable
fun rememberMonitorPermissions(): State<MonitorPermissions?> {
    val context = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val permissions = remember { mutableStateOf<MonitorPermissions?>(null) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            permissions.value = withContext(Dispatchers.IO) {
                MonitorPermissions(
                    usage = PermissionManager.hasUsageStatsPermission(context),
                    overlay = PermissionManager.hasOverlayPermission(context),
                    notificationsOk = !PermissionManager.notificationsBlocked(context).also { blocked ->
                        if (!blocked) PermissionManager.forgetNotificationRowHidden(context)
                    } || PermissionManager.isNotificationRowHidden(context)
                )
            }
        }
    }
    return permissions
}

@Composable
fun MonitorPermissionWarning() {
    val permissions by rememberMonitorPermissions()
    val requestPermission = rememberPermissionRequester()
    val context = LocalContext.current
    // Hides the row at once; the stored flag keeps it hidden on later checks.
    var notificationRowHidden by rememberSaveable { mutableStateOf(false) }
    val current = permissions ?: return
    val showNotificationRow = !current.notificationsOk && !notificationRowHidden
    if (current.allGranted && !showNotificationRow) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            PermissionRow(stringResource(R.string.permission_usage_title), current.usage) {
                requestPermission(MonitorPermission.USAGE_ACCESS)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f))
            PermissionRow(stringResource(R.string.permission_overlay_title), current.overlay) {
                requestPermission(MonitorPermission.OVERLAY)
            }
            if (showNotificationRow) {
                HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f))
                PermissionRow(
                    stringResource(R.string.permission_notifications_title),
                    granted = false,
                    onHide = {
                        notificationRowHidden = true
                        PermissionManager.hideNotificationRow(context)
                    }
                ) {
                    PermissionManager.openNotificationSettings(context)
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, onHide: (() -> Unit)? = null, onGrant: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        if (granted) {
            Text(stringResource(R.string.permission_granted), style = MaterialTheme.typography.labelLarge)
        } else {
            if (onHide != null) {
                TextButton(onClick = onHide) {
                    Text(stringResource(R.string.permission_hide))
                }
            }
            TextButton(onClick = onGrant) {
                Text(stringResource(R.string.grant_permission_button))
            }
        }
    }
}
