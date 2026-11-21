package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AndroidBankStudyLaunchTest {
    private val context get() = RuntimeEnvironment.getApplication()
    @Before fun seed() {
        QuizRepository.resetForTesting()
        listOf("one", "two").forEach { id ->
            QuizRepository.banks += QuizBank(id, id, listOf(Question(id = "q-$id", type = QuestionType.SINGLE,
                question = id, options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"))), "同组")
        }
        QuizRepository.activeBankId = "one"
        QuizRepository.setPracticeGroupScope(context, "同组")
    }
    @After fun clear() = QuizRepository.resetForTesting()

    @Test fun detailsPracticeLaunchSettlesThePreviousSessionAndSelectsTheRequestedBank() {
        assertTrue(QuizRepository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        QuizRepository.toggleAnswer("A", false)
        QuizRepository.submitPracticeQuestion()
        assertTrue(QuizRepository.prepareBankStudy(context, "two"))
        assertEquals(1, QuizRepository.studyRecords.sumOf { it.total })
        assertTrue(QuizRepository.practiceQuestions.isEmpty())
        assertEquals(listOf("q-two"), QuizRepository.activePracticePoolQuestions().map { it.id })
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        assertEquals("two", QuizRepository.currentPracticeSourceBank()?.id)
    }

    @Test fun detailsExamLaunchSavesThePreviousExamBeforeSelectingTheRequestedBank() {
        assertTrue(QuizRepository.startExam(1, 1))
        QuizRepository.toggleExamAnswer("A", false)
        assertTrue(QuizRepository.prepareBankStudy(context, "two"))
        assertEquals(1, QuizRepository.studyRecords.count { it.source == "考试" })
        assertTrue(QuizRepository.examQuestions.isEmpty())
        assertTrue(QuizRepository.startExam(1, 1))
        assertEquals("q-two", QuizRepository.currentExamQuestion()?.id)
    }

    @Test fun missingTargetLeavesTheCurrentPracticeIntact() {
        assertTrue(QuizRepository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        val original = QuizRepository.currentPracticeQuestion()
        assertFalse(QuizRepository.prepareBankStudy(context, "missing"))
        assertEquals(original, QuizRepository.currentPracticeQuestion())
    }
}
