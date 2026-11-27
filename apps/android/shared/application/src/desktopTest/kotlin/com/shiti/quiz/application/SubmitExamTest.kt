package com.shiti.quiz.application

import com.shiti.quiz.core.study.StudyRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SubmitExamTest {
    @Test
    fun settlingStoresTheRecordOnceAndReportsItAsSettled() {
        val repository = InMemoryStudyRepository()
        val record = StudyRecord(id = "exam-1", source = "考试", total = 3)

        val result = SubmitExam(repository)(record, draftKey = "exam_draft")

        assertIs<SubmitExam.Result.Settled>(result)
        assertEquals(listOf(record), repository.settled)
        assertEquals(listOf<String?>("exam_draft"), repository.receivedDraftKeys)
    }

    @Test
    fun submittingTheSameRecordTwiceReportsAlreadySettledWithoutRewriting() {
        val repository = InMemoryStudyRepository()
        val useCase = SubmitExam(repository)
        val record = StudyRecord(id = "exam-2", total = 1)

        useCase(record, draftKey = null)
        val second = useCase(record.copy(title = "改名"), draftKey = null)

        assertIs<SubmitExam.Result.AlreadySettled>(second)
        assertEquals("学习记录", repository.settled.single().title)
        assertEquals(1, repository.settled.size)
    }

    @Test
    fun aFailedWriteReportsStorageFailureAndKeepsNothing() {
        val repository = InMemoryStudyRepository(failWrites = true)

        val result = SubmitExam(repository)(StudyRecord(id = "exam-3"), draftKey = null)

        assertIs<SubmitExam.Result.StorageFailure>(result)
        assertTrue(repository.settled.isEmpty())
    }
}
