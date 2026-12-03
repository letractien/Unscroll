package com.oryvii.unscroll.data.learning

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Calendar
import kotlin.random.Random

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
     * Picks the next sentence and records it as seen; null when the feature is switched off.
     * Reopening the block screen within [REUSE_WINDOW_MS] (the learner retries the blocked app) keeps the
     * same sentence: no extra database work and none of the daily target is spent. The kept sentence is
     * dropped as soon as its language is switched off or the feature is disabled.
     */
    suspend fun next(): ShownPhrase? = coroutineScope {
        val data = catalog()
        val config = withContext(Dispatchers.IO) { settings(data) }
        if (!config.enabled) return@coroutineScope null
        val enabled = data.languages.filter { it.tag in config.languages }
        if (enabled.isEmpty()) return@coroutineScope null
        val now = clock()

        val recent = lastShown?.takeIf { shown ->
            enabled.any { it.tag == shown.shown.language.tag } && now - shown.shownAt in 0 until REUSE_WINDOW_MS
        }
        if (recent != null) {
            val phrase = data.phrase(recent.shown.phrase.id)
            val language = enabled.first { it.tag == recent.shown.language.tag }
            val progress = dao.get(recent.shown.phrase.id, recent.shown.language.tag)
            if (phrase != null && progress != null) {
                return@coroutineScope ShownPhrase(phrase, language, progress, emptyList()).also {
                    lastShown = Recent(it, recent.shownAt)
                }
            }
        }

        val loads = enabled.associateWith { language -> async { dao.getAll(language.tag) } }
        // Rows of sentences that were removed from the content must not count towards the quotas.
        val rowsByLanguage = loads.mapValues { (_, load) -> load.await().filter { data.phrase(it.phraseId) != null } }

        val (language, rows, phrase) = withContext(Dispatchers.Default) {
            val dayStart = startOfDay(now)
            val chosenLanguage = TrackChooser.choose(
                enabled,
                rowsByLanguage.entries.associate { (lang, langRows) -> lang.tag to (langRows.maxOfOrNull { it.lastSeenAt } ?: 0L) },
                random
            )
            val chosenRows = rowsByLanguage.getValue(chosenLanguage).associateBy { it.phraseId }
            // Each language studies its own track (its levels), one group a week; the card shows that language only.
            val own = config.of(chosenLanguage.tag)
            val course = data.studyTrack(chosenLanguage, own.source)
            val activeLesson = CourseLesson.active(course, chosenRows.keys)?.number
            val unlocked = if (activeLesson == null) course else course.filter {
                (it.category.lesson ?: Int.MAX_VALUE) <= activeLesson
            }
            val (sentences, vocabulary) = unlocked.partition { it.isSentence }
            val words = WordPractice.cards(vocabulary, chosenLanguage, chosenRows)
            val wordTurn = words.isNotEmpty() && (sentences.isEmpty() || WordPractice.wordTurn(words, sentences, chosenRows))
            val track = if (wordTurn) words else sentences
            val group = FocusPlan.groupOfTheWeek(
                FocusPlan.groupsOf(data.categories.filter { it.kind == CategoryKind.SENTENCE }, track), now
            )
            val picked = PhraseSelector(data.poolWeights, random).pick(
                track, chosenRows, now, dayStart, chosenLanguage.levels, group?.id,
                inOrder = wordTurn,
                complexityOf = if (chosenLanguage.simplestFirst) { p -> ExerciseEngine.units(p.text(chosenLanguage)).size } else null,
                levelOf = { it.level(chosenLanguage) },
                dailyNew = if (wordTurn) Int.MAX_VALUE else own.dailyNew,
                lessonOrder = if (own.source == LearningSource.SAMPLES) chosenLanguage.startWith else emptyList(),
                grammarOf = { it.grammar(chosenLanguage) },
                activeLesson = activeLesson
            )
            Triple(chosenLanguage, chosenRows, picked)
        }
        val updated = rows[phrase.id]?.let { ReviewSchedule.seenAgain(it, now) }
            ?: ReviewSchedule.firstSeen(phrase.id, language.tag, now)
        dao.upsert(updated)
        val shown = ShownPhrase(phrase, language, updated, emptyList())
        lastShown = Recent(shown, now)
        shown
    }

    suspend fun progress(phraseId: String, language: String): PhraseProgress? = dao.get(phraseId, language)

    suspend fun rate(phraseId: String, language: String, remembered: Boolean): PhraseProgress? {
        val current = dao.get(phraseId, language) ?: return null
        // Rated: the next block picks another sentence.
        lastShown = null
        return ReviewSchedule.rate(current, remembered, clock()).also { dao.upsert(it) }
    }

    suspend fun setFavorite(phraseId: String, language: String, favorite: Boolean): PhraseProgress? {
        val current = dao.get(phraseId, language) ?: return null
        return current.copy(favorite = favorite).also { updated ->
            dao.upsert(updated)
            lastShown?.let { recent ->
                if (recent.shown.phrase.id == phraseId && recent.shown.language.tag == language) {
                    lastShown = recent.copy(shown = recent.shown.copy(progress = updated))
                }
            }
        }
    }

    fun now(): Long = clock()

    private fun startOfDay(now: Long): Long = Calendar.getInstance().run {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        timeInMillis
    }

    private data class Recent(val shown: ShownPhrase, val shownAt: Long)

    companion object {
        const val REUSE_WINDOW_MS = 60_000L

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
