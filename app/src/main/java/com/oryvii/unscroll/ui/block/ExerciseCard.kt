package com.oryvii.unscroll.ui.block

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.foundation.layout.size
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.ExerciseMode
import com.oryvii.unscroll.ui.learning.PhraseSpeaker
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.oryvii.unscroll.R
import com.oryvii.unscroll.ui.components.localizedText
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import kotlinx.coroutines.delay

/** What the exercise card shows now; the ViewModel decides, this file only draws. */
sealed interface ExerciseStep {
    /** The learner sees the situation and must produce the answer before recognition choices appear. */
    data class Recall(val options: List<String>) : ExerciseStep

    data class Choosing(val options: List<String>, val selected: Int?) : ExerciseStep

    /** [bonusMs] is the bonus time this answer earned; [capReached] when it earned nothing because the day's cap is full. */
    data class Result(
        val correct: Boolean,
        val bonusMs: Long = 0L,
        val capReached: Boolean = false,
        /** What is in the shared bonus bank after this answer; above 0 the blocked app (or any other) can be used now. */
        val balanceMs: Long = 0L,
        /** Choices kept in place after checking or giving up so the correct answer is highlighted directly on the card. */
        val options: List<String> = emptyList(),
        /** Index the learner picked, or null when they tapped "I don't know". */
        val selected: Int? = null
    ) : ExerciseStep
}

/**
 * One question on the block screen. Supports three progressive modes by review stage:
 * [ExerciseMode.CHOOSE] (0-1), [ExerciseMode.CLOZE] (2, 4+), and [ExerciseMode.LISTEN] (3).
 */
data class ExerciseUi(
    val mode: ExerciseMode = ExerciseMode.CHOOSE,
    val cue: String,
    val cueTag: String,
    val grammarHint: String,
    /** A small transfer task shown after the answer: change one detail and say a new sentence. */
    val applicationPrompt: String = "",
    val languageName: String,
    val optionTag: String,
    val studyLanguageTag: String = optionTag,
    val target: String,
    val fullSentence: String = target,
    val fullSentenceReading: String? = null,
    val clozeSentence: String? = null,
    val listenTextRevealed: Boolean = false,
    val step: ExerciseStep,
    /** The reading (for example pinyin) of each option, by the option's text; empty for a language without one. */
    val optionReadings: Map<String, String> = emptyMap(),
    /** Whether the readings are shown now; remembered across cards via settings. */
    val readingShown: Boolean = true,
    /** True whenever reading was enabled at any point during this question: forfeits bonus time for this question. */
    val readingUsedForQuestion: Boolean = false,
    /** What the reading is called (for example "pinyin"), for the switch that toggles it. */
    val readingName: String? = null,
    /** Elapsed-realtime timestamp when the choices appeared, used for the live bonus time ticker. */
    val choicesShownAtMs: Long = 0L,
    /** Max bonus seconds per right answer when eligible; null when bonus is off or ineligible. */
    val bonusMaxSeconds: Int? = null,
    /** Remaining daily bonus cap (ms) so the live ticker matches what can actually be credited. */
    val bonusCapLeftMs: Long = 0L,
    /** Conversation scene and turn index (e.g. "At the cafe · 2/5") when studying a mini-dialogue. */
    val sceneLabel: String = "",
    /** Partner turn leading naturally into this question and answer. */
    val previousTurnText: String? = null,
    val previousTurnReading: String? = null,
    val previousTurnMeaning: String? = null
)

/**
 * Question card of the block screen. First the meaning and a grammar hint with a few seconds to try to say the
 * sentence (retrieval before recognition); then the sentences to pick from with "I don't know" and "Check" on one
 * row. It uses the same card, buttons and sizes as [PhraseCard]; the content scrolls when it does not fit, while the
 * buttons stay in view.
 */
@Composable
fun ExerciseCard(
    exercise: ExerciseUi,
    onSelect: (Int) -> Unit,
    onCheck: () -> Unit,
    onGiveUp: () -> Unit,
    onNextQuestion: () -> Unit = {},
    blockedAppName: String? = null,
    onUseBonus: () -> Unit = {},
    onReadingToggle: (Boolean) -> Unit = {},
    onRevealChoices: () -> Unit = {},
    onRevealListenText: () -> Unit = {},
    speakingKey: String? = null,
    onListenOption: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val step = exercise.step
    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = tween(LimitConfigConstants.ANIM_DURATION_TWEEN, easing = EaseInOutCubic)
            ),
        shape = RoundedCornerShape(BlockConstants.CARD_CORNER_RADIUS.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = exercise.sceneLabel.ifBlank { stringResource(R.string.exercise_prompt) },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (step is ExerciseStep.Choosing && exercise.bonusMaxSeconds != null && !exercise.readingUsedForQuestion) {
                            LiveBonusTickerChip(
                                choicesShownAtMs = exercise.choicesShownAtMs,
                                maxSeconds = exercise.bonusMaxSeconds,
                                capLeftMs = exercise.bonusCapLeftMs
                            )
                        }
                        // The switch is only for a language with a reading system, and only while choosing.
                        if (step is ExerciseStep.Choosing && exercise.optionReadings.isNotEmpty() && exercise.readingName != null) {
                            val name = exercise.readingName.replaceFirstChar { it.uppercase() }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Switch(
                                    checked = exercise.readingShown,
                                    onCheckedChange = onReadingToggle,
                                    modifier = Modifier.scale(0.8f)
                                )
                            }
                        }
                    }
                }
                if (exercise.previousTurnText != null) {
                    DialogueContextBox(
                        exercise = exercise,
                        speakingKey = speakingKey,
                        onListenOption = onListenOption
                    )
                }
                Surface(
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        when (exercise.mode) {
                            ExerciseMode.CHOOSE -> {
                                Text(
                                    text = localizedText(exercise.cue, exercise.cueTag),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        localeList = LocaleList(exercise.cueTag)
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            ExerciseMode.CLOZE -> {
                                Text(
                                    text = localizedText(exercise.cue, exercise.cueTag),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        localeList = LocaleList(exercise.cueTag)
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val isResult = step is ExerciseStep.Result
                                val displaySentence = if (isResult) exercise.fullSentence else (exercise.clozeSentence ?: exercise.fullSentence)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = localizedText(displaySentence, exercise.studyLanguageTag),
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                localeList = LocaleList(exercise.studyLanguageTag)
                                            ),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (isResult && !exercise.fullSentenceReading.isNullOrBlank()) {
                                            Text(
                                                text = exercise.fullSentenceReading,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    if (isResult) {
                                        val playing = speakingKey == PhraseSpeaker.keyOf(exercise.fullSentence, exercise.studyLanguageTag)
                                        FilledTonalIconButton(
                                            onClick = { onListenOption(exercise.fullSentence) },
                                            modifier = Modifier.size(28.dp),
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                                contentColor = MaterialTheme.colorScheme.primary
                                            )
                                        ) {
                                            Icon(
                                                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.exercise_listen_option),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            ExerciseMode.LISTEN -> {
                                val isResult = step is ExerciseStep.Result
                                val playing = speakingKey == PhraseSpeaker.keyOf(exercise.fullSentence, exercise.studyLanguageTag)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalIconButton(
                                        onClick = { onListenOption(exercise.fullSentence) },
                                        modifier = Modifier.size(30.dp),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    ) {
                                        Icon(
                                            imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.exercise_listen_option),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (isResult || exercise.listenTextRevealed) {
                                            Text(
                                                text = localizedText(exercise.fullSentence, exercise.studyLanguageTag),
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    localeList = LocaleList(exercise.studyLanguageTag)
                                                ),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (!exercise.fullSentenceReading.isNullOrBlank()) {
                                                Text(
                                                    text = exercise.fullSentenceReading,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = stringResource(R.string.exercise_listen_prompt),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    if (!isResult && !exercise.listenTextRevealed) {
                                        Surface(
                                            onClick = onRevealListenText,
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.exercise_show_text),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (exercise.grammarHint.isNotBlank()) {
                            Text(
                                text = localizedText(exercise.grammarHint, exercise.studyLanguageTag),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    localeList = LocaleList(exercise.studyLanguageTag)
                                ),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                val visibleOptions = when (step) {
                    is ExerciseStep.Recall -> emptyList()
                    is ExerciseStep.Choosing -> step.options
                    is ExerciseStep.Result -> step.options
                }
                val showAudioPerOption = exercise.mode == ExerciseMode.CHOOSE
                visibleOptions.forEachIndexed { index, option ->
                    val isChoosing = step is ExerciseStep.Choosing
                    val isResult = step is ExerciseStep.Result
                    val isCorrectOption = isResult && option == exercise.target
                    val isWrongPicked = isResult && step.selected == index && option != exercise.target
                    val isDimmed = isResult && !isCorrectOption && !isWrongPicked
                    // Always reveal pinyin on the correct answer after checking/giving up so the learner can read it.
                    val showOptionReading = exercise.mode == ExerciseMode.CHOOSE && (exercise.readingShown || isCorrectOption)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        OptionButton(
                            text = localizedText(option, exercise.optionTag),
                            optionTag = exercise.optionTag,
                            reading = if (showOptionReading) exercise.optionReadings[option] else null,
                            selected = isChoosing && step.selected == index,
                            revealState = when {
                                isCorrectOption -> OptionRevealState.CORRECT
                                isWrongPicked -> OptionRevealState.WRONG
                                isDimmed -> OptionRevealState.DIMMED
                                else -> OptionRevealState.NONE
                            },
                            enabled = isChoosing,
                            onClick = { onSelect(index) },
                            modifier = Modifier.weight(1f)
                        )
                        if (showAudioPerOption) {
                            // Every choice can be heard (English or Chinese), so the ear helps to tell near-identical sentences apart.
                            val playing = speakingKey == PhraseSpeaker.keyOf(option, exercise.optionTag)
                            FilledTonalIconButton(
                                onClick = { onListenOption(option) },
                                modifier = Modifier.size(30.dp),
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    contentColor = MaterialTheme.colorScheme.primary
                                )
                            ) {
                                Icon(
                                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.exercise_listen_option),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            when (step) {
                is ExerciseStep.Recall -> Button(
                    onClick = onRevealChoices,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
                    shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                ) {
                    Text(
                        text = stringResource(R.string.exercise_reveal_choices),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                is ExerciseStep.Choosing -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    OutlinedButton(
                        onClick = onGiveUp,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.exercise_dont_know),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Button(
                        onClick = onCheck,
                        enabled = step.selected != null,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.exercise_check),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                is ExerciseStep.Result -> Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (step.balanceMs > 0L && blockedAppName != null) {
                        ExerciseUseBonusButton(appName = blockedAppName, balanceMs = step.balanceMs, onClick = onUseBonus)
                    }
                    ExerciseNextButton(onClick = onNextQuestion)
                }
            }
        }
    }
}

@Composable
private fun DialogueContextBox(
    exercise: ExerciseUi,
    speakingKey: String?,
    onListenOption: (String) -> Unit
) {
    val turnText = exercise.previousTurnText ?: return
    val playing = speakingKey == PhraseSpeaker.keyOf(turnText, exercise.studyLanguageTag)
    Surface(
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = localizedText(turnText, exercise.studyLanguageTag),
                    style = MaterialTheme.typography.bodySmall.copy(
                        localeList = LocaleList(exercise.studyLanguageTag)
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (exercise.readingShown && !exercise.previousTurnReading.isNullOrBlank()) {
                    Text(
                        text = exercise.previousTurnReading,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (!exercise.previousTurnMeaning.isNullOrBlank()) {
                    Text(
                        text = localizedText(exercise.previousTurnMeaning, exercise.cueTag),
                        style = MaterialTheme.typography.labelSmall.copy(
                            localeList = LocaleList(exercise.cueTag)
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FilledTonalIconButton(
                onClick = { onListenOption(turnText) },
                modifier = Modifier.size(28.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.exercise_listen_option),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveBonusTickerChip(choicesShownAtMs: Long, maxSeconds: Int, capLeftMs: Long) {
    fun computeTenths(elapsedMs: Long): Int {
        val ms = ExerciseEngine.choiceBonusMsForSeconds(correct = true, thinkingMs = elapsedMs, maxSeconds = maxSeconds)
            .coerceAtMost(capLeftMs)
        return ((ms + 50L) / 100L).toInt()
    }
    var tenthsLeft by remember(choicesShownAtMs, maxSeconds, capLeftMs) {
        val elapsed = (SystemClock.elapsedRealtime() - choicesShownAtMs).coerceAtLeast(0L)
        mutableIntStateOf(computeTenths(elapsed))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(choicesShownAtMs, maxSeconds, capLeftMs, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val elapsed = (SystemClock.elapsedRealtime() - choicesShownAtMs).coerceAtLeast(0L)
                tenthsLeft = computeTenths(elapsed)
                if (tenthsLeft <= 0 || elapsed > ExerciseEngine.SLOWEST_BONUS_MS + 500L) break
                delay(150L)
            }
        }
    }
    val active = tenthsLeft > 0
    Surface(
        shape = CircleShape,
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Timer,
                contentDescription = null,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "+${tenthsLeft / 10}.${tenthsLeft % 10}s",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

private enum class OptionRevealState { NONE, CORRECT, WRONG, DIMMED }

@Composable
private fun OptionButton(
    text: androidx.compose.ui.text.AnnotatedString,
    optionTag: String,
    reading: String?,
    selected: Boolean,
    revealState: OptionRevealState = OptionRevealState.NONE,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderWidth = if (selected || revealState == OptionRevealState.CORRECT || revealState == OptionRevealState.WRONG) 1.5.dp else 1.dp
    val borderColor = when (revealState) {
        OptionRevealState.CORRECT -> MaterialTheme.colorScheme.primary
        OptionRevealState.WRONG -> MaterialTheme.colorScheme.error
        OptionRevealState.DIMMED -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
        OptionRevealState.NONE -> if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }
    val containerColor = when (revealState) {
        OptionRevealState.CORRECT -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        OptionRevealState.WRONG -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        OptionRevealState.DIMMED -> MaterialTheme.colorScheme.surface.copy(alpha = 0.35f)
        OptionRevealState.NONE -> if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
        }
    }
    val contentColor = when (revealState) {
        OptionRevealState.CORRECT -> MaterialTheme.colorScheme.primary
        OptionRevealState.WRONG -> MaterialTheme.colorScheme.error
        OptionRevealState.DIMMED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        OptionRevealState.NONE -> if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp)
            // The choice is also colour only: tell a screen reader which option is picked.
            .semantics { this.selected = selected || revealState == OptionRevealState.CORRECT },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
        border = BorderStroke(borderWidth, borderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor,
            disabledContentColor = contentColor
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall.copy(
                        localeList = LocaleList(optionTag)
                    ),
                    fontWeight = if (selected || revealState == OptionRevealState.CORRECT) FontWeight.Bold else FontWeight.SemiBold,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                    color = contentColor
                )
                if (reading != null) {
                    Text(
                        text = reading,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth(),
                        color = if (revealState == OptionRevealState.CORRECT) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            when (revealState) {
                OptionRevealState.CORRECT -> Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                OptionRevealState.WRONG -> Icon(
                    imageVector = Icons.Filled.Cancel,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                else -> Unit
            }
        }
    }
}

/** "Open the blocked app now": the bonus bank has time, so the learner does not have to wait. */
@Composable
fun ExerciseUseBonusButton(appName: String, balanceMs: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val left = remember(balanceMs) {
        val seconds = (balanceMs / 1000).toInt()
        if (seconds >= 60) "${seconds / 60} min ${seconds % 60} s" else "$seconds s"
    }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Text(
            text = stringResource(R.string.exercise_use_bonus, appName, left),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2
        )
    }
}

@Composable
fun ExerciseNextButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Text(
            text = stringResource(R.string.exercise_next),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
