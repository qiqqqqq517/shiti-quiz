package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 对应“普通练习→首页→收藏夹→练习收藏题”的真实仓库调用顺序。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AndroidPracticeReplacementWiringRegressionTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Before fun setUp() { QuizRepository.resetForTesting() }
    @After fun tearDown() { QuizRepository.resetForTesting() }

    @Test fun startingFavoritesMustSettleAlreadySubmittedPracticeAnswers() {
        val first = question("first")
        val second = question("second")
        QuizRepository.banks += QuizBank("bank", "测试题库", listOf(first, second))
        QuizRepository.activeBankId = "bank"
        assertTrue(QuizRepository.setPracticeBankScope(context, "bank"))
        assertTrue(QuizRepository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        QuizRepository.toggleAnswer("A", multiple = false)
        QuizRepository.submitPracticeQuestion()
        assertEquals(1, QuizRepository.practiceAnswerResults.size)

        // 底栏切走不会 endPracticeSession，收藏页直接启动新会话。
        QuizRepository.favoriteQuestions += FavoriteQuestionEntry(
            bankId = "bank", bankName = "测试题库", question = second, favoritedAt = 1L
        )
        assertTrue(QuizRepository.startFavoritePractice())

        assertEquals("原来已提交的作答应形成学习记录", 1, QuizRepository.studyRecords.sumOf { it.total })
        assertEquals("second", QuizRepository.currentPracticeQuestion()!!.id)
    }

    private fun question(id: String) = Question(
        id = id, type = QuestionType.SINGLE, question = "题目$id",
        options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A")
    )
}
