package com.oryvii.unscroll

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.oryvii.unscroll.data.AppDatabase
import com.oryvii.unscroll.data.learning.LearningSettings
import com.oryvii.unscroll.data.learning.PhraseCatalog
import com.oryvii.unscroll.data.learning.PhraseRepository
import com.oryvii.unscroll.ui.block.BlockActivity
import com.oryvii.unscroll.ui.learning.PhraseSpeaker
import com.oryvii.unscroll.ui.learning.SpeakResult
import com.oryvii.unscroll.ui.limitconfig.LimitConfigConstants
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
