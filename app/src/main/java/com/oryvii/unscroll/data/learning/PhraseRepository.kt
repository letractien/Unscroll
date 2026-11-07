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

/** Picks the language for the next sentence: the one with the fewest views today. */
internal object TrackChooser {
    fun choose(languages: List<StudyLanguage>, exposuresToday: Map<String, Int>, random: Random): StudyLanguage {
        require(languages.isNotEmpty())
        val fewest = languages.minOf { exposuresToday[it.tag] ?: 0 }
        val tied = languages.filter { (exposuresToday[it.tag] ?: 0) == fewest }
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
            enabled.any { it.tag == shown.language } && now - shown.shownAt in 0 until REUSE_WINDOW_MS
        }
        if (recent != null) {
            val phrase = data.phrase(recent.phraseId)
            val language = enabled.first { it.tag == recent.language }
            val progress = dao.get(recent.phraseId, recent.language)
            if (phrase != null && progress != null) {
                return@coroutineScope ShownPhrase(phrase, language, progress, enabled - language)
            }
        }

        val loads = enabled.associateWith { language -> async { dao.getAll(language.tag) } }
        // Rows of sentences that were removed from the content must not count towards the quotas.
        val rowsByLanguage = loads.mapValues { (_, load) -> load.await().filter { data.phrase(it.phraseId) != null } }

        val dayStart = startOfDay(now)
        val language = TrackChooser.choose(
            enabled,
            rowsByLanguage.entries.associate { (language, rows) -> language.tag to rows.count { it.lastSeenAt >= dayStart } },
            random
        )
        val rows = rowsByLanguage.getValue(language).associateBy { it.phraseId }
        val phrase = withContext(Dispatchers.Default) {
            PhraseSelector(data.poolWeights, random).pick(data.phrases, rows, now, dayStart)
        }
        val updated = rows[phrase.id]?.let { ReviewSchedule.seenAgain(it, now) }
            ?: ReviewSchedule.firstSeen(phrase.id, language.tag, now)
        dao.upsert(updated)
        lastShown = Recent(phrase.id, language.tag, now)
        ShownPhrase(phrase, language, updated, enabled - language)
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
        return current.copy(favorite = favorite).also { dao.upsert(it) }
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

    private data class Recent(val phraseId: String, val language: String, val shownAt: Long)

    companion object {
        const val REUSE_WINDOW_MS = 60_000L

        // Each block is a new BlockActivity, so the sentence just shown is remembered per process.
        @Volatile
        private var lastShown: Recent? = null

        internal fun forgetRecent() {
            lastShown = null
        }
    }
}
