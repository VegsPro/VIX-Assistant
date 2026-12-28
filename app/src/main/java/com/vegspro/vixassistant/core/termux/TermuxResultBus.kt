package com.vegspro.vixassistant.core.termux

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class TermuxExecutionResult(val success: Boolean, val stdout: String, val stderr: String, val error: String?)

object TermuxResultBus {
    private val pending = ConcurrentHashMap<Int, CompletableFuture<TermuxExecutionResult>>()

    fun register(id: Int): CompletableFuture<TermuxExecutionResult> =
        CompletableFuture<TermuxExecutionResult>().also { pending[id] = it }

    fun complete(id: Int, result: TermuxExecutionResult) {
        pending.remove(id)?.complete(result)
    }

    fun await(id: Int, future: CompletableFuture<TermuxExecutionResult>): TermuxExecutionResult =
        try { future.get(90, TimeUnit.SECONDS) }
        finally { pending.remove(id) }
}
