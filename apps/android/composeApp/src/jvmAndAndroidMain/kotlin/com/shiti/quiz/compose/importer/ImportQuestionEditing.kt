package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.importer.model.WordBankSupport
import com.shiti.quiz.core.study.AnswerTokenParser

object ImportQuestionEditing {
    fun updateAnswers(question: Question, text: String): Question {
        val values = text.split('；', ';').map(String::trim)
        return when (question.type) {
            QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE -> {
                val normalizedText = text.trim().trim('；', ';').trim()
                val rawAnswer = AnswerTokenParser.parseTextAnswer(normalizedText).firstOrNull().orEmpty()
                val optionKeys = question.options.map { it.key.uppercase() }
                val rangeKeys = expandChoiceRanges(rawAnswer, optionKeys)
                val keys = rangeKeys ?: AnswerTokenParser.parseSlotAnswers(rawAnswer, optionKeys)
                question.copy(answer = keys.ifEmpty { listOf(text.trim()).filter(String::isNotEmpty) })
            }
            QuestionType.JUDGE -> {
                val rawAnswer = text.trim()
                // Keep incomplete English prefixes while the controlled field is being typed.
                val answers = if (rawAnswer.lowercase() in setOf("t", "f")) listOf(rawAnswer)
                else AnswerTokenParser.parseJudgeAnswer(rawAnswer).map {
                    if (it == "正确") "A" else "B"
                }.ifEmpty { listOf(rawAnswer).filter(String::isNotEmpty) }
                question.copy(answer = answers)
            }
            QuestionType.SHORT -> question.copy(answer = listOf(text.trim()).filter(String::isNotEmpty))
            QuestionType.CLOZE -> {
                val answers = ClozeSupport.padAnswers(values, question.clozeItems.size)
                question.copy(answer = answers, clozeItems = question.clozeItems.mapIndexed { index, item -> item.copy(answer = answers[index]) })
            }
            QuestionType.ORDERING -> {
                val seq = AnswerTokenParser.parseOrderedSequence(text, question.options.map { it.key })
                question.copy(answer = seq)
            }
            QuestionType.WORD_BANK -> {
                val keys = parseLetterSequenceTokens(text)
                question.copy(answer = keys)
            }
            QuestionType.MATCHING -> {
                val keys = parseLetterSequenceTokens(text)
                val updatedSubs = question.subQuestions.mapIndexed { idx, sub ->
                    val ans = keys.getOrNull(idx)
                    if (ans.isNullOrBlank()) sub else sub.copy(answer = listOf(ans))
                }
                question.copy(answer = keys, subQuestions = updatedSubs)
            }
            QuestionType.BLANK -> {
                // 每个空用 | 分隔多个可接受答案；分号仅分隔题空，避免编辑时丢失备选。
                val groups = values.map { value -> value.split('|').map(String::trim).filter(String::isNotEmpty) }
                question.copy(answer = groups.mapNotNull { it.firstOrNull() }, blankAnswers = groups)
            }
            else -> question.copy(answer = values.filter(String::isNotEmpty))
        }
    }

    fun updateClozeAnswer(question: Question, index: Int, answer: String): Question {
        require(question.type == QuestionType.CLOZE && index in question.clozeItems.indices)
        val items = question.clozeItems.mapIndexed { itemIndex, item -> if (itemIndex == index) item.copy(answer = answer.trim().uppercase()) else item }
        return question.copy(clozeItems = items, answer = items.map { it.answer })
    }

    fun updateSubQuestion(question: Question, index: Int, transform: (SubQuestion) -> SubQuestion): Question {
        require(index in question.subQuestions.indices)
        val updatedSubs = question.subQuestions.mapIndexed { i, old -> if (i == index) transform(old) else old }
        val updatedAnswers = when (question.type) {
            QuestionType.READING -> updatedSubs.map { ReadingSupport.encodeSubAnswer(it.answer) }
            QuestionType.MATCHING -> updatedSubs.map { it.answer.firstOrNull().orEmpty() }
            else -> question.answer
        }
        return question.copy(subQuestions = updatedSubs, answer = updatedAnswers)
    }

    private fun expandChoiceRanges(raw: String, optionKeys: List<String>): List<String>? {
        val range = Regex("""^([A-Z])\s*[-－–—~～至到]\s*([A-Z])$""").matchEntire(raw.trim().uppercase()) ?: return null
        val start = range.groupValues[1].first()
        val end = range.groupValues[2].first()
        if (start > end) return emptyList()
        val expanded = (start..end).map { it.toString() }
        return expanded.takeIf { it.all { key -> key in optionKeys } } ?: emptyList()
    }

    private fun parseLetterSequenceTokens(text: String): List<String> {
        val clean = text.trim()
        if (clean.isBlank()) return emptyList()
        val compact = clean.uppercase().replace(Regex("""[\s,，、;；/\\→\->]+"""), "")
        if (Regex("""^[A-Z]{1,30}$""").matches(compact)) {
            return compact.map(Char::toString)
        }
        return clean.split(Regex("""[\s,，、;；/\\]+"""))
            .flatMap { token ->
                val upper = token.trim().uppercase()
                if (Regex("""^[A-Z]{2,30}$""").matches(upper)) upper.map(Char::toString)
                else listOfNotNull(upper.takeIf { it.isNotBlank() })
            }
    }
}