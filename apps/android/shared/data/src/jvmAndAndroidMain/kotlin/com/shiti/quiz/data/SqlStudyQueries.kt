package com.shiti.quiz.data

import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.application.StudyQueries
import com.shiti.quiz.core.study.StudyRecord

/** SQL adapter for the application read port; the original callable property remains available. */
public class SqlStudyQueries(private val database: QuizDatabase) : StudyQueries {
    override fun recordById(id: String): StudyRecord? = StudyStore(database).recordById(id)

    public val getStudyRecord: GetStudyRecord = GetStudyRecord(::recordById)
}
