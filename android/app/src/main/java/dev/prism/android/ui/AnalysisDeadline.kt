package dev.prism.android.ui

import kotlinx.coroutines.withTimeoutOrNull

internal object AnalysisDeadline {
    suspend fun <T> run(timeoutMs: Long, onTimeout: () -> T, block: suspend () -> T): T =
        withTimeoutOrNull(timeoutMs) { block() } ?: onTimeout()
}
