package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class PracticeDestructiveTransitionTest {
    private val repository = QuizRepository
    private lateinit var context: PracticeProbeContext
    private lateinit var bank: QuizBank
    private var fault: DeferredCommitFailureFixture? = null
    private var originalKey: String? = null

    @Before fun before() {
        repository.resetForTesting()
        context = PracticeProbeContext(RuntimeEnvironment.getApplication())
        repository.init(context)
        bank = QuizBank("transition", "Original", listOf(single("q1"), single("q2")))
        repository.banks.add(bank)
        repository.activeBankId = bank.id
        assertTrue(repository.setPracticeBankScope(context, bank.id))
        assertTrue(repository.flushPersistence())
    }

    @After fun after() {
        fault?.storage?.afterWriteForTesting = null
        repository.resetForTesting()
        if (::context.isInitialized) context.dispose()
    }

    @Test fun failedSettlementPreventsImportFromDiscardingTheActiveSession() {
        beginFailingAnsweredSession()
        repository.importBank(context, "Imported", listOf(single("new")))
        assertOriginalSessionAndCatalog()
    }

    @Test fun failedSettlementPreventsAppendingToTheActiveBank() {
        beginFailingAnsweredSession()
        assertFalse(repository.appendQuestionsToBank(context, bank.id, listOf(single("new"))))
        assertOriginalSessionAndCatalog()
    }

    @Test fun failedSettlementPreventsDeletingTheBankAndSession() {
        beginFailingAnsweredSession()
        repository.deleteBank(context, bank.id)
        assertOriginalSessionAndCatalog()
    }

    @Test fun failedSettlementPreventsEditingTheActiveQuestion() {
        beginFailingAnsweredSession()
        assertFalse(repository.updateQuestion(context, bank.id, bank.questions.first().copy(question = "Changed")))
        assertOriginalSessionAndCatalog()
    }

    @Test fun failedSettlementPreventsReplacingTheActiveBankQuestions() {
        beginFailingAnsweredSession()
        assertFalse(repository.replaceBankQuestions(context, bank.id, listOf(single("new"))))
        assertOriginalSessionAndCatalog()
    }

    @Test fun failedSettlementPreventsReplacingANonActiveBankUsedByGroupPractice() {
        val otherQuestion = single("other-q")
        val other = QuizBank("other", "Other", listOf(otherQuestion), bank.groupName)
        repository.banks.add(0, other)
        assertTrue(repository.setPracticeGroupScope(context, bank.groupName))
        assertTrue(repository.flushPersistence())
        assertTrue(repository.startPracticeSession(3, setOf(QuestionType.SINGLE), randomize = false))
        assertEquals(other.id, repository.currentPracticeSourceBank()?.id)
        repository.nextQuestion()
        assertEquals(bank.id, repository.currentPracticeSourceBank()?.id)

        val originalQuestions = repository.practiceQuestions.toList()
        val key = repository.currentPracticeSessionKey()
        fault = installDeferredCommitFailure(context)
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        assertTrue(requireNotNull(fault).failedCommits > 0)

        assertFalse(repository.replaceBankQuestions(context, other.id, listOf(single("replacement"))))

        assertEquals(listOf(other, bank), repository.banks.toList())
        assertEquals(bank.id, repository.activeBankId)
        assertEquals(originalQuestions, repository.practiceQuestions)
        assertEquals(key, repository.currentPracticeSessionKey())
        assertEquals(1, repository.practiceAnsweredCount())
        assertEquals(1, repository.studyRecords.single().total)
    }

    @Test fun successfulReplacementResetsGroupPracticeUsingNonActiveBank() {
        val otherQuestion = single("other-q")
        val other = QuizBank("other", "Other", listOf(otherQuestion), bank.groupName)
        val replacement = single("replacement")
        repository.banks.add(0, other)
        assertTrue(repository.setPracticeGroupScope(context, bank.groupName))
        assertTrue(repository.flushPersistence())
        assertTrue(repository.startPracticeSession(3, setOf(QuestionType.SINGLE), randomize = false))
        assertEquals(other.id, repository.currentPracticeSourceBank()?.id)
        repository.nextQuestion()
        assertEquals(bank.id, repository.currentPracticeSourceBank()?.id)
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())

        assertTrue(repository.replaceBankQuestions(context, other.id, listOf(replacement)))

        assertEquals(listOf(other.copy(questions = listOf(replacement)), bank), repository.banks.toList())
        assertTrue(repository.practiceQuestions.isEmpty())
        assertEquals(null, repository.currentPracticeSessionKey())
        assertEquals(1, repository.studyRecords.single().total)
        assertEquals(bank.questions.first().id, repository.studyRecords.single().questionResults.single().question.id)
    }

    @Test fun failedSettlementPreventsAiContentUpdateFromPartiallyChangingTheQuestion() {
        beginFailingAnsweredSession()
        val expected = bank.questions.first()
        assertFalse(repository.updateQuestionIfUnchanged(context, bank.id, expected, expected.copy(question = "Changed")))
        assertOriginalSessionAndCatalog()
    }

    @Test fun failedSettlementReturnsBackupFailureWithoutMergingOrClearingTheSession() {
        val backup = repository.exportFullBackupJson().toByteArray(Charsets.UTF_8)
        val prepared = repository.prepareBackupImport(context, "backup.json", backup, restoreSettings = false)
        assertTrue(prepared is QuizBackupManager.PreparedBackupImport.Content)
        beginFailingAnsweredSession()

        val message = repository.applyPreparedBackupImport(context, prepared)

        assertTrue(message, message.startsWith("导入失败"))
        assertOriginalSessionAndCatalog()
    }

    @Test fun missingWrongQuestionCannotCloseAnOtherwiseValidActiveSession() {
        assertTrue(repository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        val key = repository.currentPracticeSessionKey()

        repository.openWrongQuestion(WrongQuestionEntry(bank.id, bank.name, single("missing")))

        assertEquals(bank.questions, repository.practiceQuestions)
        assertEquals(key, repository.currentPracticeSessionKey())
        assertEquals(1, repository.practiceAnsweredCount())
    }

    @Test fun validWrongQuestionCannotReplaceAnUnsavedActiveSession() {
        beginFailingAnsweredSession()
        repository.openWrongQuestion(WrongQuestionEntry(bank.id, bank.name, bank.questions.last()))
        assertOriginalSessionAndCatalog()
    }

    @Test fun failedSettlementPreventsCrossBankAiContentUpdate() {
        val question = single("other-q")
        val other = QuizBank("other", "Other", listOf(question), bank.groupName)
        repository.banks.add(other)
        assertTrue(repository.setPracticeGroupScope(context, bank.groupName))
        assertTrue(repository.flushPersistence())
        assertTrue(repository.startPracticeSession(3, setOf(QuestionType.SINGLE), randomize = false))
        repository.nextQuestion()
        repository.nextQuestion()
        val originalQuestions = repository.practiceQuestions
        val key = repository.currentPracticeSessionKey()
        fault = installDeferredCommitFailure(context)
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        assertTrue(requireNotNull(fault).failedCommits > 0)

        assertFalse(repository.updateQuestionIfUnchanged(context, other.id, question, question.copy(question = "Changed")))

        assertEquals(listOf(bank, other), repository.banks.toList())
        assertEquals(bank.id, repository.activeBankId)
        assertEquals(originalQuestions, repository.practiceQuestions)
        assertEquals(key, repository.currentPracticeSessionKey())
        assertEquals(1, repository.practiceAnsweredCount())
    }

    @Test fun failedCompletionRollsBackTheInMemorySequentialCursorBeforeRetry() {
        assertTrue(repository.startSequentialPracticeSession(2, setOf(QuestionType.SINGLE), QuizRepository.SEQUENTIAL_START_FIRST))
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        assertTrue(repository.flushPersistence())
        assertEquals(1, repository.sequentialPracticeProgressValue("BANK:${bank.id}"))
        fault = installDeferredCommitFailure(context, setOf(KEY_PRACTICE_SEQUENTIAL_PROGRESS))

        assertFalse(repository.completePracticeSession())

        assertEquals(1, repository.sequentialPracticeProgressValue("BANK:${bank.id}"))
        assertEquals(bank.questions, repository.practiceQuestions)
        assertEquals(1, repository.practiceAnsweredCount())
        assertTrue(requireNotNull(fault).failedCommits > 0)
    }

    private fun beginFailingAnsweredSession() {
        assertTrue(repository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        originalKey = repository.currentPracticeSessionKey()
        fault = installDeferredCommitFailure(context)
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        assertTrue("the fixture must reach a real failed COMMIT before the transition",
            requireNotNull(fault).failedCommits > 0)
        assertEquals(1, repository.studyRecords.single().total)
    }

    private fun assertOriginalSessionAndCatalog() {
        assertEquals(listOf(bank), repository.banks.toList())
        assertEquals(bank.id, repository.activeBankId)
        assertEquals(bank.questions, repository.practiceQuestions)
        assertEquals(originalKey, repository.currentPracticeSessionKey())
        assertEquals(1, repository.practiceAnsweredCount())
        assertEquals(1, repository.studyRecords.single().total)
        val injected = requireNotNull(fault)
        assertTrue(injected.failedCommits > 0)
        assertEquals(injected.failedCommits, injected.deferredInserts)
    }

    private fun single(id: String) = Question(
        id = id,
        type = QuestionType.SINGLE,
        question = "Question $id",
        options = listOf(Option("A", "alpha"), Option("B", "beta")),
        answer = listOf("A")
    )
}
