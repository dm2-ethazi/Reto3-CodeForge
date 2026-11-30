package com.codeforge.codeforge.data

import kotlinx.coroutines.CancellationException

/**
 * Convert recoverable platform/network failures at UI boundaries without swallowing cancellation or
 * VM errors.
 */
inline fun <T> clientResult(action: () -> T): Result<T> =
    runCatching(action).onFailure { error ->
        if (error !is Exception || error is CancellationException) throw error
    }
