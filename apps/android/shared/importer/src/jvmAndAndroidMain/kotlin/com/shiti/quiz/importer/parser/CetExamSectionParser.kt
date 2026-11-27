package com.shiti.quiz.importer.parser

import com.shiti.quiz.core.study.AnswerTokenParser

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.text.Normalizer
import java.util.Locale

/**
 * 识别并提取四六级等英语试卷中的非 Part III 结构化区块（Part I Writing、Part II Listening、Part IV Translation），
 * 以及带 `## 参考答案` 子标题的 Markdown 翻译/写作真题合集。
 */
object CetExamSectionParser {
    data class Extraction(
        val remainingText: String,
        val questions: List<Question>
    )

    private val cetPaperBannerRegex = Regex(
        """^\s*#\s+.*(?:大学英语[四六]级|四级|六级|CET-?[46]).*真题.*$""",
        RegexOption.IGNORE_CASE
    )
    private val cetWritingHeadingRegex = Regex(
        """^\s*(?:Part\s*(?:I|Ⅰ|1)|Section\s*(?:I|1))\s*(?:[/\-—:：]|\s)+\s*(?:Writing|写作|作文)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val cetListeningHeadingRegex = Regex(
        """^\s*Part\s*(?:II|Ⅱ|2)\s*(?:[/\-—:：]|\s)+\s*(?:Listening(?:\s+Comprehension)?|听力)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val cetReadingHeadingRegex = Regex(
        """^\s*Part\s*(?:III|Ⅲ|3)\s*(?:[/\-—:：]|\s)+\s*(?:Reading(?:\s+Comprehension)?|阅读理解)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val cetTranslationHeadingRegex = Regex(
        """^\s*Part\s*(?:IV|Ⅳ|4)\s*(?:[/\-—:：]|\s)+\s*(?:Translation|翻译)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val standaloneListeningCueRegex = Regex(
        """^\s*Questions?\s+\d{1,3}(?:\s*(?:and|to|-)\s*\d{1,3})?\s+(?:is|are)\s+based\s+on\s+.*you\s+have\s+just\s+heard\.?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val listeningCueLineRegex = Regex(
        """^\s*Questions?\s+\d{1,3}(?:\s*(?:and|to|-)\s*\d{1,3})?\s+(?:is|are)\s+based\s+on\s+.*\b(?:news\s+report|conversation|passage|recording|lecture|talk)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val subSectionLineRegex = Regex(
        """^\s*(Section\s*[A-C])\b(?:\s*[:：\-—/]?\s*.*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val directionsPrefixRegex = Regex("""^\s*Directions?\s*[:：]?\s*""", RegexOption.IGNORE_CASE)
    private val editorialNoListeningRegex = Regex(
        """^\s*(?:温馨提示|特别说明|注|说明)\s*[:：]?.*(?:听力|不再提供|未重复给出).*$""",
        RegexOption.IGNORE_CASE
    )
    private val numberedQuestionLineRegex = Regex("""^\s*(\d{1,3})\s*[.、．:：)）]\s*(.*)$""")
    private val optionStartRegex = Regex("""^\s*(?:[\(（\[【]?\s*([A-Za-z])\s*[\)）\]】]|([A-Za-z])\s*[.、．:：)）])\s*(.+)$""")

    private val markdownH1Regex = Regex("""^\s*#\s+([^#\n].*)$""")
    private val markdownH2Regex = Regex("""^\s*#{2,3}\s+([^#\n].*)$""")
    private val markdownTableSeparatorRegex = Regex("""^\|?(?:\s*:?-{2,}:?\s*\|)+\s*:?-{2,}:?\s*\|?$""")
    private val studyNoteAnswerHeadingRegex = Regex("""^(?:参考答案|参考译文|参考范文|标准答案|答案)$""")
    private val studyNoteAnalysisHeadingRegex = Regex("""^(?:重点|扩展|词汇|解析|答案解析|参考解析|解题思路|说明)$""")

    /**
     * 提取 `# 标题\n<题干>\n## 参考答案\n<译文/范文>\n[## 重点...]` 形式的 Markdown 主观题合集。
     * 仅当章节内含非编号客观答案的 `## 参考答案` 块时触发，避免干扰整卷底部编号答案表。
     */
    fun extractStudyNotes(text: String): Extraction {
        if (text.isBlank()) return Extraction(text, emptyList())
        val lines = text.lines()
        val h1Indices = lines.indices.filter { markdownH1Regex.matches(lines[it]) }
        if (h1Indices.isEmpty()) return Extraction(text, emptyList())

        val consumed = BooleanArray(lines.size)
        val questions = mutableListOf<Question>()

        h1Indices.forEachIndexed { idx, begin ->
            val h1Title = stripMarkdownEmphasis(markdownH1Regex.find(lines[begin])?.groupValues?.get(1).orEmpty()).trim()
            if (isCetPartHeading(h1Title) || cetPaperBannerRegex.matches(lines[begin].trim())) return@forEachIndexed
            val end = h1Indices.getOrNull(idx + 1) ?: lines.size
            val sectionLines = lines.subList(begin + 1, end)
            val parsed = parseSingleStudyNote(h1Title, sectionLines, questions.size + 1) ?: return@forEachIndexed
            questions += parsed
            for (i in begin until end) consumed[i] = true
        }

        if (questions.isEmpty()) return Extraction(text, emptyList())
        val remaining = lines.filterIndexed { i, _ -> !consumed[i] }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return Extraction(remaining, questions)
    }

    private fun parseSingleStudyNote(title: String, lines: List<String>, sequenceNumber: Int): Question? {
        var currentH2 = ""
        val promptLines = mutableListOf<String>()
        val answerLines = mutableListOf<String>()
        val analysisLines = mutableListOf<String>()

        for (raw in lines) {
            val trimmed = raw.trim()
            val h2Match = markdownH2Regex.find(trimmed)
            if (h2Match != null) {
                currentH2 = stripMarkdownEmphasis(h2Match.groupValues[1]).trim().trimEnd(':', '：')
                continue
            }
            if (trimmed.isBlank()) {
                when {
                    currentH2.isEmpty() && promptLines.isNotEmpty() -> promptLines += ""
                    studyNoteAnswerHeadingRegex.matches(currentH2) && answerLines.isNotEmpty() -> answerLines += ""
                }
                continue
            }
            when {
                currentH2.isEmpty() -> promptLines += stripMarkdownEmphasis(trimmed)
                studyNoteAnswerHeadingRegex.matches(currentH2) -> {
                    // 若是 "1. A" 这类集中客观答案区，不属于主观真题单篇译文，退出以便交由标准流程。
                    if (Regex("""^\d{1,3}\s*[.、．:：)]\s*[A-Za-z](?:\s|$)""").containsMatchIn(trimmed)) {
                        return null
                    }
                    answerLines += stripMarkdownEmphasis(trimmed)
                }
                studyNoteAnalysisHeadingRegex.matches(currentH2) -> {
                    if (markdownTableSeparatorRegex.matches(trimmed)) continue
                    if (trimmed.startsWith("|")) {
                        val cells = trimmed.split('|')
                            .map { stripMarkdownEmphasis(it).trim() }
                            .filter { it.isNotBlank() }
                        if (cells.size >= 2 && !(cells[0] == "中文" && cells[1] == "英文")) {
                            analysisLines += "${cells[0]} — ${cells.drop(1).joinToString(" ")}"
                        }
                    } else {
                        analysisLines += stripMarkdownEmphasis(trimmed)
                    }
                }
            }
        }

        val stem = promptLines.joinToString("\n").replace(Regex("""\n{3,}"""), "\n\n").trim()
        val answerText = answerLines.joinToString("\n").replace(Regex("""\n{3,}"""), "\n\n").trim()
        if (stem.isBlank() || answerText.isBlank()) return null

        return Question(
            number = sequenceNumber.toString(),
            type = QuestionType.SHORT,
            question = stem,
            answer = listOf(answerText),
            analysis = analysisLines.joinToString("\n").trim(),
            category = title
        )
    }

    fun extract(text: String, separateAnswerText: String = "", globalAnswerText: String = ""): Extraction {
        if (text.isBlank()) return Extraction(text, emptyList())
        val lines = text.lines()
        val consumed = BooleanArray(lines.size)
        val questions = mutableListOf<Question>()
        val combinedAnswerSource = listOf(separateAnswerText, globalAnswerText)
            .filter { it.isNotBlank() }
            .joinToString("\n")

        val parsedAnswerMap = if (combinedAnswerSource.isNotBlank()) {
            (AnswerParser.parse(combinedAnswerSource) + AnswerSectionParser.parse(combinedAnswerSource))
                .associateBy { normalizeQuestionIndex(it.number) }
        } else {
            emptyMap()
        }

        // 消费顶部试卷总标题（如 "# 2023 年 06 月大学英语四级考试真题（第 1 套）"），防止后续零散行误生成伪题目。
        val firstNonBlank = lines.indexOfFirst { it.isNotBlank() }
        if (firstNonBlank >= 0 && cetPaperBannerRegex.matches(lines[firstNonBlank].trim())) {
            consumed[firstNonBlank] = true
        }

        var cursor = 0
        while (cursor < lines.size) {
            if (consumed[cursor]) {
                cursor++
                continue
            }
            val cleaned = cleanMarkdownHeadingLine(lines[cursor])
            when {
                cetWritingHeadingRegex.matches(cleaned) -> {
                    val end = findPartBoundary(lines, cursor + 1)
                    parseWritingBlock(cleaned, lines.subList(cursor + 1, end), combinedAnswerSource)?.let { questions += it }
                    for (i in cursor until end) consumed[i] = true
                    cursor = end
                }
                cetListeningHeadingRegex.matches(cleaned) -> {
                    val end = findPartBoundary(lines, cursor + 1)
                    questions += parseListeningBlock(cleaned, lines.subList(cursor + 1, end), parsedAnswerMap)
                    // 即使第 3 套省略听力仅保留说明，也要标记为已消费，避免误并入 Section A/B。
                    for (i in cursor until end) consumed[i] = true
                    cursor = end
                }
                standaloneListeningCueRegex.matches(cleaned) && hasStemlessListeningAhead(lines, cursor + 1) -> {
                    val end = findPartBoundary(lines, cursor + 1)
                    questions += parseListeningBlock("Part II Listening Comprehension", lines.subList(cursor, end), parsedAnswerMap)
                    for (i in cursor until end) consumed[i] = true
                    cursor = end
                }
                cetTranslationHeadingRegex.matches(cleaned) -> {
                    val end = findPartBoundary(lines, cursor + 1)
                    parseTranslationBlock(cleaned, lines.subList(cursor + 1, end), combinedAnswerSource)?.let { questions += it }
                    for (i in cursor until end) consumed[i] = true
                    cursor = end
                }
                else -> cursor++
            }
        }

        val remaining = lines.filterIndexed { index, _ -> !consumed[index] }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return Extraction(remaining, questions)
    }

    private fun isCetPartHeading(cleanedLine: String): Boolean {
        return cetWritingHeadingRegex.matches(cleanedLine) ||
            cetListeningHeadingRegex.matches(cleanedLine) ||
            cetReadingHeadingRegex.matches(cleanedLine) ||
            cetTranslationHeadingRegex.matches(cleanedLine)
    }

    private fun findPartBoundary(lines: List<String>, start: Int): Int {
        var idx = start
        while (idx < lines.size) {
            val trimmed = lines[idx].trim()
            if (trimmed.isNotBlank()) {
                val cleaned = cleanMarkdownHeadingLine(trimmed)
                if (isCetPartHeading(cleaned) || SectionTitleParser.isAnswerSectionHeading(cleaned)) {
                    break
                }
                if (SectionTitleParser.parse(trimmed) != null && !subSectionLineRegex.matches(cleaned)) {
                    break
                }
            }
            idx++
        }
        return idx
    }

    private fun hasStemlessListeningAhead(lines: List<String>, start: Int): Boolean {
        var idx = start
        while (idx < lines.size) {
            val trimmed = lines[idx].trim()
            if (trimmed.isBlank()) {
                idx++
                continue
            }
            val match = numberedQuestionLineRegex.find(trimmed) ?: return false
            return optionStartRegex.matches(match.groupValues[2].trim())
        }
        return false
    }

    private fun parseWritingBlock(
        headingTitle: String,
        lines: List<String>,
        externalAnswerSource: String
    ): Question? {
        val body = lines
            .map { stripMarkdownEmphasis(it.trim()) }
            .dropWhile { it.isBlank() }
            .dropLastWhile { it.isBlank() }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        if (body.isBlank()) return null

        val refAnswer = extractNamedSubjectiveAnswer(
            externalAnswerSource,
            Regex("""^\s*(?:[\[【]?\s*(?:Part\s*(?:I|Ⅰ|1)\s*[/\-—:：]?\s*Writing|写作(?:参考)?(?:范文|答案)|参考范文|Sample\s+Essay|Reference\s+Writing)\s*[\]】]?)\s*(?:[:：]\s*(.*))?$""", RegexOption.IGNORE_CASE)
        )

        return Question(
            number = "写作",
            type = QuestionType.SHORT,
            question = body,
            answer = if (refAnswer.isNotBlank()) listOf(refAnswer) else emptyList(),
            category = headingTitle
        )
    }

    private fun parseTranslationBlock(
        headingTitle: String,
        lines: List<String>,
        externalAnswerSource: String
    ): Question? {
        val cleanedLines = lines
            .map { stripMarkdownEmphasis(it.trim()) }
            .dropWhile { it.isBlank() }
            .dropLastWhile { it.isBlank() }
        val nonDirections = cleanedLines.filterNot { line ->
            directionsPrefixRegex.containsMatchIn(line) &&
                line.contains("translate a passage from Chinese into English", ignoreCase = true)
        }
        val contentLines = if (nonDirections.any { it.isNotBlank() }) nonDirections else cleanedLines
        val passage = contentLines
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        if (passage.isBlank()) return null

        val refAnswer = extractNamedSubjectiveAnswer(
            externalAnswerSource,
            Regex("""^\s*(?:[\[【]?\s*(?:Part\s*(?:IV|Ⅳ|4)\s*[/\-—:：]?\s*Translation|翻译(?:参考)?(?:答案|译文)|参考译文|Reference\s+Translation)\s*[\]】]?)\s*(?:[:：]\s*(.*))?$""", RegexOption.IGNORE_CASE)
        )

        return Question(
            number = "翻译",
            type = QuestionType.SHORT,
            question = passage,
            answer = if (refAnswer.isNotBlank()) listOf(refAnswer) else emptyList(),
            category = headingTitle
        )
    }

    private fun parseListeningBlock(
        partTitle: String,
        lines: List<String>,
        parsedAnswerMap: Map<String, ParsedAnswerEntry>
    ): List<Question> {
        val result = mutableListOf<Question>()
        var currentSubSection = ""
        var currentCue = ""
        var activeNumber: String? = null
        var stemLines = mutableListOf<String>()
        var optionMap = linkedMapOf<String, String>()

        fun flushItem() {
            val number = activeNumber ?: return
            if (optionMap.size >= 2) {
                val options = normalizeSequentialAlphaOptions(
                    optionMap.entries.map { (k, v) -> Option(k, v) }
                )
                val validKeys = options.map { it.key.uppercase() }.toSet()
                val rawStem = stemLines.joinToString(" ").replace(Regex("""\s+"""), " ").trim()
                val stem = rawStem.ifBlank {
                    if (currentCue.isNotBlank()) {
                        "请根据录音内容选择最佳答案（第 $number 题：$currentCue）"
                    } else {
                        "请根据录音内容选择最佳答案（第 $number 题）"
                    }
                }
                val entry = parsedAnswerMap[normalizeQuestionIndex(number)]
                val resolvedAns = entry?.answer.orEmpty()
                    .flatMap { AnswerTokenParser.parseObjectiveAnswers(it, validKeys.toList()).ifEmpty { listOf(it) } }
                    .filter { it.uppercase() in validKeys }
                    .distinct()
                val qType = if (resolvedAns.size > 1) QuestionType.MULTIPLE else QuestionType.SINGLE
                val category = listOfNotNull(
                    partTitle.ifBlank { "Part II Listening" },
                    currentSubSection.ifBlank { null }
                ).joinToString(" · ")
                result += Question(
                    number = number,
                    type = qType,
                    question = stem,
                    options = options,
                    answer = resolvedAns,
                    analysis = entry?.analysis.orEmpty(),
                    category = category
                )
            }
            activeNumber = null
            stemLines = mutableListOf()
            optionMap = linkedMapOf()
        }

        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) continue
            val cleaned = cleanMarkdownHeadingLine(trimmed)

            if (subSectionLineRegex.matches(cleaned)) {
                flushItem()
                currentSubSection = subSectionLineRegex.find(cleaned)?.groupValues?.get(1)?.trim().orEmpty()
                currentCue = ""
                continue
            }
            if (directionsPrefixRegex.containsMatchIn(cleaned)) {
                flushItem()
                continue
            }
            if (listeningCueLineRegex.matches(cleaned)) {
                flushItem()
                currentCue = cleaned
                continue
            }
            if (activeNumber == null && editorialNoListeningRegex.matches(cleaned)) {
                continue
            }

            val qMatch = numberedQuestionLineRegex.find(trimmed)
            if (qMatch != null) {
                val nextNum = qMatch.groupValues[1]
                val remainder = stripMarkdownEmphasis(qMatch.groupValues[2].trim())
                flushItem()
                activeNumber = nextNum
                if (remainder.isNotBlank()) {
                    splitInlineOptionSegments(remainder).forEach { segment ->
                        val optMatch = optionStartRegex.find(segment)
                        if (optMatch != null) {
                            val key = Normalizer.normalize(optMatch.groupValues[1].ifBlank { optMatch.groupValues[2] }, Normalizer.Form.NFKC)
                                .uppercase(Locale.ROOT)
                            val optText = optMatch.groupValues[3].trim()
                            if (optText.isNotBlank()) optionMap[key] = optText
                        } else {
                            stemLines += segment
                        }
                    }
                }
                continue
            }

            if (activeNumber != null) {
                val optLine = stripMarkdownEmphasis(trimmed)
                splitInlineOptionSegments(optLine).forEach { segment ->
                    val optMatch = optionStartRegex.find(segment)
                    if (optMatch != null) {
                        val key = Normalizer.normalize(optMatch.groupValues[1].ifBlank { optMatch.groupValues[2] }, Normalizer.Form.NFKC)
                            .uppercase(Locale.ROOT)
                        val optText = optMatch.groupValues[3].trim()
                        if (optText.isNotBlank()) {
                            optionMap[key] = optText
                        }
                    } else if (optionMap.isNotEmpty()) {
                        val lastKey = optionMap.keys.last()
                        optionMap[lastKey] = "${optionMap[lastKey]} $segment".replace(Regex("""\s+"""), " ").trim()
                    } else {
                        stemLines += segment
                    }
                }
            }
        }
        flushItem()
        return result
    }

    private fun extractNamedSubjectiveAnswer(answerSource: String, headingRegex: Regex): String {
        if (answerSource.isBlank()) return ""
        val lines = answerSource.lines()
        var collecting = false
        val collected = mutableListOf<String>()
        for (raw in lines) {
            val cleaned = cleanMarkdownHeadingLine(raw)
            if (!collecting) {
                val match = headingRegex.find(cleaned)
                if (match != null) {
                    collecting = true
                    val tail = match.groupValues.getOrNull(1).orEmpty().trim()
                    if (tail.isNotBlank()) collected += stripMarkdownEmphasis(tail)
                }
                continue
            }
            if (cleaned.isNotBlank() && (
                    isCetPartHeading(cleaned) ||
                        SectionTitleParser.parse(cleaned) != null ||
                        numberedQuestionLineRegex.matches(cleaned)
                    )
            ) {
                break
            }
            collected += stripMarkdownEmphasis(raw.trim())
        }
        return collected
            .dropWhile { it.isBlank() }
            .dropLastWhile { it.isBlank() }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }
}
