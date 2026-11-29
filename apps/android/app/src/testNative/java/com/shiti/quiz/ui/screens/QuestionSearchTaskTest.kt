package com.shiti.quiz.ui.screens

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.state.QuestionSearchEngine
import com.shiti.quiz.state.QuestionSearchResult
import com.shiti.quiz.state.QuestionSearchScope
import com.shiti.quiz.state.QuizBank
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.ContinuationInterceptor

@OptIn(ExperimentalCoroutinesApi::class)
class QuestionSearchTaskTest {
    @Test
    fun cancellingTheProductionWorkerStopsItsQuestionTraversal() = runTest {
        var visited = 0
        lateinit var task: QuestionSearchTask
        val question = request("alpha").banks.first().questions.first()
        val questions = object : AbstractList<Question>() {
            override val size = 64
            override fun get(index: Int): Question {
                visited++
                // Cancel at a deterministic point inside the real synchronous engine.
                if (visited == 8) task.cancel()
                return question
            }
        }
        task = QuestionSearchTask(this, StandardTestDispatcher(testScheduler))
        task.submit(QuestionSearchRequest(listOf(QuizBank("probe", "Probe", questions)),
            "probe", "alpha", QuestionSearchScope.AllBanks))
        runCurrent()
        advanceTimeBy(180)
        runCurrent()

        assertEquals("A cancelled worker must stop before reading the remaining questions", 8, visited)
        assertTrue(task.state.value.results.isEmpty())
    }

    @Test
    fun theProductionWorkerStillVisitsEveryQuestionWithoutCancellation() = runTest {
        var visited = 0
        val question = request("alpha").banks.first().questions.first()
        val questions = object : AbstractList<Question>() {
            override val size = 64
            override fun get(index: Int): Question { visited++; return question }
        }
        val task = QuestionSearchTask(this, StandardTestDispatcher(testScheduler))
        task.submit(QuestionSearchRequest(listOf(QuizBank("probe", "Probe", questions)),
            "probe", "alpha", QuestionSearchScope.AllBanks))
        runCurrent()
        advanceTimeBy(180)
        runCurrent()

        assertEquals(64, visited)
        assertEquals(64, task.state.value.results.size)
        assertFalse(task.state.value.searching)
    }

    @Test
    fun queryAndScopeChangesRestartTheDebounceAndUseTheWorkerDispatcher() = runTest {
        val calls = mutableListOf<QuestionSearchRequest>()
        val worker = StandardTestDispatcher(testScheduler, name = "search-worker")
        val task = QuestionSearchTask(this, worker) { request ->
            assertSame(worker, currentCoroutineContext()[ContinuationInterceptor])
            calls += request
            search(request)
        }
        task.submit(request("alpha"))
        runCurrent()
        advanceTimeBy(100)
        task.submit(request("alpha", QuestionSearchScope.Bank("two")))
        runCurrent()
        advanceTimeBy(100)
        task.submit(request("beta", QuestionSearchScope.Bank("two")))
        runCurrent()

        advanceTimeBy(179)
        runCurrent()
        assertTrue(calls.isEmpty())
        assertTrue(task.state.value.searching)
        advanceTimeBy(1)
        runCurrent()

        assertEquals(listOf(request("beta", QuestionSearchScope.Bank("two"))), calls)
        assertEquals(listOf("two-beta"), task.state.value.results.map { it.question.id })
        assertFalse(task.state.value.searching)
    }

    @Test
    fun aCancelledSearchFinishingLateCannotReplaceTheLatestHits() = runTest {
        val oldResult = CompletableDeferred<List<QuestionSearchResult>>()
        val started = mutableListOf<String>()
        val task = QuestionSearchTask(this, StandardTestDispatcher(testScheduler)) { request ->
            started += request.query
            if (request.query == "alpha") {
                // A synchronous CPU search may finish after cancellation was requested.
                withContext(NonCancellable) { oldResult.await() }
            } else {
                search(request)
            }
        }
        val oldRequest = request("alpha")
        task.submit(oldRequest)
        runCurrent()
        advanceTimeBy(180)
        runCurrent()
        assertEquals(listOf("alpha"), started)

        val latestRequest = request("beta", QuestionSearchScope.Bank("two"))
        task.submit(latestRequest)
        assertTrue(task.state.value.results.isEmpty())
        runCurrent()
        advanceTimeBy(180)
        runCurrent()
        assertEquals(listOf("two-beta"), task.state.value.results.map { it.question.id })

        oldResult.complete(search(oldRequest))
        runCurrent()
        assertEquals(latestRequest, task.state.value.request)
        assertEquals(listOf("two-beta"), task.state.value.results.map { it.question.id })
        assertFalse(task.state.value.searching)
    }

    @Test
    fun clearingTheQueryCancelsPendingWorkAndClearsHitsImmediately() = runTest {
        var calls = 0
        val task = QuestionSearchTask(this, StandardTestDispatcher(testScheduler)) { request ->
            calls++
            search(request)
        }
        task.submit(request("alpha"))
        runCurrent()
        advanceTimeBy(50)
        task.submit(request(" "))
        assertTrue(task.state.value.results.isEmpty())
        assertFalse(task.state.value.searching)

        advanceTimeBy(1000)
        runCurrent()
        assertEquals(0, calls)
    }

    @Test
    fun aScopeChangeCancelsAnAlreadyRunningSearchEvenWithTheSameQuery() = runTest {
        val oldResult = CompletableDeferred<List<QuestionSearchResult>>()
        val task = QuestionSearchTask(this, StandardTestDispatcher(testScheduler)) { request ->
            if (request.scope == QuestionSearchScope.AllBanks) {
                withContext(NonCancellable) { oldResult.await() }
            } else {
                search(request)
            }
        }
        val allBanks = request("alpha")
        task.submit(allBanks)
        runCurrent()
        advanceTimeBy(180)
        runCurrent()
        val oneBank = request("alpha", QuestionSearchScope.Bank("one"))
        task.submit(oneBank)
        runCurrent()
        advanceTimeBy(180)
        runCurrent()
        assertEquals(listOf("one-alpha"), task.state.value.results.map { it.question.id })

        oldResult.complete(search(allBanks))
        runCurrent()
        assertEquals(oneBank, task.state.value.request)
        assertEquals(listOf("one-alpha"), task.state.value.results.map { it.question.id })
    }

    @Test
    fun capturedBanksDetachLiveQuestionAndNestedAnswerContainers() {
        val options = mutableListOf(Option("A", "original option"))
        val answer = mutableListOf("original answer")
        val blank = mutableListOf("original blank")
        val subAnswers = mutableListOf("original sub answer")
        val questions = mutableListOf(Question(
            id = "snapshot",
            type = QuestionType.READING,
            question = "original stem",
            options = options,
            answer = answer,
            blankAnswers = listOf(blank),
            subQuestions = listOf(SubQuestion(question = "sub", answer = subAnswers))
        ))
        val banks = mutableListOf(QuizBank("one", "original bank", questions))
        val captured = snapshotQuestionSearchBanks(banks)
        options.clear()
        answer.clear()
        blank.clear()
        subAnswers.clear()
        questions.clear()
        banks.clear()

        val result = QuestionSearchEngine.search(
            captured, "one", "original option answer blank", QuestionSearchScope.AllBanks
        ).single()
        assertEquals("original bank", result.bankName)
        assertEquals(listOf("original sub answer"), result.question.subQuestions.single().answer)
        assertEquals(listOf("original blank"), result.question.blankAnswers.single())
    }

    @Test
    fun resultKeysKeepColonContainingBankAndQuestionIdsDistinct() {
        val banks = listOf(
            QuizBank("bank:part", "One", listOf(Question(id = "question", type = QuestionType.SINGLE, question = "alpha"))),
            QuizBank("bank", "Two", listOf(Question(id = "part:question", type = QuestionType.SINGLE, question = "alpha")))
        )
        val results = QuestionSearchEngine.search(banks, null, "alpha", QuestionSearchScope.AllBanks)
        assertEquals(2, results.size)
        // The old delimiter-only key encoded both identifier pairs identically.
        assertEquals(results[0].key, results[1].key)
        assertNotEquals(results[0].stableItemKey, results[1].stableItemKey)
        assertEquals(results[0].stableItemKey, results[0].copy(questionIndex = 42).stableItemKey)
    }

    private fun request(
        query: String,
        scope: QuestionSearchScope = QuestionSearchScope.AllBanks
    ) = QuestionSearchRequest(
        banks = listOf(
            QuizBank("one", "One", listOf(Question(id = "one-alpha", type = QuestionType.SINGLE, question = "alpha"))),
            QuizBank("two", "Two", listOf(
                Question(id = "two-alpha", type = QuestionType.SINGLE, question = "alpha"),
                Question(id = "two-beta", type = QuestionType.SINGLE, question = "beta")
            ))
        ),
        activeBankId = "one",
        query = query,
        scope = scope
    )

    private fun search(request: QuestionSearchRequest) = QuestionSearchEngine.search(
        request.banks, request.activeBankId, request.query, request.scope
    )
}
