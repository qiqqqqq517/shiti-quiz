package com.shiti.quiz.compose.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class WorkspaceLoad<T>(val value: T?, val loading: Boolean, val error: Exception?)

@Composable
internal fun <T> rememberWorkspaceLoad(scope: Any, revision: Any, load: suspend () -> T): WorkspaceLoad<T> {
    val currentLoad by rememberUpdatedState(load)
    var lastSuccess by remember(scope) { mutableStateOf<T?>(null, referentialEqualityPolicy()) }
    val result by key(scope, revision) {
        produceState<Result<T>?>(null) {
            value = try {
                val loaded = currentLoad()
                currentCoroutineContext().ensureActive()
                lastSuccess = loaded
                Result.success(loaded)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
    }
    return WorkspaceLoad(result?.getOrNull() ?: lastSuccess, result == null, result?.exceptionOrNull() as? Exception)
}
