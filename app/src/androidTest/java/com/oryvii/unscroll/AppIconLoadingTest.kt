package com.oryvii.unscroll

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.ui.components.AppIcon
import com.oryvii.unscroll.ui.theme.UnscrollTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class AppIconLoadingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun multipleIconsAndRepeatedReturnsShareTheActualPackageManagerLookup() {
        val app = compose.activity.application as UnscrollApplication
        val lookups = AtomicInteger()
        val countingContext = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this

            override fun getPackageManager(): PackageManager {
                // Older Android versions also consult PackageManager to register the receiver on main.
                if (Looper.myLooper() != Looper.getMainLooper()) lookups.incrementAndGet()
                return super.getPackageManager()
            }
        }
        val showing = mutableStateOf(true)
        compose.runOnIdle { app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) }
        compose.setContent {
            UnscrollTheme {
                if (showing.value) {
                    CompositionLocalProvider(LocalContext provides countingContext) {
                        Row(Modifier.background(Color.Black)) {
                            repeat(4) { index ->
                                AppIcon(app.packageName, "App icon $index", Modifier.size(32.dp))
                            }
                        }
                    }
                }
            }
        }

        val icon = compose.onNodeWithContentDescription("App icon 0")
        compose.waitUntil(timeoutMillis = 5_000) {
            if (lookups.get() == 0) return@waitUntil false
            val pixels = icon.captureToImage().toPixelMap()
            // The real Unscroll icon has a cream background. The generic placeholder does not.
            (0 until pixels.height).any { y ->
                (0 until pixels.width).any { x ->
                    val pixel = pixels[x, y]
                    pixel.red > 0.92f && pixel.green > 0.84f && pixel.blue < 0.93f && pixel.red - pixel.blue > 0.08f
                }
            }
        }
        assertEquals(1, lookups.get())

        repeat(3) {
            compose.runOnIdle {
                showing.value = false
                app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
            }
            icon.assertDoesNotExist()
            compose.runOnIdle { showing.value = true }
            icon.assertIsDisplayed()
        }
        assertEquals(1, lookups.get())
    }
}
