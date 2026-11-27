package com.shiti.quiz.ui.screens

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.parser.AnswerTokenParser

/** Slot answers are a sequence: repeated option keys identify distinct blanks or pairs. */
internal fun parseSlotAnswerSequence(raw: String, optionKeys: List<String>): List<String> =
    AnswerTokenParser.parseSlotAnswers(raw.replace('|', ' '), optionKeys)

/** Review and import use the same option-aware answer parser as the bank editor. */
internal fun parseReviewedQuestionAnswer(raw: String, type: QuestionType, options: List<Option>): List<String> {
    if (type == QuestionType.CLOZE) return listOf(raw.trim()).filter(String::isNotBlank)
    val parsed = parseBankEditorAnswer(raw, type, options)
    if (type in setOf(QuestionType.BLANK, QuestionType.SHORT, QuestionType.JUDGE)) return parsed
    val keys = options.map { it.key.trim().uppercase() }.toSet()
    return parsed.takeIf { answer -> answer.all { it in keys } }.orEmpty()
}

/** Missing reference answers remain editable; incomplete option text cannot be saved silently. */
internal fun validateQuestionEditorDraft(question: Question): String? {
    if (question.question.isBlank()) return "请填写题干。"
    fun blankError(stem: String, groups: List<List<String>>): String? {
        if (groups.isEmpty()) return null
        val normalized = MultiBlankSupport.normalizeGroups(groups)
        if (normalized.any { it.isNotEmpty() } && normalized.any { it.isEmpty() }) {
            return "请补全每个题空的答案，或清空整组参考答案。"
        }
        val count = MultiBlankSupport.countExplicitBlanks(stem)
        return if (count > 0 && groups.size != count) "题干有 $count 个题空，请配置对应数量的答案。" else null
    }
    fun optionError(options: List<Option>): String? = when {
        options.size < 2 -> "请至少保留两个选项。"
        options.any { it.key.isBlank() || it.text.isBlank() } -> "请补全选项标记和内容，或移除空选项。"
        options.map { it.key.trim().uppercase() }.distinct().size != options.size -> "选项标记不能重复。"
        else -> null
    }
    fun judgeOptionError(options: List<Option>): String? {
        if (options.isEmpty()) return null
        val keys = options.map { it.key.trim().uppercase() }.toSet()
        return if (options.size != 2 || keys != setOf("A", "B")) "判断题只允许 A 正确、B 错误两个选项。" else null
    }
    fun answerOutsideOptions(answers: List<String>, options: List<Option>): String? {
        val keys = options.map { it.key.trim().uppercase() }.toSet()
        if (keys.isEmpty()) return null
        return if (answers.any { it.trim().isNotEmpty() && it.trim().uppercase() !in keys })
            "答案必须是现有选项标记。" else null
    }
    val optionTypes = QuestionTypeSupport.optionSelectionTypes - QuestionType.JUDGE +
        setOf(QuestionType.ORDERING, QuestionType.WORD_BANK, QuestionType.MATCHING)
    if (question.type in optionTypes || (question.type == QuestionType.JUDGE && question.options.isNotEmpty())) {
        optionError(question.options)?.let { return it }
    }
    if (question.type == QuestionType.JUDGE) judgeOptionError(question.options)?.let { return it }
    if (question.type == QuestionType.MATCHING) {
        answerOutsideOptions(question.answer, question.options)?.let { return it }
    }
    if (question.type == QuestionType.BLANK) blankError(question.question, question.blankAnswers)?.let { return it }
    if (question.type == QuestionType.CLOZE) {
        if (question.clozeItems.isEmpty()) return "请至少添加一个完形题空。"
        if (question.clozeItems.map { it.number }.distinct().size != question.clozeItems.size) return "完形题空编号不能重复。"
        question.clozeItems.forEach { item ->
            optionError(item.options)?.let { return "第 ${item.number} 空：$it" }
            if (item.answer.isNotBlank() && item.options.none { it.key.equals(item.answer, true) }) {
                return "第 ${item.number} 空的答案必须是现有选项标记。"
            }
        }
    }
    if (question.type == QuestionType.READING && question.subQuestions.isEmpty()) return "请至少添加一道阅读小题。"
    question.subQuestions.forEachIndexed { index, sub ->
        val label = sub.number.ifBlank { (index + 1).toString() }
        if (sub.question.isBlank()) return "第 $label 小题：请填写题干。"
        if (question.type != QuestionType.MATCHING && (sub.type in optionTypes || (sub.type == QuestionType.JUDGE && sub.options.isNotEmpty()))) {
            optionError(sub.options)?.let { return "第 $label 小题：$it" }
        }
        if (sub.type == QuestionType.JUDGE) judgeOptionError(sub.options)?.let { return "第 $label 小题：$it" }
        if (question.type == QuestionType.MATCHING) {
            answerOutsideOptions(sub.answer, question.options)?.let { return "第 $label 小题：$it" }
        }
        if (sub.type == QuestionType.BLANK) {
            blankError(sub.question, sub.blankAnswers)?.let { return "第 $label 小题：$it" }
        }
    }
    return null
}
