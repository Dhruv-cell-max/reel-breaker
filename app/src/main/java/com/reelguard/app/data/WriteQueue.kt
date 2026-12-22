package com.reelguard.app.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Persists changes strictly in the order they happened, off the main thread. Writes carry absolute
 * values, so after a transient failure the next successful write restores the correct state.
 */
class WriteQueue(scope: CoroutineScope, dispatcher: CoroutineDispatcher) {
    private val operations = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val _failing = MutableStateFlow(false)

    /** True while the most recent write failed (for example, the storage is full). */
    val failing: StateFlow<Boolean> = _failing

    init {
        scope.launch(dispatcher) {
            for (operation in operations) {
                try {
                    operation()
                    _failing.value = false
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("ReelGuard", "Could not save", e)
                    _failing.value = true
                }
            }
        }
    }

    fun enqueue(operation: suspend () -> Unit) {
        operations.trySend(operation)
    }

    /** Suspends until everything enqueued so far has been written. */
    suspend fun flush() {
        val done = CompletableDeferred<Unit>()
        enqueue { done.complete(Unit) }
        done.await()
    }
}
