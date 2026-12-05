package com.oryvii.unscroll.ui.components

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppIconCacheTest {
    private val first = AppIconKey("app.first", 128, 0)
    private val second = AppIconKey("app.second", 128, 0)
    private var clock = 1_000L

    private fun cache(maxBytes: Int = 8) = AppIconCache<String>(
        maxBytes = maxBytes,
        sizeOf = String::length,
        elapsedMillis = { clock },
        dispatcher = Dispatchers.Default
    )

    @Test
    fun twentyConcurrentRequestsDecodeTheSameIconOnce() = runBlocking {
        val cache = cache()
        val decoding = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val firstLoad = async {
            cache.load(first) {
                decoding.complete(Unit)
                finish.await()
                "icon"
            }
        }
        decoding.await()
        val followers = List(19) {
            async(start = CoroutineStart.UNDISPATCHED) {
                cache.load(first) { error("Duplicate icon lookup") }
            }
        }
        finish.complete(Unit)
        assertEquals(List(20) { "icon" }, (followers + firstLoad).awaitAll())
        assertEquals("icon", cache.get(first))
    }

    @Test
    fun backgroundTrimKeepsRecentlyUsedIconsAndMemoryPressureClearsThem() = runBlocking {
        val cache = cache()
        cache.load(first) { "one!" }
        cache.load(second) { "two!" }
        cache.get(first)

        cache.trimToSize(4)
        assertNull(cache.get(second))
        repeat(20) {
            assertEquals("one!", cache.load(first) { error("Reopened app re-queried a retained icon") })
            cache.trimToSize(4)
        }

        cache.trimToSize(0)
        assertNull(cache.get(first))
        assertEquals("new!", cache.load(first) { "new!" })
    }

    @Test
    fun missingIconsDoNotRetryBeforeExpiryAndInstallationInvalidatesAMiss() = runBlocking {
        val cache = cache()
        assertNull(cache.load(first) { null })
        repeat(20) {
            assertNull(cache.load(first) { error("Missing icon was queried again") })
        }
        clock += 60_000L
        assertNull(cache.load(first) { null })
        cache.invalidate(first.packageName)
        assertEquals("here", cache.load(first) { "here" })
    }

    @Test
    fun packageReplacementRejectsAnInFlightIconAndInvalidatesOnlyItsVariants() = runBlocking {
        val cache = cache(maxBytes = 16)
        val alternateSize = first.copy(pixels = 56)
        cache.load(second) { "stay" }
        cache.load(alternateSize) { "small" }
        val decoding = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val oldLoad = async {
            cache.load(first) {
                decoding.complete(Unit)
                finish.await()
                "old"
            }
        }
        decoding.await()
        cache.invalidate(first.packageName)
        assertNull(cache.get(alternateSize))
        assertEquals("stay", cache.get(second))
        assertEquals("new", cache.load(first) { "new" })
        finish.complete(Unit)
        assertNull(oldLoad.await())
        assertEquals("new", cache.get(first))
    }

    @Test
    fun hidingTheUiWhileDecodingStillEnforcesTheBackgroundBudget() = runBlocking {
        val cache = cache()
        cache.load(first) { "keep" }
        val decoding = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val load = async {
            cache.load(second) {
                decoding.complete(Unit)
                finish.await()
                "done"
            }
        }
        decoding.await()
        cache.trimToSize(4)
        finish.complete(Unit)
        assertEquals("done", load.await())
        assertNull(cache.get(first))
        assertEquals("done", cache.get(second))
    }

    @Test
    fun cancellingAVisibleCallerLeavesTheOtherCallerAbleToLoad() = runBlocking {
        val cache = cache()
        val decoding = CompletableDeferred<Unit>()
        val cancelledLoad = async {
            cache.load(first) {
                decoding.complete(Unit)
                CompletableDeferred<Unit>().await()
                error("The old caller should be cancelled")
            }
        }
        decoding.await()
        val remaining = async(start = CoroutineStart.UNDISPATCHED) { cache.load(first) { "icon" } }
        cancelledLoad.cancelAndJoin()
        assertEquals("icon", remaining.await())
        assertEquals("icon", cache.get(first))
    }
}
