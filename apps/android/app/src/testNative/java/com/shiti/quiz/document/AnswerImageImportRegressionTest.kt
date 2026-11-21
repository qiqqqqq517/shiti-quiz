package com.shiti.quiz.document

import com.shiti.quiz.cloud.mineru.MinerUResultDecoder
import com.shiti.quiz.importer.assets.QuestionImageBinder
import com.shiti.quiz.importer.assets.QuestionImageMarker
import com.shiti.quiz.importer.assets.ExtractedImportImage
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.parser.QuizImportParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AnswerImageImportRegressionTest {
    @Test
    fun imageOnlyReferenceAnswerBindsItsImageAndRemovesTheInternalMarker() {
        val question = importAnswer { marker -> "参考答案：\n$marker" }

        assertEquals("answer-figure", question.images.single().id)
        assertEquals(emptyList<String>(), question.answer)
    }

    @Test
    fun referenceAnswerKeepsTextAroundItsImage() {
        val question = importAnswer { marker -> "参考答案：如下图所示。\n$marker\n元件之间保持串联。" }

        assertEquals("answer-figure", question.images.single().id)
        val answer = question.answer.single()
        assertEquals("如下图所示。\n元件之间保持串联。", answer)
        assertFalse(answer.contains("SHITI_IMAGE"))
    }

    private fun importAnswer(answer: (String) -> String): com.shiti.quiz.importer.model.Question {
        val marker = QuestionImageMarker.canonical("img_0001")
        val fixture = ExtractedImportImage(
            marker,
            QuestionImage(id = "answer-figure", localPath = "fixture/answer.png", order = 1)
        )
        val draft = MinerUResultDecoder.decodeMarkdown("1. 简答题：画出电路示意图。\n${answer(marker)}")
        val parsed = QuizImportParser.parseStandardText(draft.importText)
        val attached = QuestionImageBinder.attach(parsed, listOf(fixture))
        return DocumentImageBinding.applyAssignments(attached, listOf(fixture), emptyMap()).questions.single()
    }
}
