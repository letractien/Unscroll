package com.oryvii.unscroll.util

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * `viewModelScope.launch` whose uncaught exception is logged instead of reaching the thread's default
 * handler. The monitor service lives in the same process, so an exception thrown by a database or
 * usage-stats call in a screen (a full disk, a locked database, a vendor bug) would otherwise also stop
 * limit enforcement.
 */
fun ViewModel.launchGuarded(block: suspend CoroutineScope.() -> Unit): Job {
    val tag = this::class.java.simpleName
    return viewModelScope.launch(
        CoroutineExceptionHandler { _, error -> Log.e(tag, "Background work failed; the screen carries on", error) },
        block = block
    )
}
