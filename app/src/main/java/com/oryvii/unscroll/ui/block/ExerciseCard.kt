package com.oryvii.unscroll.ui.block

import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseInOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.oryvii.unscroll.R
import com.oryvii.unscroll.data.learning.VocabularyWord
import com.oryvii.unscroll.ui.components.localizedText
import com.oryvii.unscroll.ui.learning.VocabularyDetailsDialog
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import kotlinx.coroutines.delay

/** What the exercise card shows now; the ViewModel decides, this file only draws. */
sealed interface ExerciseStep {
    /** The learner sees the situation and must produce the answer before recognition choices appear. */
    data class Recall(val options: List<String>) : ExerciseStep

    /** [picked] are the tiles placed so far, in order; [typed] is the reading typed so far. */
    data class Choosing(
        val options: List<String>,
        val selected: Int?,
        val picked: List<Int> = emptyList(),
        val typed: String = ""
    ) : ExerciseStep {
        fun canCheck(mode: ExerciseMode): Boolean = when (mode) {
            ExerciseMode.ARRANGE -> picked.isNotEmpty()
            else -> if (mode.usesTextInput) typed.isNotBlank() else selected != null
        }
    }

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
        val selected: Int? = null,
        val picked: List<Int> = emptyList(),
        val typed: String = ""
    ) : ExerciseStep
}

/**
 * One question on the block screen, in one of the forms of [ExerciseMode]; the harder ones open as sentences
 * are remembered ([ExerciseEngine.modesFor]).
 */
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
    /** The given first tile and the tiles that must follow it, for [ExerciseMode.ARRANGE]. */
    val arrangeStart: String? = null,
    val arrangeAnswer: List<String> = emptyList(),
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
    val previousTurnMeaning: String? = null,
    /** Whether the translation is shown before the answer; it is always shown after it. */
    val meaningShown: Boolean = true,
    /** Whether the translation can stay hidden once the options are visible. */
    val meaningSwitchable: Boolean = false,
    val vocabulary: VocabularyWord? = null
) {
    val hasPreviousTurnReading: Boolean
        get() = previousTurnText != null && !previousTurnReading.isNullOrBlank()

    val canToggleReading: Boolean
        get() = step !is ExerciseStep.Result && readingName != null &&
            (optionReadings.isNotEmpty() || hasPreviousTurnReading)

    val canToggleMeaning: Boolean
        get() = when (step) {
            is ExerciseStep.Recall -> mode == ExerciseMode.CHOOSE || mode == ExerciseMode.CLOZE
            is ExerciseStep.Choosing -> meaningSwitchable
            is ExerciseStep.Result -> false
        }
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
    onUseBonus: () -> Unit = {},
    onReadingToggle: (Boolean) -> Unit = {},
    onRevealChoices: () -> Unit = {},
    onRevealListenText: () -> Unit = {},
    onMeaningToggle: (Boolean) -> Unit = {},
    speakingKey: String? = null,
    onListenOption: (String) -> Unit = {},
    onToggleTile: (Int) -> Unit = {},
    onType: (String) -> Unit = {}
) {
    val step = exercise.step
    var showVocabulary by rememberSaveable(exercise.fullSentence, step is ExerciseStep.Result) { mutableStateOf(false) }
    val word = exercise.vocabulary
    if (word != null && showVocabulary && step is ExerciseStep.Result) {
        VocabularyDetailsDialog(
            word = word,
            languageTag = exercise.studyLanguageTag,
            playing = speakingKey == PhraseSpeaker.keyOf(word.text, exercise.studyLanguageTag),
            onDismiss = { showVocabulary = false },
            onListen = { onListenOption(word.text) }
        )
    }
    val translated = exercise.meaningShown || step is ExerciseStep.Result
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
                // One slim row: the prompt takes what is left, the small switches sit at its end and never wrap to a second line.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        text = when (exercise.mode) {
                            ExerciseMode.CLOZE -> stringResource(R.string.exercise_prompt_cloze)
                            ExerciseMode.MEANING -> stringResource(R.string.exercise_prompt_meaning)
                            ExerciseMode.ARRANGE -> stringResource(R.string.exercise_prompt_arrange)
                            ExerciseMode.PINYIN -> stringResource(R.string.exercise_prompt_pinyin)
                            ExerciseMode.HAN -> stringResource(R.string.exercise_prompt_han)
                            ExerciseMode.HAN_CLOZE -> stringResource(R.string.exercise_prompt_han_cloze)
                            ExerciseMode.LISTEN -> stringResource(R.string.exercise_listen_prompt)
                            else -> exercise.sceneLabel.ifBlank { stringResource(R.string.exercise_prompt) }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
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
                        if (step is ExerciseStep.Choosing) {
                            ExerciseHintToggles(exercise, onMeaningToggle, onReadingToggle)
                        }
                    }
                }
                if (exercise.previousTurnText != null) {
                    DialogueContextBox(
                        exercise = exercise,
                        speakingKey = speakingKey,
                        onListenOption = onListenOption,
                        translated = translated
                    )
                }
                val showsFormula = exercise.grammarHint.isNotBlank() && exercise.mode == ExerciseMode.CHOOSE
                // With the translation hidden a chosen sentence has only its formula here; without one there is no box.
                if (translated || exercise.mode != ExerciseMode.CHOOSE || showsFormula) Surface(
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
                            ExerciseMode.MEANING, ExerciseMode.PINYIN -> {
                                Text(
                                    text = localizedText(exercise.fullSentence, exercise.studyLanguageTag),
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        localeList = LocaleList(exercise.studyLanguageTag)
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (step is ExerciseStep.Result) {
                                    exercise.fullSentenceReading?.let {
                                        Text(
                                            text = it,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = localizedText(exercise.cue, exercise.cueTag),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            ExerciseMode.CHOOSE, ExerciseMode.ARRANGE, ExerciseMode.HAN -> {
                                if (translated) Text(
                                    text = localizedText(exercise.cue, exercise.cueTag),
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp, localeList = LocaleList(exercise.cueTag)
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (exercise.mode == ExerciseMode.HAN && step is ExerciseStep.Result) {
                                    Text(
                                        text = localizedText(exercise.fullSentence, exercise.studyLanguageTag),
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    exercise.fullSentenceReading?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                                }
                            }
                            ExerciseMode.CLOZE, ExerciseMode.HAN_CLOZE -> {
                                if (translated) Text(
                                    text = localizedText(exercise.cue, exercise.cueTag),
                                    style = MaterialTheme.typography.bodyMedium.copy(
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
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp, localeList = LocaleList(exercise.studyLanguageTag)
                                            ),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (isResult && !exercise.fullSentenceReading.isNullOrBlank()) {
                                            Text(
                                                text = exercise.fullSentenceReading,
                                                style = MaterialTheme.typography.bodyMedium,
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
                                        if (isResult) {
                                            Text(
                                                text = localizedText(exercise.fullSentence, exercise.studyLanguageTag),
                                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp, localeList = LocaleList(exercise.studyLanguageTag)
                                                ),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (!exercise.fullSentenceReading.isNullOrBlank()) {
                                                Text(
                                                    text = exercise.fullSentenceReading,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = stringResource(R.string.exercise_listen_synthesized),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                    if (!isResult) {
                                        Surface(
                                            onClick = onRevealListenText,
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.exercise_show_text),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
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
                if (exercise.mode == ExerciseMode.ARRANGE) ArrangeArea(exercise, onToggleTile)
                if (exercise.mode.usesTextInput) AnswerInput(exercise, onType, onCheck)
                val visibleOptions = when (step) {
                    is ExerciseStep.Recall -> emptyList()
                    is ExerciseStep.Choosing -> if (exercise.mode == ExerciseMode.ARRANGE) emptyList() else step.options
                    is ExerciseStep.Result -> if (exercise.mode == ExerciseMode.ARRANGE) emptyList() else step.options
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
                is ExerciseStep.Recall -> Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (exercise.canToggleMeaning || exercise.canToggleReading) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                        ) {
                            ExerciseHintToggles(exercise, onMeaningToggle, onReadingToggle)
                        }
                    }
                    Button(
                        onClick = onRevealChoices,
                        enabled = exercise.mode != ExerciseMode.LISTEN || exercise.audioPlayed,
                        modifier = Modifier.fillMaxWidth().heightIn(min = BlockConstants.BUTTON_MIN_HEIGHT.dp),
                        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_medium)),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (exercise.mode == ExerciseMode.LISTEN) R.string.exercise_listen_choices else R.string.exercise_reveal_choices
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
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
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Button(
                        onClick = onCheck,
                        enabled = step.canCheck(exercise.mode),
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
                    if (word != null) {
                        TextButton(onClick = { showVocabulary = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.vocabulary_details))
                        }
                    }
                    if (step.balanceMs > 0L && blockedAppName != null) {
                        ExerciseUseBonusButton(appName = blockedAppName, balanceMs = step.balanceMs, onClick = onUseBonus)
                    }
                    ExerciseNextButton(onClick = onNextQuestion)
                }
            }
        }
    }
}

/** The sentence being built (its first tile already in place) and the tiles still to place; a tap moves a tile. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArrangeArea(exercise: ExerciseUi, onToggleTile: (Int) -> Unit) {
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
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    if (step is ExerciseStep.Result) {
        Text(
            text = localizedText(exercise.fullSentence, exercise.studyLanguageTag),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp, localeList = LocaleList(exercise.studyLanguageTag)),
            fontWeight = FontWeight.Bold,
            color = if (step.correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
        exercise.fullSentenceReading?.let {
            Text(text = it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
    } else {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            tiles.forEachIndexed { index, tile ->
                if (index !in picked) Tile(tile, exercise.studyLanguageTag, filled = false, onClick = { onToggleTile(index) })
            }
        }
    }
}

@Composable
private fun Tile(text: String, tag: String, filled: Boolean, onClick: (() -> Unit)?) {
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = RoundedCornerShape(dimensionResource(R.dimen.corner_radius_small)),
        color = if (filled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Text(
            text = localizedText(text, tag),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp, localeList = LocaleList(tag)),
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
    OutlinedTextField(
        value = typed,
        onValueChange = onType,
        enabled = step is ExerciseStep.Choosing,
        isError = step is ExerciseStep.Result && !step.correct,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium,
        label = { Text(stringResource(if (pinyin) R.string.exercise_reading_input_hint else R.string.exercise_han_input_hint)) },
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = if (pinyin) KeyboardType.Ascii else KeyboardType.Text,
            hintLocales = LocaleList(if (pinyin) "en" else exercise.studyLanguageTag),
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { onCheck() }),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ExerciseHintToggles(
    exercise: ExerciseUi,
    onMeaningToggle: (Boolean) -> Unit,
    onReadingToggle: (Boolean) -> Unit
) {
    if (exercise.canToggleMeaning) {
        ToggleChip(stringResource(R.string.exercise_toggle_meaning), exercise.meaningShown, onMeaningToggle)
    }
    val readingName = exercise.readingName
    if (exercise.canToggleReading && readingName != null) {
        ToggleChip(readingName.replaceFirstChar { it.uppercase() }, exercise.readingShown, onReadingToggle)
    }
}

@Composable
private fun ToggleChip(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    // A slim pill (about 26 dp high) instead of a 32 dp chip with a check mark: filled = on, outline = off.
    Surface(
        onClick = { onChange(!checked) },
        shape = RoundedCornerShape(50),
        color = if (checked) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        border = if (checked) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.height(26.dp)
    ) {
        Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                color = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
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
                    style = MaterialTheme.typography.titleMedium.copy(
                        localeList = LocaleList(exercise.studyLanguageTag)
                    ),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (exercise.readingShown && !exercise.previousTurnReading.isNullOrBlank()) {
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
    text: androidx.compose.ui.text.AnnotatedString,
    optionTag: String,
    reading: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    revealState: OptionRevealState = OptionRevealState.NONE,
    enabled: Boolean = true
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
            style = MaterialTheme.typography.labelLarge,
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
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}
