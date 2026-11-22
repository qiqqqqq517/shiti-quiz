package com.shiti.quiz.compose.state

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame

class WorkspaceLoadTest {
    @Test
    fun sameScopeRefreshKeepsRememberedChildAndItsEffectsAlive() = runBlocking {
        val runtime = RuntimeHarness(this)
        val initial = CompletableDeferred<String>()
        val refresh = CompletableDeferred<String>()
        var revision by mutableIntStateOf(0)
        var observed: WorkspaceLoad<String>? = null
        var remembered: Any? = null
        var disposed = 0
        try {
            runtime.composition.setContent {
                val requestedRevision = revision
                val state = rememberWorkspaceLoad("bank", requestedRevision) {
                    if (requestedRevision == 0) initial.await() else refresh.await()
                }
                SideEffect { observed = state }
                if (state.value != null) {
                    val identity = remember { Any() }
                    SideEffect { remembered = identity }
                    DisposableEffect(Unit) { onDispose { disposed += 1 } }
                }
            }
            runtime.until { observed?.loading == true }
            assertNull(observed?.value)
            initial.complete("before")
            runtime.until { observed?.value == "before" }
            val identity = remembered

            revision += 1
            runtime.until { observed?.loading == true }

            assertEquals("before", observed?.value)
            assertEquals(0, disposed, "刷新时不得释放 AI 建议或笔迹组件的记忆状态")
            assertSame(identity, remembered)
            refresh.complete("after")
            runtime.until { observed?.value == "after" }
            assertSame(identity, remembered)
            assertEquals(0, disposed)
        } finally { runtime.close() }
    }

    @Test
    fun changingScopeClearsCachedValuesAndRejectsAnUncooperativeOldRequest() = runBlocking {
        val runtime = RuntimeHarness(this)
        var scope by mutableStateOf("first")
        var revision by mutableIntStateOf(0)
        var late: Continuation<String>? = null
        val second = CompletableDeferred<String>()
        var observed: WorkspaceLoad<String>? = null
        try {
            runtime.composition.setContent {
                val requestedScope = scope
                val requestedRevision = revision
                val state = rememberWorkspaceLoad(requestedScope, requestedRevision) {
                    when {
                        requestedScope == "second" -> second.await()
                        requestedRevision == 0 -> "first-result"
                        else -> suspendCoroutine { late = it }
                    }
                }
                SideEffect { observed = state }
            }
            runtime.until { observed?.value == "first-result" }
            revision += 1
            runtime.until { late != null }
            scope = "second"
            runtime.until { observed?.loading == true && observed?.value == null }
            second.complete("second-result")
            runtime.until { observed?.value == "second-result" }

            late!!.resume("late-first-result")
            late = null
            runtime.drain()

            assertEquals("second-result", observed?.value)
            assertFalse(observed?.loading ?: true)
            assertNull(observed?.error)
        } finally {
            late?.resume("released")
            runtime.close()
        }
    }

    @Test
    fun failedRefreshRetainsTheLastSuccessAndANewRevisionCanRecover() = runBlocking {
        val runtime = RuntimeHarness(this)
        var revision by mutableIntStateOf(0)
        var observed: WorkspaceLoad<String>? = null
        val recovery = CompletableDeferred<String>()
        try {
            runtime.composition.setContent {
                val requestedRevision = revision
                val state = rememberWorkspaceLoad("bank", requestedRevision) {
                    when (requestedRevision) {
                        0 -> "saved"
                        1 -> throw IllegalStateException("read failed")
                        else -> recovery.await()
                    }
                }
                SideEffect { observed = state }
            }
            runtime.until { observed?.value == "saved" }
            revision += 1
            runtime.until { observed?.error != null }

            assertEquals("saved", observed?.value)
            assertEquals("read failed", observed?.error?.message)
            assertFalse(observed?.loading ?: true)
            revision += 1
            runtime.until { observed?.loading == true }
            assertEquals("saved", observed?.value)
            assertNull(observed?.error)
            recovery.complete("recovered")
            runtime.until { observed?.value == "recovered" }
            assertNull(observed?.error)
        } finally { runtime.close() }
    }

    private class RuntimeHarness(scope: CoroutineScope) {
        private val clock = BroadcastFrameClock()
        private val recomposer = Recomposer(scope.coroutineContext + clock)
        private val runner = scope.launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(object : AbstractApplier<Unit>(Unit) {
            override fun insertBottomUp(index: Int, instance: Unit) {}
            override fun insertTopDown(index: Int, instance: Unit) {}
            override fun move(from: Int, to: Int, count: Int) {}
            override fun remove(index: Int, count: Int) {}
            override fun onClear() {}
        }, recomposer)

        suspend fun drain() {
            repeat(5) {
                Snapshot.sendApplyNotifications()
                clock.sendFrame(System.nanoTime())
                yield()
            }
        }

        suspend fun until(condition: () -> Boolean) {
            withTimeout(5_000) { while (!condition()) drain() }
        }

        suspend fun close() {
            composition.dispose()
            recomposer.close()
            runner.join()
        }
    }
}
