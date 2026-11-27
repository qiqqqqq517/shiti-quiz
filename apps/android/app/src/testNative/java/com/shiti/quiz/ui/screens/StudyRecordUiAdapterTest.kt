package com.shiti.quiz.ui.screens

import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.core.study.StudyAnswerResult as CoreStudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord as CoreStudyRecord
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.state.StudyQuestionResult
import com.shiti.quiz.state.StudyRecord
import com.shiti.quiz.state.toAndroidStudyRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyRecordUiAdapterTest {
    @Test
    fun mapsEveryNullableScoreOriginAndSubjectiveAnswerFieldWithoutLosingDetail() {
        val question = Question(
            id = "detail-q", type = QuestionType.SHORT, question = "说明理由",
            options = listOf(Option("A", "选项甲")), answer = listOf("参考答案"), analysis = "逐步说明",
        )
        val source = CoreStudyRecord(
            id = "detail-record", bankId = "bank-1", bankName = "题库甲", source = "考试", title = "期末模拟",
            total = 1, correct = 0, timestamp = 2_000, durationSeconds = 45, autoSubmitted = true,
            startedAt = 1_955, earnedScore = 0.0, totalScore = 10.0,
            questionResults = listOf(CoreStudyAnswerResult(
                question = question, userAnswer = listOf("分点一", "分点二"), userBlankAnswers = listOf("第一空", "第二空"),
                correct = false, answerText = "参考答案", earnedScore = null, maxScore = null,
                autoScored = false, sourceBankId = "origin-bank", sourceBankName = "原题库",
            )),
            scopeType = "GROUP", scopeName = "春季分组",
        )

        val actual = source.toAndroidStudyRecord()

        assertEquals(
            StudyRecord(
                id = "detail-record", bankId = "bank-1", bankName = "题库甲", source = "考试", title = "期末模拟",
                total = 1, correct = 0, timestamp = 2_000, durationSeconds = 45, autoSubmitted = true,
                startedAt = 1_955, earnedScore = 0.0, totalScore = 10.0,
                questionResults = listOf(StudyQuestionResult(
                    question = question, userAnswer = listOf("分点一", "分点二"),
                    userBlankAnswers = listOf("第一空", "第二空"), correct = false, answerText = "参考答案",
                    earnedScore = null, maxScore = null, autoScored = false,
                    sourceBankId = "origin-bank", sourceBankName = "原题库",
                )),
                scopeType = "GROUP", scopeName = "春季分组",
            ),
            actual,
        )
    }

    @Test
    fun recordDetailReadSurfacesStorageFailureAndCanBeRetried() {
        val expected = CoreStudyRecord(id = "retryable", title = "重试成功")
        var attempts = 0
        val reader = GetStudyRecord {
            attempts++
            if (attempts == 1) error("存储暂不可用")
            expected
        }

        val first = readRecordDetail("retryable", reader)
        val second = readRecordDetail("retryable", reader)

        assertTrue(first.isFailure)
        assertEquals("存储暂不可用", first.exceptionOrNull()?.message)
        assertEquals("重试成功", second.getOrNull()?.title)
        assertEquals(2, attempts)
    }

    @Test
    fun blankAndMissingRecordIdsRemainDistinctFromStorageFailure() {
        var calls = 0
        val reader = GetStudyRecord { calls++; null }

        assertNull(readRecordDetail("  ", reader).getOrThrow())
        assertNull(readRecordDetail("deleted-record", reader).getOrThrow())
        assertEquals(1, calls)
    }
}
