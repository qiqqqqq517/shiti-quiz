package com.shiti.quiz.application

import com.shiti.quiz.core.study.StudyRecord

/** 记录详情的只读契约：按 ID 取一条学习记录，不暴露数据库。 */
public class GetStudyRecord(private val source: (String) -> StudyRecord?) {
    public operator fun invoke(id: String): StudyRecord? = source(id)
}
