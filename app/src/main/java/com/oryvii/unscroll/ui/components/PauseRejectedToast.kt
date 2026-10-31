package com.oryvii.unscroll.ui.components

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.oryvii.unscroll.R
import kotlinx.coroutines.flow.Flow

/** Tells the user why a limit switch snapped back on. */
@Composable
fun PauseRejectedToast(appNames: Flow<String>) {
    val context = LocalContext.current
    val resources = LocalResources.current
    LaunchedEffect(appNames) {
        appNames.collect { appName ->
            Toast.makeText(
                context,
                resources.getString(R.string.pause_limit_reached, appName),
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
