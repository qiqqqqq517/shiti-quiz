package com.shiti.quiz.importer.model

import com.shiti.quiz.importer.parser.AnswerTokenParser

/**
 * 扩展复合题型（不定项、选词填空、阅读/材料复合、匹配、排序）的共享校验、槽位对齐与答案序列化工具。
 */
object IndefiniteSupport {
    /** 部分得分比例：选出非空真子集且无错选时按比例得分；全对返回 1.0，有错选或空选返回 0.0。 */
    fun scoreFraction(selected: Set<String>, expected: Set<String>): Double {
        if (expected.isEmpty() || selected.isEmpty()) return 0.0
        if (selected == expected) return 1.0
        if (selected.any { it !in expected }) return 0.0
        return selected.size.toDouble() / expected.size.toDouble()
    }
}

object WordBankSupport {
    private val blankMarkerRegex = Regex(
        """[_＿]{2,}\s*(?:[（(]\s*\d{1,3}\s*[)）]|\[\s*\d{1,3}\s*\])(?:\s*[_＿]{2,})?|(?:[（(]\s*\d{1,3}\s*[)）]|\[\s*\d{1,3}\s*\])\s*[_＿]{2,}|(?<![A-Za-z0-9])[_＿]+\s*\d{1,3}\s*[_＿]+(?![A-Za-z0-9])|\b\d{1,3}\s*[_＿]{2,}|[_＿]{3,}|[（(]\s*\d{1,3}\s*[)）]|\[\s*\d{1,3}\s*\]"""
    )

    fun countBlankMarkers(text: String): Int = blankMarkerRegex.findAll(text).count()

    fun slotCount(question: Question): Int = maxOf(question.answer.size, countBlankMarkers(question.question))

    fun padAnswers(answers: List<String>, count: Int): List<String> = List(count.coerceAtLeast(0)) { index ->
        answers.getOrNull(index).orEmpty().trim().uppercase()
    }

    fun validOptionKeys(question: Question): Set<String> =
        question.options.mapNotNull { it.key.trim().uppercase().takeIf { key -> key.isNotEmpty() } }.toSet()

    fun hasCompleteReference(question: Question): Boolean {
        if (question.type != QuestionType.WORD_BANK) return false
        val validKeys = validOptionKeys(question)
        if (validKeys.size < 2) return false
        val count = slotCount(question)
        if (count <= 0 || question.answer.size != count) return false
        return question.answer.all { it.trim().uppercase() in validKeys }
    }

    fun correctCount(question: Question, userAnswers: List<String>): Int {
        val count = slotCount(question)
        val paddedUser = padAnswers(userAnswers, count)
        val paddedExpected = padAnswers(question.answer, count)
        return (0 until count).count { index ->
            val expected = paddedExpected[index]
            expected.isNotBlank() && paddedUser[index] == expected
        }
    }

    fun allAnswered(question: Question, userAnswers: List<String>): Boolean {
        val count = slotCount(question)
        return count > 0 && padAnswers(userAnswers, count).all { it.isNotBlank() }
    }

    fun slotLabels(question: Question): List<String> {
        val count = slotCount(question)
        if (count <= 0) return emptyList()
        val explicitNumbers = Regex(
            """[_＿]{2,}\s*(?:[（(]\s*(\d{1,3})\s*[)）]|\[\s*(\d{1,3})\s*\])|(?:[（(]\s*(\d{1,3})\s*[)）]|\[\s*(\d{1,3})\s*\])\s*[_＿]{2,}|(?<![A-Za-z0-9])[_＿]+\s*(\d{1,3})\s*[_＿]+(?![A-Za-z0-9])|\b(\d{1,3})\s*[_＿]{2,}"""
        ).findAll(question.question)
            .mapNotNull { m -> m.groupValues.drop(1).firstOrNull { it.isNotBlank() } }
            .distinct()
            .toList()
        if (explicitNumbers.size == count) return explicitNumbers

        val rangeMatch = Regex("""^\s*(\d{1,3})\s*[-~～]\s*(\d{1,3})\s*$""").find(question.number)
        if (rangeMatch != null) {
            val start = rangeMatch.groupValues[1].toIntOrNull()
            val end = rangeMatch.groupValues[2].toIntOrNull()
            if (start != null && end != null && end >= start) {
                return (start until (start + count)).map { it.toString() }
            }
        }
        val singleStart = question.number.trim().toIntOrNull()
        if (singleStart != null && singleStart > 1) {
            return (singleStart until (singleStart + count)).map { it.toString() }
        }
        return (1..count).map { it.toString() }
    }

    fun answerSummary(question: Question): String {
        val count = slotCount(question)
        if (count <= 0) return ""
        val labels = slotLabels(question)
        return (0 until count).joinToString(" ") { index ->
            val ans = question.answer.getOrNull(index).orEmpty().trim().uppercase().ifBlank { "?" }
            "${labels.getOrElse(index) { (index + 1).toString() }}.$ans"
        }
    }
}

object MatchingSupport {
    fun itemCount(question: Question): Int =
        if (question.subQuestions.isNotEmpty()) question.subQuestions.size else question.answer.size

    fun expectedKeys(question: Question): List<String> {
        val count = itemCount(question)
        return List(count) { index ->
            val fromSub = question.subQuestions.getOrNull(index)?.answer?.firstOrNull().orEmpty()
            (fromSub.ifBlank { question.answer.getOrNull(index).orEmpty() }).trim().uppercase()
        }
    }

    fun padAnswers(answers: List<String>, count: Int): List<String> = List(count.coerceAtLeast(0)) { index ->
        answers.getOrNull(index).orEmpty().trim().uppercase()
    }

    fun validOptionKeys(question: Question): Set<String> =
        question.options.mapNotNull { it.key.trim().uppercase().takeIf { key -> key.isNotEmpty() } }.toSet()

    fun hasCompleteReference(question: Question): Boolean {
        if (question.type != QuestionType.MATCHING) return false
        val validKeys = validOptionKeys(question)
        if (validKeys.size < 2) return false
        val expected = expectedKeys(question)
        return expected.isNotEmpty() && expected.all { it in validKeys }
    }

    fun correctCount(question: Question, userAnswers: List<String>): Int {
        val expected = expectedKeys(question)
        val padded = padAnswers(userAnswers, expected.size)
        return expected.indices.count { index ->
            expected[index].isNotBlank() && padded[index] == expected[index]
        }
    }

    fun allAnswered(question: Question, userAnswers: List<String>): Boolean {
        val count = itemCount(question)
        return count > 0 && padAnswers(userAnswers, count).all { it.isNotBlank() }
    }

    fun answerSummary(question: Question): String {
        val expected = expectedKeys(question)
        if (expected.isEmpty()) return ""
        return expected.mapIndexed { index, ans ->
            val num = question.subQuestions.getOrNull(index)?.number?.ifBlank { null } ?: (index + 1).toString()
            "$num.${ans.ifBlank { "?" }}"
        }.joinToString(" ")
    }
}

object OrderingSupport {
    fun validOptionKeys(question: Question): Set<String> =
        question.options.mapNotNull { it.key.trim().uppercase().takeIf { key -> key.isNotEmpty() } }.toSet()

    fun expectedSequence(question: Question): List<String> {
        val raw = question.answer.flatMap { token ->
            val trimmed = token.trim()
            if (trimmed.isBlank()) emptyList()
            else {
                val parsed = AnswerTokenParser.parseObjectiveAnswers(trimmed)
                parsed.ifEmpty { listOf(trimmed.uppercase()) }
            }
        }
        return raw.distinctPreserveOrder()
    }

    fun requiredLength(question: Question): Int {
        val expected = expectedSequence(question)
        return if (expected.size >= 2) expected.size else question.options.size
    }

    fun normalizeUserSequence(userAnswers: List<String>, validKeys: Set<String>): List<String>? {
        val tokens = userAnswers.flatMap { raw ->
            val trimmed = raw.trim()
            if (trimmed.isBlank()) emptyList()
            else {
                val parsed = AnswerTokenParser.parseOrderedSequence(trimmed, validKeys.toList())
                    .ifEmpty { AnswerTokenParser.parseObjectiveAnswers(trimmed, validKeys.toList()) }
                parsed.ifEmpty { return null }
            }
        }
        val clean = tokens.distinctPreserveOrder()
        if (clean.any { it !in validKeys }) return null
        return clean
    }

    fun hasCompleteReference(question: Question): Boolean {
        if (question.type != QuestionType.ORDERING) return false
        val validKeys = validOptionKeys(question)
        if (validKeys.size < 2) return false
        val expected = expectedSequence(question)
        return expected.size in 2..validKeys.size && expected.all { it in validKeys }
    }

    fun allAnswered(question: Question, userAnswers: List<String>): Boolean {
        val required = requiredLength(question)
        if (required < 2) return false
        val clean = userAnswers.filter { it.isNotBlank() }
        return clean.size >= required
    }

    fun answerSummary(question: Question): String =
        expectedSequence(question).joinToString(" → ")

    private fun List<String>.distinctPreserveOrder(): List<String> {
        val seen = linkedSetOf<String>()
        forEach { token ->
            val upper = token.trim().uppercase()
            if (upper.isNotEmpty()) seen += upper
        }
        return seen.toList()
    }
}

object ReadingSupport {
    val allowedSubTypes: Set<QuestionType> = setOf(
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE,
        QuestionType.JUDGE,
        QuestionType.ORDERING,
        QuestionType.BLANK,
        QuestionType.SHORT
    )

    fun padAnswers(answers: List<String>, count: Int): List<String> = List(count.coerceAtLeast(0)) { index ->
        answers.getOrNull(index).orEmpty()
    }

    fun subQuestionToLeafQuestion(sub: SubQuestion, fallbackIndex: Int): Question = Question(
        id = sub.id,
        number = sub.number.ifBlank { (fallbackIndex + 1).toString() },
        type = sub.type.takeIf { it in allowedSubTypes } ?: QuestionType.SHORT,
        question = sub.question,
        options = sub.options,
        answer = sub.answer,
        blankAnswers = sub.blankAnswers,
        analysis = sub.analysis
    )

    fun encodeSubAnswer(tokens: List<String>): String {
        val clean = tokens.map { it.trim() }.filter { it.isNotBlank() }
        if (clean.isEmpty()) return ""
        if (clean.size == 1 && !clean[0].startsWith("[")) return clean[0]
        return encodeJsonStringArray(clean)
    }

    fun decodeSubAnswer(raw: String, sub: SubQuestion): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return emptyList()
        decodeJsonStringArrayOrNull(trimmed)?.let { decoded ->
            return decoded.filter { it.isNotBlank() }
        }
        return when (sub.type) {
            QuestionType.SINGLE -> listOf(trimmed.uppercase())
            QuestionType.MULTIPLE,
            QuestionType.INDEFINITE,
            QuestionType.ORDERING -> AnswerTokenParser.parseObjectiveAnswers(trimmed, sub.options.map { it.key })
                .ifEmpty { listOf(trimmed.uppercase()) }
            QuestionType.JUDGE -> listOf(trimmed)
            QuestionType.BLANK -> MultiBlankSupport.splitReliableParts(trimmed, sub.blankAnswers.size) ?: listOf(trimmed)
            else -> listOf(trimmed)
        }
    }

    fun isSubQuestionAutoScorable(sub: SubQuestion): Boolean {
        return when (sub.type) {
            QuestionType.SINGLE -> {
                val keys = sub.options.map { it.key.trim().uppercase() }.toSet()
                keys.size >= 2 && sub.answer.size == 1 && sub.answer.first().trim().uppercase() in keys
            }
            QuestionType.MULTIPLE, QuestionType.INDEFINITE -> {
                val keys = sub.options.map { it.key.trim().uppercase() }.toSet()
                val expected = AnswerTokenParser.parseObjectiveAnswers(sub.answer.joinToString(" "), keys.toList())
                keys.size >= 2 && expected.isNotEmpty() && expected.all { it in keys }
            }
            QuestionType.JUDGE -> AnswerTokenParser.parseJudgeAnswer(sub.answer.joinToString(" ")).size == 1
            QuestionType.ORDERING -> {
                val leaf = subQuestionToLeafQuestion(sub, 0)
                OrderingSupport.hasCompleteReference(leaf)
            }
            QuestionType.BLANK -> {
                val leaf = subQuestionToLeafQuestion(sub, 0)
                if (MultiBlankSupport.hasStructuredAnswers(leaf)) {
                    val explicitCount = MultiBlankSupport.countExplicitBlanks(leaf.question)
                    (explicitCount <= 1 || explicitCount == sub.blankAnswers.size) &&
                        sub.blankAnswers.all { group -> group.any { it.isNotBlank() } }
                } else sub.answer.any { it.isNotBlank() }
            }
            else -> false
        }
    }

    fun hasCompleteAutoReference(question: Question): Boolean {
        if (question.type != QuestionType.READING || question.subQuestions.isEmpty()) return false
        return question.subQuestions.all(::isSubQuestionAutoScorable)
    }

    fun allAnswered(question: Question, userAnswers: List<String>): Boolean {
        if (question.subQuestions.isEmpty()) return false
        val padded = padAnswers(userAnswers, question.subQuestions.size)
        return question.subQuestions.indices.all { index ->
            val sub = question.subQuestions[index]
            val subTokens = decodeSubAnswer(padded[index], sub)
            when (sub.type) {
                QuestionType.BLANK -> {
                    val leaf = subQuestionToLeafQuestion(sub, index)
                    if (MultiBlankSupport.hasStructuredAnswers(leaf)) {
                        subTokens.size >= sub.blankAnswers.size && subTokens.all { it.isNotBlank() }
                    } else subTokens.any { it.isNotBlank() }
                }
                QuestionType.ORDERING -> {
                    val leaf = subQuestionToLeafQuestion(sub, index)
                    OrderingSupport.allAnswered(leaf, subTokens)
                }
                else -> subTokens.any { it.isNotBlank() }
            }
        }
    }

    fun subAnswerDisplay(sub: SubQuestion): String {
        return when (sub.type) {
            QuestionType.ORDERING -> sub.answer.joinToString(" → ")
            QuestionType.BLANK -> {
                val leaf = subQuestionToLeafQuestion(sub, 0)
                if (MultiBlankSupport.hasStructuredAnswers(leaf)) MultiBlankSupport.expectedAnswerText(sub.blankAnswers)
                else sub.answer.joinToString("；")
            }
            QuestionType.SHORT -> sub.answer.joinToString("\n")
            else -> sub.answer.joinToString("、")
        }
    }

    fun answerSummary(question: Question): String {
        if (question.subQuestions.isEmpty()) return question.answer.joinToString(" / ")
        return question.subQuestions.mapIndexed { index, sub ->
            val num = sub.number.ifBlank { (index + 1).toString() }
            val text = subAnswerDisplay(sub).ifBlank { "待补全" }
            "$num.$text"
        }.joinToString("  ")
    }

    private fun encodeJsonStringArray(items: List<String>): String = buildString {
        append('[')
        items.forEachIndexed { index, value ->
            if (index > 0) append(',')
            append('"')
            value.forEach { ch ->
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
            append('"')
        }
        append(']')
    }

    private fun decodeJsonStringArrayOrNull(raw: String): List<String>? {
        if (!raw.startsWith("[") || !raw.endsWith("]")) return null
        val inner = raw.substring(1, raw.length - 1).trim()
        if (inner.isEmpty()) return emptyList()
        val items = mutableListOf<String>()
        var i = 0
        while (i < inner.length) {
            while (i < inner.length && inner[i].isWhitespace()) i++
            if (i >= inner.length || inner[i] != '"') return null
            i++
            val sb = StringBuilder()
            var closed = false
            while (i < inner.length) {
                val ch = inner[i++]
                when {
                    ch == '\\' -> {
                        if (i >= inner.length) return null
                        when (val esc = inner[i++]) {
                            '\\' -> sb.append('\\')
                            '"' -> sb.append('"')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            else -> sb.append(esc)
                        }
                    }
                    ch == '"' -> {
                        closed = true
                        break
                    }
                    else -> sb.append(ch)
                }
            }
            if (!closed) return null
            items += sb.toString()
            while (i < inner.length && inner[i].isWhitespace()) i++
            if (i < inner.length) {
                if (inner[i] != ',') return null
                i++
            }
        }
        return items
    }
}
