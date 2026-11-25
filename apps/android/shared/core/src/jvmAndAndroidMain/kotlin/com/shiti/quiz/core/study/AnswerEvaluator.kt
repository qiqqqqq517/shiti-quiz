package com.shiti.quiz.core.study

import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.text.Normalizer
import java.util.Locale

/** Pure answer evaluation shared by the Android and Windows applications. */
public data class AnswerEvaluation(
    val normalizedAnswer: List<String>,
    val correct: Boolean,
    val answerText: String,
    val autoScored: Boolean
)

public object AnswerEvaluator {
    private val blankAnswerBoundaryPunctuation = setOf('.', ',', ';', ':', '!', '?', '。', '，', '；', '：', '！', '？', '、')
    private val blankAnswerSpaces = Regex("[\\s　]+")
    // 数字之间的斜杠是分数的一部分。备选答案仍可用竖线或文本间的斜杠。
    private val blankAlternativeSeparator = Regex("""\||(?<![0-9])/|/(?![+−-]?[0-9])""")

    public fun evaluate(
        question: Question,
        userAnswer: List<String>,
        temporaryReferenceAnswer: List<String>? = null,
        temporaryReferenceAnswerText: String? = null,
        skipAutoScoreWhenReferenceMissing: Boolean = false
    ): AnswerEvaluation {
        val structuredBlank = MultiBlankSupport.hasStructuredAnswers(question)
        if (structuredBlank && temporaryReferenceAnswer == null) {
            val explicitBlankCount = MultiBlankSupport.countExplicitBlanks(question.question)
            if (explicitBlankCount > 1 && explicitBlankCount != question.blankAnswers.size) {
                return AnswerEvaluation(
                    MultiBlankSupport.padUserAnswers(userAnswer, explicitBlankCount),
                    correct = false, answerText = "逐空答案与题干空位不一致", autoScored = false
                )
            }
        }
        val normalizedUserAnswer = when {
            question.type == QuestionType.CLOZE -> ClozeSupport.padAnswers(userAnswer, question.clozeItems.size)
            structuredBlank -> MultiBlankSupport.padUserAnswers(userAnswer, question.blankAnswers.size)
            question.type == QuestionType.SHORT -> userAnswer.map(::normalizeMultilineText).filter(String::isNotBlank)
            else -> userAnswer.map(String::trim).filter(String::isNotBlank)
        }
        val referenceAnswer = temporaryReferenceAnswer?.map(String::trim)?.filter(String::isNotBlank)
            ?: question.answer
        val objectiveType = question.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE)
        val objectiveReference = if (objectiveType) normalizeObjectiveKeys(question, referenceAnswer) else null
        val hasReferenceAnswer = when {
            objectiveType -> !objectiveReference.isNullOrEmpty()
            question.type == QuestionType.CLOZE -> ClozeSupport.hasCompleteReference(question)
            structuredBlank && temporaryReferenceAnswer == null ->
                question.blankAnswers.any { group -> group.any(String::isNotBlank) }
            else -> referenceAnswer.isNotEmpty()
        }
        val answerText = when {
            question.type == QuestionType.CLOZE -> ClozeSupport.answerSummary(question, normalizedUserAnswer)
            !temporaryReferenceAnswerText.isNullOrBlank() -> temporaryReferenceAnswerText.trim()
            structuredBlank -> MultiBlankSupport.expectedAnswerText(question.blankAnswers)
            else -> referenceAnswer.joinToString(if (question.type == QuestionType.SHORT) "\n\n" else " / ")
                .ifBlank { "未识别答案" }
        }
        val correct = when (question.type) {
            QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE -> hasReferenceAnswer &&
                normalizeObjectiveKeys(question, normalizedUserAnswer) == objectiveReference
            QuestionType.CLOZE -> hasReferenceAnswer &&
                ClozeSupport.correctCount(question, normalizedUserAnswer) == question.clozeItems.size &&
                ClozeSupport.allAnswered(question, normalizedUserAnswer)
            QuestionType.BLANK -> when {
                !hasReferenceAnswer -> false
                structuredBlank && temporaryReferenceAnswer == null -> isStructuredBlankCorrect(
                    normalizedUserAnswer,
                    question.blankAnswers
                )
                else -> isBlankCorrect(normalizedUserAnswer.joinToString(" "), referenceAnswer)
            }
            QuestionType.SHORT -> false
        }
        val autoScored = question.type != QuestionType.SHORT &&
            (hasReferenceAnswer || (question.type != QuestionType.CLOZE && !skipAutoScoreWhenReferenceMissing &&
                (!objectiveType || referenceAnswer.isEmpty())))
        return AnswerEvaluation(normalizedUserAnswer, correct, answerText, autoScored)
    }

    public fun objectiveOptionKeys(question: Question, answers: List<String> = question.answer): Set<String> =
        if (question.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE)) {
            normalizeObjectiveKeys(question, answers)?.toSet().orEmpty()
        } else {
            emptySet()
        }

    private fun normalizeObjectiveKeys(question: Question, answers: List<String>): List<String>? {
        if (answers.isEmpty()) return null
        val keys = mutableListOf<String>()
        answers.forEach { raw ->
            val value = raw.trim().uppercase(Locale.ROOT)
            val normalized = when {
                question.type == QuestionType.JUDGE -> when (value) {
                    "A", "正确", "对", "是", "√", "TRUE", "T" -> listOf("A")
                    "B", "错误", "错", "否", "×", "X", "FALSE", "F" -> listOf("B")
                    else -> return null
                }
                value.matches(Regex("""^[A-Z]{1,26}$""")) -> value.map(Char::toString)
                else -> return null
            }
            keys += normalized
        }
        val result = keys.distinct().sorted()
        if (question.type != QuestionType.MULTIPLE && result.size != 1) return null
        if (question.type != QuestionType.JUDGE) {
            val available = question.options.map { it.key.trim().uppercase(Locale.ROOT) }.toSet()
            if (available.isNotEmpty() && result.any { it !in available }) return null
        }
        return result.takeIf { it.isNotEmpty() }
    }

    private fun isStructuredBlankCorrect(userAnswers: List<String>, acceptedAnswers: List<List<String>>): Boolean {
        if (acceptedAnswers.isEmpty() || userAnswers.size != acceptedAnswers.size) return false
        return acceptedAnswers.indices.all { index ->
            val user = normalizeBlankAnswer(userAnswers[index])
            user.isNotBlank() && acceptedAnswers[index]
                .map(::normalizeBlankAnswer)
                .filter(String::isNotBlank)
                .any { it == user }
        }
    }

    private fun isBlankCorrect(userAnswer: String, acceptedAnswers: List<String>): Boolean {
        val normalizedUser = normalizeBlankAnswer(userAnswer)
        if (normalizedUser.isBlank()) return false
        return acceptedAnswers.flatMap(::splitAcceptedBlankAnswers)
            .map(::normalizeBlankAnswer)
            .filter(String::isNotBlank)
            .any { it == normalizedUser }
    }

    private fun splitAcceptedBlankAnswers(answer: String): List<String> = Normalizer.normalize(answer, Normalizer.Form.NFKC)
        .replace(blankAnswerSpaces, "")
        .split(blankAlternativeSeparator)
        .filter(String::isNotBlank)
        .ifEmpty { listOf(answer.trim()) }

    private fun normalizeBlankAnswer(value: String): String {
        val compact = Normalizer.normalize(value, Normalizer.Form.NFKC)
            .trim()
            .lowercase(Locale.ROOT)
            .replace('⁄', '/')
            .replace('，', ',').replace('。', '.').replace('；', ';').replace('：', ':')
            .replace('（', '(').replace('）', ')').replace('！', '!').replace('？', '?')
            .replace(blankAnswerSpaces, "")
        return compact.trim { it in blankAnswerBoundaryPunctuation }
    }

    private fun normalizeMultilineText(value: String): String {
        val normalized = value.replace("\r\n", "\n").replace('\r', '\n')
        if ('\n' !in normalized && '\t' !in normalized && "```" !in normalized) return normalized.trim()
        val rows = normalized.split('\n').toMutableList()
        while (rows.isNotEmpty() && rows.first().isBlank()) rows.removeAt(0)
        while (rows.isNotEmpty() && rows.last().isBlank()) rows.removeAt(rows.lastIndex)
        return rows.joinToString("\n")
    }
}
