package com.oryvii.unscroll.ui.components

import androidx.collection.LruCache
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class AppIconKey(val packageName: String, val pixels: Int, val nightMode: Int)

/** The same icon request can be pending in several screens. Only one caller decodes it. */
internal class AppIconCache<T : Any>(
    private val maxBytes: Int,
    private val sizeOf: (T) -> Int,
    private val elapsedMillis: () -> Long,
    private val dispatcher: CoroutineDispatcher
) {
    private class Request<T> {
        val gate = Mutex()
        var callers = 0
        var result: Result<T?>? = null
    }

    private val lock = Any()
    private val icons = object : LruCache<AppIconKey, T>(maxBytes) {
        override fun sizeOf(key: AppIconKey, value: T): Int = this@AppIconCache.sizeOf(value)
    }
    private val misses = LruCache<AppIconKey, Long>(64)
    private val pending = mutableMapOf<AppIconKey, Request<T>>()
    private var byteLimit = maxBytes

    fun get(key: AppIconKey): T? = synchronized(lock) { icons[key] }

    suspend fun load(key: AppIconKey, decode: suspend () -> T?): T? {
        val request = synchronized(lock) {
            byteLimit = maxBytes
            icons[key]?.let { return it }
            val retryAt = misses[key]
            if (retryAt != null) {
                if (elapsedMillis() < retryAt) return null
                misses.remove(key)
            }
            pending.getOrPut(key) { Request() }.also { it.callers++ }
        }

        try {
            return request.gate.withLock {
                if (synchronized(lock) { pending[key] !== request }) return@withLock null
                request.result?.let { return@withLock it.getOrThrow() }
                withContext(dispatcher) {
                    if (synchronized(lock) { pending[key] !== request }) return@withContext null
                    val icon = decode()
                    synchronized(lock) {
                        // A package replacement can arrive while PackageManager is reading the old icon.
                        if (pending[key] !== request) return@withContext null
                        if (icon == null) {
                            misses.put(key, elapsedMillis() + MISSING_ICON_RETRY_MS)
                        } else {
                            icons.put(key, icon)
                            icons.trimToSize(byteLimit)
                        }
                        request.result = Result.success(icon)
                    }
                    icon
                }
            }
        } finally {
            synchronized(lock) {
                if (--request.callers == 0 && pending[key] === request) pending.remove(key)
            }
        }
    }

    fun trimToSize(bytes: Int) = synchronized(lock) {
        byteLimit = bytes.coerceIn(0, maxBytes)
        icons.trimToSize(byteLimit)
        if (byteLimit == 0) misses.evictAll()
    }

    fun invalidate(packageName: String) = synchronized(lock) {
        icons.snapshot().keys.filter { it.packageName == packageName }.forEach(icons::remove)
        misses.snapshot().keys.filter { it.packageName == packageName }.forEach(misses::remove)
        pending.keys.removeAll { it.packageName == packageName }
    }

    private companion object {
        const val MISSING_ICON_RETRY_MS = 60_000L
    }
}
