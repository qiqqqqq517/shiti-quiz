package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.webdav.WebDavCancellation

/** 一个工作流一个取消信号；新任务不会让旧任务的取消失效。 */
class CloudBackupTask internal constructor() {
    internal val cancellation = WebDavCancellation()
    private var committing = false
    private var completed = false

    val isCommitting: Boolean @Synchronized get() = committing && !completed

    @Synchronized fun cancel(): Boolean {
        if (committing || completed) return false
        cancellation.cancel()
        return true
    }

    fun checkCancelled() = cancellation.throwIfCancelled()

    @Synchronized internal fun beginCommit(onCommitting: () -> Unit) {
        checkCancelled()
        check(!completed) { "云端任务已结束。" }
        committing = true
        onCommitting()
    }

    @Synchronized internal fun complete() { completed = true }
}
