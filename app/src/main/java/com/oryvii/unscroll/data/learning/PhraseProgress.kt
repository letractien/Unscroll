package com.oryvii.unscroll.data.learning

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Progress of one sentence in one language. A row exists only once the learner has seen the sentence
 * at least once. [language] is the BCP 47 tag of the study language (see [StudyLanguage.tag]).
 * [reviewStage] is a position in [ReviewSchedule.INTERVAL_DAYS]; from [ReviewSchedule.MASTERED_STAGE]
 * on, the sentence counts as learned.
 */
@Entity(tableName = "phrase_progress", primaryKeys = ["phraseId", "language"])
data class PhraseProgress(
    val phraseId: String,
    val language: String,
    val firstSeenAt: Long,
    val lastSeenAt: Long,
    val seenCount: Int,
    val reviewStage: Int,
    val nextReviewAt: Long,
    val favorite: Boolean = false
)

data class PhraseIdAndLanguage(val phraseId: String, val language: String)

@Dao
interface PhraseProgressDao {
    @Query("SELECT * FROM phrase_progress WHERE language = :language")
    suspend fun getAll(language: String): List<PhraseProgress>

    @Query("SELECT * FROM phrase_progress WHERE phraseId = :phraseId AND language = :language")
    suspend fun get(phraseId: String, language: String): PhraseProgress?

    @Query("SELECT * FROM phrase_progress WHERE favorite = 1 ORDER BY lastSeenAt DESC")
    fun observeFavorites(): Flow<List<PhraseProgress>>

    @Query("SELECT * FROM phrase_progress WHERE lastSeenAt >= :sinceMs ORDER BY lastSeenAt DESC")
    fun observeSeenSince(sinceMs: Long): Flow<List<PhraseProgress>>

    @Query("SELECT phraseId, language FROM phrase_progress")
    fun observeSeenKeys(): Flow<List<PhraseIdAndLanguage>>

    @Upsert
    suspend fun upsert(progress: PhraseProgress)
}
