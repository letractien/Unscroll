package com.oryvii.unscroll.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlin.math.roundToInt

private const val LARGEST_ICON_DP = 56
private const val MAX_ICON_PIXELS = 128
private const val FOREGROUND_CACHE_BYTES = 8 * 1024 * 1024
private const val RECENT_ICONS_BYTES = 512 * 1024

private object AppIcons {
    val cache = AppIconCache<ImageBitmap>(
        maxBytes = FOREGROUND_CACHE_BYTES,
        sizeOf = { it.width * it.height * 4 },
        elapsedMillis = SystemClock::elapsedRealtime,
        dispatcher = Dispatchers.IO.limitedParallelism(2)
    )

    var packageRevision by mutableIntStateOf(0)
        private set
    private var observingPackages = false

    fun observePackages(context: Context) {
        if (observingPackages) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val packageName = intent.data?.schemeSpecificPart ?: return
                val replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                if (replacing && intent.action != Intent.ACTION_PACKAGE_REPLACED) return
                cache.invalidate(packageName)
                packageRevision++
            }
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        observingPackages = true
    }
}

/** Keep the few icons most likely to be seen again when a blocked app reopens Unscroll. */
internal fun trimAppIconCache(keepRecent: Boolean) {
    AppIcons.cache.trimToSize(if (keepRecent) RECENT_ICONS_BYTES else 0)
}

private fun decodeAppIcon(context: Context, key: AppIconKey): ImageBitmap? {
    val drawable = try {
        context.packageManager.getApplicationIcon(key.packageName)
    } catch (_: PackageManager.NameNotFoundException) {
        return null
    } catch (_: Resources.NotFoundException) {
        return null
    } catch (_: SecurityException) {
        return null
    }
    val bitmap = drawable.toBitmap(key.pixels, key.pixels)
    if (bitmap.config == Bitmap.Config.HARDWARE) return bitmap.asImageBitmap()
    // Upload once on the loader thread. toBitmap can return PackageManager's own bitmap.
    val hardware = bitmap.copy(Bitmap.Config.HARDWARE, false) ?: return bitmap.asImageBitmap()
    if (bitmap !== (drawable as? BitmapDrawable)?.bitmap) bitmap.recycle()
    return hardware.asImageBitmap()
}

/**
 * Installed-app icon. A cached icon is drawn in the same frame the screen is built, which keeps
 * screen transitions from spending their first frame on image-loading machinery; a missing icon
 * is decoded off the main thread and a placeholder is shown meanwhile.
 */
@Composable
fun AppIcon(
    packageName: String,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pixels = (LARGEST_ICON_DP * LocalDensity.current.density).roundToInt().coerceIn(1, MAX_ICON_PIXELS)
    val nightMode = LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK
    val key = remember(packageName, pixels, nightMode) { AppIconKey(packageName, pixels, nightMode) }
    val revision = AppIcons.packageRevision
    var icon by remember(key, revision) { mutableStateOf(AppIcons.cache.get(key)) }
    if (icon == null) {
        LaunchedEffect(key, revision, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                AppIcons.observePackages(context)
                icon = AppIcons.cache.load(key) { decodeAppIcon(context, key) }
            }
        }
    }

    val current = icon
    if (current != null) {
        // Keep transparent pixels truly transparent. A surface-colored background
        // shows through rounded app icons as a faint border around their corners.
        Image(
            bitmap = current,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit
        )
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Outlined.Apps,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
