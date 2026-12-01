package com.shiti.quiz.importer.parser

import com.shiti.quiz.importer.model.QuestionType

/** Resolve decoration only when adjacent lines provide question or answer structure. */
internal object LooseTextStructureNormalizer {
    private val bulletRegex = Regex("""^[-+*]\h++""")
    private val numberMarkerPattern = """(?:(?:第\h*)?\d{1,4}\h*(?:题\h*)?(?:\.(?!\d)|[、:)])|[\[(]\h*\d{1,4}\h*[\])])"""
    private val numberedPrefixRegex = Regex("""^$numberMarkerPattern\h*\S""")
    private val numberedQuestionBodyRegex = Regex("""^$numberMarkerPattern\h*(.*)$""")
    private val bareMarkerRegex = Regex("""^(?:$numberMarkerPattern|[A-Ha-h][.、:)]|[\[(][A-Ha-h][\])])\h*$""")
    private val englishQuestionRegex = Regex("""^(?:Question\h++|Q\h*)(\d{1,4})\h*[.:)]\h*(\S[^\r\n]*)$""", RegexOption.IGNORE_CASE)
    private val englishAnswerRegex = Regex("""^(?:Correct\h+Answer|Answer)\h*+:\h*+([^\r\n]*)$""", RegexOption.IGNORE_CASE)
    private val englishAnalysisRegex = Regex("""^(?:Explanation|Rationale)\h*+:\h*+([^\r\n]*)$""", RegexOption.IGNORE_CASE)
    private val englishAnswerHeadingRegex = Regex("""^(?:Answers|Answer\h+Key)\h*+:?$""", RegexOption.IGNORE_CASE)
    private val chineseFieldRegex = Regex("""^(?:答案解析|正确答案|参考答案|标准答案|参考要点|参考思路|答题要点|评分要点|答案|答|解题思路|参考解析|详解|分析|理由|解答|解析|说明)\h*:""")
    private val timeOrRatioRegex = Regex("""^\d{1,4}\h*:\h*\d""")
    private val questionCueRegex = Regex("""^(?:下列|以下|哪个|哪项|选择|选出|请|简述|计算|求|判断|说明|解释)""")
    private val englishSubjectiveQuestionCueRegex = Regex(
        """^(?:briefly\h+)?(?:describe|explain|discuss|outline|summarize|state|identify|list|define|compare|analyze|analyse)\b""",
        RegexOption.IGNORE_CASE
    )
    private val choiceValueRegex = Regex("""^(?:[A-Ha-h](?:[A-Ha-h\s,，、;/\\~～至到—–-]*[A-Ha-h])?|[（(]?[A-Ha-h]+[)）]?|true|false|正确|错误|对|错|√|×)$""", RegexOption.IGNORE_CASE)

    fun normalize(text: String): String {
        val lines = text.lineSequence().toList()
        var fenceCharacter: Char? = null
        var fenceLength = 0
        var activeQuestion = false
        var textAnswerQuestion = false
        var answerSeen = false
        var blockComment = false
        return lines.mapIndexed { index, raw ->
            val line = raw.trimStart()
            val markerLength = fenceRunLength(line)
            if (markerLength >= 3) {
                val tail = line.substring(markerLength)
                if (fenceCharacter == null) {
                    if (tail.indexOf(line[0].toString().repeat(markerLength)) < 0) {
                        fenceCharacter = line[0]
                        fenceLength = markerLength
                    }
                } else if (line[0] == fenceCharacter && markerLength >= fenceLength && tail.isBlank()) {
                    fenceCharacter = null
                }
                raw
            } else if (fenceCharacter != null) {
                raw
            } else if (blockComment) {
                if (line.contains("*/")) blockComment = false
                raw
            } else if (line.startsWith("/*")) {
                blockComment = line.indexOf("*/", 2) < 0
                raw
            } else {
                val heading = structuralHeadingBody(line)
                val headingPrefix = if (heading != line) line.substring(0, line.length - heading.length) else ""
                val unwrapped = unwrapStructuralEmphasis(heading)
                val hasOptions = hasOptionsAhead(lines, index)
                // H1/H2 study-note and section hierarchy must survive unless this is an objective question.
                var clean = if (headingPrefix.isNotEmpty() && isQuestionPrefix(unwrapped) &&
                    !timeOrRatioRegex.containsMatchIn(unwrapped) && hasOptions && hasQuestionCue(unwrapped)) unwrapped else line
                if (headingPrefix.isNotEmpty() && englishAnswerHeadingRegex.matches(unwrapped)) {
                    clean = headingPrefix.trimEnd() + " 参考答案"
                }
                val withoutBullet = bulletRegex.replaceFirst(clean, "")
                if (withoutBullet != clean) {
                    val candidate = unwrapStructuralEmphasis(withoutBullet)
                    val numberedComment = clean.startsWith("*") && isQuestionPrefix(candidate)
                    if (!numberedComment && !timeOrRatioRegex.containsMatchIn(candidate) &&
                        (CompactQuestionRepair.isStandardOptionLine(candidate) || chineseFieldRegex.containsMatchIn(candidate) ||
                            englishAnswerRegex.matches(candidate) || englishAnalysisRegex.matches(candidate) ||
                            isQuestionPrefix(candidate) && (hasOptions || hasQuestionCue(candidate)))) clean = candidate
                }
                clean = unwrapStructuralEmphasis(clean)
                val englishStart = englishQuestionRegex.matchEntire(clean)
                val englishShortQuestion = englishStart?.groupValues?.get(2)
                    ?.takeIf { !hasOptions }
                    ?.let(englishSubjectiveQuestionCueRegex::containsMatchIn) == true
                if (englishStart != null) {
                    clean = when {
                        hasOptions -> englishStart.groupValues[1] + ". " + englishStart.groupValues[2]
                        englishShortQuestion -> englishStart.groupValues[1] + ". [简答题] " + englishStart.groupValues[2]
                        else -> clean
                    }
                }
                val isQuestion = isQuestionPrefix(clean) && !timeOrRatioRegex.containsMatchIn(clean) &&
                    (englishStart == null || hasOptions || englishShortQuestion)
                if (isQuestion) {
                    activeQuestion = true
                    val questionBody = numberedQuestionBodyRegex.matchEntire(clean)?.groupValues?.get(1).orEmpty()
                    val questionType = QuestionTypeLabelParser.extractLeading(questionBody)?.type
                    textAnswerQuestion = clean.contains("__") || clean.contains("填空") || clean.contains("翻译") ||
                        questionType in setOf(QuestionType.BLANK, QuestionType.SHORT)
                    answerSeen = false
                }
                val answer = englishAnswerRegex.matchEntire(clean)
                if (answer != null && activeQuestion && answer.groupValues[1].isNotBlank()) {
                    val value = answer.groupValues[1].trim()
                    if ((choiceValueRegex.matches(value) || textAnswerQuestion) && !isCodeFieldValue(value)) {
                        clean = "答案: " + value
                        answerSeen = true
                    }
                }
                if (answerSeen) englishAnalysisRegex.matchEntire(clean)?.let {
                    if (!isCodeFieldValue(it.groupValues[1])) clean = ("解析: " + it.groupValues[1]).trimEnd()
                }
                if (englishAnswerHeadingRegex.matches(clean)) clean = "参考答案"
                if (clean == line) raw else raw.takeWhile(Char::isWhitespace) + clean
            }
        }.joinToString("\n")
    }

    private fun fenceRunLength(line: String): Int {
        val first = line.firstOrNull() ?: return 0
        if (first != 96.toChar() && first != '~') return 0
        return line.indexOfFirst { it != first }.takeIf { it >= 0 } ?: line.length
    }

    private fun hasOptionsAhead(lines: List<String>, index: Int): Boolean {
        var count = 0
        for (next in index + 1 until minOf(lines.size, index + 25)) {
            var candidate = lines[next].trim()
            if (fenceRunLength(candidate) >= 3 || candidate.startsWith("/*") || candidate.startsWith("#")) break
            candidate = unwrapStructuralEmphasis(bulletRegex.replaceFirst(candidate, ""))
            val heading = structuralHeadingBody(candidate)
            if (isQuestionPrefix(heading) && !timeOrRatioRegex.containsMatchIn(heading)) break
            if (CompactQuestionRepair.isStandardOptionLine(candidate)) count++
            if (count >= 2) return true
        }
        return false
    }

    private fun unwrapStructuralEmphasis(line: String): String {
        val marker = when {
            line.startsWith("**") -> "**"
            line.startsWith("__") -> "__"
            else -> return line
        }
        val close = closingEmphasisIndex(line, marker)
        if (close < 0) return line
        val prefix = line.substring(marker.length, close)
        val candidate = prefix + line.substring(close + marker.length)
        return if (isStructuralLine(candidate) || bareMarkerRegex.matches(prefix)) candidate else line
    }

    private fun closingEmphasisIndex(line: String, marker: String): Int {
        var depth = 1
        var cursor = marker.length
        while (cursor < line.length) {
            val next = line.indexOf(marker, cursor)
            if (next < 0) return -1
            val before = line[next - 1]
            val after = line.getOrNull(next + marker.length)
            // An opener after whitespace belongs to inline content, not the structural wrapper.
            if (!before.isWhitespace()) {
                depth--
                if (depth == 0) return next
            } else if (after != null && !after.isWhitespace()) {
                depth++
            }
            cursor = next + marker.length
        }
        return -1
    }

    private fun structuralHeadingBody(line: String): String {
        val heading = stripMarkdownHeading(line)
        if (heading != line) return heading
        val hashes = line.takeWhile { it == '#' }.length
        // Accept the common compact answer heading without treating #1 Python comments as headings.
        if (hashes in 1..6 && englishAnswerHeadingRegex.matches(line.substring(hashes))) {
            return line.substring(hashes)
        }
        return line
    }

    private fun hasQuestionCue(line: String): Boolean {
        val body = englishQuestionRegex.matchEntire(line)?.groupValues?.get(2)
            ?: numberedPrefixRegex.find(line)?.range?.last?.let { line.substring(it) }
            ?: return false
        return '?' in body || '？' in body || questionCueRegex.containsMatchIn(body) ||
            QuestionTypeLabelParser.hasLeading(body)
    }

    private fun isCodeFieldValue(value: String): Boolean {
        val trimmed = value.trim()
        if (Regex("""^(?:while|for|do|switch|if)\h*(?:[(\{]|$)""").containsMatchIn(trimmed)) return true
        return CodeLikeTextGuard.looksLikeStandaloneCodeExpression(trimmed)
    }

    private fun isQuestionPrefix(line: String): Boolean =
        numberedPrefixRegex.containsMatchIn(line) || englishQuestionRegex.matches(line)

    private fun isStructuralLine(line: String): Boolean =
        isQuestionPrefix(line) || CompactQuestionRepair.isStandardOptionLine(line) ||
            chineseFieldRegex.containsMatchIn(line) || englishAnswerRegex.matches(line) ||
            englishAnalysisRegex.matches(line) || englishAnswerHeadingRegex.matches(line)
}
