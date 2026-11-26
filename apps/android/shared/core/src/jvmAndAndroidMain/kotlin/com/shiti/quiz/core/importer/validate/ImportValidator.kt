package com.shiti.quiz.importer.validate

import com.shiti.quiz.importer.assets.QuestionImageMarker
import com.shiti.quiz.importer.model.ImportWarning
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.OrderingSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.WarningLevel
import com.shiti.quiz.importer.model.WordBankSupport

object ImportValidator {
    fun validate(questions: List<Question>): List<ImportWarning> {
        val warnings = mutableListOf<ImportWarning>()

        questions.forEach { question ->
            question.warnings.forEach { message ->
                warnings += ImportWarning(WarningLevel.WARNING, question.number, message)
            }
            if (question.question.isBlank()) {
                warnings += ImportWarning(WarningLevel.ERROR, question.number, "题干为空")
            }

            when (question.type) {
                QuestionType.SINGLE -> {
                    if (question.options.size < 2 && !isImageChoiceQuestion(question)) warnings += ImportWarning(WarningLevel.ERROR, question.number, "单选题缺少足够选项")
                    if (question.answer.isEmpty()) warnings += ImportWarning(WarningLevel.WARNING, question.number, "单选题未识别到答案")
                    if (question.answer.size > 1) warnings += ImportWarning(WarningLevel.ERROR, question.number, "单选题出现多个答案")
                    validateChoiceAnswer(question, warnings)
                }

                QuestionType.MULTIPLE -> {
                    if (question.options.size < 2 && !isImageChoiceQuestion(question)) warnings += ImportWarning(WarningLevel.ERROR, question.number, "多选题缺少足够选项")
                    if (question.answer.isEmpty()) warnings += ImportWarning(WarningLevel.WARNING, question.number, "多选题未识别到答案")
                    validateChoiceAnswer(question, warnings)
                }

                QuestionType.INDEFINITE -> {
                    if (question.options.size < 2 && !isImageChoiceQuestion(question)) warnings += ImportWarning(WarningLevel.ERROR, question.number, "不定项选择题缺少足够选项")
                    if (question.answer.isEmpty()) warnings += ImportWarning(WarningLevel.WARNING, question.number, "不定项选择题未识别到答案")
                    validateChoiceAnswer(question, warnings)
                }

                QuestionType.JUDGE -> {
                    if (question.options.size < 2) warnings += ImportWarning(WarningLevel.WARNING, question.number, "判断题缺少对/错选项，已尝试自动补全")
                    if (question.answer.isEmpty()) warnings += ImportWarning(WarningLevel.WARNING, question.number, "判断题未识别到答案")
                    if (question.answer.any { !isValidJudgeAnswer(it) }) warnings += ImportWarning(WarningLevel.WARNING, question.number, "判断题答案不是标准对/错标记")
                }

                QuestionType.CLOZE -> {
                    if (question.clozeItems.size < 2) warnings += ImportWarning(WarningLevel.ERROR, question.number, "完形填空缺少有效空位")
                    question.clozeItems.forEach { item ->
                        val keys = item.options.map { it.key.uppercase() }
                        if (!keys.containsAll(listOf("A", "B", "C", "D")) || keys.size != keys.distinct().size || item.options.any { it.text.isBlank() }) warnings += ImportWarning(WarningLevel.ERROR, question.number, "第${item.number}空选项不完整")
                        if (item.answer.isBlank()) warnings += ImportWarning(WarningLevel.WARNING, question.number, "第${item.number}空缺少答案")
                        else if (item.answer.uppercase() !in keys) warnings += ImportWarning(WarningLevel.ERROR, question.number, "第${item.number}空答案不在选项内")
                    }
                }

                QuestionType.WORD_BANK -> {
                    if (question.options.size < 2) warnings += ImportWarning(WarningLevel.ERROR, question.number, "选词填空缺少候选词/句选项")
                    val slots = WordBankSupport.slotCount(question)
                    if (slots < 1) warnings += ImportWarning(WarningLevel.ERROR, question.number, "选词填空缺少题空或对应答案")
                    if (question.answer.isEmpty()) warnings += ImportWarning(WarningLevel.WARNING, question.number, "选词填空未识别到答案")
                    else if (slots > 0 && question.answer.size != slots) {
                        warnings += ImportWarning(WarningLevel.WARNING, question.number, "选词填空检测到${slots}个空位，当前有${question.answer.size}个答案")
                    }
                    validateChoiceAnswer(question, warnings)
                }

                QuestionType.READING -> {
                    if (question.subQuestions.isEmpty()) {
                        warnings += ImportWarning(WarningLevel.ERROR, question.number, "阅读/材料题缺少小题")
                    } else {
                        question.subQuestions.forEachIndexed { idx, sub ->
                            val subNum = sub.number.ifBlank { (idx + 1).toString() }
                            if (sub.question.isBlank() && sub.options.isEmpty()) {
                                warnings += ImportWarning(WarningLevel.ERROR, question.number, "第${subNum}小题内容为空")
                            }
                            if (sub.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE) && sub.options.size < 2) {
                                warnings += ImportWarning(WarningLevel.ERROR, question.number, "第${subNum}小题缺少足够选项")
                            }
                            if (sub.answer.isEmpty() && !MultiBlankSupport.hasStructuredAnswers(ReadingSupport.subQuestionToLeafQuestion(sub, idx))) {
                                warnings += ImportWarning(WarningLevel.WARNING, question.number, "第${subNum}小题缺少答案")
                            }
                            if (sub.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE) && sub.options.isNotEmpty() && sub.answer.isNotEmpty()) {
                                val keys = sub.options.map { it.key.uppercase() }.toSet()
                                if (sub.answer.any { it.uppercase() !in keys }) {
                                    warnings += ImportWarning(WarningLevel.WARNING, question.number, "第${subNum}小题答案不在选项范围内")
                                }
                            }
                        }
                    }
                }

                QuestionType.MATCHING -> {
                    if (question.options.size < 2) warnings += ImportWarning(WarningLevel.ERROR, question.number, "匹配题缺少右侧候选项")
                    val items = MatchingSupport.itemCount(question)
                    if (items < 1) warnings += ImportWarning(WarningLevel.ERROR, question.number, "匹配题缺少待匹配条目")
                    val expected = MatchingSupport.expectedKeys(question)
                    if (expected.isEmpty() || expected.any { it.isBlank() }) {
                        warnings += ImportWarning(WarningLevel.WARNING, question.number, "匹配题存在未配置答案的条目")
                    }
                    val keys = question.options.map { it.key.uppercase() }.toSet()
                    if (keys.isNotEmpty() && expected.any { it.isNotBlank() && it !in keys }) {
                        warnings += ImportWarning(WarningLevel.WARNING, question.number, "匹配题答案不在候选项范围内")
                    }
                }

                QuestionType.ORDERING -> {
                    if (question.options.size < 2) warnings += ImportWarning(WarningLevel.ERROR, question.number, "排序题缺少待排序项")
                    val seq = OrderingSupport.expectedSequence(question)
                    if (seq.size < 2) warnings += ImportWarning(WarningLevel.WARNING, question.number, "排序题未识别到完整顺序答案")
                    val keys = OrderingSupport.validOptionKeys(question)
                    if (keys.isNotEmpty() && seq.any { it !in keys }) {
                        warnings += ImportWarning(WarningLevel.WARNING, question.number, "排序题答案序列包含不存在的选项")
                    }
                }

                QuestionType.BLANK -> {
                    if (MultiBlankSupport.hasStructuredAnswers(question)) {
                        val detectedCount = MultiBlankSupport.countExplicitBlanks(question.question)
                        if (detectedCount > 0 && detectedCount != question.blankAnswers.size) {
                            warnings += ImportWarning(
                                WarningLevel.WARNING,
                                question.number,
                                "题干检测到${detectedCount}个题空，当前配置了${question.blankAnswers.size}组答案，请人工核对"
                            )
                        }
                        if (question.blankAnswers.any { group -> group.none { it.isNotBlank() } }) {
                            warnings += ImportWarning(WarningLevel.WARNING, question.number, "多空填空题存在未配置答案的题空")
                        }
                    } else if (question.answer.isEmpty()) {
                        warnings += ImportWarning(WarningLevel.WARNING, question.number, "主观题未识别到参考答案")
                    }
                }

                QuestionType.SHORT -> {
                    if (question.answer.isEmpty()) warnings += ImportWarning(WarningLevel.WARNING, question.number, "主观题未识别到参考答案")
                }
            }
        }

        return warnings
    }

    private fun isImageChoiceQuestion(question: Question): Boolean {
        if (question.images.isNotEmpty()) return true
        if (QuestionImageMarker.contains(question.question)) return true
        if (QuestionImageMarker.contains(question.analysis)) return true
        return question.options.any { QuestionImageMarker.contains(it.text) }
    }

    private fun validateChoiceAnswer(question: Question, warnings: MutableList<ImportWarning>) {
        if (question.answer.isEmpty() || question.options.isEmpty()) return
        val keys = question.options.map { it.key.uppercase() }.toSet()
        val invalid = question.answer.filterNot { it.uppercase() in keys }
        if (invalid.isNotEmpty()) {
            warnings += ImportWarning(WarningLevel.WARNING, question.number, "答案选项不在当前题目选项范围内")
        }
    }

    private fun isValidJudgeAnswer(answer: String): Boolean {
        return when (answer.trim().lowercase()) {
            "a", "b", "正确", "错误", "对", "错", "是", "否",
            "√", "✓", "✔", "☑", "×", "✗", "✖", "true", "false", "t", "f" -> true
            else -> false
        }
    }
}
