package com.shiti.quiz.compose.study

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StudyPendingInkNavigationTest {
    @Test fun unfinishedPracticeAlwaysBlocksNavigation() {
        assertTrue(studySessionActiveForNavigation(exam = false, finished = false, pendingInkSave = false))
    }

    @Test fun autoSubmittedExamWithDirtyInkStillBlocksNavigationUntilFlushed() {
        assertTrue(studySessionActiveForNavigation(exam = true, finished = true, pendingInkSave = true))
        assertFalse(studySessionActiveForNavigation(exam = true, finished = true, pendingInkSave = false))
    }

    @Test fun cleanFinishedPracticeNoLongerBlocksNavigation() {
        assertFalse(studySessionActiveForNavigation(exam = false, finished = true, pendingInkSave = false))
    }
}