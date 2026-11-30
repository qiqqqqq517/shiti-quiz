package com.shiti.quiz.state

import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PracticeNavigationProgressFailureTest {
    private val repository = QuizRepository
    private lateinit var context: PracticeProbeContext
    private var fault: DeferredCommitFailureFixture? = null
    private val bankId = "navigation-progress"
    private val progressKey = "BANK:$bankId"
    private val types = setOf(QuestionType.SINGLE)

    @Before fun setUp() {
        repository.resetForTesting()
        context = PracticeProbeContext(RuntimeEnvironment.getApplication())
        repository.init(context)
        repository.banks.add(QuizBank(bankId, "Navigation progress", List(3) { index -> single("q$index") }))
        repository.activeBankId = bankId
        assertTrue(repository.setPracticeBankScope(context, bankId))
        assertTrue(repository.flushPersistence())
    }

    @After fun tearDown() {
        fault?.storage?.afterWriteForTesting = null
        repository.resetForTesting()
        if (::context.isInitialized) context.dispose()
    }

    @Test fun nextNavigationCommitFailureKeepsOrdinaryCursorAndRetriesToNextQuestion() {
        verifyNavigationCommitFailure(recite = false, moveForward = true)
    }

    @Test fun previousNavigationCommitFailureKeepsOrdinaryCursorAndRetriesToPreviousQuestion() {
        verifyNavigationCommitFailure(recite = false, moveForward = false)
    }

    @Test fun nextNavigationCommitFailureKeepsReciteCursorSeparateAndRetries() {
        verifyNavigationCommitFailure(recite = true, moveForward = true)
    }

    @Test fun previousNavigationCommitFailureKeepsReciteCursorSeparateAndRetries() {
        verifyNavigationCommitFailure(recite = true, moveForward = false)
    }

    private fun verifyNavigationCommitFailure(recite: Boolean, moveForward: Boolean) {
        val otherStorageKey = if (recite) KEY_PRACTICE_SEQUENTIAL_PROGRESS else KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS
        assertTrue(AndroidQuizStorage.open(context).commit(mapOf(
            otherStorageKey to JSONObject().put(progressKey, 2).toString()
        )))
        repository.resetForTesting()
        repository.init(context)
        repository.setPracticeReciteModeEnabled(context, recite)
        assertTrue(repository.flushPersistence())
        assertTrue(repository.startSequentialPracticeSession(
            questionCount = 2,
            allowedTypes = types,
            startMode = QuizRepository.SEQUENTIAL_START_FIRST
        ))
        if (!moveForward) {
            repository.nextQuestion()
            assertEquals(1, repository.sequentialPracticeProgressValue(progressKey, reciteMode = recite))
            assertEquals(1, repository.practiceIndex)
        }

        repository.toggleAnswer("B", multiple = false)
        val selectionBefore = repository.selectedAnswer.toList()
        assertEquals(listOf("B"), selectionBefore)
        val sessionKeyBefore = repository.currentPracticeSessionKey()
        val ordinaryBefore = progressJson(recite = false).toString()
        val reciteBefore = progressJson(recite = true).toString()
        val storageKey = if (recite) KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS else KEY_PRACTICE_SEQUENTIAL_PROGRESS
        val storage = AndroidQuizStorage.open(context)
        val durableBefore = storage.stateValues()
        // A queued settings save must not publish either proposed progress cursor.
        repository.setPracticeNextRequiresResult(context, false)
        val fault = installDeferredCommitFailure(context, setOf(storageKey)).also { this.fault = it }
        if (moveForward) repository.nextQuestion() else repository.previousQuestion()

        val expectedIndex = if (moveForward) 0 else 1
        val expectedCursor = expectedIndex
        assertEquals("failed navigation must retain the visible question", expectedIndex, repository.practiceIndex)
        assertEquals("failed navigation must restore the selected progress map", expectedCursor,
            repository.sequentialPracticeProgressValue(progressKey, reciteMode = recite))
        assertEquals(2, repository.sequentialPracticeProgressValue(progressKey, reciteMode = !recite))
        assertEquals("q$expectedIndex", repository.currentPracticeQuestion()?.id)
        assertEquals(sessionKeyBefore, repository.currentPracticeSessionKey())
        assertEquals(selectionBefore, repository.selectedAnswer)
        assertEquals(ordinaryBefore, progressJson(recite = false).toString())
        assertEquals(reciteBefore, progressJson(recite = true).toString())
        assertTrue("failed navigation must expose a retryable error",
            repository.persistenceError?.contains("重试") == true)
        assertTrue("navigation must reach a real failed COMMIT", fault.failedCommits > 0)
        assertEquals(fault.failedCommits, fault.deferredInserts)
        val durableAfterFailure = storage.stateValues()
        for (key in listOf(storageKey, otherStorageKey)) {
            assertEquals("failed navigation must leave durable progress unchanged",
                durableBefore.getString(key, null), durableAfterFailure.getString(key, null))
        }

        fault.enabled = false
        if (moveForward) repository.nextQuestion() else repository.previousQuestion()
        val retryIndex = if (moveForward) 1 else 0
        assertEquals(retryIndex, repository.practiceIndex)
        assertEquals("q$retryIndex", repository.currentPracticeQuestion()?.id)
        assertEquals(retryIndex, repository.sequentialPracticeProgressValue(progressKey, reciteMode = recite))
        assertTrue(repository.selectedAnswer.isEmpty())
        assertNull(repository.persistenceError)
        assertEquals(retryIndex, JSONObject(storage.stateValues().getString(storageKey, "{}")).getInt(progressKey))
        // A later settings-only write must not overwrite a successfully committed cursor, including zero.
        repository.setPracticeNextRequiresResult(context, true)
        assertTrue(repository.flushPersistence())

        fault.storage.afterWriteForTesting = null
        this.fault = null
        repository.resetForTesting()
        repository.init(context)
        assertEquals(retryIndex, repository.sequentialPracticeProgressValue(progressKey, reciteMode = recite))
        assertEquals(2, repository.sequentialPracticeProgressValue(progressKey, reciteMode = !recite))
        assertTrue(repository.startSequentialPracticeSession(
            questionCount = 1,
            allowedTypes = types,
            startMode = QuizRepository.SEQUENTIAL_START_LAST
        ))
        assertEquals("restart must resume the durable sequential cursor", "q$retryIndex", repository.currentPracticeQuestion()?.id)
        assertTrue(repository.studyRecords.isEmpty())
    }

    private fun progressJson(recite: Boolean): JSONObject = JSONObject(repository.exportFullBackupJson())
        .getJSONObject(if (recite) "practiceReciteSequentialProgress" else "practiceSequentialProgress")

    private fun single(id: String) = Question(
        id = id,
        type = QuestionType.SINGLE,
        question = "题目 $id",
        options = listOf(Option("A", "正确"), Option("B", "错误")),
        answer = listOf("A")
    )
}
