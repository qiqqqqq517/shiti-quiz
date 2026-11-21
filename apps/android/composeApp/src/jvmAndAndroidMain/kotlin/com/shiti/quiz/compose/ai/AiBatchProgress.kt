package com.shiti.quiz.compose.ai

/** 取消会使请求代次失效，重试只覆盖尚未成功的题目。 */
internal data class AiBatchProgress(
    val runId: Long = 0,
    val running: Boolean = false,
    val targetIds: List<String> = emptyList(),
    val activeIds: List<String> = emptyList(),
    val successfulIds: Set<String> = emptySet(),
    val failedIds: Set<String> = emptySet()
) {
    fun start(ids: List<String>): AiBatchProgress = AiBatchProgress(
        runId = runId + 1,
        running = ids.isNotEmpty(),
        targetIds = ids.distinct(),
        activeIds = ids.distinct()
    )

    fun record(token: Long, succeeded: Set<String> = emptySet(), failed: Set<String> = emptySet()): AiBatchProgress {
        if (!running || token != runId) return this
        val accepted = succeeded.intersect(activeIds.toSet())
        return copy(
            successfulIds = successfulIds + accepted,
            failedIds = (failedIds + failed.intersect(activeIds.toSet())) - accepted
        )
    }

    fun finish(token: Long): AiBatchProgress = if (token == runId) copy(running = false) else this

    fun cancel(): AiBatchProgress = copy(
        runId = runId + 1,
        running = false,
        failedIds = failedIds + (activeIds.toSet() - successfulIds)
    )

    fun retryFailed(): AiBatchProgress = if (failedIds.isEmpty()) this else copy(
        runId = runId + 1,
        running = true,
        activeIds = targetIds.filter { it in failedIds },
        failedIds = emptySet()
    )
}
