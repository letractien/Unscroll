package com.oryvii.unscroll.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
data class MonitorPermissions(val usage: Boolean, val overlay: Boolean) {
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
                    overlay = PermissionManager.hasOverlayPermission(context)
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
    val current = permissions ?: return
    if (current.allGranted) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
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
        }
    }
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, onGrant: () -> Unit) {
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
            TextButton(onClick = onGrant) {
                Text(stringResource(R.string.grant_permission_button))
            }
        }
    }
}
