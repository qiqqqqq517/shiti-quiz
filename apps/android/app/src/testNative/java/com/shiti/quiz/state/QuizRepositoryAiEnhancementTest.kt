package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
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
class QuizRepositoryAiEnhancementTest {
    private val repository = QuizRepository
    private val context get() = RuntimeEnvironment.getApplication()
    private val original = Question(
        id = "same", number = "7", type = QuestionType.SINGLE,
        question = "保留题干\n  第二行", options = listOf(Option("A", "甲"), Option("B", "乙")),
        answer = listOf("A"), images = listOf(QuestionImage("image", "source.png", "原图.png")),
        score = 2.0, subject = "数学", source = "原始资料", version = 4
    )

    @Before fun setUp() = repository.resetForTesting()
    @After fun tearDown() = repository.resetForTesting()

    @Test fun appliesOnlyToTheRequestedBankAndPreservesUnchangedFields() {
        val other = original.copy(question = "乙库同 ID 的题")
        val sibling = original.copy(id = "sibling", question = "同库另一题")
        repository.banks.addAll(listOf(
            QuizBank("one", "甲库", listOf(original, sibling)),
            QuizBank("two", "乙库", listOf(other))
        ))
        val proposal = original.copy(analysis = "新解析", knowledgePoints = listOf("函数"), tags = listOf("基础"))

        assertTrue(repository.updateQuestionIfUnchanged(context, "one", original, proposal))

        assertEquals(proposal.copy(version = 5), repository.banks.first().questions.first())
        assertEquals(sibling, repository.banks.first().questions[1])
        assertEquals(other, repository.banks[1].questions.single())
        assertFalse(repository.updateQuestionIfUnchanged(context, "one", original, proposal.copy(analysis = "迟到结果")))
    }

    @Test fun rejectsContentChangesEvenWhenTheVersionWasNotIncremented() {
        val changed = original.copy(images = listOf(original.images.single().copy(localPath = "new-image.png")))
        repository.banks.add(QuizBank("one", "甲库", listOf(changed)))

        assertFalse(repository.updateQuestionIfUnchanged(context, "one", original, original.copy(analysis = "旧图的解析")))

        assertEquals(changed, repository.banks.single().questions.single())
    }

    @Test fun rejectsMissingSourcesAndChangedQuestionIdentity() {
        repository.banks.add(QuizBank("one", "甲库", listOf(original)))
        assertFalse(repository.updateQuestionIfUnchanged(context, "missing", original, original.copy(analysis = "解析")))
        assertFalse(repository.updateQuestionIfUnchanged(context, "one", original, original.copy(id = "new-id")))
        assertEquals(original, repository.banks.single().questions.single())
    }

    @Test fun metadataAndAnalysisUpdatesPreserveSubmittedPracticeAndLinkedSnapshots() {
        repository.banks.add(QuizBank("one", "甲库", listOf(original)))
        repository.activeBankId = "one"
        repository.setPracticeBankScope(context, "one")
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("B", multiple = false)
        repository.submitPracticeQuestion()
        repository.favoriteQuestions.add(FavoriteQuestionEntry("one", "甲库", original, 0L))
        val sessionKey = repository.currentPracticeSessionKey()
        val proposal = original.copy(analysis = "新增解析", difficulty = "基础")

        assertTrue(repository.updateQuestionIfUnchanged(context, "one", original, proposal))

        assertEquals(sessionKey, repository.currentPracticeSessionKey())
        assertEquals(1, repository.practiceAnsweredCount())
        assertEquals(listOf("B"), repository.practiceLastResult?.userAnswer)
        assertEquals(false, repository.practiceLastResult?.correct)
        assertEquals(proposal.copy(version = 5), repository.currentPracticeQuestion())
        assertEquals(proposal.copy(version = 5), repository.wrongBook.single().question)
        assertEquals(proposal.copy(version = 5), repository.favoriteQuestions.single().question)
    }

    @Test fun acceptedAnswerCorrectionInvalidatesThePreviousPracticeResult() {
        repository.banks.add(QuizBank("one", "甲库", listOf(original)))
        repository.activeBankId = "one"
        repository.setPracticeBankScope(context, "one")
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("A", multiple = false)
        repository.submitPracticeQuestion()

        assertTrue(repository.updateQuestionIfUnchanged(context, "one", original, original.copy(answer = listOf("B"))))

        assertEquals(listOf("B"), repository.banks.single().questions.single().answer)
        assertEquals(0, repository.practiceAnsweredCount())
    }

    @Test fun savingVariantsKeepsTheOriginalBankAndPracticeSession() {
        repository.banks.add(QuizBank("one", "甲库", listOf(original)))
        repository.activeBankId = "one"
        repository.setPracticeBankScope(context, "one")
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("A", multiple = false)
        repository.submitPracticeQuestion()
        val sessionKey = repository.currentPracticeSessionKey()
        val variant = original.copy(id = "variant", question = "变式题", images = emptyList(), reviewStatus = "ai_draft")

        assertTrue(repository.saveAiVariantBank(context, "one", listOf(variant)))

        assertEquals(2, repository.banks.size)
        assertEquals(original, repository.banks.first().questions.single())
        assertEquals("variant", repository.banks[1].questions.single().id)
        assertEquals("one", repository.activeBankId)
        assertEquals(sessionKey, repository.currentPracticeSessionKey())
        assertEquals(true, repository.practiceLastResult?.correct)
        assertEquals(1, repository.practiceAnsweredCount())
    }

    @Test fun answerCorrectionAlsoInvalidatesGroupPracticeFromANonActiveBank() {
        val other = original.copy(id = "other", question = "乙库题目")
        repository.banks.addAll(listOf(
            QuizBank("one", "甲库", listOf(original), "同组"),
            QuizBank("two", "乙库", listOf(other), "同组")
        ))
        repository.activeBankId = "one"
        repository.setPracticeGroupScope(context, "同组")
        assertTrue(repository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        repository.nextQuestion()
        repository.toggleAnswer("A", multiple = false)
        repository.submitPracticeQuestion()
        assertEquals(1, repository.practiceAnsweredCount())

        assertTrue(repository.updateQuestionIfUnchanged(context, "two", other, other.copy(answer = listOf("B"))))

        assertEquals(0, repository.practiceAnsweredCount())
        assertTrue(repository.practiceQuestions.isEmpty())
    }

    @Test fun rejectsEmptyVariantBatchesWithoutChangingTheCatalog() {
        repository.banks.add(QuizBank("one", "甲库", listOf(original)))
        assertFalse(repository.saveAiVariantBank(context, "one", emptyList()))
        assertEquals(listOf(QuizBank("one", "甲库", listOf(original))), repository.banks.toList())
    }
}
