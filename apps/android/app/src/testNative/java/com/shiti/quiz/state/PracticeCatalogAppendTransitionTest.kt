package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PracticeCatalogAppendTransitionTest {
    private val repository = QuizRepository
    private lateinit var context: PracticeProbeContext

    @Before fun setUp() {
        repository.resetForTesting()
        context = PracticeProbeContext(RuntimeEnvironment.getApplication())
        repository.init(context)
    }

    @After fun tearDown() {
        repository.resetForTesting()
        if (::context.isInitialized) context.dispose()
    }

    @Test fun appendingNonCurrentGroupSourcePreservesCapturedSessionAnswersAndSettlement() {
        val active = QuizBank("bank-a", "甲库", listOf(single("a-current")), "同组")
        val source = QuizBank("bank-b", "乙库", listOf(single("b-answered")), "同组")
        repository.banks.addAll(listOf(active, source))
        repository.activeBankId = active.id
        assertTrue(repository.setPracticeGroupScope(context, active.groupName))
        assertTrue(repository.flushPersistence())

        val capturedItems = listOf(
            PracticeQuestionSource(source.id, source.name, source.groupName, source.questions.single()),
            PracticeQuestionSource(active.id, active.name, active.groupName, active.questions.single())
        )
        assertTrue(
            repository.startPracticeSession(
                questionCount = capturedItems.size,
                allowedTypes = setOf(QuestionType.SINGLE),
                sourceLabel = "同组",
                randomize = false,
                sourceItems = capturedItems,
                sessionScopeType = QuizRepository.PRACTICE_SCOPE_GROUP,
                sessionScopeName = active.groupName
            )
        )

        val capturedQuestions = repository.practiceQuestions.toList()
        val answeredKey = repository.practiceSessionKeyAt(0)
        assertEquals(source.id, repository.currentPracticeSourceBank()?.id)
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        assertEquals(1, repository.practiceAnsweredCount())
        assertEquals(true, repository.practiceResultCorrectAt(0))
        val answeredResult = repository.studyRecords.single().questionResults.single()
        assertEquals("b-answered", answeredResult.question.id)
        assertEquals(source.id, answeredResult.sourceBankId)

        repository.nextQuestion()
        assertEquals(active.id, repository.currentPracticeSourceBank()?.id)
        val currentKey = repository.currentPracticeSessionKey()
        assertTrue(answeredKey != currentKey)

        val capturedAnsweredResult = repository.studyRecords.single().questionResults.single()
        val appended = single("b-appended")
        assertTrue(repository.appendQuestionsToBank(context, source.id, listOf(appended)))

        assertEquals("append must not replace the captured session snapshot", capturedQuestions, repository.practiceQuestions)
        assertEquals("append must not recycle the answered occurrence identity", answeredKey, repository.practiceSessionKeyAt(0))
        assertEquals("append must not replace the current occurrence identity", currentKey, repository.currentPracticeSessionKey())
        assertEquals("the current question remains from the active bank", active.id, repository.currentPracticeSourceBank()?.id)
        assertEquals(1, repository.practiceAnsweredCount())
        assertEquals(true, repository.practiceResultCorrectAt(0))
        assertEquals(capturedAnsweredResult, repository.studyRecords.single().questionResults.single())
        assertEquals("b-appended", repository.banks.first { it.id == source.id }.questions.last().id)

        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        assertTrue(repository.endPracticeSession())

        val settled = repository.studyRecords.single()
        assertEquals(2, settled.total)
        assertEquals(listOf("b-answered", "a-current"), settled.questionResults.map { it.question.id })
        assertEquals(listOf("A", "A"), settled.questionResults.map { it.userAnswer.single() })
        assertEquals(listOf(source.id, active.id), settled.questionResults.map { it.sourceBankId })

        repository.resetForTesting()
        repository.init(context)
        val durable = repository.studyRecords.single()
        assertEquals(settled.id, durable.id)
        assertEquals(settled.questionResults, durable.questionResults)
        assertEquals(listOf("b-answered", "a-current"), durable.questionResults.map { it.question.id })
        assertEquals(listOf(source.id, active.id), durable.questionResults.map { it.sourceBankId })
    }

    private fun single(id: String) = Question(
        id = id,
        type = QuestionType.SINGLE,
        question = "Question $id",
        options = listOf(Option("A", "alpha"), Option("B", "beta")),
        answer = listOf("A")
    )
}
