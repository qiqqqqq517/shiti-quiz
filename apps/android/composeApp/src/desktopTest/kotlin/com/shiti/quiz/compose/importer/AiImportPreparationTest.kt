package com.shiti.quiz.compose.importer

import com.shiti.quiz.ai.AiRefactorResult
import com.shiti.quiz.importer.assets.QuestionImageMarker
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiImportPreparationTest {
    private val marker = QuestionImageMarker.canonical("img_0001")
    private val image = ExtractedImportImage(marker, QuestionImage(localPath = "/assets/question.png", width = 1, height = 1))

    @Test fun recognizedQuestionsKeepTheirExtractedImages() {
        val generated = result(questions = listOf(question("图中是什么？ $marker")))
        val prepared = AiImportPreparation.prepare(generated, listOf(image))
        assertEquals("/assets/question.png", prepared.questions.single().images.single().localPath)
        assertFalse(prepared.questions.single().question.contains("img_0001"))
    }

    @Test fun refactoredCleanTextIsParsedAndKeepsImages() {
        val generated = result(usable = false, cleanedText = "1. 图中是什么？ $marker\nA. 圆形\nB. 方形\n答案：A")
        val prepared = AiImportPreparation.prepare(generated, listOf(image))
        assertEquals("/assets/question.png", prepared.questions.single().images.single().localPath)
        assertEquals(listOf("A"), prepared.questions.single().answer)
    }

    @Test fun unusableStructuredQuestionsCannotReplaceTheCurrentDraft() {
        val generated = result(questions = listOf(question("不应采用的题目")), usable = false)
        assertFailsWith<IllegalArgumentException> { AiImportPreparation.prepare(generated, emptyList()) }
    }

    @Test fun unusableStructuredQuestionsPreferValidatedTextFallback() {
        val generated = result(questions = listOf(question("不应采用的题目")), usable = false,
            cleanedText = "1. 有效问题？\nA. 是\nB. 否\n答案：B")
        val prepared = AiImportPreparation.prepare(generated, emptyList())
        assertTrue(prepared.questions.single().question.contains("有效问题"))
        assertEquals(listOf("B"), prepared.questions.single().answer)
    }

    private fun question(text: String) = Question(type = QuestionType.SHORT, question = text, answer = listOf("圆形"))
    private fun result(questions: List<Question> = emptyList(), usable: Boolean = true, cleanedText: String? = null) =
        AiRefactorResult("structured", cleanedText, null, questions, listOf("请人工核对"), structuredUsable = usable)
}
