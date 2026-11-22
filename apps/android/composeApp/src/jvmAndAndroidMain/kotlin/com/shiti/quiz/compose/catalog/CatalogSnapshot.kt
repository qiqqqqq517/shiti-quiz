package com.shiti.quiz.compose.catalog

import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizBankRecord
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType

internal data class CatalogScope(
    val bankId: String? = null,
    val group: String? = null,
    val showQuestions: Boolean = false,
    val aiBankId: String? = null
)

internal data class CatalogSnapshot(
    val banks: List<QuizBankRecord>,
    val questionCounts: Map<String, Long>,
    val refs: List<StudyQuestionRef>,
    val favoriteKeys: Set<Pair<String, String>>,
    val aiQuestions: List<Question>
) {
    val searchIndex = CatalogQuestionIndex(refs)
}

internal fun loadCatalogSnapshot(database: QuizDatabase, scope: CatalogScope): CatalogSnapshot = database.transactionWithResult {
    val catalog = QuestionBankStore(database)
    val banks = catalog.banks()
    val questionBanks = if (scope.showQuestions) banks.filter { bank ->
        (scope.bankId == null || bank.id == scope.bankId) && (scope.group == null || bank.groupName == scope.group)
    } else emptyList()
    val neededBankIds = questionBanks.map { it.id }.toSet() + listOfNotNull(scope.aiBankId)
    val questionsByBank = banks.filter { it.id in neededBankIds }.associate { bank ->
        bank.id to catalog.bankQuestions(bank.id)
    }
    val refs = questionBanks.flatMap { bank ->
        questionsByBank.getValue(bank.id).map { StudyQuestionRef(bank.id, bank.name, bank.groupName, it) }
    }
    CatalogSnapshot(banks, catalog.questionCounts(), refs,
        if (scope.showQuestions) StudyStore(database).favoriteKeys() else emptySet(),
        questionsByBank[scope.aiBankId].orEmpty())
}

internal class CatalogQuestionIndex(private val refs: List<StudyQuestionRef>) {
    private class Entry(val ref: StudyQuestionRef, val fields: List<String>)

    // 拼接字段只在快照变化时构造，展开题目或修改搜索词时复用。
    private val entries = refs.map { ref -> Entry(ref, listOf(
        ref.bankName, ref.groupName, ref.question.question, ref.question.number, ref.question.analysis,
        ref.question.category, ref.question.tags.joinToString(" "), ref.question.answer.joinToString(" "),
        ref.question.options.joinToString(" ") { it.text }
    )) }

    fun filter(type: QuestionType?, search: String): List<StudyQuestionRef> {
        val query = search.trim()
        if (type == null && query.isEmpty()) return refs
        return buildList {
            entries.forEach { entry ->
                if ((type == null || entry.ref.question.type == type) &&
                    (query.isEmpty() || entry.fields.any { it.contains(query, ignoreCase = true) })) add(entry.ref)
            }
        }
    }
}
