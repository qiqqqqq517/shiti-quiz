package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.assets.QuestionImageBinder
import com.shiti.quiz.ai.AiRefactorResult
import com.shiti.quiz.importer.model.ImportDiagnostics
import com.shiti.quiz.importer.model.ImportResult
import com.shiti.quiz.importer.model.ImportWarning
import com.shiti.quiz.importer.model.WarningLevel
import com.shiti.quiz.importer.parser.QuizImportParser

/** AI 识别和重构沿用普通导入的图片绑定与核对流程。 */
object AiImportPreparation {
    fun prepare(generated: AiRefactorResult, images: List<ExtractedImportImage>): ImportResult {
        val parsed = if (generated.structuredUsable && generated.questions.isNotEmpty()) {
            ImportResult(generated.questions, "AI 结构化识别", emptyList(), ImportDiagnostics(
                blockCount = generated.questions.size,
                candidateCount = generated.questions.size,
                answeredCount = generated.questions.count { it.answer.isNotEmpty() || it.blankAnswers.any(List<String>::isNotEmpty) }
            ))
        } else {
            val text = generated.cleanedText.orEmpty().trim()
            require(text.isNotBlank()) { "AI 未返回可用题目，原有核对草稿已保留。请检查结构化校验提示或重新识别。" }
            val answers = generated.cleanedAnswerText.orEmpty().trim()
            if (answers.isBlank()) QuizImportParser.parseStandardText(text) else QuizImportParser.parseDualText(text, answers)
        }
        require(parsed.questions.isNotEmpty()) { "AI 整理后的正文未解析出题目，原有核对草稿已保留。" }
        val notes = (generated.notes + generated.structuredValidationIssues.map { "结构化校验：$it" }).distinct()
        return QuestionImageBinder.attach(parsed.copy(
            warnings = parsed.warnings + notes.map { ImportWarning(WarningLevel.WARNING, message = it) },
            diagnostics = parsed.diagnostics.copy(notes = parsed.diagnostics.notes + notes)
        ), images)
    }
}
