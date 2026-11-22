package com.shiti.quiz.ui.screens

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.shiti.quiz.importer.assets.ExtractedImportImage
import com.shiti.quiz.importer.model.ImportDiagnostics
import com.shiti.quiz.importer.model.ImportResult
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import org.junit.Assert.*
import org.junit.Test

class ImportDraftStateTest {
    @Test fun retainedActivityStorePreservesEditedImportAndImageAssignments() {
        val retained = ViewModelStore()
        fun owner() = object : ViewModelStoreOwner { override val viewModelStore = retained }
        try {
            val draft = ViewModelProvider(owner(), ViewModelProvider.NewInstanceFactory())[ImportDraftState::class.java]
            val question = Question(id = "edited", type = QuestionType.SHORT, question = "手工核对后的题干")
            draft.rawText.value = "原文"
            draft.answerText.value = "答案"
            draft.importedImages.value = listOf(ExtractedImportImage("[[QIMG:1]]", QuestionImage(localPath = "/fixture.png")))
            draft.importedImageAssignments.value = mapOf("[[QIMG:1]]" to 0)
            draft.ocrImportActive.value = true
            draft.editableQuestions.value = listOf(question)
            draft.importResult.value = ImportResult(listOf(question), "fixture", emptyList(), ImportDiagnostics())
            draft.reviewMode.value = true
            draft.newBankName.value = "人工题库名"
            // 离开导入页去配置、或 Activity 重建后，新的 owner 复用框架保留的 ViewModelStore。
            val reopened = ViewModelProvider(owner(), ViewModelProvider.NewInstanceFactory())[ImportDraftState::class.java]
            assertSame(draft, reopened)
            assertEquals("原文", reopened.rawText.value)
            assertEquals("答案", reopened.answerText.value)
            assertEquals(listOf(question), reopened.editableQuestions.value)
            assertEquals(1, reopened.importedImages.value.size)
            assertEquals(mapOf("[[QIMG:1]]" to 0), reopened.importedImageAssignments.value)
            assertTrue(reopened.reviewMode.value)
            assertEquals("人工题库名", reopened.newBankName.value)
            reopened.clear()
            assertTrue(reopened.editableQuestions.value.isEmpty())
            assertTrue(reopened.importedImages.value.isEmpty())
            assertEquals("", reopened.rawText.value)
            assertFalse(reopened.ocrImportActive.value)
        } finally { retained.clear() }
    }
}
