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
        state.updateQuestions(listOf(corrected), invalid.id)

        assertTrue(state.needsRevalidation)
        state.revalidate()

        assertFalse(state.needsRevalidation)
        assertFalse(state.warnings.any { it.level == WarningLevel.ERROR })
        assertEquals(listOf(parserHint), state.warnings)
    }

    @Test
    fun revalidationClearsOnlyTheEditedQuestionsWarningsEvenWhenChapterNumbersRepeat() {
        val options = listOf(Option("A", "选项 A"), Option("B", "选项 B"))
        val chapterOne = Question(
            id = "chapter-one-q1", number = "1", type = QuestionType.SINGLE, question = "第一章题干",
            options = options, answer = listOf("A"), warnings = listOf("第一章解析提示")
        )
        val chapterTwo = Question(
            id = "chapter-two-q1", number = "1", type = QuestionType.SINGLE, question = "第二章题干",
            options = options, answer = listOf("A"), warnings = listOf("第二章解析提示")
        )
        val state = ImportWorkspaceState()
        state.setParsed(ImportResult(
            questions = listOf(chapterOne, chapterTwo),
            strategyName = "test",
            warnings = ImportValidator.validate(listOf(chapterOne, chapterTwo)),
            diagnostics = ImportDiagnostics()
        ))

        val editedChapterOne = chapterOne.copy(question = "第一章修订题干")
        val latestQuestions = listOf(editedChapterOne, chapterTwo)
        state.updateQuestions(latestQuestions, chapterOne.id)
        state.revalidate()

        assertEquals(latestQuestions.map { it.id }, state.questions.map { it.id })
        assertTrue(state.questions.first().warnings.isEmpty(), "清除校验过的编辑题警告后应写回当前题目列表")
        assertTrue(state.warnings.any { it.message == "第二章解析提示" }, "另一章节同题号的警告必须保留")
        assertFalse(state.warnings.any { it.message == "第一章解析提示" })
    }

    @Test
    fun repeatedSameNumberAndMessageNewErrorStillRequiresSaveReview() {
        val options = listOf(Option("A", "选项 A"), Option("B", "选项 B"))
        val valid = Question(
            id = "first-q1", number = "1", type = QuestionType.SINGLE, question = "第一章正常题",
            options = options, answer = listOf("A")
        )
        val alreadyInvalid = Question(
            id = "second-q1", number = "1", type = QuestionType.SINGLE, question = "第二章已有相同问题",
            answer = listOf("A")
        )
        val state = ImportWorkspaceState()
        state.setParsed(ImportResult(
            questions = listOf(valid, alreadyInvalid),
            strategyName = "test",
            warnings = ImportValidator.validate(listOf(valid, alreadyInvalid)),
            diagnostics = ImportDiagnostics()
        ))
        val newlyInvalid = valid.copy(options = emptyList())
        state.updateQuestions(listOf(newlyInvalid, alreadyInvalid), valid.id)

        assertFalse(state.prepareToSave(), "同号另一题已有同级同消息告警，也不能掩盖本题新错误")
        assertTrue(state.status.contains("再次点击保存"))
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
