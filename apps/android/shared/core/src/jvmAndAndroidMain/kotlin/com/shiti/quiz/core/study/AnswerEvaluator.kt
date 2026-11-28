package com.shiti.quiz.core.study

import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.IndefiniteSupport
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.OrderingSupport
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.WordBankSupport
import com.shiti.quiz.core.study.AnswerTokenParser
import java.text.Normalizer
import java.util.Locale

/** Pure answer evaluation shared by the Android and Windows applications. */
public data class AnswerEvaluation(
    val normalizedAnswer: List<String>,
    val correct: Boolean,
    val answerText: String,
    val autoScored: Boolean,
    val scoreFraction: Double = if (correct) 1.0 else 0.0
)

public object AnswerEvaluator {
    private val blankAnswerBoundaryPunctuation = setOf('.', ',', ';', ':', '!', '?', '。', '，', '；', '：', '！', '？', '、')
    private val blankAnswerSpaces = Regex("[\\s　]+")
    // 数字之间的斜杠是分数的一部分。备选答案仍可用竖线或文本间的斜杠。
    private val blankAlternativeSeparator = Regex("""\||(?<![0-9])/|/(?![+−-]?[0-9])""")
    private val choiceObjectiveTypes = setOf(
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE,
        QuestionType.JUDGE
    )
    private val compositeSlotTypes = setOf(
        QuestionType.CLOZE,
        QuestionType.WORD_BANK,
        QuestionType.MATCHING,
        QuestionType.READING
    )

    public fun evaluate(
        question: Question,
        userAnswer: List<String>,
        temporaryReferenceAnswer: List<String>? = null,
        temporaryReferenceAnswerText: String? = null,
        skipAutoScoreWhenReferenceMissing: Boolean = false
    ): AnswerEvaluation {
        // Composite/ordered evaluation reads its structured fields, not just answer.
        // Derive an isolated reference snapshot for this call; never persist AI answers.
        if (temporaryReferenceAnswer != null && (question.type in compositeSlotTypes || question.type == QuestionType.ORDERING ||
                (question.type == QuestionType.BLANK && (MultiBlankSupport.hasStructuredAnswers(question) || MultiBlankSupport.countExplicitBlanks(question.question) > 1)))) {
            val effective = withTemporaryReference(question, temporaryReferenceAnswer)
            val result = evaluate(effective ?: question, userAnswer, skipAutoScoreWhenReferenceMissing = true)
            return if (effective == null) result.copy(correct = false, autoScored = false, scoreFraction = 0.0,
                answerText = temporaryReferenceAnswerText?.takeIf(String::isNotBlank) ?: "临时参考答案与题目结构不一致")
            else result.copy(answerText = temporaryReferenceAnswerText?.takeIf(String::isNotBlank) ?: result.answerText)
        }
        val structuredBlank = question.type == QuestionType.BLANK && MultiBlankSupport.hasStructuredAnswers(question)
        if (structuredBlank && temporaryReferenceAnswer == null) {
            val explicitBlankCount = MultiBlankSupport.countExplicitBlanks(question.question)
            if (explicitBlankCount > 1 && explicitBlankCount != question.blankAnswers.size) {
                return AnswerEvaluation(
                    MultiBlankSupport.padUserAnswers(userAnswer, explicitBlankCount),
                    correct = false, answerText = "逐空答案与题干空位不一致", autoScored = false, scoreFraction = 0.0
                )
            }
        }
        val normalizedUserAnswer = when {
            question.type == QuestionType.CLOZE -> ClozeSupport.padAnswers(userAnswer, question.clozeItems.size)
            question.type == QuestionType.WORD_BANK -> WordBankSupport.padAnswers(userAnswer, WordBankSupport.slotCount(question))
            question.type == QuestionType.MATCHING -> MatchingSupport.padAnswers(userAnswer, MatchingSupport.itemCount(question))
            question.type == QuestionType.READING -> ReadingSupport.padAnswers(userAnswer, question.subQuestions.size)
            question.type == QuestionType.ORDERING -> userAnswer.map(String::trim).filter(String::isNotBlank)
            structuredBlank -> MultiBlankSupport.padUserAnswers(userAnswer, question.blankAnswers.size)
            question.type == QuestionType.SHORT -> userAnswer.map(::normalizeMultilineText).filter(String::isNotBlank)
            else -> userAnswer.map(String::trim).filter(String::isNotBlank)
        }
        val referenceAnswer = temporaryReferenceAnswer?.map(String::trim)?.filter(String::isNotBlank)
            ?: question.answer
        // AI 临时答案也要沿用多空题的逐空结构；否则把“甲；乙”当成一个整体答案，
        // 会让本来可判定的临时参考答案永远无法命中。
        val temporaryStructuredReference = if (structuredBlank && temporaryReferenceAnswer != null) {
            temporaryReferenceAnswer.map { answer ->
                splitAcceptedBlankAnswers(answer)
            }
        } else {
            null
        }
        val objectiveType = question.type in choiceObjectiveTypes
        val objectiveReference = if (objectiveType) normalizeObjectiveKeys(question, referenceAnswer) else null
        val hasReferenceAnswer = when {
            objectiveType -> !objectiveReference.isNullOrEmpty()
            question.type == QuestionType.CLOZE -> ClozeSupport.hasCompleteReference(question)
            question.type == QuestionType.WORD_BANK -> WordBankSupport.hasCompleteReference(question)
            question.type == QuestionType.MATCHING -> MatchingSupport.hasCompleteReference(question)
            question.type == QuestionType.READING -> ReadingSupport.hasCompleteAutoReference(question)
            question.type == QuestionType.ORDERING -> OrderingSupport.hasCompleteReference(question)
            structuredBlank && temporaryReferenceAnswer == null ->
                question.blankAnswers.any { group -> group.any(String::isNotBlank) }
            else -> referenceAnswer.isNotEmpty()
        }
        val answerText = when {
            question.type == QuestionType.CLOZE -> ClozeSupport.answerSummary(question, normalizedUserAnswer)
            question.type == QuestionType.WORD_BANK -> WordBankSupport.answerSummary(question).ifBlank { "未识别答案" }
            question.type == QuestionType.MATCHING -> MatchingSupport.answerSummary(question).ifBlank { "未识别答案" }
            question.type == QuestionType.READING -> ReadingSupport.answerSummary(question).ifBlank { "未识别答案" }
            question.type == QuestionType.ORDERING -> OrderingSupport.answerSummary(question).ifBlank { "未识别答案" }
            !temporaryReferenceAnswerText.isNullOrBlank() -> temporaryReferenceAnswerText.trim()
            structuredBlank -> MultiBlankSupport.expectedAnswerText(question.blankAnswers)
            else -> referenceAnswer.joinToString(if (question.type == QuestionType.SHORT) "\n\n" else " / ")
                .ifBlank { "未识别答案" }
        }
        val (correct, scoreFraction) = when (question.type) {
            QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE -> {
                val ok = hasReferenceAnswer && normalizeObjectiveKeys(question, normalizedUserAnswer) == objectiveReference
                ok to if (ok) 1.0 else 0.0
            }
            QuestionType.INDEFINITE -> {
                val userKeys = normalizeObjectiveKeys(question, normalizedUserAnswer)
                val ok = hasReferenceAnswer && userKeys == objectiveReference
                val fraction = if (!hasReferenceAnswer || userKeys.isNullOrEmpty() || objectiveReference.isNullOrEmpty()) {
                    0.0
                } else {
                    IndefiniteSupport.scoreFraction(userKeys.toSet(), objectiveReference.toSet())
                }
                ok to fraction
            }
            QuestionType.ORDERING -> {
                val validKeys = OrderingSupport.validOptionKeys(question)
                val expectedSeq = OrderingSupport.expectedSequence(question)
                val userSeq = OrderingSupport.normalizeUserSequence(normalizedUserAnswer, validKeys)
                val ok = hasReferenceAnswer && userSeq != null && userSeq == expectedSeq
                ok to if (ok) 1.0 else 0.0
            }
            QuestionType.CLOZE -> {
                val count = question.clozeItems.size
                val rightCount = if (hasReferenceAnswer && count > 0) ClozeSupport.correctCount(question, normalizedUserAnswer) else 0
                val ok = hasReferenceAnswer && rightCount == count && ClozeSupport.allAnswered(question, normalizedUserAnswer)
                val fraction = if (hasReferenceAnswer && count > 0) rightCount.toDouble() / count.toDouble() else 0.0
                ok to fraction
            }
            QuestionType.WORD_BANK -> {
                val count = WordBankSupport.slotCount(question)
                val rightCount = if (hasReferenceAnswer && count > 0) WordBankSupport.correctCount(question, normalizedUserAnswer) else 0
                val ok = hasReferenceAnswer && rightCount == count && WordBankSupport.allAnswered(question, normalizedUserAnswer)
                val fraction = if (hasReferenceAnswer && count > 0) rightCount.toDouble() / count.toDouble() else 0.0
                ok to fraction
            }
            QuestionType.MATCHING -> {
                val count = MatchingSupport.itemCount(question)
                val rightCount = if (hasReferenceAnswer && count > 0) MatchingSupport.correctCount(question, normalizedUserAnswer) else 0
                val ok = hasReferenceAnswer && rightCount == count && MatchingSupport.allAnswered(question, normalizedUserAnswer)
                val fraction = if (hasReferenceAnswer && count > 0) rightCount.toDouble() / count.toDouble() else 0.0
                ok to fraction
            }
            QuestionType.READING -> {
                if (!hasReferenceAnswer || question.subQuestions.isEmpty()) {
                    false to 0.0
                } else {
                    val subEvals = question.subQuestions.mapIndexed { index, sub ->
                        val leaf = ReadingSupport.subQuestionToLeafQuestion(sub, index)
                        val subTokens = ReadingSupport.decodeSubAnswer(normalizedUserAnswer.getOrNull(index).orEmpty(), sub)
                        evaluate(leaf, subTokens)
                    }
                    val ok = subEvals.all { it.correct }
                    val fraction = subEvals.sumOf { it.scoreFraction } / subEvals.size.toDouble()
                    ok to fraction
                }
            }
            QuestionType.BLANK -> {
                val ok = when {
                    !hasReferenceAnswer -> false
                    structuredBlank && temporaryStructuredReference != null -> isStructuredBlankCorrect(
                        normalizedUserAnswer,
                        temporaryStructuredReference
                    )
                    structuredBlank && temporaryReferenceAnswer == null -> isStructuredBlankCorrect(
                        normalizedUserAnswer,
                        question.blankAnswers
                    )
                    else -> isBlankCorrect(normalizedUserAnswer.joinToString(" "), referenceAnswer)
                }
                ok to if (ok) 1.0 else 0.0
            }
            QuestionType.SHORT -> false to 0.0
        }
        val autoScored = question.type != QuestionType.SHORT &&
            (hasReferenceAnswer || (question.type !in compositeSlotTypes && question.type != QuestionType.ORDERING &&
                !skipAutoScoreWhenReferenceMissing && (!objectiveType || referenceAnswer.isEmpty())))
        return AnswerEvaluation(normalizedUserAnswer, correct, answerText, autoScored, scoreFraction)
    }

    private fun withTemporaryReference(question: Question, raw: List<String>): Question? {
        val values = raw.map(String::trim)
        if (values.isEmpty() || values.any(String::isBlank)) return null
        fun keys(available: Set<String>): List<String>? = values.map { it.uppercase(Locale.ROOT) }
            .takeIf { entries -> entries.all { it.matches(Regex("[A-Z]")) && it in available } }
        return when (question.type) {
            QuestionType.WORD_BANK -> {
                val expectedSize = WordBankSupport.slotCount(question)
                val answers = keys(WordBankSupport.validOptionKeys(question)) ?: return null
                if (expectedSize > 0 && answers.size != expectedSize) return null
                question.copy(answer = answers)
            }
            QuestionType.MATCHING -> {
                val expectedSize = MatchingSupport.itemCount(question)
                val answers = keys(MatchingSupport.validOptionKeys(question)) ?: return null
                if (expectedSize > 0 && answers.size != expectedSize) return null
                question.copy(answer = answers, subQuestions = question.subQuestions.mapIndexed { index, sub -> sub.copy(answer = listOf(answers[index])) })
            }
            QuestionType.ORDERING -> {
                val answers = keys(OrderingSupport.validOptionKeys(question)) ?: return null
                if (answers.size < 2 || answers.distinct().size != answers.size) return null
                question.copy(answer = answers)
            }
            QuestionType.CLOZE -> {
                if (values.size != question.clozeItems.size) return null
                val answers = values.map { it.uppercase(Locale.ROOT) }
                if (question.clozeItems.withIndex().any { (index, item) -> item.options.none { it.key.equals(answers[index], true) } }) return null
                question.copy(answer = answers, clozeItems = question.clozeItems.mapIndexed { index, item -> item.copy(answer = answers[index]) })
            }
            QuestionType.READING -> {
                if (values.size != question.subQuestions.size) return null
                val subs = question.subQuestions.mapIndexed { index, sub ->
                    val tokens = ReadingSupport.decodeSubAnswerForTemporaryReference(values[index], sub) ?: return null
                    // Structured blank alternatives cannot be inferred safely from a flat string.
                    if (sub.blankAnswers.isNotEmpty() || tokens.isEmpty() || tokens.any(String::isBlank)) return null
                    val answers = when (sub.type) {
                        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE -> {
                            val parsed = normalizeObjectiveKeys(ReadingSupport.subQuestionToLeafQuestion(sub, index), tokens) ?: return null
                            parsed
                        }
                        QuestionType.ORDERING -> {
                            val availableKeys = sub.options.map { it.key.trim().uppercase(Locale.ROOT) }.toSet()
                            val parsed = if (values[index].startsWith("[")) {
                                tokens.map { it.trim().uppercase(Locale.ROOT) }
                            } else {
                                AnswerTokenParser.parseSlotAnswers(values[index], availableKeys.toList())
                            }
                            if (parsed.any { it !in availableKeys }) return null
                            if (parsed.size < 2 || parsed.distinct().size != parsed.size) return null
                            parsed
                        }
                        QuestionType.JUDGE -> {
                            val token = tokens.singleOrNull() ?: return null
                            AnswerTokenParser.parseJudgeAnswer(token).takeIf { it.size == 1 } ?: return null
                        }
                        else -> tokens
                    }
                    sub.copy(answer = answers)
                }
                question.copy(answer = values, subQuestions = subs)
            }
            QuestionType.BLANK -> {
                val detected = MultiBlankSupport.countExplicitBlanks(question.question)
                val count = detected.takeIf { it > 0 } ?: question.blankAnswers.size
                if (count > 0 && values.size != count) return null
                val groups = values.map(::splitAcceptedBlankAnswers)
                question.copy(answer = MultiBlankSupport.compatibilityAnswer(groups), blankAnswers = groups)
            }
            else -> question.copy(answer = values)
        }
    }

    public fun objectiveOptionKeys(question: Question, answers: List<String> = question.answer): Set<String> =
        if (question.type in choiceObjectiveTypes) {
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
        if (question.type !in setOf(QuestionType.MULTIPLE, QuestionType.INDEFINITE) && result.size != 1) return null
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
