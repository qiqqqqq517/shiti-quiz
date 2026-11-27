package com.shiti.quiz.compose.catalog

import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.importer.parser.AnswerTokenParser

/** Keep positional answers intact, and leave unknown keys visible for save-time validation. */
internal fun parseEditorAnswer(type: QuestionType, text: String, optionKeys: List<String>): List<String> {
    val raw = text.trim()
    if (raw.isEmpty()) return emptyList()
    if (type == QuestionType.SHORT) return listOf(raw)
    if (type == QuestionType.JUDGE) return AnswerTokenParser.parseJudgeAnswer(raw).map {
        if (it == "正确") "A" else "B"
    }.ifEmpty { listOf(raw) }
    if (type in setOf(QuestionType.WORD_BANK, QuestionType.MATCHING)) {
        return AnswerTokenParser.parseSlotAnswers(raw, optionKeys).ifEmpty { listOf(raw) }
    }
    val keys = optionKeys.map { it.trim().uppercase() }
    val tokens = raw.uppercase().split(Regex("[\\s,，、;；/\\\\→\\->－—]+"))
        .filter(String::isNotBlank).flatMap { value ->
            if (keys.all { it.length == 1 } && value.length > 1 && value.all { it in 'A'..'Z' }) value.map(Char::toString)
            else listOf(value)
        }
    return if (type in setOf(QuestionType.WORD_BANK, QuestionType.MATCHING, QuestionType.ORDERING)) tokens else tokens.distinct()
}

internal fun editorSubAnswerText(sub: SubQuestion): String = when (sub.type) {
    QuestionType.BLANK -> sub.blankAnswers.takeIf { it.isNotEmpty() }?.joinToString("；") { it.joinToString(" | ") }
        ?: sub.answer.joinToString("；")
    QuestionType.SHORT -> sub.answer.joinToString("\n\n")
    else -> sub.answer.joinToString("、")
}

internal fun applyEditorSubAnswer(sub: SubQuestion, raw: String): SubQuestion {
    if (sub.type == QuestionType.BLANK) {
        val groups = raw.split('；', ';').map { part -> part.split('|').map(String::trim).filter(String::isNotBlank).distinct() }
            .dropLastWhile { it.isEmpty() }
        return sub.copy(blankAnswers = groups, answer = groups.map { it.firstOrNull().orEmpty() })
    }
    return sub.copy(answer = parseEditorAnswer(sub.type, raw, sub.options.map { it.key }), blankAnswers = emptyList())
}

/** Converting a flat matching sequence must materialize every position, including repeats. */
internal fun addEditorMatchingItem(question: Question, answerText: String): Question {
    val converted = if (question.subQuestions.isEmpty()) {
        parseEditorAnswer(QuestionType.MATCHING, answerText, question.options.map { it.key }).mapIndexed { index, answer ->
            SubQuestion(number = (index + 1).toString(), type = QuestionType.SINGLE, question = "", answer = listOf(answer))
        }
    } else emptyList()
    val subs = if (converted.isNotEmpty()) converted else question.subQuestions + SubQuestion(
        number = (question.subQuestions.size + 1).toString(), type = QuestionType.SINGLE, question = ""
    )
    return question.copy(subQuestions = subs, answer = subs.map { it.answer.firstOrNull().orEmpty() })
}
