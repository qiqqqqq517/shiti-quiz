package com.shiti.quiz.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeSubmissionIntentTest {
    @Test
    fun viewingExplanationNeverSchedulesAutoNext() {
        assertFalse(
            shouldScheduleInstantPracticeAutoNext(
                intent = PracticeSubmissionIntent.VIEW_EXPLANATION,
                correct = true,
                batchPractice = false,
                reciteMode = false,
                autoNextEnabled = true,
                hasNextQuestion = true
            )
        )
    }

    @Test
    fun normalCorrectSubmissionHonorsAutoNextPreference() {
        assertTrue(
            shouldScheduleInstantPracticeAutoNext(
                intent = PracticeSubmissionIntent.SUBMIT,
                correct = true,
                batchPractice = false,
                reciteMode = false,
                autoNextEnabled = true,
                hasNextQuestion = true
            )
        )
    }
}
