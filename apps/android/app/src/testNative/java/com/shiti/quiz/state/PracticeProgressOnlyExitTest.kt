package com.shiti.quiz.state

import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PracticeProgressOnlyExitTest {
    private val repository = QuizRepository
    private lateinit var context: PracticeProbeContext
    private var fault: DeferredCommitFailureFixture? = null
    private val bankId = "progress-only"
    private val progressKey = "BANK:$bankId"

    @Before fun before() {
        repository.resetForTesting()
        context = PracticeProbeContext(RuntimeEnvironment.getApplication())
        repository.init(context)
        val questions = List(3) { index -> Question(
            id = "q$index", type = QuestionType.SINGLE, question = "Question $index",
            options = listOf(Option("A", "alpha"), Option("B", "beta")), answer = listOf("A")) }
        repository.banks.add(QuizBank(bankId, "Progress only", questions))
        repository.activeBankId = bankId
        assertTrue(repository.setPracticeBankScope(context, bankId))
        assertTrue(repository.flushPersistence())
    }

    @After fun after() {
        fault?.storage?.afterWriteForTesting = null
        repository.resetForTesting()
        if (::context.isInitialized) context.dispose()
    }

    @Test fun ordinaryProgressOnlyFailureRestoresAnAbsentKeyAndRetriesWithoutCreatingARecord() {
        verifyProgressOnlyExit(recite = false)
    }

    @Test fun reciteProgressOnlyFailureRestoresAnAbsentKeyAndRetriesWithoutChangingOrdinaryProgress() {
        verifyProgressOnlyExit(recite = true)
    }

    @Test fun reciteProgressOnlyFailureRestoresThePreviousValueBeforeRetry() {
        verifyProgressOnlyExit(recite = true, previousCursor = 2)
    }

    private fun verifyProgressOnlyExit(recite: Boolean, previousCursor: Int? = null) {
        val storageKey = if (recite) KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS else KEY_PRACTICE_SEQUENTIAL_PROGRESS
        if (previousCursor != null) {
            assertTrue(AndroidQuizStorage.open(context).commit(mapOf(
                storageKey to JSONObject().put(progressKey, previousCursor).toString())))
            repository.resetForTesting()
            repository.init(context)
        }
        repository.setPracticeReciteModeEnabled(context, recite)
        assertTrue(repository.flushPersistence())
        assertTrue(repository.startSequentialPracticeSession(2, setOf(QuestionType.SINGLE), QuizRepository.SEQUENTIAL_START_FIRST))
        assertTrue(repository.studyRecords.isEmpty())
        val originalKey = repository.currentPracticeSessionKey()
        val originalProgress = progressJson(recite).toString()
        fault = installDeferredCommitFailure(context, setOf(storageKey))

        assertFalse(repository.endPracticeSessionSavingSequentialProgress())

        assertEquals(2, repository.practiceQuestions.size)
        assertEquals(originalKey, repository.currentPracticeSessionKey())
        assertEquals(originalProgress, progressJson(recite).toString())
        assertFalse(progressJson(!recite).has(progressKey))
        assertTrue(repository.studyRecords.isEmpty())
        val injected = requireNotNull(fault)
        assertTrue("progress-only must reach a real failed COMMIT", injected.failedCommits > 0)
        assertEquals(injected.failedCommits, injected.deferredInserts)
        injected.enabled = false

        assertTrue(repository.endPracticeSessionSavingSequentialProgress())
        assertTrue(repository.practiceQuestions.isEmpty())
        repository.resetForTesting()
        repository.init(context)
        assertEquals(0, progressJson(recite).getInt(progressKey))
        assertFalse(progressJson(!recite).has(progressKey))
        assertTrue(repository.studyRecords.isEmpty())
    }

    private fun progressJson(recite: Boolean): JSONObject = JSONObject(repository.exportFullBackupJson())
        .getJSONObject(if (recite) "practiceReciteSequentialProgress" else "practiceSequentialProgress")
}
