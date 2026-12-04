package com.oryvii.unscroll.data.learning

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.random.Random

internal fun startOfStudyDay(now: Long): Long = Calendar.getInstance().run {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    timeInMillis
}

/**
 * A sentence that is being shown. [references] are the other languages the learner has turned on,
 * shown under the sentence; it is empty when only one language is on.
 */
data class ShownPhrase(
    val phrase: Phrase,
    val language: StudyLanguage,
    val progress: PhraseProgress,
    val references: List<StudyLanguage>
)

/**
 * Picks the language for the next sentence: the one that was shown longest ago, so two languages take turns, one
 * sentence each (English, then Chinese, then English...); a language never shown yet goes first.
 */
internal object TrackChooser {
    fun choose(languages: List<StudyLanguage>, lastSeenAt: Map<String, Long>, random: Random): StudyLanguage {
        require(languages.isNotEmpty())
        val oldest = languages.minOf { lastSeenAt[it.tag] ?: 0L }
        val tied = languages.filter { (lastSeenAt[it.tag] ?: 0L) == oldest }
        return tied[random.nextInt(tied.size)]
    }
}

class PhraseRepository(
    private val dao: PhraseProgressDao,
    private val catalog: suspend () -> Catalog,
    private val settings: (Catalog) -> LearningSettings,
    private val random: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis
) {
    /**
     * Picks the next card and records it as seen. Returns null when learning is off or no track has eligible cards.
     * Reopening the block screen within [REUSE_WINDOW_MS] (the learner retries the blocked app) keeps the
     * same card if it is still in the selected study track. Reopening spends none of the daily allowance.
     */
    suspend fun next(): ShownPhrase? = progressMutex.withLock { selectNext() }

    private suspend fun selectNext(): ShownPhrase? = coroutineScope {
        val data = catalog()
        val config = withContext(Dispatchers.IO) { settings(data) }
        if (!config.enabled) return@coroutineScope null
        val enabled = data.languages.filter { it.tag in config.languages }
        if (enabled.isEmpty()) return@coroutineScope null
        val now = clock()
        val dayStart = startOfStudyDay(now)

        val recent = lastShown?.takeIf { shown ->
            enabled.any { it.tag == shown.shown.language.tag } && shown.shownAt >= dayStart &&
                now - shown.shownAt in 0 until REUSE_WINDOW_MS
        }
        if (recent != null) {
            val phrase = data.phrase(recent.shown.phrase.id)
            val language = enabled.first { it.tag == recent.shown.language.tag }
            if (phrase != null && phrase in data.studyTrack(language, config.of(language.tag).source)) {
                val progress = dao.get(phrase.id, language.tag)
                if (progress != null) {
                    return@coroutineScope ShownPhrase(phrase, language, progress, emptyList()).also {
                        lastShown = Recent(it, recent.shownAt)
                    }
                }
            }
        }

        val loads = enabled.associateWith { language -> async { dao.getAll(language.tag) } }
        val (language, rows, phrase) = withContext(Dispatchers.Default) {
            val rowsByLanguage = loads.mapValues { (language, load) ->
                load.await().filter { data.phrase(it.phraseId)?.supports(language) == true }
            }
            val available = enabled.associateWith { language ->
                val progress = rowsByLanguage.getValue(language).associateBy { it.phraseId }
                val own = config.of(language.tag)
                val course = data.studyTrack(language, own.source)
                val activeLesson = CourseLesson.active(course, progress.keys)?.number
                val introducedToday = progress.values.mapNotNull { row ->
                    data.phrase(row.phraseId)?.takeIf { it.introducedSince(row, dayStart) }
                }
                val (sentences, vocabulary) = course.partition { it.isSentence }
                val words = WordPractice.cards(vocabulary, language, progress)
                // With word cards, new words and new sentences have an allowance each, and a sentence opens with its words.
                val wordsFirst = SentenceUnlock.usesWordsFirst(course)
                val lexicon = SentenceUnlock.lexicon(if (wordsFirst) vocabulary else emptyList(), language)
                val canIntroduceWord = introducedToday.count { !wordsFirst || !it.isSentence } < own.dailyNew
                val canIntroduceSentence = introducedToday.count { !wordsFirst || it.isSentence } < own.dailyNew
                fun canShow(card: Phrase): Boolean {
                    val row = progress[card.id]
                    if (wordsFirst && card.isSentence && row == null) {
                        return canIntroduceSentence &&
                            SentenceUnlock.isUnlocked(card, language, lexicon, progress.keys, activeLesson)
                    }
                    if (activeLesson != null && card.category.lesson != activeLesson) {
                        return row != null && row.nextReviewAt <= now
                    }
                    // An unseen typing card practices a word already introduced by its recognition card.
                    return row != null || canIntroduceWord || !card.introducesStudyItem
                }

                val shownSentences = sentences.filter(::canShow)
                val eligibleSentences = if (!wordsFirst) shownSentences else {
                    // A new sentence that uses a word learned today comes before the others.
                    val (seen, unseen) = shownSentences.partition { it.id in progress }
                    seen + SentenceUnlock.preferAnchored(unseen, language, lexicon, progress, dayStart)
                }
                val eligibleWords = words.filter(::canShow)
                val (sentenceCards, wordCards) = if (eligibleSentences.isEmpty() && eligibleWords.isEmpty() && activeLesson != null) {
                    // If the next lesson cannot introduce items today, keep earlier cards available for practice.
                    fun earlierPractice(card: Phrase) =
                        (card.category.lesson ?: Int.MAX_VALUE) < activeLesson && card.id in progress
                    sentences.filter(::earlierPractice) to words.filter(::earlierPractice)
                } else eligibleSentences to eligibleWords
                // A review can leave the eligible set as soon as it is rated. Keep its turn in the history.
                val wordTurn = wordCards.isNotEmpty() &&
                    (sentenceCards.isEmpty() || WordPractice.wordTurn(words, sentences, progress))
                StudyTrack(
                    progress,
                    if (wordTurn) wordCards else sentenceCards,
                    if (wordTurn) words else sentences,
                    // Unlocked sentences are not tied to the lesson in progress: their words decide.
                    if (wordsFirst && !wordTurn) null else activeLesson,
                    wordTurn
                )
            }.filterValues { it.cards.isNotEmpty() }
            if (available.isEmpty()) return@withContext null

            val chosenLanguage = TrackChooser.choose(
                available.keys.toList(),
                rowsByLanguage.entries.associate { (lang, langRows) -> lang.tag to (langRows.maxOfOrNull { it.lastSeenAt } ?: 0L) },
                random
            )
            val track = available.getValue(chosenLanguage)
            val own = config.of(chosenLanguage.tag)
            val group = FocusPlan.groupOfTheWeek(
                FocusPlan.groupsOf(data.categories.filter { it.kind == CategoryKind.SENTENCE }, track.cards), now
            )
            val picked = PhraseSelector(data.poolWeights, random).pick(
                track.cards, track.progress, now, dayStart, chosenLanguage.levels, group?.id,
                inOrder = track.inOrder,
                complexityOf = if (chosenLanguage.simplestFirst) { p -> ExerciseEngine.units(p.text(chosenLanguage)).size } else null,
                levelOf = { it.level(chosenLanguage) },
                dailyNew = own.dailyNew,
                lessonOrder = if (own.source == LearningSource.SAMPLES) chosenLanguage.startWith else emptyList(),
                grammarOf = { it.grammar(chosenLanguage) },
                activeLesson = track.activeLesson,
                trackHistory = track.history
            )
            Triple(chosenLanguage, track.progress, picked)
        } ?: return@coroutineScope null
        val updated = rows[phrase.id]?.let { ReviewSchedule.seenAgain(it, now) }
            ?: ReviewSchedule.firstSeen(phrase.id, language.tag, now)
        dao.upsert(updated)
        val shown = ShownPhrase(phrase, language, updated, emptyList())
        lastShown = Recent(shown, now)
        shown
    }

    suspend fun progress(phraseId: String, language: String): PhraseProgress? = dao.get(phraseId, language)

    /** A listening card left before playback keeps its schedule, but should not be reused as the same open card. */
    suspend fun dismissUnheard(phraseId: String, language: String) = progressMutex.withLock {
        val recent = lastShown?.shown
        if (recent?.phrase?.id == phraseId && recent.language.tag == language) lastShown = null
    }

    suspend fun rate(phraseId: String, language: String, remembered: Boolean): PhraseProgress? = progressMutex.withLock {
        val current = dao.get(phraseId, language) ?: return@withLock null
        // Rated: the next block picks another sentence.
        lastShown = null
        ReviewSchedule.rate(current, remembered, clock()).also { dao.upsert(it) }
    }

    suspend fun setFavorite(phraseId: String, language: String, favorite: Boolean): PhraseProgress? = progressMutex.withLock {
        val current = dao.get(phraseId, language) ?: return@withLock null
        current.copy(favorite = favorite).also { updated ->
            dao.upsert(updated)
            lastShown?.let { recent ->
                if (recent.shown.phrase.id == phraseId && recent.shown.language.tag == language) {
                    lastShown = recent.copy(shown = recent.shown.copy(progress = updated))
                }
            }
        }
    }

    fun now(): Long = clock()

    private data class StudyTrack(
        val progress: Map<String, PhraseProgress>,
        val cards: List<Phrase>,
        val history: List<Phrase>,
        val activeLesson: Int?,
        val inOrder: Boolean
    )

    private data class Recent(val shown: ShownPhrase, val shownAt: Long)

    companion object {
        const val REUSE_WINDOW_MS = 60_000L
        private val progressMutex = Mutex()

        // Each block is a new BlockActivity, so the sentence just shown is remembered per process.
        @Volatile
        private var lastShown: Recent? = null

        fun peekRecent(now: Long = System.currentTimeMillis()): ShownPhrase? =
            lastShown?.takeIf { now - it.shownAt in 0 until REUSE_WINDOW_MS }?.shown

        internal fun forgetRecent() {
            lastShown = null
        }
    }
}
