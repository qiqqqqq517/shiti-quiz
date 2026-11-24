package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType

object ImportQuestionEditing {
    fun updateAnswers(question: Question, text: String): Question {
        val values = text.split('；', ';').map(String::trim)
        if (question.type == QuestionType.CLOZE) {
            val answers = ClozeSupport.padAnswers(values, question.clozeItems.size)
            return question.copy(answer = answers, clozeItems = question.clozeItems.mapIndexed { index, item -> item.copy(answer = answers[index]) })
        }
        if (question.type == QuestionType.BLANK) {
            // 每个空用 | 分隔多个可接受答案；分号仅分隔题空，避免编辑时丢失备选。
            val groups = values.map { value -> value.split('|').map(String::trim).filter(String::isNotEmpty) }
            return question.copy(answer = groups.mapNotNull { it.firstOrNull() }, blankAnswers = groups)
        }
        return question.copy(answer = values.filter(String::isNotEmpty))
    }

    fun updateClozeAnswer(question: Question, index: Int, answer: String): Question {
        require(question.type == QuestionType.CLOZE && index in question.clozeItems.indices)
        val items = question.clozeItems.mapIndexed { itemIndex, item -> if (itemIndex == index) item.copy(answer = answer.trim().uppercase()) else item }
        return question.copy(clozeItems = items, answer = items.map { it.answer })
    }
}
