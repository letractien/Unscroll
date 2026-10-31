package com.oryvii.unscroll.ui.block

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.oryvii.unscroll.R
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import com.oryvii.unscroll.ui.theme.UnscrollTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class BlockActivity : ComponentActivity() {
    private var redirectPackageName by mutableStateOf<String?>(null)
    private var rewardBlocked by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractIntentData(intent)
        setupBackPressHandler()
        scheduleAutoClose()
        enableEdgeToEdge()
        setContent {
            UnscrollTheme {
                BlockActivityContent(
                    redirectAppName = redirectPackageName?.let(::getAppLabel),
                    rewardBlocked = rewardBlocked,
                    onContinue = { navigateAfterLimit() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIntentData(intent)
    }

    private fun extractIntentData(intent: Intent) {
        redirectPackageName = intent.getStringExtra(LimitConfigConstants.EXTRA_REDIRECT_PACKAGE_NAME)
        rewardBlocked = intent.getBooleanExtra(LimitConfigConstants.EXTRA_REWARD_BLOCKED, false)
    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this) {
            navigateToHome()
        }
    }

    /**
     * Tự đóng màn hình chặn sau [BlockConstants.AUTO_CLOSE_DELAY_MS].
     * Bộ đếm chỉ chạy khi Activity ở trạng thái RESUMED: bị hủy khi onPause
     * và đếm lại từ đầu khi quay lại (kể cả khi nhận intent chặn mới).
     */
    private fun scheduleAutoClose() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                delay(BlockConstants.AUTO_CLOSE_DELAY_MS)
                navigateAfterLimit()
            }
        }
    }

    private fun getAppLabel(packageName: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            packageName
        }
    }

    private fun navigateAfterLimit() {
        if (isFinishing) return
        val redirectIntent = redirectPackageName
            ?.let(packageManager::getLaunchIntentForPackage)
            ?.apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }

        if (redirectIntent != null) {
            try {
                startActivity(redirectIntent)
                finish()
                return
            } catch (_: Exception) {
                // App redirect không còn tồn tại, về home
            }
        }
        navigateToHome()
    }

    private fun navigateToHome() {
        if (isFinishing) return
        val homeIntent = createHomeIntent()
        startActivity(homeIntent)
        finish()
    }

    private fun createHomeIntent(): Intent {
        return Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }
}

@Composable
private fun BlockActivityContent(
    redirectAppName: String?,
    rewardBlocked: Boolean,
    onContinue: () -> Unit
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        BlockScreen(
            modifier = Modifier.padding(innerPadding),
            redirectAppName = redirectAppName,
            rewardBlocked = rewardBlocked,
            onContinue = onContinue
        )
    }
}

@Composable
fun BlockScreen(
    modifier: Modifier = Modifier,
    redirectAppName: String? = null,
    rewardBlocked: Boolean = false,
    onContinue: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(brush = createGradientBrush()),
        contentAlignment = Alignment.Center
    ) {
        BlockContent(redirectAppName = redirectAppName, rewardBlocked = rewardBlocked, onContinue = onContinue)
    }
}

@Composable
private fun createGradientBrush(): Brush {
    return Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.tertiaryContainer
        )
    )
}

@Composable
private fun BlockContent(redirectAppName: String?, rewardBlocked: Boolean, onContinue: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(BlockConstants.CONTENT_PADDING.dp)
    ) {
        BlockIcon()
        Spacer(modifier = Modifier.height(BlockConstants.VERTICAL_SPACING_MEDIUM.dp))
        BlockTitle()
        Spacer(modifier = Modifier.height(BlockConstants.VERTICAL_SPACING_SMALL.dp))
        if (rewardBlocked) {
            Text(
                text = stringResource(
                    R.string.reward_blocked_description,
                    redirectAppName ?: stringResource(R.string.reward_blocked_default_app)
                ),
                color = MaterialTheme.colorScheme.onPrimary,
                textAlign = TextAlign.Center
            )
        } else {
            BlockDescription()
        }
        Spacer(modifier = Modifier.height(BlockConstants.VERTICAL_SPACING_LARGE.dp))
        CloseButton(redirectAppName = redirectAppName, onClick = onContinue)
    }
}

@Composable
private fun BlockIcon() {
    Icon(
        imageVector = Icons.Default.Favorite,
        contentDescription = stringResource(R.string.relax_content_description),
        tint = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.size(BlockConstants.ICON_SIZE.dp)
    )
}

@Composable
private fun BlockTitle() {
    Text(
        text = stringResource(R.string.block_screen_title),
        style = MaterialTheme.typography.displayMedium,
        color = MaterialTheme.colorScheme.onPrimary,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun BlockDescription() {
    Text(
        text = stringResource(R.string.block_screen_description),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = BlockConstants.ALPHA_DESCRIPTION_TEXT),
        textAlign = TextAlign.Center
    )
}

@Composable
private fun CloseButton(redirectAppName: String?, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = createButtonColors(),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = BlockConstants.BUTTON_ELEVATION.dp
        ),
        shape = MaterialTheme.shapes.medium
    ) {
        Text(
            text = redirectAppName?.let {
                stringResource(R.string.open_redirect_app_button, it)
            } ?: stringResource(R.string.close_app_button),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(
                horizontal = BlockConstants.BUTTON_HORIZONTAL_PADDING.dp,
                vertical = BlockConstants.BUTTON_VERTICAL_PADDING.dp
            )
        )
    }
}

@Composable
private fun createButtonColors(): ButtonColors {
    return ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.primary
    )
}
