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
import com.oryvii.unscroll.data.learning.BonusBankStore
import com.oryvii.unscroll.data.learning.BonusSettings
import com.oryvii.unscroll.data.learning.BonusSettingsStore
import com.oryvii.unscroll.data.learning.ClozeQuestion
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.ExerciseMode
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.ListenAnswer
import com.oryvii.unscroll.data.learning.ListenQuestion
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.PhraseRepository
import com.oryvii.unscroll.data.learning.PinyinAnswer
import com.oryvii.unscroll.data.learning.ReaskQueue
import com.oryvii.unscroll.data.learning.ReviewSchedule
import com.oryvii.unscroll.data.learning.asVocabularyWord
import com.oryvii.unscroll.data.learning.VocabularyReference
import com.oryvii.unscroll.data.learning.ShownPhrase
import com.oryvii.unscroll.data.learning.startOfStudyDay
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
class BlockViewModel internal constructor(
    application: Application,
    private val saved: SavedStateHandle,
    private val repository: PhraseRepository,
    preferenceContext: Context
) : AndroidViewModel(application) {
    constructor(application: Application, saved: SavedStateHandle) :
        this(application, saved, createRepository(application), application)

    private val settingsStore = LearningSettingsStore(preferenceContext)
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

    private val bonusSettings = BonusSettingsStore(preferenceContext)
    private val bonusBank = BonusBankStore(preferenceContext)
    private val _exercise = MutableStateFlow<ExerciseUi?>(null)

    /** The multiple-choice question of the current sentence; null only while it is being prepared or when learning is off. */
    val exercise: StateFlow<ExerciseUi?> = _exercise

    // Why the app was blocked: decides whether a right answer earns bonus time.
    private var blockReason: String? = null

    // The question being answered: the moment its choices appeared (the bonus shrinks the longer the answer takes).
    private var choicesShownAtMs = 0L
    private var answered = false

    // Once an optional hint has been shown, hiding it does not restore the reward.
    private var usedAnswerHint = false

    // The learner's own pinyin tap on this card before the answer: it carries from the recall step to the choosing step, not to the next card.
    private var readingTap: Boolean? = null
    private var meaningTap = false

    // An immediate or spaced retry is practice after receiving the answer.
    private var retryMissed = false
    private var isRetry = false

    // A missed sentence also comes back once more after a few other questions (spacing helps memory more than asking twice in a row).
    private val pendingReasks = ReaskQueue<PhraseCardState>()

    private fun reaskKey(card: PhraseCardState) = "${card.language.tag}|${card.phrase.id}"

    init {
        load()
    }

    /** The reason of the block; bonus time is earned only against a used-up daily or period quota. */
    fun setBlockContext(reason: String?) {
        blockReason = reason
        val current = _exercise.value ?: return
        if (current.step is ExerciseStep.Choosing) {
            _exercise.value = refreshBonusPreview(current)
        }
    }

    /** The live ticker shows the remaining reward for an unassisted attempt. */
    private fun refreshBonusPreview(current: ExerciseUi): ExerciseUi {
        if (current.step !is ExerciseStep.Choosing) return current
        val (maxSeconds, capLeftMs) = currentBonusPreviewConfig(current)
        return current.copy(bonusMaxSeconds = maxSeconds, bonusCapLeftMs = capLeftMs)
    }

    private fun currentBonusPreviewConfig(current: ExerciseUi): Pair<Int?, Long> {
        if (isRetry || usedAnswerHint) return null to 0L
        val settings = eligibleBonusSettings(current.studyLanguageTag) ?: return null to 0L
        val capLeftMs = if (settings.allowOverCap) Long.MAX_VALUE else {
            bonusBank.read().remainingTodayMs(current.studyLanguageTag, settings.dailyCapMs)
        }
        return (if (capLeftMs > 0L) ExerciseEngine.bonusSecondsFor(settings.bonusSeconds, current.offersHints) else null) to capLeftMs
    }

    private fun eligibleBonusSettings(tag: String): BonusSettings? {
        if (blockReason != LimitConfigConstants.REASON_DAILY_LIMIT_REACHED &&
            blockReason != LimitConfigConstants.REASON_PERIOD_LIMIT_REACHED
        ) return null
        return bonusSettings.read(tag).takeIf { it.enabled }
    }

    private fun startsWithoutHints(current: ExerciseUi): Boolean =
        !isRetry && eligibleBonusSettings(current.studyLanguageTag) != null

    private fun withQuestionHints(current: ExerciseUi): ExerciseUi {
        val configured = current.withSavedHints(settingsStore)
        val unassisted = startsWithoutHints(current)
        return configured.copy(
            readingShown = configured.canToggleReading && (readingTap ?: (!unassisted && configured.readingShown)),
            meaningShown = if (unassisted) configured.canToggleMeaning && meaningTap else configured.meaningShown
        )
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
            viewModelScope.launch { guarded { startExercise(missed, retry = true) } }
            return
        }
        val due = pendingReasks.questionFinished(missed?.let(::reaskKey))
        if (due != null) {
            loadJob?.cancel()
            _card.value = due.withReadingSetting()
            viewModelScope.launch { guarded { startExercise(due, retry = true) } }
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
                    if (card == null || !same || restart || _exercise.value == null) {
                        retryMissed = false
                        if (card == null) {
                            _exercise.value = null
                        } else {
                            // This is now a normal question, so its waiting re-ask would be a duplicate.
                            pendingReasks.remove(reaskKey(card))
                            startExercise(card)
                        }
                    }
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    /** Builds the shown card's exercise from its progress and supporting lesson content. */
    private suspend fun startExercise(card: PhraseCardState, retry: Boolean = false) {
        val catalog = PhraseCatalog.load(getApplication())
        val sentenceText = card.phrase.text(card.language)
        val chinese = card.language.readingSystem == "pinyin"
        val lesson = card.phrase.category.lesson
        val reference = if (chinese && (!card.phrase.isSentence || lesson != null)) {
            VocabularyReference.load(getApplication())?.takeIf { it.language == card.language.tag }
        } else null
        val lessonWords = if (card.phrase.isSentence) reference?.lessons?.firstOrNull { it.number == lesson }?.words.orEmpty()
        else emptyList()
        val vocabulary = when {
            card.phrase.isSentence -> null
            chinese -> reference?.word(sentenceText)
            else -> card.phrase.asVocabularyWord(card.language)
        }
        val deviceLanguage = Locale.getDefault().language
        val dayStart = startOfStudyDay(repository.now())
        val introducedToday = card.firstSeenAt?.let { it >= dayStart } == true

        val builtExercise = withContext(Dispatchers.Default) {
            // The distractors come from the same track, so an English question has English-track sentences only.
            // Built-in and custom sentences of the language alike, so even a few custom sentences get four options.
            val track = catalog.phrases.filter { it.inTrackOf(card.language) }
                .ifEmpty { catalog.phrases.filter { it.supports(card.language) } }
            val hasReading = card.language.hasReading
            val semanticChoice = chinese && card.phrase.isSentence && !card.phrase.isCustom
            val reviewing = card.reviewStage > 0
            val lockReadingUntilAnswered = !ExerciseEngine.readingVisible(card.reviewStage)
            val lockMeaningUntilAnswered = !ExerciseEngine.meaningVisible(card.reviewStage)
            val sentenceReading = card.phrase.reading(card.language)

            // New and missed sentences are chosen; remembered ones rotate through the formats they support.
            var cloze: ClozeQuestion? = null
            var arrange: ArrangeQuestion? = null
            var listenAnswer: ListenAnswer? = null
            var listenByEar: ListenQuestion? = null
            val lessonPractice = lessonWords.isNotEmpty()
            val chunks by lazy {
                if (lessonPractice) ExerciseEngine.hanChunks(sentenceText, checkNotNull(reference).wordTexts) else emptyList()
            }
            val modes = if (card.phrase.isSentence) {
                ExerciseEngine.modesFor(card.reviewStage, card.seenCount, chinese, lessonPractice, introducedToday)
            } else {
                ExerciseEngine.wordModesFor(card.phrase.category.kind, card.reviewStage, card.seenCount, introducedToday && chinese)
            }
            val exercisePool = track.filter {
                it.isSentence == card.phrase.isSentence && (lesson == null || it.category.lesson == lesson)
            }
            val meaningChoices by lazy { ExerciseEngine.meaningOptions(card.phrase, exercisePool, Random.Default) }
            val mode = modes.first { candidate ->
                when (candidate) {
                    ExerciseMode.CLOZE -> {
                        cloze = if (lessonPractice) ExerciseEngine.lessonCloze(card.phrase, card.language, lessonWords, chunks, Random.Default, checkNotNull(reference).slotGroups)
                        else ExerciseEngine.cloze(card.phrase, card.language, Random.Default)
                        cloze?.options?.size == ExerciseEngine.OPTION_COUNT
                    }
                    ExerciseMode.HAN_CLOZE ->
                        ExerciseEngine.cloze(card.phrase, card.language, Random.Default).also { cloze = it } != null
                    ExerciseMode.ARRANGE, ExerciseMode.ARRANGE_FROM_MEANING, ExerciseMode.ARRANGE_FROM_PINYIN -> {
                        if (candidate == ExerciseMode.ARRANGE_FROM_PINYIN && sentenceReading.isNullOrBlank()) false
                        else ExerciseEngine.arrange(
                            card.phrase, card.language, Random.Default, chunks.map { it.text },
                            wholeSentence = candidate.arrangesWholeSentence
                        ).also { arrange = it } != null
                    }
                    ExerciseMode.PINYIN -> chinese && ExerciseEngine.canTypeReading(card.phrase, card.language)
                    ExerciseMode.HAN -> chinese && ExerciseEngine.canTypeHan(sentenceText)
                    ExerciseMode.MEANING -> meaningChoices.isNotEmpty()
                    ExerciseMode.LISTEN -> {
                        // The kinds take turns; one that cannot be made safely (see listenByEar) is skipped for the next kind.
                        listenAnswer = null
                        listenByEar = null
                        val reviewCycle = card.seenCount / (modes.size - 1).coerceAtLeast(1)
                        for (kind in ExerciseEngine.listenAnswersFor(reviewCycle, chinese && hasReading)) {
                            if (kind == ListenAnswer.MEANING) {
                                if (meaningChoices.isNotEmpty()) listenAnswer = kind
                            } else {
                                listenByEar = ExerciseEngine.listenByEar(card.phrase, exercisePool, card.language, kind, Random.Default)
                                if (listenByEar != null) listenAnswer = kind
                            }
                            if (listenAnswer != null) break
                        }
                        listenAnswer != null
                    }
                    ExerciseMode.CHOOSE -> true
                }
            }
            val listenKind = if (mode == ExerciseMode.LISTEN) listenAnswer ?: ListenAnswer.MEANING else ListenAnswer.MEANING
            val byEar = listenByEar.takeIf { mode == ExerciseMode.LISTEN && listenKind != ListenAnswer.MEANING }
            val options = when (mode) {
                ExerciseMode.CLOZE -> cloze!!.options
                ExerciseMode.ARRANGE, ExerciseMode.ARRANGE_FROM_MEANING, ExerciseMode.ARRANGE_FROM_PINYIN -> arrange!!.tiles
                ExerciseMode.PINYIN, ExerciseMode.HAN, ExerciseMode.HAN_CLOZE -> emptyList()
                ExerciseMode.LISTEN -> byEar?.options ?: meaningChoices
                ExerciseMode.MEANING -> meaningChoices
                ExerciseMode.CHOOSE -> ExerciseEngine.options(card.phrase, exercisePool, card.language, hard = false, Random.Default)
            }
            val targetAnswer = when (mode) {
                ExerciseMode.CLOZE, ExerciseMode.HAN_CLOZE -> cloze!!.answer
                ExerciseMode.LISTEN -> byEar?.target ?: card.phrase.meaning
                ExerciseMode.MEANING -> card.phrase.meaning
                ExerciseMode.PINYIN -> sentenceReading.orEmpty()
                ExerciseMode.ARRANGE, ExerciseMode.ARRANGE_FROM_MEANING, ExerciseMode.ARRANGE_FROM_PINYIN,
                ExerciseMode.CHOOSE, ExerciseMode.HAN -> sentenceText
            }
            val meaningSwitchable = mode == ExerciseMode.CHOOSE && card.phrase.isSentence &&
                !card.phrase.isCustom && !card.phrase.leadIn(card.language).isNullOrBlank() &&
                card.phrase.distractors(card.language).size == ExerciseEngine.OPTION_COUNT - 1
            val optionTag = when {
                mode == ExerciseMode.MEANING || mode == ExerciseMode.LISTEN && listenKind == ListenAnswer.MEANING -> card.phrase.meaningTag
                mode == ExerciseMode.LISTEN && listenKind == ListenAnswer.PINYIN -> READING_TAG
                else -> card.language.tag
            }
            // Reading the sentence is the question itself here: a lead-in with its meaning would only give it away.
            val showsLeadIn = mode in listOf(ExerciseMode.CHOOSE, ExerciseMode.CLOZE, ExerciseMode.ARRANGE)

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
            val optionReadings = if (byEar != null) {
                byEar.readings
            } else if (hasReading && mode == ExerciseMode.CLOZE) {
                options.mapNotNull { text -> reference?.word(text)?.let { text to it.pinyin } }.toMap()
            } else if (hasReading && mode == ExerciseMode.CHOOSE) {
                // Only resolve readings for the 4 shown options instead of hashing the entire catalog.
                val known = HashMap<String, String>(options.size)
                sentenceReading?.let { known[sentenceText] = it }
                card.phrase.distractors(card.language).zip(card.phrase.distractorReadings(card.language)).forEach { (text, reading) ->
                    known[text] = reading
                }
                val needed = options.filterTo(HashSet()) { it !in known }
                if (needed.isNotEmpty()) {
                    for (p in exercisePool) {
                        val t = p.text(card.language)
                        if (t in needed) {
                            val reading = p.reading(card.language) ?: continue
                            known[t] = reading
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
                clozeReading = if (mode == ExerciseMode.CLOZE && hasReading && sentenceReading != null) {
                    ExerciseEngine.maskedClozeReading(sentenceText, checkNotNull(cloze), sentenceReading)
                } else null,
                arrangeStart = arrange?.start,
                arrangeAnswer = arrange?.answer.orEmpty(),
                step = ExerciseStep.Recall(options),
                optionReadings = optionReadings,
                readingName = card.language.readingSystem,
                choicesShownAtMs = 0L,
                bonusMaxSeconds = null,
                bonusCapLeftMs = 0L,
                sceneLabel = sceneLabel,
                previousTurnText = leadInText,
                previousTurnReading = leadInReading,
                previousTurnMeaning = leadInMeaning,
                meaningSwitchable = meaningSwitchable,
                reviewing = reviewing,
                lockReadingUntilAnswered = lockReadingUntilAnswered,
                lockMeaningUntilAnswered = lockMeaningUntilAnswered,
                wordCard = !card.phrase.isSentence,
                listenAnswer = listenKind
            )
        }

        choicesShownAtMs = 0L
        answered = false
        isRetry = retry
        readingTap = null
        meaningTap = false
        val initial = withQuestionHints(builtExercise)
        val mode = builtExercise.mode
        // Guided blanks, reading, tiles and typing start at once.
        val revealImmediately = mode == ExerciseMode.MEANING || mode == ExerciseMode.CLOZE || mode.usesTiles || mode.usesTextInput
        usedAnswerHint = !revealImmediately && (initial.showsReadingBeforeAnswer || initial.optionalMeaningShown)
        _exercise.value = initial
        if (revealImmediately) revealChoices()
    }

    /** Ends the production-first phase and only now exposes recognition choices and starts bonus timing. */
    fun revealChoices() {
        val current = _exercise.value ?: return
        if (current.mode == ExerciseMode.LISTEN && !current.audioPlayed) return
        val recall = current.step as? ExerciseStep.Recall ?: return
        choicesShownAtMs = SystemClock.elapsedRealtime()
        val choosing = withQuestionHints(current.copy(
            step = ExerciseStep.Choosing(recall.options, selected = null),
            choicesShownAtMs = choicesShownAtMs
        ))
        usedAnswerHint = usedAnswerHint || choosing.showsReadingBeforeAnswer || choosing.optionalMeaningShown
        _exercise.value = refreshBonusPreview(choosing)
    }

    fun listenPlayed(recall: ExerciseStep.Recall) {
        val current = _exercise.value ?: return
        if (current.mode == ExerciseMode.LISTEN && current.step === recall && !answered && !current.audioPlayed) {
            _exercise.value = current.copy(audioPlayed = true)
        }
    }

    /** Pinyin turns on only when the learner taps it: before the answer the tap lasts for this card, the answer phase remembers it. Reading used before checking affects the bonus. */
    fun setReadingShown(shown: Boolean) {
        val current = _exercise.value ?: return
        if (!current.canToggleReading || current.readingShown == shown) return
        val updated = current.copy(readingShown = shown)
        if (current.step is ExerciseStep.Result) {
            if (current.mode != ExerciseMode.LISTEN) {
                settingsStore.setExerciseReading(current.studyLanguageTag, current.hintPhase, shown)
            }
            _exercise.value = updated
            return
        }
        readingTap = shown
        usedAnswerHint = usedAnswerHint || updated.showsReadingBeforeAnswer
        _exercise.value = refreshBonusPreview(updated)
        _card.value = _card.value?.copy(showReading = shown)
    }

    /** Remembers whether to show the translation when the question allows it to be hidden. */
    fun setMeaningShown(shown: Boolean) {
        val current = _exercise.value ?: return
        if (!current.canToggleMeaning || current.meaningShown == shown) return
        if (current.step !is ExerciseStep.Result && startsWithoutHints(current)) {
            meaningTap = shown
        } else if (current.mode != ExerciseMode.LISTEN) {
            settingsStore.setExerciseMeaning(current.studyLanguageTag, current.hintPhase, shown)
        }
        val updated = current.copy(meaningShown = shown)
        usedAnswerHint = usedAnswerHint || updated.optionalMeaningShown
        _exercise.value = refreshBonusPreview(updated)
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
        if (!current.mode.usesTiles || index !in step.options.indices) return
        if (index !in step.picked && step.picked.size >= current.arrangeAnswer.size) return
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
        if (!step.canCheck(current.mode, current.arrangeAnswer.size)) return
        val correct = when (current.mode) {
            ExerciseMode.ARRANGE, ExerciseMode.ARRANGE_FROM_MEANING, ExerciseMode.ARRANGE_FROM_PINYIN ->
                ExerciseEngine.matches(step.picked.map { step.options[it] }, current.arrangeAnswer)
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
        // Only a listening question may be skipped (the audio may not be playable); it can be before or after the choices are shown.
        if (current.mode != ExerciseMode.LISTEN) return
        val step = when (val s = current.step) {
            is ExerciseStep.Choosing -> s
            is ExerciseStep.Recall -> ExerciseStep.Choosing(s.options, selected = null)
            is ExerciseStep.Result -> return
        }
        finish(current, step, selected = null, correct = false, rateAnswer = current.audioPlayed)
    }

    /**
     * The answer is final: credit the bonus, record the rating (right = remembered) and reveal the correct
     * answer right inside the choices so the learner sees immediately which option is right.
     */
    private fun finish(
        current: ExerciseUi,
        step: ExerciseStep.Choosing,
        selected: Int?,
        correct: Boolean,
        rateAnswer: Boolean = true
    ) {
        if (answered) return
        answered = true
        val thinkingMs = (SystemClock.elapsedRealtime() - choicesShownAtMs).coerceAtLeast(0L)
        val settings = eligibleBonusSettings(current.studyLanguageTag)
        val retry = isRetry
        val noBonus = when {
            !correct || settings == null -> null
            retry -> ExerciseBonusExclusion.RETRY
            usedAnswerHint -> ExerciseBonusExclusion.HINT
            else -> null
        }
        viewModelScope.launch {
            var result = ExerciseStep.Result(correct = correct)
            guarded {
                result = creditBonus(correct, current.studyLanguageTag, settings, noBonus, thinkingMs, current.offersHints)
            }
            if (!retry && rateAnswer) {
                retryMissed = !correct
                guarded {
                    applyRating(remembered = correct)
                    if (!correct) _card.value?.let { pendingReasks.add(reaskKey(it), it) }
                }
            } else if (!rateAnswer) {
                _card.value?.let { card ->
                    guarded { repository.dismissUnheard(card.phrase.id, card.language.tag) }
                }
            }
            _exercise.value = current.copy(
                step = result.copy(options = step.options, selected = selected, picked = step.picked, typed = step.typed)
            ).withSavedHints(settingsStore)
        }
    }

    /** Credits a right answer according to its study language's bonus settings. */
    private fun creditBonus(
        correct: Boolean,
        studyLanguageTag: String,
        settings: BonusSettings?,
        exclusion: ExerciseBonusExclusion?,
        thinkingMs: Long,
        offeredHints: Boolean
    ): ExerciseStep.Result {
        if (!correct || settings == null || exclusion != null) {
            return ExerciseStep.Result(correct, balanceMs = bonusBank.balanceMs(), bonusExclusion = exclusion)
        }
        val earnedMs = ExerciseEngine.choiceBonusMsForSeconds(
            correct, thinkingMs, ExerciseEngine.bonusSecondsFor(settings.bonusSeconds, offeredHints)
        )
        if (earnedMs <= 0L) return ExerciseStep.Result(correct, balanceMs = bonusBank.balanceMs())
        val added = bonusBank.credit(studyLanguageTag, earnedMs, settings.dailyCapMs, settings.allowOverCap)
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

        /** Language tag of a reading written in Latin letters (pinyin) when it is an option. */
        private const val READING_TAG = "en"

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
            seenCount = progress.seenCount,
            firstSeenAt = progress.firstSeenAt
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
