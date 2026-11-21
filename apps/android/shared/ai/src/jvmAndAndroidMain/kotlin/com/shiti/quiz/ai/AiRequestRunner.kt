package com.shiti.quiz.ai

import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call

/** 让保留的同步客户端在协程取消时立即取消实际网络调用。 */
internal object AiRequestRunner {
    private val currentCancellation = ThreadLocal<AiCallCancellation?>()

    fun cancellation(): AiCallCancellation? = currentCancellation.get()

    suspend fun <T> run(block: () -> T): T = suspendCancellableCoroutine { continuation ->
        val cancellation = AiCallCancellation()
        continuation.invokeOnCancellation { cancellation.cancel() }
        Dispatchers.IO.dispatch(EmptyCoroutineContext, Runnable {
            if (!continuation.isActive) return@Runnable
            val previous = currentCancellation.get()
            currentCancellation.set(cancellation)
            try {
                cancellation.checkActive()
                val value = block()
                cancellation.checkActive()
                if (continuation.isActive) continuation.resumeWith(Result.success(value))
            } catch (error: Throwable) {
                if (continuation.isActive) continuation.resumeWith(Result.failure(error))
            } finally {
                currentCancellation.set(previous)
            }
        })
    }
}

internal class AiCallCancellation {
    private val lock = Any()
    private val calls = mutableSetOf<Call>()
    @Volatile private var cancelled = false

    fun checkActive() {
        if (cancelled) throw CancellationException("AI 请求已取消。")
    }

    fun register(call: Call) {
        synchronized(lock) {
            if (cancelled) {
                call.cancel()
                throw CancellationException("AI 请求已取消。")
            }
            calls += call
        }
    }

    fun unregister(call: Call) { synchronized(lock) { calls -= call } }

    fun cancel() {
        val active = synchronized(lock) {
            cancelled = true
            calls.toList()
        }
        active.forEach { it.cancel() }
    }
}
