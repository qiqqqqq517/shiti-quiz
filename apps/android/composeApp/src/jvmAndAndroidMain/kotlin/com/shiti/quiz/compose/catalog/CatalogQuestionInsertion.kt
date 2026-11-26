package com.shiti.quiz.compose.catalog

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion

internal fun insertCatalogQuestion(
    current: List<Question>, question: Question, anchorId: String? = null, after: Boolean = true
): List<Question> {
    require(current.none { it.id == question.id }) { "题目 ID 已存在，请重新打开新增窗口。" }
    val position = if (anchorId == null) current.size else {
        val anchor = current.indexOfFirst { it.id == anchorId }
        require(anchor >= 0) { "原题已被移除，请重新选择插入位置。" }
        anchor + if (after) 1 else 0
    }
    return current.toMutableList().apply { add(position, question) }
}

internal fun newCatalogQuestion(current: List<Question>, anchor: Question? = null): Question {
    val type = anchor?.type ?: QuestionType.SINGLE
    val options = when (type) {
        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE,
        QuestionType.WORD_BANK, QuestionType.MATCHING, QuestionType.ORDERING ->
            anchor?.options?.map { Option(it.key, "") }?.takeIf { it.isNotEmpty() }
                ?: ('A'..'D').map { Option(it.toString(), "") }
        QuestionType.JUDGE -> listOf(Option("A", "正确"), Option("B", "错误"))
        else -> emptyList()
    }
    return Question(number = ((current.mapNotNull { it.number.toIntOrNull() }.maxOrNull() ?: current.size) + 1).toString(),
        type = type, question = "", options = options, category = anchor?.category.orEmpty(),
        tags = anchor?.tags.orEmpty(), score = anchor?.score,
        blankAnswers = if (type == QuestionType.BLANK) listOf(emptyList()) else emptyList(),
        clozeItems = if (type == QuestionType.CLOZE) listOf(ClozeItem(1, ('A'..'D').map { Option(it.toString(), "") })) else emptyList(),
        subQuestions = when (type) {
            QuestionType.READING -> listOf(SubQuestion(number = "1", type = QuestionType.SINGLE, question = "", options = ('A'..'D').map { Option(it.toString(), "") }))
            QuestionType.MATCHING -> listOf(SubQuestion(number = "1", type = QuestionType.SINGLE, question = ""))
            else -> emptyList()
        })
}
