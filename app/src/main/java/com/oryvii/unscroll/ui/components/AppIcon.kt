package com.oryvii.unscroll.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 128px is enough for every icon size used in the app (up to 48dp at xxxhdpi is 192px, scaled down nicely). */
private const val ICON_SIZE_PX = 128
private const val CACHE_SIZE_BYTES = 8 * 1024 * 1024

/** Decoded app icons shared by every screen, so an icon already shown elsewhere draws synchronously. */
private object AppIconCache {
    private val cache = object : LruCache<String, ImageBitmap>(CACHE_SIZE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    operator fun get(packageName: String): ImageBitmap? = cache.get(packageName)

    fun clear() = cache.evictAll()

    /** Called off the main thread: decoding and the GPU upload both happen here, not while drawing. */
    fun load(context: Context, packageName: String): ImageBitmap? = runCatching {
        val bitmap = context.packageManager.getApplicationIcon(packageName).toBitmap(ICON_SIZE_PX, ICON_SIZE_PX)
        // A hardware bitmap is already on the GPU, so the RenderThread never has to upload the
        // icon in the middle of a transition (e.g. when the dashboard slides back into view).
        val hardware = bitmap.copy(Bitmap.Config.HARDWARE, false)
        val result = if (hardware != null) {
            // Reclaim the intermediate software copy right away instead of waiting for GC during picker scrolls.
            bitmap.recycle()
            hardware
        } else {
            bitmap
        }
        result.asImageBitmap()
    }.getOrNull()?.also { cache.put(packageName, it) }
}

/**
 * Drops the decoded icons. The process lives as long as the monitor service, so without this the GPU
 * buffers of up to 128 icons would stay pinned long after the last picker was closed.
 */
fun clearAppIconCache() = AppIconCache.clear()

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
    // Keyed by package: when a list slot is reused for another app, the previous app's bitmap must
    // not stay on screen (produceState keeps its value across key changes, which showed one app's
    // icon on another app's row).
    val icon = remember(packageName) { mutableStateOf(AppIconCache[packageName]) }
    LaunchedEffect(packageName) {
        if (icon.value == null) {
            icon.value = withContext(Dispatchers.IO) { AppIconCache.load(context, packageName) }
        }
    }

    val current = icon.value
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
