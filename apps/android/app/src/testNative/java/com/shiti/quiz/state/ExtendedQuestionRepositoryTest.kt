package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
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
class ExtendedQuestionRepositoryTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        repository.resetForTesting()
        assertTrue(context.getSharedPreferences("shiti_quiz_native", 0).edit().clear().commit())
        repository.init(context)
    }

    @After
    fun tearDown() = repository.resetForTesting()

    private fun extendedBankQuestions(): List<Question> = listOf(
        Question(
            id = "ind-1",
            number = "1",
            type = QuestionType.INDEFINITE,
            question = "不定项题干",
            options = listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙")),
            answer = listOf("A", "C")
        ),
        Question(
            id = "wb-1",
            number = "2",
            type = QuestionType.WORD_BANK,
            question = "选词 (1)___ (2)___",
            options = listOf(Option("A", "w1"), Option("B", "w2"), Option("C", "w3")),
            answer = listOf("C", "A")
        ),
        Question(
            id = "ord-1",
            number = "3",
            type = QuestionType.ORDERING,
            question = "排序题干",
            options = listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙")),
            answer = listOf("C", "A", "B")
        ),
        Question(
            id = "match-1",
            number = "4",
            type = QuestionType.MATCHING,
            question = "匹配题",
            options = listOf(Option("A", "右甲"), Option("B", "右乙")),
            subQuestions = listOf(
                SubQuestion(id = "m1", number = "1", type = QuestionType.SINGLE, question = "左一", answer = listOf("B")),
                SubQuestion(id = "m2", number = "2", type = QuestionType.SINGLE, question = "左二", answer = listOf("A"))
            ),
            answer = listOf("B", "A")
        ),
        Question(
            id = "read-1",
            number = "5",
            type = QuestionType.READING,
            question = "阅读理解短文",
            subQuestions = listOf(
                SubQuestion(id = "r1", number = "1", type = QuestionType.SINGLE, question = "单选小题", options = listOf(Option("A", "A1"), Option("B", "B1")), answer = listOf("A")),
                SubQuestion(id = "r2", number = "2", type = QuestionType.JUDGE, question = "判断小题", answer = listOf("错误"))
            ),
            answer = listOf("A", "错误")
        )
    )

    @Test
    fun backupRoundTripPreservesSubQuestionsAndExtendedTypes() {
        val sample = extendedBankQuestions()
        repository.importBank(context, "扩展题型测试", sample)
        val zipBytes = repository.exportFullBackupZip()

        repository.clearAllLocalData(context)
        val restoredMsg = repository.replaceContentFromBackupBytes(zipBytes)
        assertTrue(restoredMsg, restoredMsg.startsWith("已覆盖恢复"))

        val reloaded = repository.banks.single().questions
        assertEquals(sample.map { it.type }, reloaded.map { it.type })
        assertEquals(sample[3].subQuestions, reloaded[3].subQuestions)
        assertEquals(sample[4].subQuestions, reloaded[4].subQuestions)
        assertEquals(listOf("C", "A", "B"), reloaded[2].answer)
    }

    @Test
    fun examAwardsPartialCreditForCompositeAndIndefiniteTypesAndEnforcesOrder() {
        val questions = extendedBankQuestions()
        repository.importBank(context, "扩展考试评分", questions)

        val scores = mapOf(
            QuestionType.INDEFINITE to 4.0,
            QuestionType.WORD_BANK to 4.0,
            QuestionType.ORDERING to 2.0,
            QuestionType.MATCHING to 4.0,
            QuestionType.READING to 6.0
        )
        assertTrue(
            repository.startExamByTypeCounts(
                typeCounts = mapOf(
                    QuestionType.INDEFINITE to 1,
                    QuestionType.WORD_BANK to 1,
                    QuestionType.ORDERING to 1,
                    QuestionType.MATCHING to 1,
                    QuestionType.READING to 1
                ),
                durationMinutes = 30,
                typeScores = scores
            )
        )

        repository.examQuestions.forEachIndexed { idx, q ->
            repository.jumpToExamQuestion(idx)
            when (q.type) {
                QuestionType.INDEFINITE -> repository.toggleExamAnswer("A", multiple = true) // 1/2 -> 2.0
                QuestionType.WORD_BANK -> {
                    repository.updateExamWordBankAnswer(0, "C") // hit
                    repository.updateExamWordBankAnswer(1, "B") // miss -> 1/2 -> 2.0
                }
                QuestionType.ORDERING -> {
                    repository.toggleExamOrderingAnswer("A")
                    repository.toggleExamOrderingAnswer("B")
                    repository.toggleExamOrderingAnswer("C") // wrong order -> 0.0
                }
                QuestionType.MATCHING -> {
                    repository.updateExamMatchingAnswer(0, "B") // hit
                    repository.updateExamMatchingAnswer(1, "B") // miss -> 1/2 -> 2.0
                }
                QuestionType.READING -> {
                    repository.updateExamReadingSubAnswer(0, listOf("A")) // hit
                    repository.updateExamReadingSubAnswer(1, listOf("A")) // wrong judge -> 1/2 -> 3.0
                }
                else -> {}
            }
        }
        repository.submitExam()
        assertTrue(repository.examFinished)
        val record = repository.studyRecords.first()
        assertEquals(20.0, record.totalScore ?: -1.0, 1e-6)
        assertEquals(9.0, record.earnedScore ?: -1.0, 1e-6)
    }

    @Test
    fun practiceInteractiveMutatorsEvaluateAndRecordCorrectly() {
        val questions = extendedBankQuestions()
        repository.importBank(context, "扩展练习交互", questions)
        repository.setPracticeReciteModeEnabled(context, false)
        repository.setPracticeOptionShuffleEnabled(context, false)

        assertTrue(
            repository.startPracticeSession(
                questionCount = questions.size,
                allowedTypes = QuestionType.entries.toSet(),
                randomize = false
            )
        )

        // Q0: INDEFINITE partial credit in practice
        assertEquals(QuestionType.INDEFINITE, repository.currentPracticeQuestion()?.type)
        repository.toggleAnswer("A", multiple = true)
        val indResult = repository.submitPracticeQuestion()!!
        assertFalse(indResult.correct)
        assertEquals(0.5, indResult.scoreFraction, 1e-6)

        // Q1: WORD_BANK full match
        repository.goToPracticeQuestion(1)
        repository.updatePracticeWordBankAnswer(0, "C")
        repository.updatePracticeWordBankAnswer(1, "A")
        assertTrue(repository.submitPracticeQuestion()!!.correct)

        // Q2: ORDERING exact sequence
        repository.goToPracticeQuestion(2)
        repository.togglePracticeOrderingAnswer("C")
        repository.togglePracticeOrderingAnswer("A")
        repository.togglePracticeOrderingAnswer("B")
        assertTrue(repository.submitPracticeQuestion()!!.correct)
    }
}
