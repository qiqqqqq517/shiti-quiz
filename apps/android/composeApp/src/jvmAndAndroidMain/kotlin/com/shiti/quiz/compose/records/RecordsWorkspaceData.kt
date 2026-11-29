package com.shiti.quiz.compose.records

import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.data.QuizBankRecord
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.Question
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class RecordsSnapshot(val records: List<StudyRecord>, val currentQuestions: Map<Pair<String, String>, StudyQuestionRef>)

internal fun loadRecordsSnapshot(
    loadRecords: () -> List<StudyRecord>,
    loadBanks: () -> List<QuizBankRecord>,
    loadQuestions: (String) -> List<Question>
): RecordsSnapshot {
    val refs = loadBanks().flatMap { bank ->
        loadQuestions(bank.id).map { StudyQuestionRef(bank.id, bank.name, bank.groupName, it) }
    }
    return RecordsSnapshot(loadRecords(), refs.associateBy { it.bankId to it.question.id })
}

internal data class RecordsFilterRequest(val source: String, val query: String)

internal data class RecordListRow(val record: StudyRecord, val scored: Int, val wrongRefs: List<StudyQuestionRef>)

internal suspend fun selectRecordRows(snapshot: RecordsSnapshot, request: RecordsFilterRequest): List<RecordListRow> {
    val context = currentCoroutineContext()
    return snapshot.records.filter { record ->
        context.ensureActive()
        (request.source == "全部" || record.source == request.source || request.source == "练习" &&
            record.source in REVIEW_SOURCES) &&
            (request.query.isBlank() || record.title.contains(request.query, true) || record.bankName.contains(request.query, true))
    }.map { record ->
        context.ensureActive()
        RecordListRow(record, record.questionResults.count { it.autoScored }, recordReviewRefs(record, snapshot.currentQuestions, true))
    }
}

internal data class RecordDetailSelection(
    val record: StudyRecord,
    val scored: Int,
    val wrongRefs: List<StudyQuestionRef>,
    val allRefs: List<StudyQuestionRef>,
    val results: List<IndexedValue<StudyAnswerResult>>
)

internal suspend fun selectRecordDetail(
    record: StudyRecord,
    currentQuestions: Map<Pair<String, String>, StudyQuestionRef>,
    onlyWrong: Boolean
): RecordDetailSelection {
    val context = currentCoroutineContext()
    val results = record.questionResults.withIndex().filter {
        context.ensureActive()
        !onlyWrong || it.value.autoScored && !it.value.correct
    }
    return RecordDetailSelection(
        record,
        record.questionResults.count { it.autoScored },
        recordReviewRefs(record, currentQuestions, true),
        recordReviewRefs(record, currentQuestions, false),
        results
    )
}

private suspend fun recordReviewRefs(
    record: StudyRecord,
    currentQuestions: Map<Pair<String, String>, StudyQuestionRef>,
    wrongOnly: Boolean
): List<StudyQuestionRef> {
    val context = currentCoroutineContext()
    return record.questionResults.filter {
        context.ensureActive()
        !wrongOnly || it.autoScored && !it.correct
    }.mapNotNull { result ->
        (result.sourceBankId ?: record.bankId)?.let { currentQuestions[it to result.question.id] }
    }.distinctBy { it.bankId to it.question.id }
}

private val REVIEW_SOURCES = setOf("错题练习", "收藏练习", "今日复习")
