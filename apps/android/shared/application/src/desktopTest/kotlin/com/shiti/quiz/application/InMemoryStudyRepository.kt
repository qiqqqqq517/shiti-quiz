package com.shiti.quiz.application

import com.shiti.quiz.application.ports.StudyRepositoryPort
import com.shiti.quiz.core.study.StudyRecord

/** 用例测试用的内存实现：记录已写 ID、收到的草稿键与可注入的失败。 */
internal class InMemoryStudyRepository(
    private val failWrites: Boolean = false
) : StudyRepositoryPort {
    val settled = mutableListOf<StudyRecord>()
    val receivedDraftKeys = mutableListOf<String?>()

    override fun settleExam(record: StudyRecord, draftKey: String?): Boolean {
        receivedDraftKeys += draftKey
        if (failWrites) return false
        if (settled.any { it.id == record.id }) return false
        settled += record
        return true
    }

    override fun hasRecord(id: String): Boolean = settled.any { it.id == id }
}
