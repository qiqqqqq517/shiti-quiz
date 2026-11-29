package com.shiti.quiz.ui.screens

import com.shiti.quiz.state.QuestionSearchEngine
import com.shiti.quiz.state.QuestionSearchResult
import com.shiti.quiz.state.QuestionSearchScope
import com.shiti.quiz.state.QuizBank
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val QUESTION_SEARCH_DEBOUNCE_MILLIS = 180L

internal data class QuestionSearchRequest(
    val banks: List<QuizBank>,
    val activeBankId: String?,
    val query: String,
    val scope: QuestionSearchScope
)

internal data class QuestionSearchState(
    val request: QuestionSearchRequest? = null,
    val results: List<QuestionSearchResult> = emptyList(),
    val searching: Boolean = false
)

/** Capture on the UI thread; the worker must never traverse Repository state containers. */
internal fun snapshotQuestionSearchBanks(banks: List<QuizBank>): List<QuizBank> = banks.map { bank ->
    bank.copy(questions = bank.questions.map { question ->
        question.copy(
            options = question.options.toList(),
            answer = question.answer.toList(),
            blankAnswers = question.blankAnswers.map { it.toList() },
            clozeItems = question.clozeItems.map { it.copy(options = it.options.toList()) },
            subQuestions = question.subQuestions.map { sub ->
                sub.copy(
                    options = sub.options.toList(),
                    answer = sub.answer.toList(),
                    blankAnswers = sub.blankAnswers.map { it.toList() }
                )
            },
            images = question.images.toList()
        )
    })
}

/** Owned and called by the UI scope. Every input change cancels, including the debounce. */
internal class QuestionSearchTask(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val search: suspend (QuestionSearchRequest) -> List<QuestionSearchResult> = { request ->
        val context = currentCoroutineContext()
        QuestionSearchEngine.search(request.banks, request.activeBankId, request.query, request.scope) {
            context.ensureActive()
        }
    }
) {
    private val mutableState = MutableStateFlow(QuestionSearchState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null
    private var version = 0L

    fun submit(request: QuestionSearchRequest) {
        cancel()
        val requestVersion = version
        mutableState.value = QuestionSearchState(request = request, searching = request.query.isNotBlank())
        if (request.query.isBlank()) return
        job = scope.launch {
            delay(QUESTION_SEARCH_DEBOUNCE_MILLIS)
            val results = withContext(dispatcher) { search(request) }
            ensureActive()
            if (requestVersion == version) {
                mutableState.value = QuestionSearchState(request = request, results = results)
            }
        }
    }

    fun cancel() {
        version++
        job?.cancel()
        job = null
    }
}
