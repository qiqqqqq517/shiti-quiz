package com.shiti.quiz.state

import com.shiti.quiz.application.ExamSettlementResult
import com.shiti.quiz.core.study.StudyAnswerResult as CoreStudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord as CoreStudyRecord
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class StudySessionSettlementResultTest {
    @Test
    fun alreadySavedUsesTheFirstRecordAndDoesNotScoreTheRetryPayloadAgain() {
        val question = Question(
            id = "settlement-question",
            type = QuestionType.SINGLE,
            question = "原始题目",
            options = listOf(Option("A", "甲"), Option("B", "乙")),
            answer = listOf("A")
        )
        val bank = QuizBank("bank", "题库", listOf(question))
        val firstRecord = CoreStudyRecord(
            id = "stable-exam-id",
            bankId = bank.id,
            bankName = bank.name,
            source = "考试",
            title = "首次落盘",
            total = 1,
            correct = 1,
            timestamp = 100,
            questionResults = listOf(CoreStudyAnswerResult(
                question = question,
                userAnswer = listOf("A"),
                correct = true,
                answerText = "甲",
                sourceBankId = bank.id,
                sourceBankName = bank.name
            ))
        )
        val persistedWrongEntry = WrongQuestionEntry(
            bankId = bank.id,
            bankName = bank.name,
            question = question,
            lastAnswer = listOf("B"),
            source = "考试",
            timestamp = 90,
            wrongCount = 7
        )
        val host = SettlementHost(
            bank,
            staleWrongEntry = persistedWrongEntry.copy(wrongCount = 6),
            settledWrongBook = listOf(persistedWrongEntry),
            settlement = ExamSettlementResult.AlreadySaved(firstRecord)
        )
        val controller = StudySessionController(host)
        assertTrue(controller.beginExam(
            sourceItems = listOf(PracticeQuestionSource(bank.id, bank.name, bank.groupName, question)),
            durationMinutes = 1,
            typeScores = emptyMap(),
            questionScores = listOf(1.0)
        ))
        controller.pendingExamRecord = StudyRecord(
            id = firstRecord.id,
            bankId = bank.id,
            bankName = bank.name,
            source = "考试",
            title = "不同的重试载荷",
            total = 1,
            correct = 0,
            timestamp = 200,
            questionResults = listOf(StudyQuestionResult(
                question = question,
                userAnswer = listOf("B"),
                correct = false,
                answerText = "甲",
                sourceBankId = bank.id,
                sourceBankName = bank.name
            ))
        )

        host.studyRecords += controller.pendingExamRecord!!

        controller.submitExam()

        assertTrue(controller.examFinished)
        assertEquals(listOf(firstRecord.toAndroidStudyRecord()), host.studyRecords)
        assertEquals(listOf(persistedWrongEntry), host.wrongBook)
        assertEquals(firstRecord.id, controller.completedExamRecordId)
    }

    private class SettlementHost(
        private val bank: QuizBank,
        staleWrongEntry: WrongQuestionEntry,
        private val settledWrongBook: List<WrongQuestionEntry>,
        private val settlement: ExamSettlementResult
    ) : StudySessionHost {
        override val banks = listOf(bank)
        override val wrongBook = mutableListOf(staleWrongEntry)
        override val favoriteQuestions = emptyList<FavoriteQuestionEntry>()
        override val studyRecords = mutableListOf<StudyRecord>()
        override var activeBankId: String? = bank.id
        override val practiceScopeType = "bank"
        override val practiceReciteModeEnabled = false
        override val practiceSlashEnabled = false
        override val practicePreferUnseenEnabled = false
        override val examOptionShuffleEnabled = false
        override val aiMissingAnswerReferenceEnabled = false
        override val preferredPracticeBatchSizeMode = "fixed"
        override val preferredPracticeBatchCustomSize = 10
        override val practiceSequentialProgress = mutableMapOf<String, Int>()
        override val practiceReciteSequentialProgress = mutableMapOf<String, Int>()

        override fun bindContext(context: android.content.Context) = Unit
        override fun activeBank(): QuizBank = bank
        override fun currentPracticeScopeKey(): String = bank.id
        override fun currentPracticeScopeLabel(): String = bank.name
        override fun activePracticePoolSources(bank: QuizBank?): List<PracticeQuestionSource> =
            (bank ?: this.bank).questions.map { PracticeQuestionSource(this.bank.id, this.bank.name, this.bank.groupName, it) }
        override fun reviewDueWrongEntries(): List<WrongQuestionEntry> = emptyList()
        override fun todayWrongBookSmartReviewEntries(): List<WrongQuestionEntry> = emptyList()
        override fun isQuestionSlashed(bankId: String, question: Question): Boolean = false
        override fun settleExam(record: StudyRecord, draftKey: String?): StudySessionSettlement =
            StudySessionSettlement(settlement, settledWrongBook)
        override fun saveExamDraft(raw: String?): Boolean = true
        override fun persist() = Unit
        override fun reportPersistenceFailure(message: String) = Unit
        override fun persistSequentialProgressNow() = Unit
        override fun flushPendingInk(): Boolean = true
    }
}
