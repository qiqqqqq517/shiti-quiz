package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.compose.importer.ExtractedImportImage
import com.shiti.quiz.compose.importer.ImportedContent
import com.shiti.quiz.importer.model.QuestionImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DocumentReviewEditingTest {
    @Test fun standaloneAnswerHeadingRoundTripsWithoutSplittingInlineAnswers() {
        val original = "1. 第一题\n答案：A\n2. 第二题\n\n参考答案\n\n1.A 2.B"
        val split = splitDocumentReviewText(original)
        assertEquals("1. 第一题\n答案：A\n2. 第二题", split.questions)
        assertEquals("1.A 2.B", split.answers)
        assertEquals(original, joinDocumentReviewText(split.questions, split.answers))
        assertEquals("1. 题目\n答案：A", splitDocumentReviewText("1. 题目\n答案：A").questions)
    }

    @Test fun reorderingKeepsImageIdentityAndFilePathsWithoutCopyingAssets() {
        val original = fixture()
        val reordered = moveDocumentReviewImage(original, "[img:second]", -1)
        assertEquals(listOf("second", "first"), reordered.images.map { it.image.id })
        assertEquals(listOf(0, 1), reordered.images.map { it.image.order })
        assertEquals(original.images.map { it.image.localPath }.toSet(), reordered.images.map { it.image.localPath }.toSet())
        assertEquals(original.text, reordered.text)
    }

    @Test fun bindingMovesTheMarkerAndRejectsAmbiguousQuestionNumbers() {
        val original = fixture()
        val updated = bindDocumentReviewImage(original, "[img:first]", "2")
        assertEquals(1, Regex(Regex.escape("[img:first]")).findAll(updated.text).count())
        assertTrue(updated.text.contains("2. 第二题\n[img:first]"))
        assertEquals(original.images, updated.images)
        assertFailsWith<IllegalArgumentException> { bindDocumentReviewImage(original, "[img:first]", "9") }
        assertFailsWith<IllegalArgumentException> { bindDocumentReviewImage(original.copy(text = original.text + "\n2. 重复题号"), "[img:first]", "2") }
    }

    private fun fixture() = ImportedContent("1. 第一题\n[img:first]\n2. 第二题\n[img:second]", listOf(
        ExtractedImportImage("[img:first]", QuestionImage(id = "first", localPath = "one.png", order = 0)),
        ExtractedImportImage("[img:second]", QuestionImage(id = "second", localPath = "two.png", order = 1))
    ))
}
