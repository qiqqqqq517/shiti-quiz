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
        return question.copy(answer = values.filter(String::isNotEmpty),
            blankAnswers = if (question.type == QuestionType.BLANK) values.map { if (it.isEmpty()) emptyList() else listOf(it) } else question.blankAnswers)
    }

    fun updateClozeAnswer(question: Question, index: Int, answer: String): Question {
        require(question.type == QuestionType.CLOZE && index in question.clozeItems.indices)
        val items = question.clozeItems.mapIndexed { itemIndex, item -> if (itemIndex == index) item.copy(answer = answer.trim().uppercase()) else item }
        return question.copy(clozeItems = items, answer = items.map { it.answer })
    }
}
