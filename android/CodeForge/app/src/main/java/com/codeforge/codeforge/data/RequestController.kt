package com.codeforge.codeforge.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Retains the last successful data, serializes refreshes and discards cancelled results. */
class RequestController<T>(private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(ScreenState<T>())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var generation = 0L

    fun load(request: suspend () -> T) {
        if (state.value.loading) return
        val current = ++generation
        mutable.value = state.value.copy(loading = true, error = null)
        job =
            scope.launch {
                try {
                    clientResult {
                            val data = request()
                            currentCoroutineContext().ensureActive()
                            if (current == generation) mutable.value = ScreenState(data = data)
                        }
                        .getOrElse { error ->
                            if (current == generation)
                                mutable.value = state.value.copy(loading = false, error = error)
                        }
                } catch (cancelled: CancellationException) {
                    if (current == generation) mutable.value = state.value.copy(loading = false)
                    throw cancelled
                }
            }
    }

    fun cancel() {
        generation++
        job?.cancel()
        mutable.value = state.value.copy(loading = false)
    }
}
