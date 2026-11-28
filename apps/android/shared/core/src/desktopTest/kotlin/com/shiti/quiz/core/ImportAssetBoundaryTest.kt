package com.shiti.quiz.core

import com.shiti.quiz.importer.assets.ExtractedImportImage
import com.shiti.quiz.importer.assets.ImportedContent
import com.shiti.quiz.importer.assets.QuestionImageBinder
import com.shiti.quiz.importer.assets.QuestionImageMarker
import com.shiti.quiz.importer.model.ImportDiagnostics
import com.shiti.quiz.importer.model.ImportResult
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** This source set depends only on core, so public asset rules cannot live in importer. */
class ImportAssetBoundaryTest {
    @Test
    fun sharedContentAndImageRulesAreAvailableWithoutDocumentParsers() {
        val image = QuestionImage(id = "image", localPath = "images/question.png")
        val marker = QuestionImageMarker.canonical("img_0001")
        val content = ImportedContent("题干 $marker", listOf(ExtractedImportImage(marker, image)))
        val original = ImportResult(
            questions = listOf(Question(id = "q", type = QuestionType.SINGLE, question = content.text)),
            strategyName = "asset-contract", warnings = emptyList(), diagnostics = ImportDiagnostics()
        )

        val bound = QuestionImageBinder.attach(original, content.images)

        assertEquals("img_0001", QuestionImageMarker.markerId(marker))
        assertEquals("题干", bound.questions.single().question)
        assertEquals(listOf(image), bound.questions.single().images)
        assertEquals("题干 $marker", original.questions.single().question)
    }

    @Test
    fun noImageBindingRetainsOriginalResultAndLegacyMarkerRules() {
        val original = ImportResult(emptyList(), "empty", emptyList(), ImportDiagnostics())

        assertSame(original, QuestionImageBinder.attach(original, emptyList()))
        assertEquals("[[SHITI_IMAGE:img_0002]]", QuestionImageMarker.canonicalize("【SHITI_IMAGE:img_0002】"))
    }
}
