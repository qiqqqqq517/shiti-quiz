package com.shiti.quiz.state

import android.content.Context
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.core.study.WrongBookReview
import com.shiti.quiz.state.QuizRepository.PRACTICE_MODE_BATCH

/** Owns durable learning collections; transient practice/exam transitions stay in the session owner. */
internal class QuizLearningController(
    private val host: QuizLearningHost,
    private val sessions: StudySessionController,
    private val settings: QuizSettingsController
) : QuizLearningHost by host {
    fun removeWrongQuestion(entry: WrongQuestionEntry) {
        wrongBook.removeAll { it.bankId == entry.bankId && it.question.id == entry.question.id }
        persist()
    }

    fun markWrongQuestionMastered(
        entry: WrongQuestionEntry,
        mastered: Boolean = true,
        now: Long = System.currentTimeMillis()
    ) {
        val index = wrongBook.indexOfFirst { it.bankId == entry.bankId && it.question.id == entry.question.id }
        if (index < 0) return
        wrongBook[index] = WrongBookReview.markMastered(wrongBook[index], mastered, now)
        persist()
    }

    fun wrongBookEntriesForCurrentScope(): List<WrongQuestionEntry> {
        // 题库范围已改由错题本页面临时选择。旧设置字段仅保留数据兼容，不再裁剪全局错题数据。
        return wrongBook.toList()
    }

    fun currentWrongBookScopeLabel(): String = "全部题库"

    fun reviewDueWrongEntries(): List<WrongQuestionEntry> {
        return wrongBookEntriesForCurrentScope()
            .filter { it.status != WrongStatus.MASTERED.label }
            .filterNot { isQuestionSlashed(it.bankId, it.question) }
    }

    fun todayWrongBookSmartReviewEntries(
        now: Long = System.currentTimeMillis(),
        entries: List<WrongQuestionEntry> = wrongBookEntriesForCurrentScope()
    ): List<WrongQuestionEntry> {
        if (!settings.wrongBookSmartReviewEnabled) return emptyList()
        return WrongBookReview.dueEntries(entries, now) { isQuestionSlashed(it.bankId, it.question) }
    }

    fun todayWrongBookSmartReviewSummary(now: Long = System.currentTimeMillis()): WrongBookSmartReviewSummary {
        val entries = todayWrongBookSmartReviewEntries(now)
        return WrongBookSmartReviewSummary(
            total = entries.size,
            notMastered = entries.count { it.status != WrongStatus.MASTERED.label },
            masteredReview = entries.count { it.status == WrongStatus.MASTERED.label }
        )
    }

    fun todayWrongBookSmartReviewCount(): Int = todayWrongBookSmartReviewSummary().total

    fun wrongBookActiveCount(): Int = reviewDueWrongEntries().size

    fun clearWrongBook() {
        wrongBook.clear()
        persist()
    }

    fun clearWrongBookForCurrentScope() {
        // 保留旧 API 兼容调用；页面已自行处理具体题库清空，因此这里统一视为全部范围。
        clearWrongBook()
    }

    fun slashedQuestionCount(bankId: String): Int {
        val bank = banks.firstOrNull { it.id == bankId } ?: return 0
        val validKeys = bank.questions.map(QuizContentSanitizer::questionKey).toSet()
        return slashedQuestions.count { it.bankId == bankId && it.questionKey in validKeys }
    }

    fun slashedQuestionsForBank(bankId: String): List<Question> {
        val bank = banks.firstOrNull { it.id == bankId } ?: return emptyList()
        val slashedKeys = slashedQuestions
            .filter { it.bankId == bankId }
            .map { it.questionKey }
            .toSet()
        return bank.questions.filter { QuizContentSanitizer.questionKey(it) in slashedKeys }
    }

    fun isQuestionSlashed(bankId: String, question: Question): Boolean {
        val key = QuizContentSanitizer.questionKey(question)
        return slashedQuestions.any { it.bankId == bankId && it.questionKey == key }
    }

    fun slashCurrentPracticeQuestion(context: Context): Boolean {
        appContext = context.applicationContext
        val question = sessions.currentPracticeQuestion() ?: return false
        val bank = sessions.currentPracticeSourceBank() ?: return false
        val key = QuizContentSanitizer.questionKey(question)
        val now = System.currentTimeMillis()
        if (slashedQuestions.none { it.bankId == bank.id && it.questionKey == key }) {
            slashedQuestions.add(0, SlashedQuestionEntry(bank.id, key, now))
            // 顺序进度基于排除斩题后的题池索引；移除本轮的一题后续接点也前移。
            if (sessions.practiceSequentialBankId != null) {
                sessions.practiceSequentialNextIndexAfterComplete = sessions.practiceSequentialNextIndexAfterComplete?.let { next ->
                    if (next > 0) next - 1 else 0
                }
            }
        }

        val currentIndex = sessions.practiceIndex
        val currentSessionKey = sessions.practiceSessionKeyAt(currentIndex).orEmpty()
        if (sessions.practiceMode == PRACTICE_MODE_BATCH && sessions.practiceBatchSubmitted) {
            sessions.practiceBatchSubmittedSize--
        }
        sessions.practiceQuestions = sessions.practiceQuestions.toMutableList().also { if (currentIndex in it.indices) it.removeAt(currentIndex) }
        sessions.practiceQuestionSessionKeys = sessions.practiceQuestionSessionKeys.toMutableList().also { if (currentIndex in it.indices) it.removeAt(currentIndex) }
        sessions.practiceSessionResults.remove(currentSessionKey)
        sessions.practiceAnswerResults.remove(currentSessionKey)
        sessions.practiceDraftAnswers.remove(currentSessionKey)
        sessions.practiceQuestionBankIds.remove(currentSessionKey)
        sessions.practiceLastResult = null
        sessions.selectedAnswer = emptyList()

        if (sessions.practiceQuestions.isEmpty()) {
            sessions.practiceIndex = 0
            sessions.practiceBatchSubmitted = false
            sessions.practiceBatchGroupStartIndex = 0
            sessions.practiceSequentialBankId?.let { key ->
                val target = (sessions.practiceSequentialNextIndexAfterComplete ?: sessions.practiceSequentialStartIndex ?: 0).coerceAtLeast(0)
                val progress = if (sessions.practiceSequentialUsesReciteProgress) practiceReciteSequentialProgress else practiceSequentialProgress
                progress[key] = target
            }
        } else {
            sessions.practiceIndex = currentIndex.coerceAtMost(sessions.practiceQuestions.lastIndex)
            if (sessions.practiceMode == PRACTICE_MODE_BATCH) {
                if (sessions.practiceBatchSubmitted && sessions.practiceBatchSubmittedSize == 0) {
                    if (sessions.practiceBatchGroupStartIndex >= sessions.practiceQuestions.size) {
                        sessions.completePracticeSession()
                        return true
                    }
                    sessions.practiceBatchSubmitted = false
                    sessions.practiceBatchGroupOrdinal++
                }
                sessions.practiceBatchGroupStartIndex = sessions.practiceBatchGroupStartIndex.coerceAtMost(sessions.practiceQuestions.lastIndex)
                if (sessions.practiceIndex < sessions.practiceCurrentBatchStartIndex()) sessions.practiceIndex = sessions.practiceCurrentBatchStartIndex()
                if (sessions.practiceIndex > sessions.practiceCurrentBatchEndIndex()) sessions.practiceIndex = sessions.practiceCurrentBatchEndIndex()
            }
            sessions.restorePracticeSelectionForCurrentQuestion()
            sessions.syncSequentialProgressFromSession()
        }

        persist()
        return true
    }

    fun restoreSlashedQuestion(context: Context, bankId: String, question: Question): Boolean {
        appContext = context.applicationContext
        val key = QuizContentSanitizer.questionKey(question)
        val removed = slashedQuestions.removeAll { it.bankId == bankId && it.questionKey == key }
        if (removed) persist()
        return removed
    }

    fun isQuestionFavorited(bankId: String, question: Question): Boolean {
        return favoriteQuestions.any { it.bankId == bankId && it.question.id == question.id }
    }

    fun isCurrentPracticeQuestionFavorited(): Boolean {
        val question = sessions.currentPracticeQuestion() ?: return false
        val bank = sessions.bankForPracticeQuestion(question) ?: return false
        return isQuestionFavorited(bank.id, question)
    }

    fun toggleCurrentPracticeFavorite(context: Context): Boolean {
        appContext = context.applicationContext
        val question = sessions.currentPracticeQuestion() ?: return false
        val bank = sessions.bankForPracticeQuestion(question) ?: return false
        val index = favoriteQuestions.indexOfFirst { it.bankId == bank.id && it.question.id == question.id }
        if (index >= 0) {
            favoriteQuestions.removeAt(index)
        } else {
            favoriteQuestions.add(
                0,
                FavoriteQuestionEntry(
                    bankId = bank.id,
                    bankName = bank.name,
                    question = question,
                    favoritedAt = System.currentTimeMillis()
                )
            )
        }
        persist()
        return true
    }

    fun removeFavoriteQuestion(entry: FavoriteQuestionEntry) {
        favoriteQuestions.removeAll { it.bankId == entry.bankId && it.question.id == entry.question.id }
        persist()
    }


    fun findStudyRecord(recordId: String?): StudyRecord? {
        if (recordId.isNullOrBlank()) return null
        return studyRecords.firstOrNull { it.id == recordId }
    }

    fun deleteStudyRecord(recordId: String): Boolean {
        if (recordId.isBlank()) return false
        val removed = studyRecords.removeAll { record -> record.id == recordId }
        if (removed) persist()
        return removed
    }

}
