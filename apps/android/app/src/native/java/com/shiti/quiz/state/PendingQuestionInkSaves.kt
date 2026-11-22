package com.shiti.quiz.state

/** 页面销毁前后都保留未保存动作；结束会话必须先完成这些动作。仅在主线程使用。 */
internal object PendingQuestionInkSaves {
    private data class Entry(val bankId: String?, val questionId: String?, val flush: () -> Boolean, val discard: () -> Unit)
    private val pending = linkedMapOf<Any, Entry>()

    fun register(owner: Any, bankId: String?, questionId: String?, discard: () -> Unit, flush: () -> Boolean) {
        pending[owner] = Entry(bankId, questionId, flush, discard)
    }
    fun forget(owner: Any) { pending.remove(owner) }

    fun flushAll(): Boolean {
        var saved = true
        pending.values.toList().forEach { entry ->
            if (!runCatching(entry.flush).getOrDefault(false)) saved = false
        }
        return saved
    }

    /** 用户明确删除题目/题库时，只丢弃对应草稿；其他来源的保存失败仍可重试。 */
    fun discard(bankId: String, questionId: String? = null) {
        discardMatching { it.bankId == bankId && (questionId == null || it.questionId == questionId) }
    }

    fun discardAll() = discardMatching { true }

    private fun discardMatching(matches: (Entry) -> Boolean) {
        pending.entries.toList().filter { matches(it.value) }.forEach { (owner, entry) ->
            pending.remove(owner)
            entry.discard()
        }
    }

    fun clearForTesting() { pending.clear() }
}
