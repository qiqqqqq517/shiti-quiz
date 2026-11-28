package com.shiti.quiz.state

import android.content.Context
import com.shiti.quiz.application.ExamSettlementResult
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType

/** The record outcome and wrong-book snapshot belong to the same completed settlement. */
internal data class StudySessionSettlement(
    val result: ExamSettlementResult,
    val wrongBook: List<WrongQuestionEntry> = emptyList()
)

/** Catalog, settings and durable learning boundary consumed by one independent session owner. */
internal interface StudySessionHost {
    val banks: List<QuizBank>
    val wrongBook: MutableList<WrongQuestionEntry>
    val favoriteQuestions: List<FavoriteQuestionEntry>
    val studyRecords: MutableList<StudyRecord>
    var activeBankId: String?
    val practiceScopeType: String
    val practiceReciteModeEnabled: Boolean
    val practiceSlashEnabled: Boolean
    val practicePreferUnseenEnabled: Boolean
    val rememberPracticeSettingsEnabled: Boolean get() = false
    val preferredPracticeMode: String get() = QuizRepository.PRACTICE_MODE_INSTANT
    fun preferredPracticeTypes(): Set<QuestionType> = emptySet()
    val examOptionShuffleEnabled: Boolean
    val aiMissingAnswerReferenceEnabled: Boolean
    val preferredPracticeBatchSizeMode: String
    val preferredPracticeBatchCustomSize: Int
    val practiceSequentialProgress: MutableMap<String, Int>
    val practiceReciteSequentialProgress: MutableMap<String, Int>
    fun bindContext(context: Context)
    fun activeBank(): QuizBank?
    fun currentPracticeScopeKey(): String
    fun currentPracticeScopeLabel(): String
    fun activePracticePoolSources(bank: QuizBank? = null): List<PracticeQuestionSource>
    fun reviewDueWrongEntries(): List<WrongQuestionEntry>
    fun todayWrongBookSmartReviewEntries(): List<WrongQuestionEntry>
    fun isQuestionSlashed(bankId: String, question: Question): Boolean
    fun settleExam(record: StudyRecord, draftKey: String?): StudySessionSettlement
    fun saveExamDraft(raw: String?): Boolean
    fun persist()
    /** Returns whether the practice record and progress reached durable storage. */
    fun persistPracticeNow(): Boolean {
        persist()
        return true
    }
    fun reportPersistenceFailure(message: String)
    fun persistSequentialProgressNow()
    fun flushPendingInk(): Boolean
}
