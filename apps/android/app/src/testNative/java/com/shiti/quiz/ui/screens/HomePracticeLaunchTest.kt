package com.shiti.quiz.ui.screens

import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.state.HomeStudyEntry
import com.shiti.quiz.state.QuizBank
import com.shiti.quiz.state.QuizRepository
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
class HomePracticeLaunchTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun setUp() {
        repository.resetForTesting()
        repository.init(context)
    }
    @After fun tearDown() = repository.resetForTesting()

    @Test fun unfinishedExamTakesPriorityAndOpeningPracticeDoesNotReplaceIt() {
        seed()
        assertTrue(repository.startExam(2, 10))
        repository.toggleExamAnswer("A", multiple = false)
        val original = repository.currentExamQuestion()!!.id
        assertEquals(HomeStudyEntry.RETURN_EXAM, repository.homeStudyEntry())
        assertEquals(original, repository.currentExamQuestion()!!.id)
        assertEquals(1, repository.examAnsweredCount())
    }

    @Test fun activePracticeIsContinuedWithoutStartingAnotherSession() {
        seed()
        assertTrue(repository.startSequentialPracticeSession(3, setOf(QuestionType.SINGLE)))
        repository.nextQuestion()
        val original = repository.currentPracticeSessionKey()
        assertEquals(HomeStudyEntry.CONTINUE_PRACTICE, repository.homeStudyEntry())
        assertTrue(repository.resumeHomePractice())
        assertEquals(original, repository.currentPracticeSessionKey())
        assertEquals("q2", repository.currentPracticeQuestion()!!.id)
    }

    @Test fun savedFilteredProgressOpensTheNextQuestionInOneAction() {
        seed()
        repository.practiceSequentialProgress["FILTER:SINGLE:BANK:b"] = 1
        repository.practiceSequentialProgress["BANK:other"] = 2
        assertEquals(HomeStudyEntry.CONTINUE_SAVED, repository.homeStudyEntry())
        assertTrue(repository.resumeHomePractice())
        assertEquals("q2", repository.currentPracticeQuestion()!!.id)
        assertTrue(repository.practiceQuestions.all { it.type == QuestionType.SINGLE })
        assertEquals("题库", repository.practiceSourceLabel)
    }

    @Test fun reciteProgressIsRestoredWithoutConsumingOrdinaryPracticePosition() {
        seed()
        repository.setPracticeReciteModeEnabled(context, true)
        assertTrue(repository.startSequentialPracticeSession(3, setOf(QuestionType.SINGLE)))
        repository.nextQuestion()
        assertTrue(repository.endPracticeSessionSavingSequentialProgress())
        repository.practiceSequentialProgress["BANK:b"] = 2
        assertEquals(HomeStudyEntry.CONTINUE_SAVED, repository.homeStudyEntry())
        assertTrue(repository.resumeHomePractice())
        assertEquals("q2", repository.currentPracticeQuestion()!!.id)
        assertTrue(repository.practiceReciteModeEnabled)
        assertEquals(2, repository.practiceSequentialProgress["BANK:b"])
    }

    @Test fun emptyLibraryAndFilteredEmptyScopeHaveDifferentPrimaryActions() {
        assertEquals(HomeStudyEntry.IMPORT, repository.homeStudyEntry())
        seed()
        assertEquals(HomeStudyEntry.DIRECT_START, repository.homeStudyEntry())
        repository.setRememberPracticeSettingsEnabled(context, true)
        repository.rememberPracticeSettings(context, "all", 10, "ordered", setOf(QuestionType.SHORT))
        assertEquals(HomeStudyEntry.ADJUST_SCOPE, repository.homeStudyEntry())
    }

    private fun seed() {
        val questions = (1..3).map { Question(id = "q$it", type = QuestionType.SINGLE, question = "题$it", answer = listOf("A")) }
        repository.banks.add(QuizBank("b", "题库", questions))
        repository.activeBankId = "b"
    }
}
