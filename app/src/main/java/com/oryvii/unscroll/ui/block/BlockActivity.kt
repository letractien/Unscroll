package com.oryvii.unscroll.ui.block

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.InstalledAppsRepository
import com.oryvii.unscroll.data.learning.StudyLanguage
import com.oryvii.unscroll.data.learning.ExerciseMode
import com.oryvii.unscroll.ui.learning.PhraseSpeaker
import com.oryvii.unscroll.ui.learning.SpeakResult
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import com.oryvii.unscroll.ui.theme.Motion
import com.oryvii.unscroll.ui.theme.UnscrollTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BlockActivity : ComponentActivity() {
    private var redirectPackageName by mutableStateOf<String?>(null)

    // The app that was blocked (null when the block did not come from a limited app).
    private var blockedPackage by mutableStateOf<String?>(null)
    private var blockedAppNameExtra by mutableStateOf<String?>(null)
    private var rewardBlocked by mutableStateOf(false)
    private val viewModel: BlockViewModel by viewModels()

    // Engine giọng đọc chỉ được khởi tạo khi người dùng mở thẻ học (PhraseSpeaker.start).
    private val speaker by lazy { PhraseSpeaker(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractIntentData(intent)
        setupBackPressHandler()
        scheduleAutoClose()
        startSpeakerWhenCardIsReady()
        enableEdgeToEdge()
        setContent {
            UnscrollTheme {
                val card by viewModel.card.collectAsStateWithLifecycle()
                val exercise by viewModel.exercise.collectAsStateWithLifecycle()
                val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
                val dailyLimitReached by viewModel.dailyLimitReached.collectAsStateWithLifecycle()
                val speakingKey by speaker.speaking.collectAsStateWithLifecycle()
                val redirectAppName by produceState(
                    initialValue = redirectPackageName?.let(InstalledAppsRepository::cachedLabel),
                    key1 = redirectPackageName
                ) {
                    val pkg = redirectPackageName ?: run { value = null; return@produceState }
                    value = InstalledAppsRepository.cachedLabel(pkg) ?: withContext(Dispatchers.IO) { getAppLabel(pkg) }
                }
                val blockedAppName by produceState(
                    initialValue = blockedAppNameExtra ?: blockedPackage?.let(InstalledAppsRepository::cachedLabel),
                    key1 = blockedPackage,
                    key2 = blockedAppNameExtra
                ) {
                    val extra = blockedAppNameExtra
                    if (!extra.isNullOrBlank()) {
                        value = extra
                        return@produceState
                    }
                    val pkg = blockedPackage ?: run { value = null; return@produceState }
                    value = InstalledAppsRepository.cachedLabel(pkg) ?: withContext(Dispatchers.IO) { getAppLabel(pkg) }
                }
                BlockActivityContent(
                    redirectAppName = redirectAppName,
                    rewardBlocked = rewardBlocked,
                    card = card,
                    exercise = exercise,
                    onReadingToggle = viewModel::setReadingShown,
                    onRevealChoices = viewModel::revealChoices,
                    onRevealListenText = viewModel::revealListenText,
                    onMeaningToggle = viewModel::setMeaningShown,
                    onListenOption = ::speakText,
                    blockedAppName = blockedAppName,
                    onUseBonus = ::useBonus,
                    onSelectOption = viewModel::selectOption,
                    onExerciseCheck = viewModel::checkExercise,
                    onExerciseGiveUp = viewModel::giveUpExercise,
                    onToggleTile = viewModel::toggleTile,
                    // Soft keyboard presses do not reach onUserInteraction: typing must restart the auto close too.
                    onType = { text ->
                        interactions.value++
                        viewModel.typeAnswer(text)
                    },
                    onNextQuestion = viewModel::nextQuestion,
                    isLoading = isLoading,
                    dailyLimitReached = dailyLimitReached,
                    speakingKey = speakingKey,
                    onListen = ::speak,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onContinue = { navigateAfterLimit() }
                )
            }
        }
    }

    /**
     * Preloads the bundled audio index off the main thread when a card appears, and only binds Android's
     * TextToSpeech service when the active sentence actually needs TTS (skipping TTS entirely for bundled
     * offline clips saves startup latency, RAM and battery).
     */
    private fun startSpeakerWhenCardIsReady() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.card.collectLatest { card ->
                    if (card == null) return@collectLatest
                    if (PhraseSpeaker.usesBundledAudio(card.language)) {
                        PhraseSpeaker.preloadRecordings(this@BlockActivity)
                        if (!speaker.hasRecording(card.phrase.text(card.language), card.language)) {
                            speaker.start()
                        }
                    } else {
                        speaker.start()
                    }
                }
            }
        }
    }

    override fun onStop() {
        // Màn hình chặn là singleInstance và vẫn sống khi người dùng bấm Home: không giữ engine giọng đọc.
        speaker.shutdown()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIntentData(intent)
        // Một lần chặn mới: chọn câu mới.
        viewModel.onBlockedAgain()
    }

    private fun extractIntentData(intent: Intent) {
        redirectPackageName = intent.getStringExtra(LimitConfigConstants.EXTRA_REDIRECT_PACKAGE_NAME)
        rewardBlocked = intent.getBooleanExtra(LimitConfigConstants.EXTRA_REWARD_BLOCKED, false)
        // The blocked app and the reason tell the question whether a right answer can earn bonus time.
        blockedPackage = intent.getStringExtra(LimitConfigConstants.EXTRA_PACKAGE_NAME)
        blockedAppNameExtra = intent.getStringExtra(LimitConfigConstants.EXTRA_APP_NAME)?.takeIf { it.isNotBlank() }
        viewModel.setBlockContext(reason = intent.getStringExtra(LimitConfigConstants.EXTRA_BLOCK_REASON))
    }

    private fun speak(language: StudyLanguage) {
        val phrase = viewModel.card.value?.phrase ?: return
        speakText(phrase.text(language), language)
    }

    /** One of the choices of the question, read in the study language. */
    private fun speakText(text: String) {
        val language = viewModel.card.value?.language ?: return
        speakText(text, language)
    }

    private fun speakText(text: String, language: StudyLanguage) {
        val listening = viewModel.exercise.value?.takeIf { it.mode == ExerciseMode.LISTEN && it.fullSentence == text }
        fun useReading() {
            val current = viewModel.exercise.value
            if (listening != null && current?.fullSentence == listening.fullSentence) viewModel.revealListenText()
        }
        when (speaker.toggle(text, language, ::useReading)) {
            SpeakResult.SPOKEN -> if (listening != null) viewModel.listenPlayed()
            SpeakResult.ENGINE_STARTING ->
                Toast.makeText(this, R.string.phrase_voice_not_ready, Toast.LENGTH_SHORT).show()
            SpeakResult.ENGINE_UNAVAILABLE -> {
                if (listening != null) useReading()
                else Toast.makeText(this, R.string.phrase_voice_unavailable, Toast.LENGTH_LONG).show()
            }
            SpeakResult.VOICE_MISSING -> {
                if (listening != null) useReading()
                else Toast.makeText(this, getString(R.string.phrase_voice_missing, language.name), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this) {
            navigateToHome()
        }
    }

    /**
     * Tự đóng màn hình chặn sau [BlockConstants.AUTO_CLOSE_DELAY_MS] không có thao tác nào.
     * Mỗi lần người dùng chạm hoặc bấm phím ([onUserInteraction]) bộ đếm bắt đầu lại từ đầu.
     * Bộ đếm chỉ chạy khi Activity ở trạng thái RESUMED: bị hủy khi onPause
     * và đếm lại từ đầu khi quay lại (kể cả khi nhận intent chặn mới).
     */
    private fun scheduleAutoClose() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                // A screen reader user cannot read the card in time: they leave with the button.
                val delayMs = autoCloseDelayMs() ?: return@repeatOnLifecycle
                // The countdown is paused while a sentence is being read and restarts when the reading ends.
                combine(interactions, speaker.speaking) { _, speaking -> speaking != null }
                    .collectLatest { speaking ->
                        if (speaking) return@collectLatest
                        delay(delayMs)
                        navigateAfterLimit()
                    }
            }
        }
    }

    // Each emission restarts the idle countdown (collectLatest cancels the pending delay).
    private val interactions = MutableStateFlow(0)

    override fun onUserInteraction() {
        super.onUserInteraction()
        interactions.value++
    }

    /** The user's own "time to take action" setting applies (Android 10+); null while touch exploration is on. */
    private fun autoCloseDelayMs(): Long? {
        val accessibility = getSystemService(AccessibilityManager::class.java)
        if (accessibility?.isTouchExplorationEnabled == true) return null
        val base = BlockConstants.AUTO_CLOSE_DELAY_MS
        if (accessibility == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return base
        return accessibility.getRecommendedTimeoutMillis(
            base.toInt(),
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
        ).toLong()
    }

    /** Opens the blocked app again: the monitor lets it run on the bonus time in the bank. */
    private fun useBonus() {
        val launch = blockedPackage?.let(packageManager::getLaunchIntentForPackage) ?: return
        try {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        } catch (_: Exception) {
            navigateToHome()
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
        // Two limited apps that redirect to each other would bounce between their block screens for ever: after
        // a redirect, the next block within a short time goes Home instead.
        val now = SystemClock.elapsedRealtime()
        val redirectAllowed = now - lastRedirectAtElapsed > REDIRECT_LOOP_GUARD_MS
        val redirectIntent = redirectPackageName
            ?.takeIf { redirectAllowed }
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
                lastRedirectAtElapsed = now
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

    private companion object {
        /** When the last redirect to another app was launched (elapsedRealtime); shared by every instance. */
        @Volatile
        var lastRedirectAtElapsed = -REDIRECT_LOOP_GUARD_MS
        const val REDIRECT_LOOP_GUARD_MS = 15_000L
    }
}

@Composable
private fun BlockActivityContent(
    redirectAppName: String?,
    rewardBlocked: Boolean,
    card: PhraseCardState?,
    exercise: ExerciseUi?,
    onReadingToggle: (Boolean) -> Unit,
    onRevealChoices: () -> Unit,
    onRevealListenText: () -> Unit,
    onMeaningToggle: (Boolean) -> Unit,
    onListenOption: (String) -> Unit,
    blockedAppName: String?,
    onUseBonus: () -> Unit,
    onSelectOption: (Int) -> Unit,
    onExerciseCheck: () -> Unit,
    onExerciseGiveUp: () -> Unit,
    onToggleTile: (Int) -> Unit,
    onType: (String) -> Unit,
    onNextQuestion: () -> Unit,
    isLoading: Boolean,
    dailyLimitReached: Boolean,
    speakingKey: String?,
    onListen: (StudyLanguage) -> Unit,
    onToggleFavorite: () -> Unit,
    onContinue: () -> Unit
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) { innerPadding ->
        BlockScreen(
            contentPadding = innerPadding,
            redirectAppName = redirectAppName,
            rewardBlocked = rewardBlocked,
            dailyLimitReached = dailyLimitReached,
            hasCard = card != null || isLoading,
            // The question is built a moment after the sentence is known: nothing is drawn until it is there.
            cardReady = card != null && (exercise != null || !isLoading),
            phraseCard = {
                when {
                    card == null -> Unit
                    exercise != null -> ExerciseCard(
                        exercise = exercise,
                        onReadingToggle = onReadingToggle,
                        onRevealChoices = onRevealChoices,
                        onRevealListenText = onRevealListenText,
                        onMeaningToggle = onMeaningToggle,
                        speakingKey = speakingKey,
                        onListenOption = onListenOption,
                        onSelect = onSelectOption,
                        onCheck = onExerciseCheck,
                        onGiveUp = onExerciseGiveUp,
                        onToggleTile = onToggleTile,
                        onType = onType,
                        onNextQuestion = onNextQuestion,
                        blockedAppName = blockedAppName,
                        onUseBonus = onUseBonus,
                        modifier = Modifier.fillMaxWidth()
                    )
                    // The question could not be prepared: the sentence alone still helps.
                    else -> PhraseCard(
                        state = card,
                        modifier = Modifier.fillMaxWidth(),
                        speakingKey = speakingKey,
                        onListen = onListen,
                        onToggleFavorite = onToggleFavorite
                    )
                }
            },
            onContinue = onContinue
        )
    }
}

@Composable
fun BlockScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    redirectAppName: String? = null,
    rewardBlocked: Boolean = false,
    hasCard: Boolean = false,
    cardReady: Boolean = true,
    dailyLimitReached: Boolean = false,
    phraseCard: @Composable () -> Unit = {},
    onContinue: () -> Unit
) {
    Box(
        // The gradient fills the whole window (behind the system bars); the insets only pad the content.
        modifier = modifier
            .fillMaxSize()
            .background(brush = createBackgroundBrush())
            .padding(contentPadding)
            .consumeWindowInsets(contentPadding)
            // The typed question keeps its field and buttons above the keyboard.
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        BlockContent(
            hasCard = hasCard,
            cardReady = cardReady,
            redirectAppName = redirectAppName,
            rewardBlocked = rewardBlocked,
            dailyLimitReached = dailyLimitReached,
            phraseCard = phraseCard,
            onContinue = onContinue
        )
    }
}

@Composable
private fun createBackgroundBrush(): Brush {
    val background = MaterialTheme.colorScheme.background
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    return remember(background, primaryContainer) {
        val topGlow = lerp(background, primaryContainer, 0.35f)
        Brush.verticalGradient(colors = listOf(topGlow, background, background))
    }
}

@Composable
private fun BlockContent(
    hasCard: Boolean,
    cardReady: Boolean,
    redirectAppName: String?,
    rewardBlocked: Boolean,
    dailyLimitReached: Boolean,
    phraseCard: @Composable () -> Unit,
    onContinue: () -> Unit
) {
    if (hasCard) {
        // The sentence is read after the first frame. Until it is there nothing else is drawn (no bare header
        // with an empty middle); the whole screen then fades in at once.
        AnimatedVisibility(
            visible = cardReady,
            enter = Motion.fadeInStandard
        ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = BlockConstants.CONTENT_MAX_WIDTH.dp)
                .padding(
                    horizontal = BlockConstants.CONTENT_PADDING_HORIZONTAL.dp,
                    vertical = BlockConstants.CONTENT_PADDING_VERTICAL.dp
                )
        ) {
            BlockCompactHeader()
            Spacer(modifier = Modifier.height(BlockConstants.VERTICAL_SPACING_SMALL.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                phraseCard()
            }
            Spacer(modifier = Modifier.height(BlockConstants.VERTICAL_SPACING_SMALL.dp))
            CloseButton(
                redirectAppName = redirectAppName,
                subtle = true,
                onClick = onContinue
            )
        }
        }
        return
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = BlockConstants.CONTENT_MAX_WIDTH.dp)
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = BlockConstants.CONTENT_PADDING_HORIZONTAL.dp,
                vertical = BlockConstants.CONTENT_PADDING_VERTICAL.dp
            )
    ) {
        Spacer(modifier = Modifier.weight(1f))
        BlockHeroBadge()
        Spacer(modifier = Modifier.height(BlockConstants.VERTICAL_SPACING_LARGE.dp))
        Text(
            text = stringResource(R.string.block_screen_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(BlockConstants.VERTICAL_SPACING_SMALL.dp))
        Text(
            text = if (rewardBlocked) {
                stringResource(
                    R.string.reward_blocked_description,
                    redirectAppName ?: stringResource(R.string.reward_blocked_default_app)
                )
            } else {
                stringResource(R.string.block_screen_description)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        if (dailyLimitReached) {
            Spacer(modifier = Modifier.height(BlockConstants.VERTICAL_SPACING_SMALL.dp))
            Text(
                text = stringResource(R.string.learning_daily_limit_reached),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        CloseButton(
            redirectAppName = redirectAppName,
            subtle = false,
            onClick = onContinue
        )
    }
}

@Composable
private fun BlockCompactHeader() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            modifier = Modifier.size(BlockConstants.HEADER_BADGE_SIZE.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.HourglassBottom,
                    contentDescription = stringResource(R.string.relax_content_description),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(BlockConstants.HEADER_ICON_SIZE.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.block_screen_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun BlockHeroBadge() {
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer
    val badgeBrush = remember(primaryContainer, secondaryContainer) {
        Brush.linearGradient(colors = listOf(primaryContainer, secondaryContainer))
    }
    Box(
        modifier = Modifier
            .size(BlockConstants.EMPTY_BADGE_SIZE.dp)
            .clip(CircleShape)
            .background(badgeBrush),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.HourglassBottom,
            contentDescription = stringResource(R.string.relax_content_description),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(BlockConstants.ICON_SIZE.dp)
        )
    }
}

@Composable
private fun CloseButton(
    redirectAppName: String?,
    subtle: Boolean,
    onClick: () -> Unit
) {
    val label = redirectAppName?.let {
        stringResource(R.string.open_redirect_app_button, it)
    } ?: stringResource(R.string.close_app_button)

    if (subtle) {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT),
                contentColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else {
        Button(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = dimensionResource(R.dimen.button_height_large)),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            shape = MaterialTheme.shapes.medium,
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
