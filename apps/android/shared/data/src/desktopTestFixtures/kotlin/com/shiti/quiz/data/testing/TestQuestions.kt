package com.shiti.quiz.data.testing

import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType

fun singleChoice(id: String, text: String = "题干", answer: String = "A", optionCount: Int = 4): Question =
    Question(
        id = id,
        type = QuestionType.SINGLE,
        question = text,
        answer = listOf(answer),
        options = (0 until optionCount).map { index ->
            val key = ('A' + index).toString()
            Option(key = key, text = "选项$key")
        }
    )

fun ref(bankId: String = "bank", bankName: String = "题库", question: Question): StudyQuestionRef =
    StudyQuestionRef(bankId, bankName, question = question)
