package com.oryvii.unscroll.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import com.oryvii.unscroll.R
import com.oryvii.unscroll.util.PermissionManager

/** Special-access permissions the monitor needs; both are granted on a system Settings screen. */
enum class MonitorPermission { USAGE_ACCESS, OVERLAY }

/**
 * Returns a function that asks for [MonitorPermission]s the way Google Play requires: an in-app
 * explanation of what the access is used for comes first, and Settings only opens once the user
 * chooses to continue.
 */
@Composable
fun rememberPermissionRequester(): (MonitorPermission) -> Unit {
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<MonitorPermission?>(null) }

    pending?.let { permission ->
        val usage = permission == MonitorPermission.USAGE_ACCESS
        AlertDialog(
            onDismissRequest = { pending = null },
            shape = MaterialTheme.shapes.large,
            title = {
                Text(
                    stringResource(if (usage) R.string.disclosure_usage_title else R.string.disclosure_overlay_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    stringResource(if (usage) R.string.disclosure_usage_body else R.string.disclosure_overlay_body),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    if (usage) {
                        PermissionManager.requestUsageStatsPermission(context)
                    } else {
                        PermissionManager.requestOverlayPermission(context)
                    }
                }) { Text(stringResource(R.string.disclosure_continue), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(R.string.disclosure_not_now)) }
            }
        )
    }
    return remember { { permission -> pending = permission } }
}

/**
 * Asks once per launch for the notification permission (Android 13+). Without it the monitor's
 * ongoing notification, which tells the user limits are being enforced, is hidden.
 */
@Composable
fun RequestNotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
