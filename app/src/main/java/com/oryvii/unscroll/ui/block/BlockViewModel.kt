package com.oryvii.unscroll.ui.block

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.learning.ArrangeQuestion
import com.oryvii.unscroll.data.learning.ClozeQuestion
import com.oryvii.unscroll.data.learning.BonusBankStore
import com.oryvii.unscroll.data.learning.BonusSettingsStore
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.ExerciseMode
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.PhraseRepository
import com.oryvii.unscroll.data.learning.PinyinAnswer
import com.oryvii.unscroll.data.learning.ReviewSchedule
import com.oryvii.unscroll.data.learning.VocabularyReference
import com.oryvii.unscroll.data.learning.ShownPhrase
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Learning state of the block screen. It survives rotation, so the sentence being studied and the
 * "reading, do not auto close" flag are not lost. A failure in the learning part must never break the
 * block screen: the card just does not appear.
 */
class BlockViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    private val settingsStore = LearningSettingsStore(application)
    private val repository = createRepository(application, settingsStore)
    private val learningEnabledAtInit = settingsStore.isEnabled()

    private val _card = MutableStateFlow<PhraseCardState?>(
        if (learningEnabledAtInit) PhraseRepository.peekRecent()?.toCardState()?.withReadingSetting() else null
    )
    val card: StateFlow<PhraseCardState?> = _card

    // True from the start until the first question is ready, so the screen never shows a half-built card.
    private val _isLoading = MutableStateFlow(learningEnabledAtInit)
    val isLoading: StateFlow<Boolean> = _isLoading
    private val _dailyLimitReached = MutableStateFlow(false)
    val dailyLimitReached: StateFlow<Boolean> = _dailyLimitReached

    private var loadJob: Job? = null

    private val bonusSettings = BonusSettingsStore(application)
    private val bonusBank = BonusBankStore(application)
    private val _exercise = MutableStateFlow<ExerciseUi?>(null)

    /** The multiple-choice question of the current sentence; null only while it is being prepared or when learning is off. */
    val exercise: StateFlow<ExerciseUi?> = _exercise

    // Why the app was blocked: decides whether a right answer earns bonus time.
    private var blockReason: String? = null

    // The question being answered: the moment its choices appeared (the bonus shrinks the longer the answer takes).
    private var choicesShownAtMs = 0L
    private var answered = false

    // True whenever pinyin/reading was enabled at any point during this question: earns no bonus time.
    private var usedReading = false

    // A miss is asked again straight away; that second try is practice only: no rating and no bonus.
    private var retryMissed = false
    private var isRetry = false

    init {
        load()
    }

    /** The reason of the block; bonus time is earned only against a used-up daily or period quota. */
    fun setBlockContext(reason: String?) {
        blockReason = reason
        val current = _exercise.value ?: return
        if (current.step is ExerciseStep.Choosing && current.bonusMaxSeconds == null) {
            val (maxSeconds, capLeftMs) = currentBonusPreviewConfig()
            if (maxSeconds != null) {
                _exercise.value = current.copy(bonusMaxSeconds = maxSeconds, bonusCapLeftMs = capLeftMs)
            }
        }
    }

    private fun currentBonusPreviewConfig(): Pair<Int?, Long> {
        // Bonus time is set per language: the one of the question counts.
        val tag = _card.value?.language?.tag ?: return null to 0L
        val settings = bonusSettings.read(tag)
        val eligible = !isRetry && settings.enabled && (blockReason == LimitConfigConstants.REASON_DAILY_LIMIT_REACHED ||
            blockReason == LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED)
        if (!eligible) return null to 0L
        val capLeftMs = (settings.capMinutes * 60_000L - bonusBank.read().earnedTodayMs).coerceAtLeast(0L)
        return (if (capLeftMs > 0L) settings.bonusSeconds else null) to capLeftMs
    }

    /** The activity is still alive and got another block: a sentence is picked again. */
    fun onBlockedAgain() {
        load()
    }

    /** The learner wants another question after the last answer. */
    fun nextQuestion() {
        // Cố nhớ, không ra, xem đáp án, lặp lại: a missed sentence is asked once more at once, before moving on.
        val missed = _card.value
        if (retryMissed && missed != null) {
            retryMissed = false
            isRetry = true
            viewModelScope.launch { guarded { startExercise(missed) } }
            return
        }
        load(restart = true)
    }

    fun toggleFavorite() {
        val card = _card.value ?: return
        viewModelScope.launch {
            guarded {
                repository.setFavorite(card.phrase.id, card.language.tag, !card.favorite)?.let { updated ->
                    _card.value = _card.value?.copy(favorite = updated.favorite)
                }
            }
        }
    }

    private suspend fun applyRating(remembered: Boolean) {
        val card = _card.value ?: return
        repository.rate(card.phrase.id, card.language.tag, remembered)?.let { updated ->
            _card.value = _card.value?.copy(
                reviewStage = updated.reviewStage,
                rating = remembered,
                daysUntilReview = ReviewSchedule.daysUntilNextReview(updated, repository.now())
            )
        }
    }

    /**
     * Picks the sentence and prepares its question. Opening the screen again within the reuse window gives the
     * same sentence: its question is kept as it is (a chosen option stays chosen, an answered question is not
     * asked or credited twice). [restart] always begins a new question.
     */
    private fun load(restart: Boolean = false) {
        loadJob?.cancel()
        retryMissed = false
        isRetry = false
        if (_card.value == null || _exercise.value == null) {
            _isLoading.value = settingsStore.isEnabled()
        }
        loadJob = viewModelScope.launch {
            try {
                guarded {
                    val shown = repository.next()
                    _dailyLimitReached.value = shown == null && settingsStore.isEnabled()
                    val current = _card.value
                    val same = shown != null && current != null &&
                        current.phrase.id == shown.phrase.id && current.language == shown.language
                    _card.value = if (same && !restart) {
                        current
                    } else {
                        shown?.toCardState()?.withReadingSetting()
                    }
                    val card = _card.value
                    when {
                        card == null -> _exercise.value = null
                        !same || restart || _exercise.value == null -> startExercise(card)
                    }
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    /** The multiple-choice question of the shown sentence: the meaning is the cue, the sentences are the options. */
    private suspend fun startExercise(card: PhraseCardState) {
        val catalog = PhraseCatalog.load(getApplication())
        val sentenceText = card.phrase.text(card.language)
        val vocabulary = if (card.phrase.isSentence) null else {
            VocabularyReference.load(getApplication())?.takeIf { it.language == card.language.tag }?.word(sentenceText)
        }
        val showReadingPref = settingsStore.showReading()
        val meaningPreference = settingsStore.showMeaning(card.language.tag)
        val deviceLanguage = Locale.getDefault().language

        val (builtExercise, initialUsedReading) = withContext(Dispatchers.Default) {
            // The distractors come from the same track, so an English question has English-track sentences only.
            // Built-in and custom sentences of the language alike, so even a few custom sentences get four options.
            val track = catalog.phrases.filter { it.inTrackOf(card.language) }
                .ifEmpty { catalog.phrases.filter { it.supports(card.language) } }
            val hasReading = card.language.hasReading
            val chinese = card.language.readingSystem == "pinyin"
            val semanticChoice = chinese && card.phrase.isSentence && !card.phrase.isCustom
            val reviewing = card.reviewStage > 0
            val lockHintsUntilAnswered = !ExerciseEngine.readingVisible(card.reviewStage)
            val sentenceReading = card.phrase.reading(card.language)

            val canHideMeaning = !card.phrase.leadIn(card.language).isNullOrBlank() &&
                card.phrase.distractors(card.language).isNotEmpty()
            // The other formats still need their translation to specify the intended Chinese sentence.
            val showMeaningOutsideChoices = semanticChoice || !canHideMeaning || meaningPreference

            // New and missed sentences are chosen; remembered ones take turns through the harder forms.
            var cloze: ClozeQuestion? = null
            var arrange: ArrangeQuestion? = null
            val modes = if (card.phrase.isSentence) {
                ExerciseEngine.modesFor(card.reviewStage, card.seenCount, chinese)
            } else {
                ExerciseEngine.wordModesFor(card.phrase.category.kind, card.reviewStage, card.seenCount)
            }
            val lesson = card.phrase.category.lesson
            val exercisePool = track.filter {
                it.isSentence == card.phrase.isSentence && (lesson == null || it.category.lesson == lesson)
            }
            val mode = modes.first { candidate ->
                when (candidate) {
                    ExerciseMode.CLOZE, ExerciseMode.HAN_CLOZE ->
                        ExerciseEngine.cloze(card.phrase, card.language, Random.Default).also { cloze = it }
                            ?.let { candidate == ExerciseMode.HAN_CLOZE || it.options.size == ExerciseEngine.OPTION_COUNT } == true
                    // Tiles can often be put in two orders (two dates), so building needs the translation.
                    ExerciseMode.ARRANGE -> showMeaningOutsideChoices &&
                        ExerciseEngine.arrange(card.phrase, card.language, Random.Default).also { arrange = it } != null
                    ExerciseMode.PINYIN -> chinese && ExerciseEngine.canTypeReading(card.phrase, card.language)
                    ExerciseMode.HAN -> chinese && ExerciseEngine.canTypeHan(sentenceText)
                    ExerciseMode.MEANING, ExerciseMode.LISTEN -> exercisePool.size >= ExerciseEngine.OPTION_COUNT
                    ExerciseMode.CHOOSE -> true
                }
            }
            val options = when (mode) {
                ExerciseMode.CLOZE -> cloze!!.options
                ExerciseMode.ARRANGE -> arrange!!.tiles
                ExerciseMode.PINYIN, ExerciseMode.HAN, ExerciseMode.HAN_CLOZE -> emptyList()
                ExerciseMode.MEANING, ExerciseMode.LISTEN -> ExerciseEngine.meaningOptions(card.phrase, exercisePool, Random.Default)
                ExerciseMode.CHOOSE -> ExerciseEngine.options(card.phrase, exercisePool, card.language, hard = false, Random.Default)
            }
            val targetAnswer = when (mode) {
                ExerciseMode.CLOZE, ExerciseMode.HAN_CLOZE -> cloze!!.answer
                ExerciseMode.MEANING, ExerciseMode.LISTEN -> card.phrase.meaning
                ExerciseMode.PINYIN -> sentenceReading.orEmpty()
                ExerciseMode.ARRANGE, ExerciseMode.CHOOSE, ExerciseMode.HAN -> sentenceText
            }
            val meaningSwitchable = canHideMeaning && (mode == ExerciseMode.CHOOSE || mode == ExerciseMode.CLOZE)
            val optionTag = if (mode == ExerciseMode.LISTEN || mode == ExerciseMode.MEANING) card.phrase.meaningTag else card.language.tag
            // Reading the sentence is the question itself here: a lead-in with its meaning would only give it away.
            val showsLeadIn = mode != ExerciseMode.MEANING && !mode.usesTextInput && mode != ExerciseMode.LISTEN

            val scenePhrases = track.filter { it.category.id == card.phrase.category.id }
            val turnIndex = scenePhrases.indexOfFirst { it.id == card.phrase.id }
            val sceneLabel = if (card.phrase.isSentence && turnIndex >= 0) {
                "${card.phrase.category.shortTitle(deviceLanguage)} · ${turnIndex + 1}/${scenePhrases.size}"
            } else {
                ""
            }
            // Only the sentence's own lead-in: the previous sentence of a lesson is not something it answers.
            val leadInText = card.phrase.leadIn(card.language).takeIf { showsLeadIn }
            val leadInReading = card.phrase.leadInReading(card.language)
            val leadInMeaning = card.phrase.leadInMeaning
            // Leave hints that reveal the full answer off until the learner asks for them.
            val showReading = hasReading && showReadingPref && !lockHintsUntilAnswered &&
                (mode == ExerciseMode.CHOOSE || leadInText != null && !leadInReading.isNullOrBlank())
            val initialReadingUsed = showReading && leadInText != null && !leadInReading.isNullOrBlank()
            val optionReadings = if (hasReading && mode == ExerciseMode.CHOOSE) {
                // Only resolve readings for the 4 shown options instead of hashing the entire catalog.
                val known = HashMap<String, String>(options.size)
                sentenceReading?.let { known[sentenceText] = it }
                card.phrase.distractors(card.language).zip(card.phrase.distractorReadings(card.language)).forEach { (text, reading) ->
                    known[text] = reading
                }
                if (known.size < options.size) {
                    val needed = options.filterTo(HashSet()) { it !in known }
                    for (p in exercisePool) {
                        val t = p.text(card.language)
                        if (t in needed) {
                            p.reading(card.language)?.let { known[t] = it }
                            needed.remove(t)
                            if (needed.isEmpty()) break
                        }
                    }
                }
                options.mapNotNull { option -> known[option]?.let { option to it } }.toMap()
            } else emptyMap()

            ExerciseUi(
                mode = mode,
                cue = card.phrase.meaning,
                cueTag = card.phrase.meaningTag,
                grammarHint = if (semanticChoice || !card.phrase.isSentence) "" else card.phrase.grammar(card.language),
                applicationPrompt = card.phrase.note,
                languageName = card.language.name,
                optionTag = optionTag,
                studyLanguageTag = card.language.tag,
                target = targetAnswer,
                fullSentence = sentenceText,
                fullSentenceReading = sentenceReading,
                vocabulary = vocabulary,
                clozeSentence = cloze?.maskedSentence,
                arrangeStart = arrange?.start,
                arrangeAnswer = arrange?.answer.orEmpty(),
                step = ExerciseStep.Recall(options),
                optionReadings = optionReadings,
                readingShown = showReading,
                readingUsedForQuestion = initialReadingUsed,
                readingName = card.language.readingSystem.takeIf {
                    hasReading && (reviewing || mode == ExerciseMode.CHOOSE || mode == ExerciseMode.CLOZE || mode == ExerciseMode.ARRANGE)
                },
                choicesShownAtMs = 0L,
                bonusMaxSeconds = null,
                bonusCapLeftMs = 0L,
                sceneLabel = sceneLabel,
                previousTurnText = leadInText,
                previousTurnReading = leadInReading,
                previousTurnMeaning = leadInMeaning,
                meaningShown = when (mode) {
                    ExerciseMode.CHOOSE, ExerciseMode.CLOZE -> when {
                        !card.phrase.isSentence -> true
                        lockHintsUntilAnswered -> !meaningSwitchable
                        else -> meaningPreference
                    }
                    ExerciseMode.MEANING, ExerciseMode.LISTEN, ExerciseMode.PINYIN -> false
                    else -> showMeaningOutsideChoices
                },
                meaningSwitchable = meaningSwitchable,
                reviewing = reviewing,
                lockHintsUntilAnswered = lockHintsUntilAnswered,
                wordCard = !card.phrase.isSentence
            ) to initialReadingUsed
        }

        choicesShownAtMs = 0L
        answered = false
        usedReading = initialUsedReading
        _exercise.value = builtExercise
        val mode = builtExercise.mode
        // Reading, tiles and typing start at once; the others first ask to say the sentence unaided.
        if (mode == ExerciseMode.MEANING || mode == ExerciseMode.ARRANGE || mode.usesTextInput) revealChoices()
    }

    /** Ends the production-first phase and only now exposes recognition choices and starts bonus timing. */
    fun revealChoices() {
        val current = _exercise.value ?: return
        if (current.mode == ExerciseMode.LISTEN && !current.audioPlayed) return
        val recall = current.step as? ExerciseStep.Recall ?: return
        choicesShownAtMs = SystemClock.elapsedRealtime()
        usedReading = usedReading || (current.readingShown && current.canToggleReading)
        val (bonusMaxSeconds, bonusCapLeftMs) = currentBonusPreviewConfig()
        _exercise.value = current.copy(
            step = ExerciseStep.Choosing(recall.options, selected = null),
            // A translation identifies one correct option when the lead-in alone fits several.
            meaningShown = current.meaningShown || (!current.reviewing && !current.meaningSwitchable),
            readingUsedForQuestion = usedReading,
            choicesShownAtMs = choicesShownAtMs,
            bonusMaxSeconds = bonusMaxSeconds,
            bonusCapLeftMs = bonusCapLeftMs
        )
    }

    /** Switches the same question to reading when audio is unavailable or the learner needs silence. */
    fun revealListenText() {
        val current = _exercise.value ?: return
        if (current.mode != ExerciseMode.LISTEN || answered || current.step is ExerciseStep.Result) return
        _exercise.value = current.copy(mode = ExerciseMode.MEANING)
        revealChoices()
    }

    fun listenPlayed() {
        val current = _exercise.value ?: return
        if (current.mode == ExerciseMode.LISTEN && !current.audioPlayed) {
            _exercise.value = current.copy(audioPlayed = true)
        }
    }

    /**
     * Remembers the learner's pinyin/reading toggle across cards. Having reading enabled at any point during
     * a question forfeits bonus time for that question (even if turned off again before checking).
     */
    fun setReadingShown(shown: Boolean) {
        val current = _exercise.value ?: return
        if (!current.canToggleReading || current.readingShown == shown) return
        if (current.step is ExerciseStep.Result) {
            _exercise.value = current.copy(readingShown = shown)
            return
        }
        settingsStore.setShowReading(shown)
        if (shown && (current.step is ExerciseStep.Choosing || current.hasPreviousTurnReading ||
                current.reviewing && current.mode != ExerciseMode.CHOOSE)) usedReading = true
        _exercise.value = current.copy(readingShown = shown, readingUsedForQuestion = usedReading)
        _card.value = _card.value?.copy(showReading = shown)
    }

    /** Remembers whether to show the translation when the question allows it to be hidden. */
    fun setMeaningShown(shown: Boolean) {
        val current = _exercise.value ?: return
        val tag = _card.value?.language?.tag ?: return
        if (!current.canToggleMeaning || current.meaningShown == shown) return
        if (current.step !is ExerciseStep.Result) settingsStore.setShowMeaning(tag, shown)
        _exercise.value = current.copy(meaningShown = shown)
    }

    fun selectOption(index: Int) {
        val current = _exercise.value ?: return
        val step = current.step as? ExerciseStep.Choosing ?: return
        _exercise.value = current.copy(step = step.copy(selected = index))
    }

    /** Puts the tile at [index] at the end of the built sentence, or takes it out again. */
    fun toggleTile(index: Int) {
        val current = _exercise.value ?: return
        val step = current.step as? ExerciseStep.Choosing ?: return
        val picked = if (index in step.picked) step.picked - index else step.picked + index
        _exercise.value = current.copy(step = step.copy(picked = picked))
    }

    fun typeAnswer(text: String) {
        val current = _exercise.value ?: return
        val step = current.step as? ExerciseStep.Choosing ?: return
        _exercise.value = current.copy(step = step.copy(typed = text.take(MAX_TYPED_LENGTH)))
    }

    fun checkExercise() {
        val current = _exercise.value ?: return
        val step = current.step as? ExerciseStep.Choosing ?: return
        if (!step.canCheck(current.mode)) return
        val correct = when (current.mode) {
            ExerciseMode.ARRANGE -> ExerciseEngine.matches(step.picked.map { step.options[it] }, current.arrangeAnswer)
            ExerciseMode.PINYIN -> {
                val card = _card.value ?: return
                PinyinAnswer.matches(step.typed, listOf(current.target) + card.phrase.alternativeReadings(card.language))
            }
            ExerciseMode.HAN, ExerciseMode.HAN_CLOZE -> ExerciseEngine.matchesHan(step.typed, current.target)
            else -> step.options.getOrNull(step.selected ?: return) == current.target
        }
        finish(current, step, selected = step.selected, correct = correct)
    }

    fun giveUpExercise() {
        val current = _exercise.value ?: return
        val step = current.step as? ExerciseStep.Choosing ?: return
        finish(current, step, selected = null, correct = false)
    }

    /**
     * The answer is final: credit the bonus, record the rating (right = remembered) and reveal the correct
     * answer right inside the choices so the learner sees immediately which option is right.
     */
    private fun finish(current: ExerciseUi, step: ExerciseStep.Choosing, selected: Int?, correct: Boolean) {
        if (answered) return
        answered = true
        val thinkingMs = SystemClock.elapsedRealtime() - choicesShownAtMs
        viewModelScope.launch {
            var result = ExerciseStep.Result(correct = correct)
            if (!isRetry) {
                retryMissed = !correct
                guarded {
                    result = creditBonus(correct, thinkingMs)
                    applyRating(remembered = correct)
                }
            }
            _exercise.value = current.copy(
                meaningShown = current.reviewing || current.meaningShown,
                readingShown = current.reviewing && current.showsReadingToggle || current.readingShown,
                step = result.copy(options = step.options, selected = selected, picked = step.picked, typed = step.typed)
            )
        }
    }

    /** Puts the bonus a right answer earns into the shared bank, under the daily cap; any limited app can spend it. */
    private fun creditBonus(correct: Boolean, thinkingMs: Long): ExerciseStep.Result {
        val tag = _card.value?.language?.tag ?: return ExerciseStep.Result(correct, balanceMs = bonusBank.balanceMs())
        val settings = bonusSettings.read(tag)
        val eligible = settings.enabled && (blockReason == LimitConfigConstants.REASON_DAILY_LIMIT_REACHED ||
            blockReason == LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED)
        if (!correct || !eligible || usedReading) return ExerciseStep.Result(correct, balanceMs = bonusBank.balanceMs())
        val earnedMs = ExerciseEngine.choiceBonusMsForSeconds(correct, thinkingMs, settings.bonusSeconds)
        if (earnedMs <= 0L) return ExerciseStep.Result(correct, balanceMs = bonusBank.balanceMs())
        val added = bonusBank.credit(earnedMs, settings.capMinutes * 60_000L)
        return ExerciseStep.Result(correct, bonusMs = added, capReached = added < earnedMs, balanceMs = bonusBank.balanceMs())
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "Language learning failed; the block screen carries on without a card", error)
        }
    }

    // The pinyin switch of the learning settings, read when a card is made so a change shows at the next question.
    private fun PhraseCardState.withReadingSetting() = copy(showReading = settingsStore.showReading())

    companion object {
        private const val TAG = "BlockViewModel"
        private const val MAX_TYPED_LENGTH = 80

        private fun createRepository(
            context: Context,
            settingsStore: LearningSettingsStore = LearningSettingsStore(context)
        ): PhraseRepository {
            val appContext = context.applicationContext
            return PhraseRepository(
                dao = AppDatabase.getDatabase(appContext).phraseProgressDao(),
                catalog = { PhraseCatalog.load(appContext) },
                settings = { catalog -> settingsStore.read(catalog.languages) }
            )
        }

        private fun ShownPhrase.toCardState() = PhraseCardState(
            phrase = phrase,
            language = language,
            favorite = progress.favorite,
            reviewStage = progress.reviewStage,
            seenCount = progress.seenCount
        )

        /**
         * Preloads the sentence into [PhraseRepository]'s in-memory recent cache right before
         * [BlockActivity] is started, so Frame 0 of [BlockActivity] renders the card immediately
         * without flashing an empty or fallback Time's Up screen first.
         */
        suspend fun prepareBeforeLaunch(context: Context) {
            try {
                val settingsStore = LearningSettingsStore(context)
                if (!settingsStore.isEnabled()) return
                createRepository(context, settingsStore).next()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Preloading phrase before block screen launch failed", error)
            }
        }
    }
}
