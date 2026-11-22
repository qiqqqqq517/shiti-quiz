package com.shiti.quiz.compose.importer

/** 只在工作区所属线程使用；响应必须仍对应同一操作和同一代草稿。 */
internal class ImportOperationGuard {
    internal data class Request(val id: Long, val revision: Long)

    private var revision = 0L
    private var nextId = 0L
    private var active: Request? = null
    private var closed = false

    fun begin(): Request? {
        if (closed || active != null) return null
        return Request(++nextId, revision).also { active = it }
    }

    fun invalidate() { revision++ }

    fun applyIfCurrent(request: Request, apply: () -> Unit): Boolean {
        if (closed || request != active || request.revision != revision) return false
        apply()
        return true
    }

    fun finish(request: Request): Boolean {
        if (request != active) return false
        active = null
        return true
    }

    fun close() { closed = true; active = null; revision++ }
}
