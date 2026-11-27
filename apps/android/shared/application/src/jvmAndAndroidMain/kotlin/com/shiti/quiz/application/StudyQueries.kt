package com.shiti.quiz.application

import com.shiti.quiz.core.study.StudyRecord

/** Read-only port for retrieving a single study record by its stable ID. */
public fun interface StudyQueries {
    public fun recordById(id: String): StudyRecord?
}

/** Existing callable application wrapper retained for current hosts and record-detail consumers. */
public class GetStudyRecord(private val source: (String) -> StudyRecord?) {
    public operator fun invoke(id: String): StudyRecord? = source(id)
}
