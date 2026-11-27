package com.shiti.quiz.importer.parser

import com.shiti.quiz.core.study.AnswerTokenParser

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.importer.model.WordBankSupport
import java.text.Normalizer
import java.util.Locale

/**
 * 提取并解析复合扩展题型：阅读理解 / 材料复合题（READING）、选词填空 / 七选五 / 十二选十（WORD_BANK）、信息匹配 / 配对连线题（MATCHING）。
 * 仅由显式分区标题或显式题型标签触发，避免干扰普通题库与共用题干兜底策略。
 */
object ExtendedCompoundParser {
    data class Extraction(
        val remainingText: String,
        val questions: List<Question>
    )

    private val readingHeadingRegex = Regex(
        """^\s*(?:(?:第?[一二三四五六七八九十0-9]+)\s*[、.．:：)]\s*)?(?:阅读理解(?:题)?|材料复合题|材料综合题|篇章阅读|短文理解|Reading\s+Comprehension)(?:\s*[（(].*[)）])?\s*[:：.]?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val wordBankHeadingRegex = Regex(
        """^\s*(?:(?:第?[一二三四五六七八九十0-9]+)\s*[、.．:：)]\s*)?(?:选词填空(?:题)?|七选五|五选五|六选五|十选十|十二选十|十五选十|选句填空|选词填句|词汇填空|Word\s*Bank|Banked\s*Cloze)(?:\s*[（(].*[)）])?\s*[:：.]?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val matchingHeadingRegex = Regex(
        """^\s*(?:(?:第?[一二三四五六七八九十0-9]+)\s*[、.．:：)]\s*)?(?:段落信息匹配(?:题)?|信息匹配(?:题)?|段落匹配(?:题)?|配对连线(?:题)?|匹配题|配对题|连线题|搭配题|Matching)(?:\s*[（(].*[)）])?\s*[:：.]?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val taggedBlockStartRegex = Regex(
        """^\s*(?:(?:第\s*)?(\d{1,3}(?:\s*[-~～]\s*\d{1,3})?)\s*(?:题)?\s*[.、．:：)）]\s*)?(?:[\[【（(]\s*(阅读理解(?:题)?|材料复合题|材料综合题|篇章阅读|短文理解|选词填空(?:题)?|七选五|五选五|六选五|十选十|十二选十|十五选十|选句填空|选词填句|词汇填空|段落信息匹配(?:题)?|信息匹配(?:题)?|段落匹配(?:题)?|配对连线(?:题)?|匹配题|配对题|连线题|搭配题)\s*[\]】）)])\s*(.*)$"""
    )

    private val optionLineStartRegex = Regex("""^\s*(?:[\(（\[【]?\s*([A-Za-z])\s*[\)）\]】]|([A-Za-z])\s*[.、．:：)）])\s*(.+)$""")
    private val inlineOptionMarkerRegex = Regex("""(?:^|\s)(?:[\(（\[【]\s*([A-Za-z])\s*[\)）\]】]|([A-Za-z])\s*[.、．:：)）])\s*""")
    private val numberedItemRegex = Regex("""^\s*(?:[（(]\s*(\d{1,3})\s*[)）]|(?:第\s*)?(\d{1,3})\s*(?:题)?\s*[.、．:：)）])\s*(.+)$""")
    private val blankNumberRegex = Regex("""(?<![A-Za-z0-9])[（(]\s*(\d{1,3})\s*[)）]|(?<![A-Za-z0-9])\[\s*(\d{1,3})\s*\]|(?<![A-Za-z0-9])[_＿]+\s*(\d{1,3})\s*[_＿]+(?![A-Za-z0-9])|(?<![A-Za-z0-9])(\d{1,3})\s*[_＿]{2,}|[_＿]{2,}\s*(\d{1,3})(?![0-9])""")
    private val explicitAnswerLineRegex = Regex("""^\s*(?:[\[【]\s*)?(?:参考答案|正确答案|标准答案|本题答案|答案|Answer(?:s|\s+Key)?)(?:\s*[\]】])?\s*[:：]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val explicitAnalysisLineRegex = Regex("""^\s*(?:[\[【]\s*)?(?:答案解析|参考解析|解题思路|解析|说明|Analysis|Explanation)(?:\s*[\]】])?\s*[:：]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val numberedKeyAnswerRegex = Regex("""(?<![0-9A-Za-z\-~～至到])(?:第\s*)?(\d{1,3})\s*(?:题|空)?\s*[.、:：)）=-]?\s*(?:[\[【]?\s*(?:参考答案|正确答案|标准答案|答案)\s*[\]】]?\s*[:：]?\s*)?([A-Za-z])\b(?!(?:\s+[a-z]))""")
    private val wordPoolHeaderRegex = Regex("""^\s*(?:备选词(?:汇总|表)?|候选词(?:汇|表)?|备选项|候选项|词库|Word\s*Bank|Options?|Candidates?)\s*[:：]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val passageBreakRegex = Regex(
        """^\s*(?:Passage\s*(?:One|Two|Three|Four|[A-Z0-9]+)|Text\s*[A-Z0-9]+|第[一二三四五六七八九十0-9]+篇|材料[一二三四五六七八九十0-9]+|阅读理解\s*[（(]?[一二三四五0-9]+[）)]?)\s*[:：.]?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val passageQuestionsCueRegex = Regex(
        """^\s*Questions?\s+\d{1,3}\s+(?:to|and)\s+\d{1,3}\s+are\s+based\s+on\s+the\s+following\s+passage\.?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val cetReadingContainerRegex = Regex(
        """^\s*Part\s*(?:III|Ⅲ|3)\s*(?:[/\-—:：]|\s)+\s*(?:Reading(?:\s+Comprehension)?|阅读理解)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val cetNonReadingPartRegex = Regex(
        """^\s*Part\s*(?:I|II|IV|Ⅰ|Ⅱ|Ⅳ|1|2|4)\s*(?:[/\-—:：]|\s)+\s*(?:Writing|Listening|Translation|写作|听力|翻译)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val sectionLetterHeadingRegex = Regex(
        """^\s*Section\s*([A-C])\b(?:\s*[:：\-—/]?\s*.*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val cetWordBankCueRegex = Regex("""(?:a\s+passage\s+with\s+(?:\w+|\d+)\s+blanks|ten\s+blanks|word\s*bank|list\s+of\s+choices)""", RegexOption.IGNORE_CASE)
    private val cetMatchingCueRegex = Regex("""(?:(?:\w+|\d+)\s+statements|each\s+paragraph\s+is\s+marked\s+with\s+a\s+letter|choose\s+a\s+paragraph\s+more\s+than\s+once)""", RegexOption.IGNORE_CASE)
    private val cetReadingCueRegex = Regex("""there\s+are\s+\d+\s+passages|followed\s+by\s+(?:some\s+)?questions|four\s+choices\s+marked""", RegexOption.IGNORE_CASE)
    private val cetDirectionsLineRegex = Regex(
        """^\s*Directions?\s*[:：]\s*(?:In\s+this\s+section,\s+(?:there\s+is\s+a\s+passage\s+with\s+(?:\w+|\d+)\s+blanks|you\s+are\s+going\s+to\s+read\s+a\s+passage\s+with\s+(?:(?:\w+|\d+)\s+)?statements(?:\s+attached\s+to\s+it)?)|There\s+are\s+\d+\s+passages\s+in\s+this\s+section)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val markdownTableSeparatorRegex = Regex("""^\|?(?:\s*:?-{2,}:?\s*\|)+\s*:?-{2,}:?\s*\|?$""")
    private val inlineChoiceInItemRegex = Regex("""[\(（]\s*([A-Za-z])\s*[\)）]\s*$""")

    fun extract(text: String, separateAnswerText: String = "", globalAnswerText: String = ""): Extraction {
        if (text.isBlank()) return Extraction(text, emptyList())
        val lines = text.lines()
        val consumed = BooleanArray(lines.size)
        val questions = mutableListOf<Question>()
        val combinedAnswerSource = listOf(separateAnswerText, globalAnswerText)
            .filter { it.isNotBlank() }
            .joinToString("\n")

        var cetReadingParentTitle = ""
        var cursor = 0
        while (cursor < lines.size) {
            val trimmed = lines[cursor].trim()
            val cleaned = cleanMarkdownHeadingLine(trimmed)
            if (cetNonReadingPartRegex.matches(cleaned) || SectionTitleParser.isAnswerSectionHeading(cleaned)) {
                cetReadingParentTitle = ""
            }
            if (cetReadingContainerRegex.matches(cleaned)) {
                if (hasReadingSubSectionsAhead(lines, cursor + 1)) {
                    cetReadingParentTitle = "Part III Reading"
                    consumed[cursor] = true
                    cursor++
                    continue
                }
            }

            val sectionKind = classifyHeadingAt(lines, cursor, inCetReadingContext = cetReadingParentTitle.isNotBlank())
            val taggedMatch = if (sectionKind == null) taggedBlockStartRegex.find(trimmed) else null
            val taggedKind = taggedMatch?.groupValues?.getOrNull(2)?.let { QuestionTypeLabelParser.parseLabel(it) }
                ?.takeIf { it in setOf(QuestionType.READING, QuestionType.WORD_BANK, QuestionType.MATCHING) }

            val kind = sectionKind ?: taggedKind
            if (kind == null) {
                cursor++
                continue
            }

            val begin = cursor
            var end = begin + 1
            while (end < lines.size) {
                val probe = lines[end].trim()
                if (probe.isNotBlank()) {
                    val cleanedProbe = cleanMarkdownHeadingLine(probe)
                    if (SectionTitleParser.isAnswerSectionHeading(cleanedProbe) ||
                        (SectionTitleParser.parse(cleanedProbe) != null && !isSubHeadingInsideSection(cleanedProbe, kind)) ||
                        classifyHeadingAt(lines, end, inCetReadingContext = cetReadingParentTitle.isNotBlank()) != null ||
                        sectionLetterHeadingRegex.matches(cleanedProbe) ||
                        taggedBlockStartRegex.matches(probe)
                    ) {
                        break
                    }
                    if (taggedKind != null && end > begin + 1 && lines[end - 1].isBlank() &&
                        QuestionTypeLabelParser.hasLeading(probe)
                    ) {
                        break
                    }
                }
                end++
            }

            val blockLines = lines.subList(begin, end).toMutableList()
            val headingTitle = if (sectionKind != null) {
                val rawHead = cleanMarkdownHeadingLine(blockLines.removeAt(0))
                if (cetReadingParentTitle.isNotBlank() && sectionLetterHeadingRegex.matches(rawHead)) {
                    "$cetReadingParentTitle · $rawHead"
                } else {
                    rawHead
                }
            } else {
                val numberPrefix = taggedMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
                val tagLabel = taggedMatch?.groupValues?.getOrNull(2)?.trim().orEmpty()
                val remainder = taggedMatch?.groupValues?.getOrNull(3)?.trim().orEmpty()
                blockLines[0] = remainder
                if (numberPrefix.isNotBlank()) "$tagLabel" else tagLabel
            }

            val extractedQuestions = when (kind) {
                QuestionType.WORD_BANK -> listOfNotNull(parseWordBankBlock(headingTitle, blockLines, combinedAnswerSource))
                QuestionType.MATCHING -> listOfNotNull(parseMatchingBlock(headingTitle, blockLines, combinedAnswerSource))
                QuestionType.READING -> parseReadingSection(headingTitle, blockLines, combinedAnswerSource)
                else -> emptyList()
            }

            if (extractedQuestions.isNotEmpty()) {
                questions += extractedQuestions
                for (i in begin until end) consumed[i] = true
            }
            cursor = end
        }

        val remaining = lines.filterIndexed { index, _ -> !consumed[index] }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return Extraction(remaining, questions)
    }

    private fun hasReadingSubSectionsAhead(lines: List<String>, start: Int): Boolean {
        for (i in start until lines.size) {
            val cleaned = cleanMarkdownHeadingLine(lines[i])
            if (cleaned.isBlank()) continue
            if (cetNonReadingPartRegex.matches(cleaned) || SectionTitleParser.isAnswerSectionHeading(cleaned)) return false
            if (sectionLetterHeadingRegex.matches(cleaned)) return true
        }
        return false
    }

    private fun classifyHeadingAt(lines: List<String>, index: Int, inCetReadingContext: Boolean): QuestionType? {
        val raw = lines[index].trim()
        if (raw.isBlank()) return null
        val cleaned = cleanMarkdownHeadingLine(raw)
        classifyHeading(cleaned)?.let { return it }
        if (cetReadingContainerRegex.matches(cleaned)) return QuestionType.READING

        val sectionMatch = sectionLetterHeadingRegex.find(cleaned) ?: return null
        val letter = sectionMatch.groupValues[1].uppercase(Locale.ROOT)
        val previewLines = mutableListOf<String>()
        for (probeIdx in (index + 1) until lines.size) {
            val probe = cleanMarkdownHeadingLine(lines[probeIdx])
            if (probe.isBlank()) continue
            if (cetNonReadingPartRegex.matches(probe) ||
                SectionTitleParser.isAnswerSectionHeading(probe) ||
                sectionLetterHeadingRegex.matches(probe)
            ) break
            previewLines += probe
            if (previewLines.size >= 50) break
        }
        val previewJoined = previewLines.joinToString("\n")
        if (Regex("""\b(?:you\s+will\s+hear|will\s+be\s+spoken|will\s+be\s+played|you\s+have\s+just\s+heard)\b""", RegexOption.IGNORE_CASE)
                .containsMatchIn(previewJoined)
        ) {
            return null
        }
        return when {
            cetWordBankCueRegex.containsMatchIn(previewJoined) -> QuestionType.WORD_BANK
            cetMatchingCueRegex.containsMatchIn(previewJoined) -> QuestionType.MATCHING
            cetReadingCueRegex.containsMatchIn(previewJoined) ||
                previewLines.any { passageBreakRegex.matches(it) || passageQuestionsCueRegex.matches(it) } -> QuestionType.READING
            !inCetReadingContext -> null
            else -> when {
                hasWordBankStructure(previewLines) -> QuestionType.WORD_BANK
                hasMatchingStructure(previewLines) -> QuestionType.MATCHING
                letter == "C" || hasReadingStructure(previewLines) -> QuestionType.READING
                else -> null
            }
        }
    }

    private fun hasWordBankStructure(previewLines: List<String>): Boolean {
        val hasBlanks = previewLines.any { blankNumberRegex.containsMatchIn(it) }
        if (!hasBlanks) return false
        val tablePoolRows = previewLines.count { it.contains("|") && optionLineStartRegex.containsMatchIn(it.replace("|", " ").trim()) }
        val multiColumnPoolRows = previewLines.count { line ->
            val trimmed = line.trim()
            trimmed.length <= 100 && inlineOptionMarkerRegex.findAll(trimmed).count() >= 2
        }
        val singleOptionPoolRows = previewLines.count { line ->
            val trimmed = line.trim()
            trimmed.length <= 80 && optionLineStartRegex.matches(trimmed)
        }
        val hasNumberedQuestions = previewLines.any { numberedItemRegex.matches(it.trim()) }
        return tablePoolRows >= 2 ||
            multiColumnPoolRows >= 2 ||
            (!hasNumberedQuestions && singleOptionPoolRows >= 3) ||
            wordPoolHeaderRegex.containsMatchIn(previewLines.joinToString("\n"))
    }

    private fun hasMatchingStructure(previewLines: List<String>): Boolean {
        val letteredParas = previewLines.count { line ->
            val m = optionLineStartRegex.find(line)
            m != null && line.length >= 60
        }
        val numberedStatements = previewLines.count { numberedItemRegex.matches(it) }
        return letteredParas >= 4 && numberedStatements >= 3
    }

    private fun hasReadingStructure(previewLines: List<String>): Boolean {
        val proseLines = previewLines.count { !numberedItemRegex.matches(it) && !optionLineStartRegex.matches(it) && it.length >= 60 }
        val mcqQuestions = previewLines.count { numberedItemRegex.matches(it) }
        val mcqOptions = previewLines.count { optionLineStartRegex.matches(it) }
        return proseLines >= 2 && mcqQuestions >= 2 && mcqOptions >= 4
    }

    private fun classifyHeading(line: String): QuestionType? {
        if (line.isBlank()) return null
        return when {
            wordBankHeadingRegex.matches(line) -> QuestionType.WORD_BANK
            matchingHeadingRegex.matches(line) -> QuestionType.MATCHING
            readingHeadingRegex.matches(line) -> QuestionType.READING
            else -> null
        }
    }

    private fun isSubHeadingInsideSection(line: String, kind: QuestionType): Boolean {
        val cleaned = cleanMarkdownHeadingLine(line)
        if (kind == QuestionType.READING && (passageBreakRegex.matches(cleaned) || passageQuestionsCueRegex.matches(cleaned))) {
            return true
        }
        return false
    }

    private fun parseWordBankBlock(
        category: String,
        lines: List<String>,
        externalAnswerSource: String
    ): Question? {
        val optionMap = linkedMapOf<String, String>()
        val proseLines = mutableListOf<String>()
        val localAnswerLines = mutableListOf<String>()
        val localAnalysisLines = mutableListOf<String>()
        var inAnswer = false
        var inAnalysis = false
        var inWordPool = false

        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) {
                if (!inAnswer && !inAnalysis && proseLines.isNotEmpty()) proseLines += ""
                inWordPool = false
                continue
            }
            val line = stripMarkdownEmphasis(trimmed)
            val analysisMatch = explicitAnalysisLineRegex.find(line)
            if (analysisMatch != null) {
                if (inAnswer || localAnswerLines.isNotEmpty() || line.startsWith("解析") || line.startsWith("答案解析") || line.startsWith("[解析") || line.startsWith("【解析")) {
                    inAnalysis = true
                    inAnswer = false
                    inWordPool = false
                    val tail = analysisMatch.groupValues[1].trim()
                    if (tail.isNotBlank()) localAnalysisLines += tail
                    continue
                }
            }
            if (inAnalysis) {
                localAnalysisLines += line
                continue
            }
            if (looksLikeExplicitAnswerStart(line)) {
                inAnswer = true
                inWordPool = false
                localAnswerLines += line
                continue
            }
            if (inAnswer) {
                localAnswerLines += line
                continue
            }
            if (cetDirectionsLineRegex.matches(line)) {
                continue
            }

            if (trimmed.contains('|')) {
                if (markdownTableSeparatorRegex.matches(trimmed) || trimmed.replace("|", "").isBlank()) {
                    inWordPool = true
                    continue
                }
                val cells = trimmed.split('|')
                    .map { stripMarkdownEmphasis(it).trim() }
                    .filter { it.isNotBlank() }
                if (cells.isNotEmpty() && cells.any { optionLineStartRegex.matches(it) }) {
                    inWordPool = true
                    cells.forEach { cell -> parseWordPoolLine(cell, optionMap, forcePool = true) }
                    continue
                }
            }

            val poolMatch = wordPoolHeaderRegex.find(line)
            if (poolMatch != null) {
                inWordPool = true
                val inlineRest = poolMatch.groupValues[1].trim()
                if (inlineRest.isNotBlank()) {
                    parseWordPoolLine(inlineRest, optionMap, forcePool = true)
                }
                continue
            }

            if (parseWordPoolLine(line, optionMap, forcePool = inWordPool)) {
                continue
            }
            inWordPool = false
            proseLines += line
        }

        val options = normalizeSequentialOptions(optionMap)
        if (options.size < 2) return null

        val rawPassage = proseLines.joinToString("\n").replace(Regex("""\n{3,}"""), "\n\n").trim()
        if (rawPassage.isBlank()) return null

        val passage = if (detectPassageBlankNumbers(rawPassage).isEmpty() && WordBankSupport.countBlankMarkers(rawPassage) == 0) {
            repairStandaloneWordBankBlanks(rawPassage)
        } else {
            rawPassage
        }
        val detectedBlankNumbers = detectPassageBlankNumbers(passage)
        val blankCount = maxOf(detectedBlankNumbers.size, WordBankSupport.countBlankMarkers(passage))
        val targetNumbers = resolveWordBankTargetNumbers(detectedBlankNumbers, blankCount)

        val validKeys = options.map { it.key.uppercase() }.toSet()
        val localAnswers = parseSlotAnswerMap(localAnswerLines.joinToString("\n"), targetNumbers, validKeys)
        val globalAnswers = if (localAnswers.size < targetNumbers.size) {
            parseSlotAnswerMap(externalAnswerSource, targetNumbers, validKeys)
        } else emptyMap()
        val mergedAnswers = localAnswers + globalAnswers.filterKeys { it !in localAnswers }

        val orderedAnswers = if (targetNumbers.isNotEmpty() && (mergedAnswers.isNotEmpty() || blankCount > 0)) {
            targetNumbers.map { mergedAnswers[it].orEmpty() }
        } else {
            emptyList()
        }
        val cleanAnswers = if (orderedAnswers.all { it.isBlank() }) emptyList() else orderedAnswers

        val warnings = mutableListOf<String>()
        if (cleanAnswers.isEmpty()) {
            warnings += "选词填空未识别到参考答案，请人工核对"
        } else if (cleanAnswers.any { it.isBlank() }) {
            val missing = cleanAnswers.count { it.isBlank() }
            warnings += "选词填空共 ${cleanAnswers.size} 空，其中 $missing 空未匹配到答案"
        }

        val displayNumber = if (targetNumbers.size >= 2) "${targetNumbers.first()}-${targetNumbers.last()}" else targetNumbers.firstOrNull()?.toString() ?: "1"
        return Question(
            number = displayNumber,
            type = QuestionType.WORD_BANK,
            question = passage,
            options = options,
            answer = cleanAnswers,
            analysis = localAnalysisLines.joinToString("\n").trim(),
            category = category,
            warnings = warnings
        )
    }

    private fun parseMatchingBlock(
        category: String,
        lines: List<String>,
        externalAnswerSource: String
    ): Question? {
        val optionMap = linkedMapOf<String, String>()
        val leftItems = mutableListOf<SubQuestion>()
        val promptLines = mutableListOf<String>()
        val localAnswerLines = mutableListOf<String>()
        val localAnalysisLines = mutableListOf<String>()
        var inAnswer = false
        var inAnalysis = false
        var seenStructured = false

        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) continue
            val line = stripMarkdownEmphasis(trimmed)
            if (cetDirectionsLineRegex.matches(line)) continue
            val analysisMatch = explicitAnalysisLineRegex.find(line)
            if (analysisMatch != null) {
                if (inAnswer || leftItems.isNotEmpty() && !optionLineStartRegex.matches(line)) {
                    val content = analysisMatch.groupValues[1].trim()
                    if (leftItems.isNotEmpty() && !inAnswer) {
                        val last = leftItems.removeLast()
                        val nextAnalysis = listOf(last.analysis, content).filter { it.isNotBlank() }.joinToString("\n")
                        leftItems += last.copy(analysis = nextAnalysis)
                    } else {
                        inAnalysis = true
                        inAnswer = false
                        if (content.isNotBlank()) localAnalysisLines += content
                    }
                    continue
                }
            }
            if (inAnalysis) {
                localAnalysisLines += line
                continue
            }
            if (looksLikeExplicitAnswerStart(line)) {
                inAnswer = true
                localAnswerLines += line
                continue
            }
            if (inAnswer) {
                localAnswerLines += line
                continue
            }

            if (wordPoolHeaderRegex.matches(line)) {
                val tail = wordPoolHeaderRegex.find(line)?.groupValues?.getOrNull(1).orEmpty().trim()
                if (tail.isNotBlank()) parseWordPoolLine(tail, optionMap, forcePool = true)
                continue
            }

            if (parseWordPoolLine(line, optionMap, forcePool = false, allowAscendingGaps = leftItems.isEmpty())) {
                seenStructured = true
                continue
            }

            val numMatch = numberedItemRegex.find(line)
            if (numMatch != null) {
                val num = numMatch.groupValues.drop(1).take(2).firstOrNull { it.isNotBlank() } ?: (leftItems.size + 1).toString()
                var body = numMatch.groupValues[3].trim()
                var inlineAns = ""
                inlineChoiceInItemRegex.find(body)?.let { match ->
                    inlineAns = match.groupValues[1].uppercase()
                    body = body.removeRange(match.range).trim()
                }
                leftItems += SubQuestion(
                    number = num,
                    type = QuestionType.SINGLE,
                    question = body,
                    answer = if (inlineAns.isNotBlank()) listOf(inlineAns) else emptyList()
                )
                seenStructured = true
                continue
            }

            if (!seenStructured) {
                promptLines += line
            } else if (leftItems.isNotEmpty()) {
                val last = leftItems.removeLast()
                leftItems += last.copy(question = "${last.question} $line".trim())
            } else if (optionMap.isNotEmpty()) {
                val lastKey = optionMap.keys.last()
                optionMap[lastKey] = "${optionMap[lastKey]} $line".trim()
            }
        }

        val options = normalizeSequentialOptions(optionMap)
        if (options.size < 2 || leftItems.isEmpty()) return null

        val validKeys = options.map { it.key.uppercase() }.toSet()
        val numbers = leftItems.mapNotNull { it.number.toIntOrNull() }.ifEmpty { (1..leftItems.size).toList() }
        val localAnswers = parseSlotAnswerMap(localAnswerLines.joinToString("\n"), numbers, validKeys)
        val globalAnswers = if (localAnswers.size < leftItems.size) {
            parseSlotAnswerMap(externalAnswerSource, numbers, validKeys)
        } else emptyMap()
        val mergedMap = localAnswers + globalAnswers.filterKeys { it !in localAnswers }

        val resolvedItems = leftItems.mapIndexed { idx, sub ->
            val num = sub.number.toIntOrNull() ?: (idx + 1)
            val resolvedKey = sub.answer.firstOrNull()?.takeIf { it in validKeys } ?: mergedMap[num].orEmpty()
            sub.copy(
                options = options,
                answer = if (resolvedKey.isNotBlank()) listOf(resolvedKey) else emptyList()
            )
        }
        val parentAnswers = resolvedItems.map { it.answer.firstOrNull().orEmpty() }
        val cleanParentAnswers = if (parentAnswers.all { it.isBlank() }) emptyList() else parentAnswers
        val prompt = promptLines.joinToString("\n").trim().ifBlank { "请完成以下信息匹配：" }
        val displayNumber = if (resolvedItems.size >= 2) "${resolvedItems.first().number}-${resolvedItems.last().number}" else resolvedItems.first().number

        return Question(
            number = displayNumber,
            type = QuestionType.MATCHING,
            question = prompt,
            options = options,
            answer = cleanParentAnswers,
            subQuestions = resolvedItems,
            analysis = localAnalysisLines.joinToString("\n").trim(),
            category = category
        )
    }

    private fun parseReadingSection(
        category: String,
        lines: List<String>,
        externalAnswerSource: String
    ): List<Question> {
        val passageChunks = splitReadingPassages(lines)
        if (passageChunks.isEmpty()) return emptyList()
        return passageChunks.mapNotNull { chunkLines ->
            parseSingleReadingPassage(category, chunkLines, externalAnswerSource)
        }
    }

    private fun splitReadingPassages(lines: List<String>): List<List<String>> {
        val nonEmpty = lines.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
        if (nonEmpty.isEmpty()) return emptyList()

        val chunks = mutableListOf<MutableList<String>>()
        var current = mutableListOf<String>()
        var seenSubQuestions = false
        var seenSubQuestionDetails = false
        var justStartedBreak = false

        for (index in nonEmpty.indices) {
            val rawLine = nonEmpty[index].trim()
            if (rawLine.isBlank()) {
                if (current.isNotEmpty()) current += ""
                continue
            }
            val cleanedLine = cleanMarkdownHeadingLine(rawLine)
            if (cetDirectionsLineRegex.matches(cleanedLine)) {
                continue
            }

            if (passageBreakRegex.matches(cleanedLine) ||
                (!justStartedBreak && passageQuestionsCueRegex.matches(cleanedLine) && seenSubQuestions)
            ) {
                if (current.any { it.isNotBlank() }) {
                    chunks += current
                    current = mutableListOf()
                }
                seenSubQuestions = false
                seenSubQuestionDetails = false
                justStartedBreak = passageBreakRegex.matches(cleanedLine)
                current += cleanedLine
                continue
            }
            justStartedBreak = false

            val line = stripMarkdownEmphasis(cleanedLine)
            val isNumStart = numberedItemRegex.matches(line)
            val isOptionOrMeta = optionLineStartRegex.matches(line) ||
                looksLikeExplicitAnswerStart(line) ||
                explicitAnalysisLineRegex.matches(line)

            // 已完成至少一道含选项/答案的小题后，若再次出现长篇非编号阅读材料段，且后面仍有新小题，则切分为新篇章。
            if (seenSubQuestions && seenSubQuestionDetails && !isNumStart && !isOptionOrMeta && line.length >= 25) {
                val hasSubAhead = (index + 1 until nonEmpty.size).any { probeIdx ->
                    val probe = stripMarkdownEmphasis(nonEmpty[probeIdx].trim())
                    numberedItemRegex.matches(probe) && !looksLikeExplicitAnswerStart(probe)
                }
                if (hasSubAhead) {
                    chunks += current
                    current = mutableListOf(line)
                    seenSubQuestions = false
                    seenSubQuestionDetails = false
                    continue
                }
            }

            if (isNumStart && !looksLikeExplicitAnswerStart(line)) {
                seenSubQuestions = true
            } else if (seenSubQuestions && isOptionOrMeta) {
                seenSubQuestionDetails = true
            }
            current += line
        }
        if (current.any { it.isNotBlank() }) chunks += current
        return chunks
    }

    private fun parseSingleReadingPassage(
        category: String,
        chunkLines: List<String>,
        externalAnswerSource: String
    ): Question? {
        // 提取文末集中“答案/解析”块（如果有），同时剥离显式“Passage 1”等标签行之后的材料内容。
        var endSubIndex = chunkLines.size
        val localAnswerLines = mutableListOf<String>()
        var scanningAnswers = false
        for (i in chunkLines.indices) {
            val trimmed = chunkLines[i].trim()
            if (!scanningAnswers && i > 0 && looksLikePassageLevelAnswerBlock(chunkLines, i)) {
                endSubIndex = i
                scanningAnswers = true
            }
            if (scanningAnswers) {
                localAnswerLines += trimmed
            }
        }

        val contentLines = chunkLines.subList(0, endSubIndex)
        val firstSubIndex = contentLines.indexOfFirst { raw ->
            val t = raw.trim()
            val match = numberedItemRegex.find(t) ?: return@indexOfFirst false
            val body = match.groupValues[3].trim()
            // 避免把文章第一句的年份 "2024. China..." 误切为小题
            val num = match.groupValues.drop(1).take(2).firstOrNull { it.isNotBlank() }?.toIntOrNull()
            num != null && num <= 200 && body.isNotEmpty()
        }
        if (firstSubIndex <= 0) return null

        val passageText = contentLines.subList(0, firstSubIndex)
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        if (passageText.isBlank()) return null

        val rawSubLines = contentLines.subList(firstSubIndex, contentLines.size)
        val subText = rawSubLines
            .flatMap { line ->
                val trimmed = line.trim()
                val numMatch = numberedItemRegex.find(trimmed)
                if (numMatch != null) {
                    val splitBody = splitInlineOptionSegments(numMatch.groupValues[3].trim())
                    if (splitBody.size > 1) {
                        val prefix = trimmed.substring(0, numMatch.groups[3]!!.range.first).trimEnd()
                        listOf("$prefix ${splitBody.first()}") + splitBody.drop(1)
                    } else listOf(line)
                } else {
                    splitInlineOptionSegments(trimmed)
                }
            }
            .joinToString("\n")
        val subBlocks = QuestionBlockSplitter.split(subText, allowUnnumbered = false)
        if (subBlocks.isEmpty()) return null

        val repairedSubs = QuestionParser.parseStandardFirst(subText, allowUnnumbered = false)
        val parsedByNumber = repairedSubs.associateBy { it.number.trim() }
        val parsedSubs = subBlocks.mapNotNull { block ->
            val parsed = parsedByNumber[block.number.trim()] ?: StandardQuestionParser.parseBlock(block) ?: run {
                // 处理如 ClozeQuestionParserTest 中 "1. A. red B. green..." 无题干只列选项的小题
                val options = parseInlineOrVerticalOptions(block.lines.joinToString("\n"))
                if (options.size >= 2) {
                    Question(
                        number = block.number,
                        type = QuestionType.SINGLE,
                        question = "第 ${block.number} 小题",
                        options = options
                    )
                } else null
            } ?: return@mapNotNull null

            val leafType = parsed.type.takeIf { it in ReadingSupport.allowedSubTypes } ?: QuestionType.SHORT
            parsed.copy(type = leafType)
        }
        if (parsedSubs.isEmpty()) return null

        val answerSources = listOf(localAnswerLines.joinToString("\n"), externalAnswerSource)
            .filter { it.isNotBlank() }
            .joinToString("\n")
        val parsedAnswersByNumber = if (answerSources.isNotBlank()) {
            (AnswerParser.parse(answerSources) + AnswerSectionParser.parse(answerSources))
                .associateBy { normalizeQuestionIndex(it.number) }
        } else emptyMap()

        val slotNumbers = parsedSubs.mapNotNull { it.number.toIntOrNull() }
        val compactSlotAnswers = if (slotNumbers.isNotEmpty() && localAnswerLines.isNotEmpty()) {
            parseSlotAnswerMap(localAnswerLines.joinToString("\n"), slotNumbers, ('A'..'Z').map(Char::toString).toSet())
        } else emptyMap()

        val trailingTypeRegex = Regex("""[（(\[【]\s*(多选题?|不定项(?:选择(?:题)?)?|判断题?|排序题?)\s*[）)\]】]\s*$""")
        val subs = parsedSubs.mapIndexed { idx, q ->
            val keyNum = normalizeQuestionIndex(q.number)
            val fromEntry = parsedAnswersByNumber[keyNum]
            val slotKey = q.number.toIntOrNull()?.let { compactSlotAnswers[it] }
            val resolvedAnswer = when {
                q.answer.isNotEmpty() -> q.answer
                fromEntry != null -> normalizeSubEntryAnswer(q, fromEntry.answer)
                !slotKey.isNullOrBlank() -> listOf(slotKey)
                else -> emptyList()
            }
            val trailingType = trailingTypeRegex.find(q.question)?.groupValues?.get(1)?.let {
                com.shiti.quiz.importer.model.QuestionTypeSupport.parseExternalType(it)
            }
            val resolvedType = when {
                trailingType != null && trailingType in ReadingSupport.allowedSubTypes && q.type == QuestionType.SINGLE -> trailingType
                q.type == QuestionType.SINGLE && resolvedAnswer.size > 1 && q.options.isNotEmpty() &&
                    resolvedAnswer.all { key -> q.options.any { opt -> opt.key.equals(key, true) } } -> QuestionType.MULTIPLE
                else -> q.type
            }
            val resolvedAnalysis = q.analysis.ifBlank { fromEntry?.analysis.orEmpty() }
            SubQuestion(
                id = q.id,
                number = q.number.ifBlank { (idx + 1).toString() },
                type = resolvedType,
                question = q.question,
                options = normalizeSequentialAlphaOptions(q.options),
                answer = resolvedAnswer,
                blankAnswers = q.blankAnswers,
                analysis = resolvedAnalysis
            )
        }

        val displayNumber = if (subs.size == 1) subs.first().number else "${subs.first().number}-${subs.last().number}"
        val encodedAnswers = subs.map { ReadingSupport.encodeSubAnswer(it.answer) }
        val cleanAnswers = if (encodedAnswers.all { it.isBlank() }) emptyList() else encodedAnswers
        return Question(
            number = displayNumber,
            type = QuestionType.READING,
            question = passageText,
            answer = cleanAnswers,
            subQuestions = subs,
            category = category
        )
    }

    private fun normalizeSubEntryAnswer(sub: Question, rawAnswer: List<String>): List<String> {
        if (rawAnswer.isEmpty()) return emptyList()
        return when (sub.type) {
            QuestionType.JUDGE -> AnswerTokenParser.parseJudgeAnswer(rawAnswer.joinToString(",")).ifEmpty { rawAnswer }
            QuestionType.ORDERING -> AnswerTokenParser.parseOrderedSequence(rawAnswer.joinToString(","), sub.options.map { it.key })
                .ifEmpty { rawAnswer }
            QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE ->
                AnswerTokenParser.parseObjectiveAnswers(rawAnswer.joinToString(","), sub.options.map { it.key })
                    .ifEmpty { rawAnswer }
            else -> rawAnswer
        }
    }

    private fun looksLikePassageLevelAnswerBlock(lines: List<String>, index: Int): Boolean {
        val line = lines[index].trim()
        if (SectionTitleParser.isAnswerSectionHeading(line)) return true
        if (!looksLikeExplicitAnswerStart(line)) return false
        val subQuestionMarkersInLine = numberedKeyAnswerRegex.findAll(line).count()
        if (subQuestionMarkersInLine >= 2) return false
        // If there are NO more numbered sub-questions with options ahead, an answer block at the end of a passage applies to multiple sub-questions if it lists multiple keys
        val laterLines = lines.subList(index, lines.size).joinToString("\n")
        return numberedKeyAnswerRegex.findAll(laterLines).count() >= 2
    }

    private fun looksLikeExplicitAnswerStart(line: String): Boolean =
        Regex("""^\s*(?:[\[【]\s*)?(?:参考答案|正确答案|标准答案|本题答案|答案|Answer(?:s|\s+Key)?)(?:\s*[\]】])?\s*[:：]""", RegexOption.IGNORE_CASE)
            .containsMatchIn(line)

    private fun parseWordPoolLine(
        line: String,
        optionMap: MutableMap<String, String>,
        forcePool: Boolean,
        allowAscendingGaps: Boolean = false
    ): Boolean {
        val inlineMarkers = inlineOptionMarkerRegex.findAll(line).toList()
        if (inlineMarkers.size >= 2) {
            val keys = inlineMarkers.map {
                val rawKey = it.groupValues[1].ifBlank { it.groupValues[2] }
                Normalizer.normalize(rawKey, Normalizer.Form.NFKC).uppercase(Locale.ROOT)
            }
            val segments = inlineMarkers.mapIndexed { idx, marker ->
                val start = marker.range.last + 1
                val end = inlineMarkers.getOrNull(idx + 1)?.range?.first ?: line.length
                line.substring(start, end).trim()
            }
            val looksLikeWordPoolRow = forcePool || segments.all { it.length <= 50 }
            if (looksLikeWordPoolRow && isLikelyOptionKeySequence(keys, optionMap.keys)) {
                inlineMarkers.forEachIndexed { idx, _ ->
                    val key = keys[idx]
                    val value = segments[idx].trim(';', '；', ',', '，').trim()
                    if (value.isNotBlank()) optionMap[key] = value
                }
                return true
            }
        }

        optionLineStartRegex.find(line)?.let { match ->
            val rawKey = match.groupValues[1].ifBlank { match.groupValues[2] }
            val key = Normalizer.normalize(rawKey, Normalizer.Form.NFKC).uppercase(Locale.ROOT)
            val text = match.groupValues[3].trim()
            val dottedAbbrev = !forcePool && line.contains('.') &&
                Regex("""^\s*[A-Za-z]\.\s*[A-Z]\.""").containsMatchIn(line)
            val allowedSingleKey = forcePool ||
                (key == "A" && optionMap.isEmpty()) ||
                (optionMap.isNotEmpty() && isNextOrKnownOptionKey(
                    key = key,
                    existingKeys = optionMap.keys,
                    allowOverwrite = forcePool,
                    allowAscendingGaps = allowAscendingGaps
                ))
            if (allowedSingleKey && text.isNotBlank() && !dottedAbbrev && !looksLikeEnglishProseSentenceStart(line, key)) {
                optionMap[key] = text
                return true
            }
        }

        if (forcePool && optionMap.isEmpty()) {
            val tokens = line.split(Regex("""[\s,，、;；/|]+""")).map { it.trim() }.filter { it.isNotBlank() }
            if (tokens.size in 2..26) {
                tokens.forEachIndexed { index, word ->
                    optionMap[('A' + index).toString()] = word
                }
                return true
            }
        }
        return false
    }

    private fun parseInlineOrVerticalOptions(rawText: String): List<Option> {
        val map = linkedMapOf<String, String>()
        rawText.lineSequence().forEach { line ->
            parseWordPoolLine(line.trim(), map, forcePool = false)
        }
        return normalizeSequentialOptions(map)
    }

    private fun looksLikeEnglishProseSentenceStart(line: String, key: String): Boolean {
        if (key !in setOf("A", "I")) return false
        return Regex("""^\s*$key\s+[a-z]""").containsMatchIn(line) && !Regex("""^\s*$key\s*[.、．:：)）]""").containsMatchIn(line)
    }

    private fun isLikelyOptionKeySequence(keys: List<String>, existingKeys: Set<String>): Boolean {
        if (keys.size < 2 || keys.distinct().size != keys.size) return false
        val first = keys.first().first()
        if (first == 'A' && existingKeys.isEmpty()) return true
        return existingKeys.isNotEmpty() && keys.all { it[0] in 'A'..'Z' }
    }

    private fun isNextOrKnownOptionKey(
        key: String,
        existingKeys: Set<String>,
        allowOverwrite: Boolean = true,
        allowAscendingGaps: Boolean = false
    ): Boolean {
        if (key in existingKeys) return allowOverwrite
        val ch = key.firstOrNull() ?: return false
        if (ch > 'A' && (ch - 1).toString() in existingKeys) return true
        val maxExisting = existingKeys.mapNotNull { it.firstOrNull() }.maxOrNull() ?: return ch == 'A'
        return ch > maxExisting && (allowAscendingGaps || ch - maxExisting <= 2)
    }

    private fun normalizeSequentialOptions(map: Map<String, String>): List<Option> {
        return map.entries
            .sortedBy { it.key }
            .map { Option(it.key, it.value) }
    }

    private fun repairStandaloneWordBankBlanks(passage: String): String {
        val tokenRegex = Regex(
            """(?<!\d\.)(?<![A-Za-z0-9$\-])(\d{1,2})(?!\.\d)(?![A-Za-z0-9%$])(?!(?:\s*(?:seconds?|minutes?|hours?|days?|weeks?|years?|months?|percent|million|billion|a\.?m\.?|p\.?m\.?)\b))""",
            RegexOption.IGNORE_CASE
        )
        val candidates = tokenRegex.findAll(passage)
            .mapNotNull { m ->
                val value = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                if (value in 1..99) m to value else null
            }
            .toList()
        if (candidates.size < 4) return passage

        var bestRun: List<Pair<MatchResult, Int>> = emptyList()
        for (startIdx in candidates.indices) {
            val startVal = candidates[startIdx].second
            val run = mutableListOf(candidates[startIdx])
            var lastVal = startVal
            for (nextIdx in (startIdx + 1) until candidates.size) {
                val candVal = candidates[nextIdx].second
                if (candVal in (lastVal + 1)..(lastVal + 2)) {
                    run += candidates[nextIdx]
                    lastVal = candVal
                }
            }
            if (run.size > bestRun.size) {
                bestRun = run
            }
        }
        if (bestRun.size < 4) return passage

        val result = StringBuilder(passage.length + bestRun.size * 6)
        var lastCursor = 0
        bestRun.forEach { (match, num) ->
            val before = passage.substring(lastCursor, match.range.first)
            val trimmedBefore = before.replace(Regex("""[ \t]+$"""), " ")
            result.append(trimmedBefore)
            if (trimmedBefore.isNotEmpty() && !trimmedBefore.last().isWhitespace() && trimmedBefore.last() !in "([{\"'“‘") {
                result.append(' ')
            }
            result.append('(').append(num).append(")____")
            val nextChar = passage.getOrNull(match.range.last + 1)
            lastCursor = match.range.last + 1
            if (nextChar != null && !nextChar.isWhitespace() && nextChar !in ",.;:!?)]}\"'”’") {
                result.append(' ')
            }
        }
        val tail = passage.substring(lastCursor).replace(Regex("""^[ \t]+(?=[,.;:!?])"""), "")
        result.append(tail)
        return result.toString()
    }

    private fun resolveWordBankTargetNumbers(detectedBlankNumbers: List<Int>, blankCount: Int): List<Int> {
        if (blankCount <= 0) return listOf(1)
        if (detectedBlankNumbers.size == blankCount) return detectedBlankNumbers
        if (detectedBlankNumbers.isNotEmpty()) {
            val min = detectedBlankNumbers.min()
            val max = detectedBlankNumbers.max()
            if (max - min + 1 == blankCount) return (min..max).toList()
        }
        return (1..blankCount).toList()
    }

    private fun detectPassageBlankNumbers(passage: String): List<Int> {
        return blankNumberRegex.findAll(passage)
            .mapNotNull { m -> m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.toIntOrNull() }
            .distinct()
            .toList()
    }

    private fun parseSlotAnswerMap(text: String, numbers: List<Int>, validKeys: Set<String>): Map<Int, String> {
        if (text.isBlank() || numbers.isEmpty()) return emptyMap()
        val result = linkedMapOf<Int, String>()

        val rangeSlotRegex = Regex(
            """(?<![0-9A-Za-z])(\d{1,3})\s*[-~～至到]\s*(\d{1,3})\s*[:：]?\s*([A-Za-z][A-Za-z\s,，、/|]{0,80}?)(?=(?:\s+\d{1,3}\s*[-~～至到.:：]|\s*$|\n|\[|【|解析))"""
        )
        val consumedRanges = mutableListOf<IntRange>()
        rangeSlotRegex.findAll(text).forEach { match ->
            val start = match.groupValues[1].toIntOrNull() ?: return@forEach
            val end = match.groupValues[2].toIntOrNull() ?: return@forEach
            val expectedLen = end - start + 1
            if (expectedLen !in 2..26 || (start..end).any { it !in numbers }) return@forEach
            val body = match.groupValues[3].trim()
            val spacedTokens = body.split(Regex("""[\s,，、/|]+""")).filter { it.isNotBlank() }
            val resolved: List<String>? = when {
                spacedTokens.size == expectedLen ->
                    spacedTokens.map { it.uppercase() }.takeIf { list -> list.all { it in validKeys } }
                spacedTokens.size == 1 && Regex("""^[A-Za-z]{$expectedLen}$""").matches(spacedTokens[0]) ->
                    spacedTokens[0].uppercase().map(Char::toString).takeIf { list -> list.all { it in validKeys } }
                else -> null
            }
            if (resolved != null) {
                resolved.forEachIndexed { offset, key ->
                    result[start + offset] = key
                }
                consumedRanges += match.range
            }
        }

        val singleSlotText = if (consumedRanges.isEmpty()) {
            text
        } else {
            val sb = StringBuilder(text)
            consumedRanges.forEach { range ->
                for (i in range) sb[i] = ' '
            }
            sb.toString()
        }

        numberedKeyAnswerRegex.findAll(singleSlotText).forEach { m ->
            val num = m.groupValues[1].toIntOrNull() ?: return@forEach
            val key = m.groupValues[2].uppercase()
            if (num in numbers && key in validKeys) {
                result.putIfAbsent(num, key)
            }
        }
        if (result.isNotEmpty()) return result

        val payload = text.trim()
            .replace(Regex("""^(?:参考答案|正确答案|标准答案|本题答案|答案|Answers?|Answer\s+Key)\s*[:：]?\s*""", RegexOption.IGNORE_CASE), "")
        val separated = payload.split(Regex("""[\s,，、;；/|→\->]+"""))
            .map { it.trim().uppercase() }
            .filter { it in validKeys }
        if (separated.size == numbers.size) {
            return numbers.zip(separated).toMap()
        }
        val compact = payload.replace(Regex("""[\s,，、;；/|]+"""), "").uppercase()
        if (compact.length == numbers.size && compact.all { it.toString() in validKeys }) {
            return numbers.zip(compact.map(Char::toString)).toMap()
        }
        return emptyMap()
    }
}
