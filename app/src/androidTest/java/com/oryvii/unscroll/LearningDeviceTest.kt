package com.oryvii.unscroll

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.learning.BonusBankStore
import com.oryvii.unscroll.data.learning.BonusSettings
import com.oryvii.unscroll.data.learning.BonusSettingsStore
import com.oryvii.unscroll.data.learning.ExerciseEngine
import com.oryvii.unscroll.data.learning.LearningSettings
import com.oryvii.unscroll.data.learning.LearningSettingsStore
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.PhraseRepository
import com.oryvii.unscroll.ui.block.BlockActivity
import com.oryvii.unscroll.ui.block.BlockViewModel
import com.oryvii.unscroll.ui.block.ExerciseBonusExclusion
import com.oryvii.unscroll.ui.block.ExerciseStep
import com.oryvii.unscroll.ui.learning.PhraseSpeaker
import com.oryvii.unscroll.ui.learning.SpeakResult
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/**
 * Runs the learning code on the phone itself. It uses an in-memory database, so the learner's own progress is never
 * touched; the only exception is [theBlockScreenOpens], which opens the real screen once.
 */
@RunWith(AndroidJUnit4::class)
class LearningDeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theCatalogLoadsFastAndHasEveryLesson() = runBlocking {
        val cold = System.nanoTime()
        val catalog = PhraseCatalog.loadBuiltIn(context)
        val coldMs = (System.nanoTime() - cold) / 1_000_000
        val warm = System.nanoTime()
        PhraseCatalog.loadBuiltIn(context)
        val warmMs = (System.nanoTime() - warm) / 1_000_000
        Log.i("LearningDevice", "catalog ${catalog.phrases.size} phrases: cold $coldMs ms, warm $warmMs ms")
        assertTrue(catalog.phrases.size > 1000)
        assertEquals(setOf(1, 2, 3, 4, 5), catalog.categories.mapNotNull { it.lesson }.toSet())
        assertTrue("cold load $coldMs ms", coldMs < 3000)
        assertTrue("warm load $warmMs ms", warmMs < 50)
    }

    @Test
    fun pickingIsFastAndInOrderOnThePhone() = runBlocking {
        val catalog = PhraseCatalog.loadBuiltIn(context)
        val chinese = catalog.languages.first { it.readingSystem == "pinyin" }
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            var now = System.currentTimeMillis()
            val settings = LearningSettings(true, setOf(chinese.tag)).withSettings(chinese.tag) { it.copy(dailyNew = 30) }
            val repository = PhraseRepository(database.phraseProgressDao(), { catalog }, { settings }, Random(5), { now })
            val lessonOf = catalog.categories.associate { it.id to (it.lesson ?: Int.MAX_VALUE) }
            val times = ArrayList<Long>()
            val seen = HashSet<String>()
            val newSentenceLessons = ArrayList<Int>()
            repeat(300) {
                val started = System.nanoTime()
                val phrase = checkNotNull(repository.next()).phrase
                times += System.nanoTime() - started
                if (seen.add(phrase.id) && phrase.isSentence) newSentenceLessons += lessonOf.getValue(phrase.category.id)
                repository.rate(phrase.id, chinese.tag, true)
                PhraseRepository.forgetRecent()
                now += 60 * 60 * 1000L
            }
            times.sort()
            val median = times[times.size / 2] / 1_000_000.0
            val p99 = times[times.size * 99 / 100] / 1_000_000.0
            Log.i("LearningDevice", "pick on device: median %.2f ms, p99 %.2f ms over %d picks".format(median, p99, times.size))
            assertEquals(newSentenceLessons.sorted(), newSentenceLessons)
            assertTrue("median $median ms", median < 30.0)
            assertTrue("p99 $p99 ms", p99 < 150.0)
        } finally {
            database.close()
            PhraseRepository.forgetRecent()
        }
    }

    @Test
    fun bundledPlaybackSignalsStartOnlyAfterTheClipIsPrepared() = runBlocking {
        val catalog = PhraseCatalog.loadBuiltIn(context)
        val language = catalog.languages.first { it.readingSystem == "pinyin" }
        val phrase = checkNotNull(catalog.phrase("person_001"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val speaker = PhraseSpeaker(context)
        val started = CountDownLatch(1)
        PhraseSpeaker.preloadRecordings(context)
        try {
            instrumentation.runOnMainSync {
                val result = speaker.toggle(phrase.text(language), language, onPlaybackStarted = { started.countDown() })
                assertEquals(SpeakResult.SPOKEN, result)
                assertEquals(1L, started.count)
            }
            assertTrue("Playback did not start", started.await(5, TimeUnit.SECONDS))
        } finally {
            instrumentation.runOnMainSync { speaker.shutdown() }
        }
    }

    @Test
    fun onlyUnassistedCorrectAnswersOutsideRetriesCreditTheBank() = runBlocking {
        val app = context.applicationContext as Application
        val suffix = UUID.randomUUID()
        val isolated = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("$name-$suffix", mode)
        }
        val settingsStore = LearningSettingsStore(isolated)
        val bank = BonusBankStore(isolated)
        val catalog = PhraseCatalog.loadBuiltIn(context).sentencesOnly()
        val language = catalog.languages.first { it.readingSystem == "pinyin" }
        val bonus = BonusSettings(enabled = true)
        settingsStore.write(LearningSettings(true, setOf(language.tag), showReading = true)
            .withSettings(language.tag) { it.copy(dailyNew = 10) })
        BonusSettingsStore(isolated).write(language.tag, bonus, listOf(language.tag))
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val repository = PhraseRepository(database.phraseProgressDao(), { catalog }, { settingsStore.read(it.languages) }, Random(5))
        PhraseRepository.forgetRecent()
        val model = withContext(Dispatchers.Main) {
            BlockViewModel(app, SavedStateHandle(), repository, isolated).apply {
                setBlockContext(LimitConfigConstants.REASON_DAILY_LIMIT_REACHED)
            }
        }
        suspend fun presentQuestion() {
            withTimeout(10_000) { model.exercise.filterNotNull().first { it.step !is ExerciseStep.Result } }
            withContext(Dispatchers.Main) { model.revealChoices() }
        }
        suspend fun nextQuestion() {
            withContext(Dispatchers.Main) { model.nextQuestion() }
            presentQuestion()
        }
        suspend fun answer(correct: Boolean): ExerciseStep.Result {
            withContext(Dispatchers.Main) {
                val ui = checkNotNull(model.exercise.value)
                val choosing = ui.step as ExerciseStep.Choosing
                val option = choosing.options.indexOfFirst { (it == ui.target) == correct }
                check(option >= 0)
                model.selectOption(option)
                model.checkExercise()
                model.checkExercise()
            }
            return withTimeout(10_000) {
                model.exercise.filterNotNull().first { it.step is ExerciseStep.Result }.step as ExerciseStep.Result
            }
        }

        try {
            presentQuestion()
            assertFalse(checkNotNull(model.exercise.value).readingVisible)
            assertFalse(checkNotNull(model.exercise.value).translationVisible)
            assertTrue(model.exercise.value?.bonusMaxSeconds != null)
            val first = answer(correct = true)
            assertTrue(first.bonusMs > 0L)
            assertEquals(first.bonusMs, bank.read().earnedTodayMs)

            nextQuestion()
            withContext(Dispatchers.Main) {
                assertTrue(checkNotNull(model.exercise.value).canToggleReading)
                model.setReadingShown(true)
                assertTrue(checkNotNull(model.exercise.value).readingVisible)
                model.setReadingShown(false)
                assertNull(model.exercise.value?.bonusMaxSeconds)
            }
            val pinyin = answer(correct = true)
            assertTrue(pinyin.correct)
            assertEquals(0L, pinyin.bonusMs)
            assertEquals(ExerciseBonusExclusion.HINT, pinyin.bonusExclusion)

            nextQuestion()
            withContext(Dispatchers.Main) {
                assertTrue(checkNotNull(model.exercise.value).canToggleMeaning)
                model.setMeaningShown(true)
                assertTrue(checkNotNull(model.exercise.value).translationVisible)
                model.setMeaningShown(false)
                assertNull(model.exercise.value?.bonusMaxSeconds)
            }
            val meaning = answer(correct = true)
            assertTrue(meaning.correct)
            assertEquals(0L, meaning.bonusMs)
            assertEquals(ExerciseBonusExclusion.HINT, meaning.bonusExclusion)

            nextQuestion()
            val missed = checkNotNull(model.exercise.value).fullSentence
            assertEquals(0L, answer(correct = false).bonusMs)

            nextQuestion()
            assertEquals(missed, model.exercise.value?.fullSentence)
            assertNull(model.exercise.value?.bonusMaxSeconds)
            val retry = answer(correct = true)
            assertTrue(retry.correct)
            assertEquals(0L, retry.bonusMs)
            assertEquals(ExerciseBonusExclusion.RETRY, retry.bonusExclusion)
            assertEquals(first.bonusMs, bank.balanceMs())

            var awarded = first.bonusMs
            repeat(ExerciseEngine.REASK_AFTER_QUESTIONS) {
                nextQuestion()
                val later = answer(correct = true)
                assertTrue(later.bonusMs > 0L)
                awarded += later.bonusMs
                assertEquals(awarded, bank.balanceMs())
            }
            nextQuestion()
            assertEquals(missed, model.exercise.value?.fullSentence)
            val spacedRetry = answer(correct = true)
            assertEquals(ExerciseBonusExclusion.RETRY, spacedRetry.bonusExclusion)
            assertEquals(0L, spacedRetry.bonusMs)
            assertEquals(awarded, bank.balanceMs())
        } finally {
            withContext(Dispatchers.Main) { model.viewModelScope.cancel() }
            database.close()
            PhraseRepository.forgetRecent()
            context.deleteSharedPreferences("learning-$suffix")
            context.deleteSharedPreferences("bonus_bank-$suffix")
        }
    }

    @Test
    fun theBlockScreenOpens() {
        val intent = Intent(context, BlockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(LimitConfigConstants.EXTRA_BLOCK_REASON, LimitConfigConstants.REASON_DAILY_LIMIT_REACHED)
            .putExtra(LimitConfigConstants.EXTRA_PACKAGE_NAME, "com.android.chrome")
            .putExtra(LimitConfigConstants.EXTRA_APP_NAME, "Chrome")
        context.startActivity(intent)
        // Long enough to take screenshots with adb; the block screen closes itself after 30 s anyway.
        Thread.sleep(12_000)
    }
}
