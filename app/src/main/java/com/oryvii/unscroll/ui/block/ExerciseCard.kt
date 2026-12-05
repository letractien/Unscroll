package com.oryvii.unscroll.ui.block

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.ExerciseHintPhase
import com.oryvii.unscroll.data.learning.ExerciseMode
import com.oryvii.unscroll.data.learning.ListenAnswer
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.VocabularyWord
import com.oryvii.unscroll.ui.components.localizedText
import com.oryvii.unscroll.ui.learning.PhraseSpeaker
import com.oryvii.unscroll.ui.learning.VocabularyWordHeading
import com.oryvii.unscroll.ui.learning.VocabularyWordNotes
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import com.oryvii.unscroll.ui.theme.ExercisePromptStyle
import com.oryvii.unscroll.ui.theme.Motion
import com.oryvii.unscroll.util.TimePeriodUtils
import kotlinx.coroutines.delay

enum class ExerciseBonusExclusion { HINT, RETRY }

/** What the exercise card shows now; the ViewModel decides, this file only draws. */
@Immutable
sealed interface ExerciseStep {
    /** The learner sees the situation and must produce the answer before recognition choices appear. */
    @Immutable
    data class Recall(val options: List<String>) : ExerciseStep

    /** [picked] are the tiles placed so far, in order; [typed] is the reading typed so far. */
    @Immutable
    data class Choosing(
        val options: List<String>,
        val selected: Int?,
        val picked: List<Int> = emptyList(),
        val typed: String = ""
    ) : ExerciseStep {
        fun canCheck(mode: ExerciseMode, remainingTiles: Int): Boolean = when {
            mode.usesTiles -> remainingTiles > 0 && picked.size == remainingTiles
            mode.usesTextInput -> typed.isNotBlank()
            else -> selected != null
        }
    }

    /** [bonusMs] is the time credited; [capReached] indicates the daily cap reduced that amount. */
    @Immutable
    data class Result(
        val correct: Boolean,
        val bonusMs: Long = 0L,
        val capReached: Boolean = false,
        /** What is in the shared bonus bank after this answer; above 0 the blocked app (or any other) can be used now. */
        val balanceMs: Long = 0L,
        /** Choices kept in place after checking or giving up so the correct answer is highlighted directly on the card. */
        val options: List<String> = emptyList(),
        /** Index the learner picked, or null when they tapped "I don't know". */
        val selected: Int? = null,
        val picked: List<Int> = emptyList(),
        val typed: String = "",
        val bonusExclusion: ExerciseBonusExclusion? = null
    ) : ExerciseStep
}

/**
 * One question on the block screen, in one of the forms of [ExerciseMode]; the harder ones open as sentences
 * are remembered ([ExerciseEngine.modesFor]).
 */
@Immutable
data class ExerciseUi(
    val mode: ExerciseMode = ExerciseMode.CHOOSE,
    val audioPlayed: Boolean = false,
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
    val clozeReading: String? = null,
    /** Guided arrangements have a starter. Full arrangements leave it empty. */
    val arrangeStart: String? = null,
    val arrangeAnswer: List<String> = emptyList(),
    val step: ExerciseStep,
    /** The reading (for example pinyin) of each option, by the option's text; empty for a language without one. */
    val optionReadings: Map<String, String> = emptyMap(),
    /** Whether the readings are shown now; remembered across cards via settings. */
    val readingShown: Boolean = true,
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
    val previousTurnMeaning: String? = null,
    /** Whether the translation is shown now. */
    val meaningShown: Boolean = true,
    /** A sentence choice with a lead-in and choices authored for it. */
    val meaningSwitchable: Boolean = false,
    /** The learner has already answered this item correctly in an earlier session. */
    val reviewing: Boolean = false,
    /** The reading hint stays visible but disabled (and off) until this established item has been checked. */
    val lockReadingUntilAnswered: Boolean = false,
    /** Same for the meaning hint, which locks at an earlier stage than the reading ([ExerciseEngine.MEANING_HIDDEN_FROM_STAGE]). */
    val lockMeaningUntilAnswered: Boolean = false,
    val vocabulary: VocabularyWord? = null,
    /** A single-word card can use its meaning as the prompt. */
    val wordCard: Boolean = false,
    /** What a [ExerciseMode.LISTEN] question asks for after the sentence is heard. */
    val listenAnswer: ListenAnswer = ListenAnswer.MEANING
) {
    /** The options are written sentences, as in a choice: picked by sight, or by ear after [ExerciseMode.LISTEN] with [ListenAnswer.HAN]. */
    val choosesSentence: Boolean
        get() = mode == ExerciseMode.CHOOSE || (mode == ExerciseMode.LISTEN && listenAnswer == ListenAnswer.HAN)

    val hasPreviousTurnReading: Boolean
        get() = previousTurnText != null && !previousTurnReading.isNullOrBlank()

    private val isListening: Boolean
        get() = mode == ExerciseMode.LISTEN

    private val pinyinIsPrompt: Boolean
        get() = mode == ExerciseMode.ARRANGE_FROM_PINYIN && step !is ExerciseStep.Result

    private val allowsReadingDuringReview: Boolean
        get() = isListening || mode == ExerciseMode.CLOZE || (mode == ExerciseMode.CHOOSE && !wordCard) ||
            (mode == ExerciseMode.ARRANGE && hasPreviousTurnReading)

    val readingLocked: Boolean
        get() = lockReadingUntilAnswered && !allowsReadingDuringReview && step !is ExerciseStep.Result

    val meaningLocked: Boolean
        get() = (isListening || lockMeaningUntilAnswered) && step !is ExerciseStep.Result

    val readingVisible: Boolean
        get() = readingShown && !readingLocked

    /** The meaning IS the answer of these cards (pick what it means), so it is never offered before the answer is checked. */
    private val meaningIsAnswer: Boolean
        get() = step !is ExerciseStep.Result && mode == ExerciseMode.MEANING

    val showsReadingToggle: Boolean
        get() = readingName != null && mode != ExerciseMode.HAN && when {
            step is ExerciseStep.Result -> !fullSentenceReading.isNullOrBlank() || optionReadings.isNotEmpty() || hasPreviousTurnReading
            mode == ExerciseMode.CLOZE -> clozeReading != null || optionReadings.isNotEmpty() || hasPreviousTurnReading
            mode == ExerciseMode.ARRANGE -> hasPreviousTurnReading
            isListening -> !fullSentenceReading.isNullOrBlank()
            mode == ExerciseMode.MEANING -> reviewing && !fullSentenceReading.isNullOrBlank()
            mode == ExerciseMode.CHOOSE -> optionReadings.isNotEmpty() || hasPreviousTurnReading
            else -> false
        }

    val showsMeaningToggle: Boolean
        get() = mode != ExerciseMode.HAN && !pinyinIsPrompt && !meaningIsAnswer && when {
            isListening || step is ExerciseStep.Result -> true
            needsMeaningPrompt -> mode == ExerciseMode.CHOOSE && wordCard && reviewing
            else -> reviewing || !wordCard && meaningSwitchable
        }

    /** The question has at least one optional hint the learner can choose to use. */
    val offersHints: Boolean
        get() = canToggleMeaning || canToggleReading

    /** A meaning hint was shown before checking. Required prompts and results do not count. */
    val optionalMeaningShown: Boolean
        get() = step !is ExerciseStep.Result && canToggleMeaning && translationVisible

    val canToggleReading: Boolean
        get() = showsReadingToggle && !readingLocked

    private val needsMeaningPrompt: Boolean
        get() = step !is ExerciseStep.Result && when (mode) {
            ExerciseMode.CHOOSE -> wordCard || !meaningSwitchable
            ExerciseMode.CLOZE, ExerciseMode.HAN_CLOZE, ExerciseMode.HAN,
            ExerciseMode.ARRANGE, ExerciseMode.ARRANGE_FROM_MEANING -> true
            ExerciseMode.ARRANGE_FROM_PINYIN, ExerciseMode.MEANING, ExerciseMode.LISTEN, ExerciseMode.PINYIN -> false
        }

    val canToggleMeaning: Boolean
        get() = showsMeaningToggle && !meaningLocked && !needsMeaningPrompt

    val translationVisible: Boolean
        get() = mode == ExerciseMode.HAN ||
            !pinyinIsPrompt && !meaningIsAnswer && (!meaningLocked && meaningShown || needsMeaningPrompt)

    internal val showsFullReadingHint: Boolean
        get() = mode == ExerciseMode.MEANING && step !is ExerciseStep.Result && readingVisible &&
            reviewing && !hasPreviousTurnReading && !fullSentenceReading.isNullOrBlank()

    internal val showsReadingBeforeAnswer: Boolean
        get() = step !is ExerciseStep.Result && readingVisible &&
            (hasPreviousTurnReading || showsFullReadingHint || isListening || clozeReading != null ||
                step is ExerciseStep.Choosing && (choosesSentence || mode == ExerciseMode.CLOZE) && optionReadings.isNotEmpty())

    internal val hintPhase: ExerciseHintPhase
        get() = when (step) {
            is ExerciseStep.Recall -> ExerciseHintPhase.RECALL
            is ExerciseStep.Choosing -> ExerciseHintPhase.CHOOSING
            is ExerciseStep.Result -> ExerciseHintPhase.RESULT
        }
}

internal fun ExerciseUi.withSavedHints(settings: LearningSettingsStore): ExerciseUi {
    val phase = hintPhase
    val reviewingAnswer = phase == ExerciseHintPhase.RESULT
    if (reviewingAnswer && mode == ExerciseMode.LISTEN) {
        return copy(meaningShown = canToggleMeaning, readingShown = canToggleReading)
    }
    val defaultMeaning = reviewingAnswer || meaningSwitchable && settings.questionMeaningDefault(studyLanguageTag)
    val defaultReading = reviewingAnswer || mode != ExerciseMode.LISTEN && settings.showReading() &&
        (choosesSentence || mode == ExerciseMode.CLOZE || hasPreviousTurnReading)
    return copy(
        meaningShown = canToggleMeaning && settings.showExerciseMeaning(studyLanguageTag, phase, defaultMeaning),
        // Before the answer the pinyin follows the learning switch (off by default: characters first) and a tap lasts for that
        // card only; only the answer phase remembers the learner's choice.
        readingShown = canToggleReading &&
            if (reviewingAnswer) settings.showExerciseReading(studyLanguageTag, phase, defaultReading) else defaultReading
    )
}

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
    modifier: Modifier = Modifier,
    onNextQuestion: () -> Unit = {},
    blockedAppName: String? = null,
    blockedPackageName: String? = null,
    onUseBonus: () -> Unit = {},
    onReadingToggle: (Boolean) -> Unit = {},
    onRevealChoices: () -> Unit = {},
    onMeaningToggle: (Boolean) -> Unit = {},
    speakingKey: String? = null,
    onListenOption: (String) -> Unit = {},
    onToggleTile: (Int) -> Unit = {},
    onType: (String) -> Unit = {}
) {
    val step = exercise.step
    val result = step as? ExerciseStep.Result
    val word = if (result != null) exercise.vocabulary else null
    var showQuestion by rememberSaveable(exercise.studyLanguageTag, exercise.fullSentence, exercise.mode, result != null) {
        mutableStateOf(false)
    }
    val reviewedWord = word?.takeUnless { showQuestion }
    val scrollState = key(reviewedWord != null) { rememberScrollState() }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = Motion.sizeSpec),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // One slim row: the prompt takes what is left, the small switches sit at its end and never wrap to a second line.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val prompt = if (reviewedWord != null) {
                        stringResource(if (result?.correct == true) R.string.exercise_correct else R.string.exercise_incorrect)
                    } else when (exercise.mode) {
                        ExerciseMode.CLOZE -> stringResource(R.string.exercise_prompt_cloze)
                        ExerciseMode.MEANING -> stringResource(R.string.exercise_prompt_meaning)
                        ExerciseMode.ARRANGE -> stringResource(R.string.exercise_prompt_arrange)
                        ExerciseMode.ARRANGE_FROM_MEANING -> stringResource(R.string.exercise_prompt_arrange_meaning)
                        ExerciseMode.ARRANGE_FROM_PINYIN -> stringResource(R.string.exercise_prompt_arrange_pinyin)
                        ExerciseMode.PINYIN -> stringResource(R.string.exercise_prompt_pinyin)
                        ExerciseMode.HAN -> stringResource(R.string.exercise_prompt_han)
                        ExerciseMode.HAN_CLOZE -> stringResource(R.string.exercise_prompt_han_cloze)
                        ExerciseMode.LISTEN -> stringResource(R.string.exercise_listen_prompt)
                        else -> exercise.sceneLabel.ifBlank {
                            stringResource(if (exercise.wordCard) R.string.exercise_prompt_word else R.string.exercise_prompt)
                        }
                    }
                    // "Group · 3/9": only the group name is cut when the row is short; the turn counter always stays.
                    val counterAt = prompt.lastIndexOf(" · ")
                    Row(modifier = Modifier.weight(1f)) {
                        Text(
                            modifier = Modifier.weight(1f, fill = false).semantics {
                                if (reviewedWord != null) liveRegion = LiveRegionMode.Polite
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            text = if (counterAt > 0) prompt.substring(0, counterAt) else prompt,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (reviewedWord != null && result?.correct == false) {
                                MaterialTheme.colorScheme.error
                            } else MaterialTheme.colorScheme.primary
                        )
                        if (counterAt > 0) {
                            Text(
                                maxLines = 1,
                                softWrap = false,
                                text = prompt.substring(counterAt),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (step is ExerciseStep.Choosing && exercise.bonusMaxSeconds != null) {
                            LiveBonusTickerChip(
                                choicesShownAtMs = exercise.choicesShownAtMs,
                                maxSeconds = exercise.bonusMaxSeconds,
                                capLeftMs = exercise.bonusCapLeftMs
                            )
                        }
                        if (step is ExerciseStep.Result && step.bonusMs > 0L) {
                            val tenths = bonusTenths(step.bonusMs)
                            BonusTimeChip(
                                if (tenths > 0) bonusTimeLabel(tenths) else stringResource(R.string.exercise_bonus_under_tenth)
                            )
                        }
                        if (reviewedWord == null) ExerciseHintToggles(exercise, onMeaningToggle, onReadingToggle)
                    }
                }
                if (reviewedWord != null) {
                    VocabularyWordHeading(
                        word = reviewedWord,
                        languageTag = exercise.studyLanguageTag,
                        playing = speakingKey == PhraseSpeaker.keyOf(reviewedWord.text, exercise.studyLanguageTag),
                        onListen = { onListenOption(reviewedWord.text) }
                    )
                    VocabularyWordNotes(reviewedWord, exercise.studyLanguageTag)
                } else {
                    ExerciseQuestionBody(exercise, onSelect, onCheck, speakingKey, onListenOption, onToggleTile, onType)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            when (step) {
                is ExerciseStep.Recall -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    // A listening question can be skipped even before playback.
                    if (exercise.mode == ExerciseMode.LISTEN) SkipButton(onGiveUp, Modifier.weight(1f))
                    Button(
                        onClick = onRevealChoices,
                        enabled = exercise.mode != ExerciseMode.LISTEN || exercise.audioPlayed,
                        modifier = Modifier.weight(1f).heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        shape = MaterialTheme.shapes.medium,
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (exercise.mode == ExerciseMode.LISTEN) R.string.exercise_listen_choices else R.string.exercise_reveal_choices
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                is ExerciseStep.Choosing -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (exercise.mode == ExerciseMode.LISTEN) SkipButton(onGiveUp, Modifier.weight(1f))
                    Button(
                        onClick = onCheck,
                        enabled = step.canCheck(exercise.mode, exercise.arrangeAnswer.size),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        shape = MaterialTheme.shapes.medium,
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
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
                is ExerciseStep.Result -> Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    val bonusMessage = when {
                        step.capReached -> R.string.exercise_bonus_cap_reached
                        step.bonusExclusion == ExerciseBonusExclusion.HINT -> R.string.exercise_bonus_hint_used
                        step.bonusExclusion == ExerciseBonusExclusion.RETRY -> R.string.exercise_bonus_retry
                        else -> null
                    }
                    if (bonusMessage != null) {
                        Text(
                            text = stringResource(bonusMessage),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val buttonHeight = with(LocalDensity.current) {
                        val textHeight = MaterialTheme.typography.labelLarge.lineHeight.toDp()
                        (textHeight + BlockConstants.RESULT_BUTTON_VERTICAL_PADDING.dp * 2)
                            .coerceAtLeast(BlockConstants.RESULT_BUTTON_MIN_HEIGHT.dp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().height(buttonHeight),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (word != null) {
                            TextButton(
                                onClick = { showQuestion = !showQuestion },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = MaterialTheme.shapes.medium,
                                contentPadding = PaddingValues(
                                    horizontal = 4.dp,
                                    vertical = BlockConstants.RESULT_BUTTON_VERTICAL_PADDING.dp
                                )
                            ) {
                                Text(
                                    text = stringResource(if (showQuestion) R.string.vocabulary_review_word else R.string.vocabulary_see_question),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        if (step.balanceMs > 0L && blockedAppName != null && blockedPackageName != null) {
                            // TooltipBox places its modifier on the inner anchor, so the row sizes this wrapper.
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                ExerciseUseBonusButton(
                                    appName = blockedAppName,
                                    balanceMs = step.balanceMs,
                                    onClick = onUseBonus
                                )
                            }
                        }
                        ExerciseNextButton(onClick = onNextQuestion, modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun ExerciseQuestionBody(
    exercise: ExerciseUi,
    onSelect: (Int) -> Unit,
    onCheck: () -> Unit,
    speakingKey: String?,
    onListenOption: (String) -> Unit,
    onToggleTile: (Int) -> Unit,
    onType: (String) -> Unit
) {
    val step = exercise.step
    val translated = exercise.translationVisible
    val meaningInChoice = step is ExerciseStep.Result && exercise.mode == ExerciseMode.CHOOSE &&
        exercise.readingName != null && exercise.target in step.options
    val meaningInArrangement = step is ExerciseStep.Result && exercise.mode.usesTiles && exercise.readingName != null
    if (exercise.previousTurnText != null) {
        DialogueContextBox(
            exercise = exercise,
            speakingKey = speakingKey,
            onListenOption = onListenOption,
            translated = translated && !exercise.meaningLocked
        )
    }
    val showsFormula = exercise.grammarHint.isNotBlank() && exercise.mode == ExerciseMode.CHOOSE
    val showsPrompt = showsFormula || !meaningInChoice && !meaningInArrangement &&
        (translated || exercise.mode != ExerciseMode.CHOOSE)
    if (showsPrompt) Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = BlockConstants.CARD_INNER_ALPHA),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            when (exercise.mode) {
                ExerciseMode.MEANING, ExerciseMode.PINYIN -> {
                    Text(
                        text = localizedText(exercise.fullSentence, exercise.studyLanguageTag),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            localeList = LocaleList(exercise.studyLanguageTag)
                        ),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (exercise.showsFullReadingHint || step is ExerciseStep.Result && exercise.readingVisible) {
                        exercise.fullSentenceReading?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (translated) Text(
                        text = localizedText(exercise.cue, exercise.cueTag),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ExerciseMode.CHOOSE, ExerciseMode.ARRANGE, ExerciseMode.ARRANGE_FROM_MEANING,
                ExerciseMode.ARRANGE_FROM_PINYIN, ExerciseMode.HAN -> {
                    if (exercise.mode == ExerciseMode.ARRANGE_FROM_PINYIN && step !is ExerciseStep.Result) {
                        exercise.fullSentenceReading?.let { reading ->
                            Text(reading, style = questionTextStyle("en"), color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (exercise.mode == ExerciseMode.HAN && step is ExerciseStep.Result) {
                        Text(
                            text = localizedText(exercise.fullSentence, exercise.studyLanguageTag),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                localeList = LocaleList(exercise.studyLanguageTag)
                            ),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        exercise.fullSentenceReading?.let {
                            Text(it, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (translated && !meaningInChoice) Text(
                        text = localizedText(exercise.cue, exercise.cueTag),
                        style = questionTextStyle(exercise.cueTag),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                ExerciseMode.CLOZE, ExerciseMode.HAN_CLOZE -> {
                    val isResult = step is ExerciseStep.Result
                    val masked = exercise.clozeSentence ?: exercise.fullSentence
                    val choice = (step as? ExerciseStep.Choosing)?.let { choosing ->
                        choosing.selected?.let { choosing.options.getOrNull(it) }
                    }
                    val displaySentence = when {
                        isResult -> exercise.fullSentence
                        choice != null -> masked.replaceFirst("____", choice)
                        else -> masked
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = localizedText(displaySentence, exercise.studyLanguageTag),
                                style = questionTextStyle(exercise.studyLanguageTag),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val reading = if (isResult) exercise.fullSentenceReading else exercise.clozeReading
                            if (exercise.readingVisible && reading != null) {
                                Text(
                                    text = reading,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (translated) Text(
                                text = localizedText(exercise.cue, exercise.cueTag),
                                style = MaterialTheme.typography.bodyMedium.copy(localeList = LocaleList(exercise.cueTag)),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isResult) {
                            SentencePlaybackButton(exercise, speakingKey, onListenOption)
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
                            modifier = Modifier.size(34.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.exercise_listen_option),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            if (isResult) {
                                Text(
                                    text = localizedText(exercise.fullSentence, exercise.studyLanguageTag),
                                    style = questionTextStyle(exercise.studyLanguageTag),
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                            } else {
                                Text(
                                    text = stringResource(R.string.exercise_listen_synthesized),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (exercise.readingVisible) exercise.fullSentenceReading?.let { reading ->
                                Text(
                                    text = reading,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            if (translated) Text(
                                text = localizedText(exercise.cue, exercise.cueTag),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            // The formula spells out fixed words, which would answer the harder forms.
            if (showsFormula) {
                Text(
                    text = localizedText(exercise.grammarHint, exercise.studyLanguageTag),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        localeList = LocaleList(exercise.studyLanguageTag)
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
    if (exercise.mode.usesTiles) {
        ArrangeArea(exercise, onToggleTile, speakingKey, onListenOption, translated && meaningInArrangement)
    }
    if (exercise.mode.usesTextInput) AnswerInput(exercise, onType, onCheck)
    val visibleOptions = when (step) {
        is ExerciseStep.Recall -> emptyList()
        is ExerciseStep.Choosing -> if (exercise.mode.usesTiles) emptyList() else step.options
        is ExerciseStep.Result -> if (exercise.mode.usesTiles) emptyList() else step.options
    }
    val showAudioPerOption = exercise.mode == ExerciseMode.CHOOSE
    visibleOptions.forEachIndexed { index, option ->
        val isChoosing = step is ExerciseStep.Choosing
        val isResult = step is ExerciseStep.Result
        val isCorrectOption = isResult && option == exercise.target
        val isWrongPicked = isResult && step.selected == index && option != exercise.target
        val isDimmed = isResult && !isCorrectOption && !isWrongPicked
        val showOptionReading = (exercise.mode == ExerciseMode.CHOOSE || exercise.mode == ExerciseMode.CLOZE ||
            exercise.choosesSentence && isResult) && exercise.readingVisible
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            OptionButton(
                text = localizedText(option, exercise.optionTag),
                optionTag = exercise.optionTag,
                reading = if (showOptionReading) {
                    exercise.optionReadings[option] ?: exercise.fullSentenceReading.takeIf { meaningInChoice && isCorrectOption }
                } else null,
                meaning = if (meaningInChoice && isCorrectOption && translated) {
                    localizedText(exercise.cue, exercise.cueTag)
                } else null,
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
                    modifier = Modifier.size(34.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.exercise_listen_option),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/** Shows the placed tiles, the available tiles, and feedback after checking. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArrangeArea(
    exercise: ExerciseUi,
    onToggleTile: (Int) -> Unit,
    speakingKey: String?,
    onListenOption: (String) -> Unit,
    showMeaning: Boolean
) {
    val step = exercise.step
    val tiles: List<String>
    val picked: List<Int>
    when (step) {
        is ExerciseStep.Choosing -> {
            tiles = step.options
            picked = step.picked
        }
        is ExerciseStep.Result -> {
            tiles = step.options
            picked = step.picked
        }
        is ExerciseStep.Recall -> return
    }
    val choosing = step is ExerciseStep.Choosing
    if (choosing && exercise.mode.arrangesWholeSentence && picked.isEmpty()) {
        Text(
            text = stringResource(R.string.exercise_arrange_all_instruction),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    val content: @Composable () -> Unit = {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            exercise.arrangeStart?.let { Tile(it, exercise.studyLanguageTag, filled = true, onClick = null) }
            picked.forEach { index ->
                val remove: (() -> Unit)? = if (choosing) ({ onToggleTile(index) }) else null
                Tile(tiles[index], exercise.studyLanguageTag, filled = true, onClick = remove)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
        if (step is ExerciseStep.Result) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    val resultLabel = stringResource(if (step.correct) R.string.exercise_correct else R.string.exercise_incorrect)
                    Text(
                        text = localizedText(exercise.fullSentence, exercise.studyLanguageTag),
                        style = questionTextStyle(exercise.studyLanguageTag),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { stateDescription = resultLabel }
                    )
                    exercise.fullSentenceReading?.takeIf { exercise.readingVisible }?.let {
                        Text(text = it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    if (showMeaning) Text(
                        text = localizedText(exercise.cue, exercise.cueTag),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SentencePlaybackButton(exercise, speakingKey, onListenOption)
            }
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                tiles.forEachIndexed { index, tile ->
                    if (index !in picked) {
                        val add = if (picked.size < exercise.arrangeAnswer.size) ({ onToggleTile(index) }) else null
                        Tile(tile, exercise.studyLanguageTag, filled = false, onClick = add)
                    }
                }
            }
        }
    }
    if (step is ExerciseStep.Result) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, if (step.correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content()
            }
        }
    } else {
        content()
    }
}

@Composable
private fun SentencePlaybackButton(exercise: ExerciseUi, speakingKey: String?, onListenOption: (String) -> Unit) {
    val playing = speakingKey == PhraseSpeaker.keyOf(exercise.fullSentence, exercise.studyLanguageTag)
    FilledTonalIconButton(
        onClick = { onListenOption(exercise.fullSentence) },
        modifier = Modifier.size(32.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Icon(
            imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = stringResource(if (playing) R.string.learning_stop else R.string.exercise_listen_option),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun Tile(text: String, tag: String, filled: Boolean, onClick: (() -> Unit)?) {
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 44.dp),
        shape = MaterialTheme.shapes.small,
        color = if (filled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Text(
            text = localizedText(text, tag),
            style = questionTextStyle(tag).copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/** Where the reading is typed; after the answer the typed text stays, marked when it was wrong. */
@Composable
private fun AnswerInput(exercise: ExerciseUi, onType: (String) -> Unit, onCheck: () -> Unit) {
    val step = exercise.step
    val typed = when (step) {
        is ExerciseStep.Choosing -> step.typed
        is ExerciseStep.Result -> step.typed
        is ExerciseStep.Recall -> return
    }
    val pinyin = exercise.mode == ExerciseMode.PINYIN
    val inputTag = if (pinyin) "en" else exercise.studyLanguageTag
    OutlinedTextField(
        value = typed,
        onValueChange = onType,
        enabled = step is ExerciseStep.Choosing,
        isError = step is ExerciseStep.Result && !step.correct,
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        textStyle = MaterialTheme.typography.titleMedium.copy(localeList = LocaleList(inputTag)),
        label = { Text(stringResource(if (pinyin) R.string.exercise_reading_input_hint else R.string.exercise_han_input_hint)) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
        ),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = if (pinyin) KeyboardType.Ascii else KeyboardType.Text,
            hintLocales = LocaleList(inputTag),
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { onCheck() }),
        modifier = Modifier.fillMaxWidth()
    )
}

/** The one text style of a question: the canonical prompt style, tagged with the text's language. */
@Composable
private fun questionTextStyle(languageTag: String): TextStyle = ExercisePromptStyle.copy(
    localeList = LocaleList(languageTag)
)

@Composable
private fun ExerciseHintToggles(
    exercise: ExerciseUi,
    onMeaningToggle: (Boolean) -> Unit,
    onReadingToggle: (Boolean) -> Unit
) {
    if (exercise.showsMeaningToggle) {
        ToggleChip(stringResource(R.string.exercise_toggle_meaning), exercise.translationVisible, exercise.canToggleMeaning, onMeaningToggle)
    }
    if (exercise.showsReadingToggle) {
        ToggleChip(stringResource(R.string.exercise_toggle_reading), exercise.readingVisible, exercise.canToggleReading, onReadingToggle)
    }
}

/** "Skip" of a listening question: ends it as not known, for when the audio cannot be played now. */
@Composable
private fun SkipButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = LimitConfigConstants.ALPHA_LIGHT),
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        Text(
            text = stringResource(R.string.exercise_dont_know),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ToggleChip(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    // A slim pill instead of a 32 dp chip with a check mark: filled = on, outline = off. `selected` gives it the
    // toggle role for screen readers.
    val containerColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = Motion.fastColorSpec,
        label = "toggleChipBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = Motion.fastColorSpec,
        label = "toggleChipFg"
    )
    Surface(
        selected = checked,
        onClick = { onChange(!checked) },
        enabled = enabled,
        shape = CircleShape,
        color = containerColor,
        border = if (checked) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = dimensionResource(R.dimen.chip_height_compact))
            .widthIn(min = dimensionResource(R.dimen.chip_width_compact))
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                color = contentColor
            )
        }
    }
}

@Composable
private fun DialogueContextBox(
    exercise: ExerciseUi,
    speakingKey: String?,
    onListenOption: (String) -> Unit,
    translated: Boolean
) {
    val turnText = exercise.previousTurnText ?: return
    val playing = speakingKey == PhraseSpeaker.keyOf(turnText, exercise.studyLanguageTag)
    Surface(
        shape = MaterialTheme.shapes.medium,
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
                    style = MaterialTheme.typography.titleMedium.copy(
                        localeList = LocaleList(exercise.studyLanguageTag)
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (exercise.readingVisible && !exercise.previousTurnReading.isNullOrBlank()) {
                    Text(
                        text = exercise.previousTurnReading,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (translated && !exercise.previousTurnMeaning.isNullOrBlank()) {
                    Text(
                        text = localizedText(exercise.previousTurnMeaning, exercise.cueTag),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            localeList = LocaleList(exercise.cueTag)
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FilledTonalIconButton(
                onClick = { onListenOption(turnText) },
                modifier = Modifier.size(32.dp),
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

@Composable
private fun LiveBonusTickerChip(choicesShownAtMs: Long, maxSeconds: Int, capLeftMs: Long) {
    fun computeTenths(elapsedMs: Long): Int {
        val ms = ExerciseEngine.choiceBonusMsForSeconds(correct = true, thinkingMs = elapsedMs, maxSeconds = maxSeconds)
            .coerceAtMost(capLeftMs)
        return bonusTenths(ms)
    }
    var tenthsLeft by remember(choicesShownAtMs, maxSeconds, capLeftMs) {
        val elapsed = (SystemClock.elapsedRealtime() - choicesShownAtMs).coerceAtLeast(0L)
        mutableIntStateOf(computeTenths(elapsed))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(choicesShownAtMs, maxSeconds, capLeftMs, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Rate at which bonus ms decay per elapsed ms: sleeping until the next 0.1 s step
            // avoids waking Compose 7 times a second when a 4 s bonus only changes once per second.
            val decayPerMs = (maxSeconds * 1000.0 * (1.0 - ExerciseEngine.SLOWEST_BONUS_SHARE)) /
                ExerciseEngine.SLOWEST_BONUS_MS.toDouble()
            while (true) {
                val elapsed = (SystemClock.elapsedRealtime() - choicesShownAtMs).coerceAtLeast(0L)
                val rawMs = ExerciseEngine.choiceBonusMsForSeconds(
                    correct = true,
                    thinkingMs = elapsed,
                    maxSeconds = maxSeconds
                )
                val currentTenths = bonusTenths(rawMs.coerceAtMost(capLeftMs))
                tenthsLeft = currentTenths
                if (currentTenths <= 0 || elapsed >= ExerciseEngine.SLOWEST_BONUS_MS) break
                val nextThresholdMs = ((currentTenths * 100L) - 50L).coerceAtLeast(0L)
                val msUntilChange = if (decayPerMs > 0.0) {
                    ((rawMs - nextThresholdMs) / decayPerMs).toLong()
                } else {
                    1_000L
                }
                delay(msUntilChange.coerceIn(150L, 1_000L))
            }
        }
    }
    BonusTimeChip(bonusTimeLabel(tenthsLeft), active = tenthsLeft > 0)
}

private fun bonusTenths(ms: Long): Int = ((ms + 50L) / 100L).toInt()

@Composable
private fun bonusTimeLabel(tenths: Int): String =
    stringResource(R.string.exercise_bonus_seconds, tenths / 10, tenths % 10)

@Composable
private fun BonusTimeChip(label: String, active: Boolean = true) {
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
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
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
    text: AnnotatedString,
    optionTag: String,
    reading: String?,
    meaning: AnnotatedString?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    revealState: OptionRevealState = OptionRevealState.NONE,
    enabled: Boolean = true
) {
    val borderWidth = if (selected || revealState == OptionRevealState.CORRECT || revealState == OptionRevealState.WRONG) 1.5.dp else 1.dp
    val borderColor by animateColorAsState(
        targetValue = when (revealState) {
            OptionRevealState.CORRECT -> MaterialTheme.colorScheme.primary
            OptionRevealState.WRONG -> MaterialTheme.colorScheme.error
            OptionRevealState.DIMMED -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
            OptionRevealState.NONE -> if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = Motion.fastColorSpec,
        label = "optionBorder"
    )
    val containerColor by animateColorAsState(
        targetValue = when (revealState) {
            OptionRevealState.CORRECT -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            OptionRevealState.WRONG -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
            OptionRevealState.DIMMED -> MaterialTheme.colorScheme.surface.copy(alpha = LimitConfigConstants.ALPHA_LIGHT)
            OptionRevealState.NONE -> if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
            }
        },
        animationSpec = Motion.fastColorSpec,
        label = "optionContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = when (revealState) {
            OptionRevealState.CORRECT -> MaterialTheme.colorScheme.primary
            OptionRevealState.WRONG -> MaterialTheme.colorScheme.error
            OptionRevealState.DIMMED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            OptionRevealState.NONE -> if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        },
        animationSpec = Motion.fastColorSpec,
        label = "optionContent"
    )
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp)
            // The choice is also colour only: tell a screen reader which option is picked.
            .semantics { this.selected = selected || revealState == OptionRevealState.CORRECT },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
        shape = MaterialTheme.shapes.medium,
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
                    style = MaterialTheme.typography.titleMedium.copy(localeList = LocaleList(optionTag)
                    ),
                    fontWeight = if (selected || revealState == OptionRevealState.CORRECT) FontWeight.Bold else FontWeight.SemiBold,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                    color = contentColor
                )
                if (reading != null) {
                    Text(
                        text = reading,
                        style = MaterialTheme.typography.bodyMedium,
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
                if (meaning != null) Text(
                    text = meaning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
@OptIn(ExperimentalMaterial3Api::class)
private fun ExerciseUseBonusButton(
    appName: String,
    balanceMs: Long,
    onClick: () -> Unit
) {
    val seconds = (balanceMs / 1000).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val time = if (seconds == 0) {
        stringResource(R.string.exercise_bonus_under_second)
    } else {
        TimePeriodUtils.formatDuration(seconds)
    }
    val openDescription = stringResource(R.string.exercise_use_bonus, appName, time)
    val buttonTime = if (seconds < 60) time else DateUtils.formatElapsedTime(seconds.toLong())
    val labelStyle = MaterialTheme.typography.labelLarge
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(appName) } },
        state = rememberTooltipState(),
        focusable = false
    ) {
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = openDescription },
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = BlockConstants.RESULT_BUTTON_VERTICAL_PADDING.dp),
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                contentColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = stringResource(R.string.exercise_use_bonus_label, buttonTime),
                modifier = Modifier.semantics { hideFromAccessibility() },
                style = labelStyle,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = labelStyle.fontSize, stepSize = 1.sp)
            )
        }
    }
}

@Composable
private fun ExerciseNextButton(onClick: () -> Unit, modifier: Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = BlockConstants.RESULT_BUTTON_VERTICAL_PADDING.dp),
        shape = MaterialTheme.shapes.medium,
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Text(
            text = stringResource(R.string.exercise_next),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false
        )
    }
}
