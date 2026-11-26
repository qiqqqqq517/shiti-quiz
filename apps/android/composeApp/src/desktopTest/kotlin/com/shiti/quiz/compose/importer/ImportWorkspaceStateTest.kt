package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.model.ImportDiagnostics
import com.shiti.quiz.importer.model.ImportResult
import com.shiti.quiz.importer.model.ImportWarning
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.WarningLevel
import com.shiti.quiz.importer.validate.ImportValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImportWorkspaceStateTest {
    @Test
    fun revalidationReplacesEditedQuestionIssuesAndKeepsGlobalParserHints() {
        val invalid = Question(id = "q1", number = "1", type = QuestionType.SINGLE, question = "题干")
        val parserHint = ImportWarning(WarningLevel.WARNING, message = "答案文件有未匹配题号")
        val state = ImportWorkspaceState()
        state.setParsed(ImportResult(
            questions = listOf(invalid),
            strategyName = "test",
            warnings = ImportValidator.validate(listOf(invalid)) + parserHint,
            diagnostics = ImportDiagnostics()
        ))

        assertTrue(state.warnings.any { it.level == WarningLevel.ERROR })
        assertTrue(state.warnings.contains(parserHint))

        val corrected = invalid.copy(
            options = listOf(Option("A", "选项 A"), Option("B", "选项 B")),
            answer = listOf("A")
        )
        state.updateQuestions(listOf(corrected), invalid.number)

        assertTrue(state.needsRevalidation)
        state.revalidate()

        assertFalse(state.needsRevalidation)
        assertFalse(state.warnings.any { it.level == WarningLevel.ERROR })
        assertEquals(listOf(parserHint), state.warnings)
    }

    @Test
    fun anomalyFilterCanBeUsedWithoutChangingTheStoredQuestionList() {
        val questions = listOf(
            Question(id = "q1", number = "1", type = QuestionType.SINGLE, question = "题干 1"),
            Question(id = "q2", number = "2", type = QuestionType.SINGLE, question = "题干 2")
        )
        val state = ImportWorkspaceState()
        state.setParsed(ImportResult(questions, "test", emptyList(), ImportDiagnostics()))
        state.onlyAnomalies = true

        assertEquals(questions, state.questions)
        assertEquals(2, state.warnings.map { it.questionNumber }.distinct().size)
    }
}
