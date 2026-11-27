package com.shiti.quiz.application.ports

import com.shiti.quiz.core.study.StudyRecord

/** 应用层对学习存储的全部需求；实现方保证 settleExam 内部的原子性。 */
public interface StudyRepositoryPort {
    /** 同一事务内：写记录、更新错题、清除匹配的考试草稿。已存在同 ID 记录时返回 false 且不改动其他数据。 */
    public fun settleExam(record: StudyRecord, draftKey: String?): Boolean

    public fun hasRecord(id: String): Boolean
}
