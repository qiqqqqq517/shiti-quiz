package com.shiti.quiz.importer.parser

import com.shiti.quiz.core.study.AnswerTokenParser
import com.shiti.quiz.importer.model.QuestionType

data class ParsedAnswerEntry(
    val number: String,
    val answer: List<String>,
    val analysis: String = "",
    val type: com.shiti.quiz.importer.model.QuestionType? = null,
    val category: String = "",
    val sequence: Int = 0
)

object AnswerParser {
    private const val ANSWER_LABEL_PATTERN = "答案|正确答案|参考答案|标准答案|参考要点|参考思路|答题要点|答题思路|作答思路|评分要点|参考作答|答"
    private const val ANALYSIS_LABEL_PATTERN = "答案解析|解题思路|解析思路|解题分析|参考解析|详解|分析|理由|解答|解析|说明"
    private const val ANSWER_SEPARATOR_PATTERN = """(?:\s*(?:[:：,，、.．;；]|为)\s*|\s+|(?=\s*[\(（]))"""
    private const val SEPARATED_CHOICE_PATTERN = """[A-Ha-h](?:\s*[,，、;；/\\]\s*[A-Ha-h]|(?!\s+[A-Ha-h]\s*项)\s+[A-Ha-h]){1,7}(?=$|[\s,，、;；)）\]】。]|[.．](?![A-Za-z0-9_])|(?:$ANALYSIS_LABEL_PATTERN))"""
    private const val OBJECTIVE_ANSWER_VALUE_PATTERN = """[\(（]?\s*(?:[A-Ha-h]\s*(?:-|－|–|—|~|～|至|到)\s*[A-Ha-h]|全选|[A-Ha-h](?:[A-Ha-h]{0,7})(?![A-Za-z])|全部|全部选|以上全选|所有选项|全都选|都选|对|错|正确|错误|√|✓|✔|☑|×|✗|✖|❌|True|False)\s*[\)）]?"""
    private const val LABELED_OBJECTIVE_ANSWER_VALUE_PATTERN = """(?:[\(（]?\s*$SEPARATED_CHOICE_PATTERN\s*[\)）]?|$OBJECTIVE_ANSWER_VALUE_PATTERN)"""
    private val inlineEntryRegex = Regex(
        """(?:第\s*)?(\d{1,4})\s*(?:题)?\s*[.、．:：]?\s*(?:(?:答案)$ANSWER_SEPARATOR_PATTERN)?($OBJECTIVE_ANSWER_VALUE_PATTERN)(?=\s*(?:\d{1,4}\s*[.、．:：]|$|\[|【|解析|[;；]))""",
        RegexOption.IGNORE_CASE
    )
    private val answerAnalysisLineRegex = Regex(
        """^\s*(?:第\s*)?(\d{1,4})\s*(?:题)?\s*[.、．:：]?\s*(?:(?:本题)?(?:答案|正确答案|参考答案|标准答案)$ANSWER_SEPARATOR_PATTERN)?($OBJECTIVE_ANSWER_VALUE_PATTERN)\s*[.。]?\s*(?:\[?\s*(?:$ANALYSIS_LABEL_PATTERN)\s*\]?\s*[:：]?|【\s*(?:$ANALYSIS_LABEL_PATTERN)\s*】\s*[:：]?)?\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val rangeEntryRegex = Regex(
        """^\s*(\d{1,4})\s*[-~～至]\s*(\d{1,4})\s*[:：]\s*(.+)$"""
    )
    private val multiGroupRangeEntryRegex = Regex(
        """(?<![0-9A-Za-z])(\d{1,4})\s*[-~～至]\s*(\d{1,4})\s*[:：]?\s*([A-Ha-h][A-Ha-h\s,，、/|]{0,60}?)(?=(?:\s+\d{1,4}\s*[-~～至.:：]|\s*$))"""
    )
    private val bracketAnswerLineRegex = Regex(
        """^\s*(?:第\s*)?(\d{1,4})\s*(?:题)?\s*[.、．:：]?\s*(?:[【\[]\s*(?:答案|正确答案|参考答案|标准答案|解析)\s*[】\]]|(?:本题)?(?:答案|正确答案|参考答案|标准答案|解析)$ANSWER_SEPARATOR_PATTERN)\s*($LABELED_OBJECTIVE_ANSWER_VALUE_PATTERN)\s*[.。]?\s*(?:[【\[]?\s*(?:$ANALYSIS_LABEL_PATTERN)\s*[】\]]?\s*[:：]?)?\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val simpleAnswerTailRegex = Regex(
        """^\s*(?:第\s*)?(\d{1,4})\s*(?:题)?\s*[.、．:：]?\s*([\(（]?\s*[A-Ha-h](?:[A-Ha-h]{0,7})(?![A-Za-z])\s*[\)）]?)(?=\s|$|[\u4e00-\u9fa5])\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val multipleBracketEntryRegex = Regex(
        """(?:第\s*)?(\d{1,4})\s*(?:题)?\s*[【\[]\s*(?:答案|正确答案|参考答案|标准答案)\s*[】\]]\s*($LABELED_OBJECTIVE_ANSWER_VALUE_PATTERN)""",
        RegexOption.IGNORE_CASE
    )
    private val expressionAnswerLineRegex = Regex(
        """^\s*(?:第\s*)?(\d{1,4})\s*(?:题)?\s*[.、．:：)）]?\s*(?:(?:本题)?(?:答案|正确答案|参考答案|标准答案|正确选项)\s*(?:为|是)|(?:本题)?(?:应选|故选))\s*($LABELED_OBJECTIVE_ANSWER_VALUE_PATTERN)\s*[.。,:：，、;；]?\s*(?:[【\[]?\s*(?:$ANALYSIS_LABEL_PATTERN)\s*[】\]]?\s*[:：]?)?\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val labeledAnswerLineRegex = Regex(
        """^\s*(?:第\s*)?(\d{1,4})\s*(?:题)?\s*[.、．:：)）]?\s*(?:(?:本题)?(?:答案|正确答案|参考答案|标准答案|正确选项)$ANSWER_SEPARATOR_PATTERN)\s*($LABELED_OBJECTIVE_ANSWER_VALUE_PATTERN)\s*[.。,:：，、;；]?\s*(?:[【\[]?\s*(?:$ANALYSIS_LABEL_PATTERN)\s*[】\]]?\s*[:：]?)?\s*(.*)$""",
        RegexOption.IGNORE_CASE
    )
    private val subjectiveAnswerLineRegex = Regex(
        """^\s*(?:(?:第\s*)?([一二三四五六七八九十百0-9]{1,4})\s*(?:题|问)?|(?:问题|题目)\s*([一二三四五六七八九十百0-9]{1,4}))\s*[.、．:：]?\s*(?:本题)?(?:$ANSWER_LABEL_PATTERN)$ANSWER_SEPARATOR_PATTERN(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val englishSubjectiveAnswerLineRegex = Regex(
        """^\s*(?:(?:第\s*)?([0-9]{1,4})\s*(?:题|问)?|(?:问题|题目)\s*([0-9]{1,4}))\s*[.、．:：)]?\s*(?:Correct\s+)?Answer\s*[:：]\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val tableQuestionNumberRowRegex = Regex(
        """^\s*(?:题号|题目|序号)\s*[:：]?\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val tableAnswerRowRegex = Regex(
        """^\s*(?:答案|正确答案|参考答案|标准答案)\s*[:：]?\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val tableNumberTokenRegex = Regex("""(?:第\s*)?([0-9]{1,4}|[一二三四五六七八九十百]{1,4})(?:\s*题)?""")
    private val compactAnswerPairRegex = Regex("""(\d{1,4})\s*([A-Ha-h])(?=\s*\d{1,4}|\s*$)""")
    private val compactAnswerNoiseRegex = Regex("""[\s,，、;；:：.．\-—_()（）\[\]【】第章节单项选择题答案参考标准正确]+""")
    private val analysisOnlySectionHeadingRegex = Regex(
        """^\s*(?:[一二三四五六七八九十百]+|\d{1,3})?[、.．]?\s*(?:答案解析|集中解析|参考解析|解析区|解题思路|解析思路|解题分析|详解|分析|理由|解答|解析|说明)\s*[:：]?\s*$"""
    )
    private val leadingNumberedAnswerLineRegex = Regex("""^\s*(?:第\s*)?(\d{1,4})\s*(?:题)?[.、．:：)）]""")
    private val numberedAnalysisOnlyLineRegex = Regex(
        """^\s*(?:第\s*)?(\d{1,4})\s*(?:题)?\s*[.、．:：)）]\s*(.+)$"""
    )
    private val followingAnalysisLabelRegex = Regex(
        """^(?:#{1,6}\s+)?(?:[【\[]\s*(?:$ANALYSIS_LABEL_PATTERN)\s*[】\]]\s*[:：]?|(?:$ANALYSIS_LABEL_PATTERN)(?:\s*[:：]|(?=$)))\s*(.*)$"""
    )
    private val numberedAnswerBoundaryRegex = Regex(
        """^(?:第\s*)?[0-9一二三四五六七八九十百]{1,4}(?:\s*题)?(?:\s*[.、．:：)）]|\s*(?:[【\[]\s*(?:$ANSWER_LABEL_PATTERN)\s*[】\]]|(?:本题)?(?:$ANSWER_LABEL_PATTERN)$ANSWER_SEPARATOR_PATTERN)|\s+(?:$OBJECTIVE_ANSWER_VALUE_PATTERN)(?=\s|$))""",
        RegexOption.IGNORE_CASE
    )


    private data class AnswerParseContext(
        val lines: List<String>,
        val index: Int,
        val currentType: QuestionType?,
        val currentCategory: String,
        val sequence: Int
    ) {
        val line: String get() = lines[index]
    }

    private sealed class AnswerRuleResult(open val consumedLines: Int) {
        data class Entries(
            val values: List<ParsedAnswerEntry>,
            override val consumedLines: Int = 1
        ) : AnswerRuleResult(consumedLines)

        data class ConsumeLine(
            val nextType: QuestionType?,
            val nextCategory: String? = null,
            override val consumedLines: Int = 1
        ) : AnswerRuleResult(consumedLines)
    }

    private data class AnswerParseRule(
        val name: String,
        val parse: (AnswerParseContext) -> AnswerRuleResult?
    )

    private val answerParseRules = listOf(
        AnswerParseRule("table_answer", ::parseTableAnswerRule),
        AnswerParseRule("compact_answer_line", ::parseCompactAnswerLineRule),
        AnswerParseRule("labeled_answer", ::parseLabeledAnswerRule),
        AnswerParseRule("expression_answer", ::parseExpressionAnswerRule),
        AnswerParseRule("subjective_answer", ::parseSubjectiveAnswerRule),
        AnswerParseRule("section_heading", ::parseSectionHeadingRule),
        AnswerParseRule("range_answer", ::parseRangeAnswerRule),
        AnswerParseRule("multiple_bracket_answer", ::parseMultipleBracketAnswerRule),
        AnswerParseRule("bracket_answer", ::parseBracketAnswerRule),
        AnswerParseRule("inline_multi_answer", ::parseInlineMultiAnswerRule),
        AnswerParseRule("answer_analysis", ::parseAnswerAnalysisRule),
        AnswerParseRule("inline_single_answer", ::parseInlineSingleAnswerRule),
        AnswerParseRule("simple_tail_answer", ::parseSimpleTailAnswerRule)
    )

    internal fun ruleNamesForTest(): List<String> = answerParseRules.map { it.name }

    fun parse(
        text: String,
        questionTypesByNumber: Map<String, QuestionType> = emptyMap()
    ): List<ParsedAnswerEntry> {
        val entries = mutableListOf<ParsedAnswerEntry>()
        var currentType: QuestionType? = null
        var currentCategory = ""
        var sequence = 0
        var inNumberedAnalysisSection = false

        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        var index = 0
        while (index < lines.size) {
            if (analysisOnlySectionHeadingRegex.matches(lines[index])) {
                inNumberedAnalysisSection = true
                index += 1
                continue
            }
            if (inNumberedAnalysisSection) {
                val analysisEntry = parseNumberedAnalysisOnlyLine(lines[index])
                if (analysisEntry != null) {
                    val entry = analysisEntry
                    upsertEntry(entries, entry.copy(sequence = sequence))
                    sequence += 1
                    index += 1
                    continue
                }
            }

            val numberType = leadingNumberedAnswerLineRegex.find(lines[index])?.groupValues?.get(1)
                ?.let(::normalizeQuestionIndex)?.let(questionTypesByNumber::get)
            val context = AnswerParseContext(lines, index, numberType ?: currentType, currentCategory, sequence)
            val result = answerParseRules.firstNotNullOfOrNull { rule -> rule.parse(context) }

            when (result) {
                is AnswerRuleResult.Entries -> {
                    val nextIndex = index + result.consumedLines
                    val single = result.values.singleOrNull()
                    val continuation = if (single != null && single.answer.isNotEmpty()) {
                        readFollowingAnalysis(lines, nextIndex)
                    } else null
                    if (single != null && continuation != null) {
                        val (analysis, _) = continuation
                        entries += single.copy(
                            analysis = listOf(single.analysis, analysis).filter(String::isNotBlank).joinToString("\n")
                        )
                    } else {
                        entries += result.values
                    }
                    result.values.lastOrNull { it.category.isNotBlank() }?.let { entry ->
                        currentCategory = entry.category
                        currentType = entry.type ?: currentType
                    }
                    sequence += result.values.size
                    index = continuation?.second ?: nextIndex
                    inNumberedAnalysisSection = false
                }
                is AnswerRuleResult.ConsumeLine -> {
                    currentType = result.nextType
                    result.nextCategory?.let { currentCategory = it }
                    index += result.consumedLines
                    inNumberedAnalysisSection = false
                }
                null -> index += 1
            }
        }

        return entries
    }

    private fun readFollowingAnalysis(lines: List<String>, start: Int): Pair<String, Int>? {
        val label = lines.getOrNull(start)?.let(followingAnalysisLabelRegex::matchEntire) ?: return null
        val body = mutableListOf<String>()
        label.groupValues[1].takeIf(String::isNotBlank)?.let(body::add)
        var index = start + 1
        while (index < lines.size) {
            val line = lines[index]
            if (numberedAnswerBoundaryRegex.containsMatchIn(line) ||
                tableQuestionNumberRowRegex.matches(line) ||
                tableAnswerRowRegex.matches(line) ||
                analysisOnlySectionHeadingRegex.matches(line) ||
                followingAnalysisLabelRegex.matches(line) ||
                SectionTitleParser.isSectionHeading(line) ||
                compactAnswerPairRegex.containsMatchIn(line) && compactAnswerNoiseRegex.matches(
                    compactAnswerPairRegex.replace(line, "").ifEmpty { " " }
                )
            ) break
            body += line
            index += 1
        }
        // A standalone heading followed by numbered entries belongs to the existing analysis-section path.
        return body.takeIf { it.isNotEmpty() }?.joinToString("\n")?.let { it to index }
    }

    private fun parseNumberedAnalysisOnlyLine(line: String): ParsedAnswerEntry? {
        val match = numberedAnalysisOnlyLineRegex.find(line) ?: return null
        val number = normalizeQuestionIndex(match.groupValues[1])
        val analysis = match.groupValues[2].trim()
        if (number.isBlank() || analysis.isBlank()) return null
        if (looksLikePureObjectiveAnswer(analysis)) return null
        return ParsedAnswerEntry(number = number, answer = emptyList(), analysis = analysis)
    }

    private fun upsertEntry(entries: MutableList<ParsedAnswerEntry>, incoming: ParsedAnswerEntry) {
        val candidates = entries.withIndex().filter { (_, existing) ->
            existing.number == incoming.number &&
                (incoming.type == null || existing.type == null || existing.type == incoming.type)
        }
        val index = if (incoming.category.isNotBlank()) {
            candidates.lastOrNull { (_, existing) ->
                existing.category == incoming.category || existing.category.isBlank()
            }?.index
        } else {
            val blankCategory = candidates.lastOrNull { (_, existing) -> existing.category.isBlank() }
            val nonBlankCategories = candidates
                .map { it.value.category }
                .filter { it.isNotBlank() }
                .distinct()
            blankCategory?.index ?: candidates.lastOrNull { nonBlankCategories.size == 1 }?.index
        } ?: -1
        if (index < 0) {
            entries += incoming
            return
        }

        val existing = entries[index]
        entries[index] = existing.copy(
            answer = existing.answer.ifEmpty { incoming.answer },
            analysis = existing.analysis.ifBlank { incoming.analysis },
            type = existing.type ?: incoming.type,
            category = existing.category.ifBlank { incoming.category }
        )
    }

    private fun looksLikePureObjectiveAnswer(raw: String): Boolean {
        val value = raw.trim()
            .trim('[', ']', '【', '】', '(', ')', '（', '）')
            .trimEnd('。', '.', '，', ',', '；', ';')
            .trim()
        if (value.isBlank()) return false
        return Regex(
            """^(?:[A-Ha-h]\s*(?:-|－|–|—|~|～|至|到)\s*[A-Ha-h]|[A-Ha-h](?:[A-Ha-h]{0,7})(?![A-Za-z])|全选|全部|全部选|以上全选|所有选项|全都选|都选|对|错|正确|错误|是|否|√|✓|✔|☑|×|✗|✖|❌|True|False)$""",
            RegexOption.IGNORE_CASE
        ).matches(value)
    }


    private data class CompactAnswerLineContext(
        val body: String,
        val type: QuestionType?,
        val category: String,
        val explicitChapter: Boolean
    )

    private fun parseCompactAnswerLineRule(context: AnswerParseContext): AnswerRuleResult? {
        val entries = parseCompactAnswerLine(
            line = context.line,
            currentType = context.currentType,
            currentCategory = context.currentCategory,
            startSequence = context.sequence
        ) ?: return null
        return AnswerRuleResult.Entries(entries)
    }

    private fun parseCompactAnswerLine(
        line: String,
        currentType: QuestionType?,
        currentCategory: String,
        startSequence: Int
    ): List<ParsedAnswerEntry>? {
        val lineContext = compactLineContext(line, currentType, currentCategory) ?: return null
        val matches = compactAnswerPairRegex.findAll(lineContext.body).toList()
        val minPairs = if (lineContext.explicitChapter || lineContext.category.isNotBlank()) 1 else 5
        if (matches.size < minPairs) return null
        val noise = compactAnswerPairRegex.replace(lineContext.body, "")
        val remainingNoise = compactAnswerNoiseRegex.replace(noise, "")
        if (remainingNoise.isNotBlank()) return null

        return matches.mapIndexedNotNull { offset, match ->
            val number = normalizeQuestionIndex(match.groupValues[1])
            val answer = AnswerTokenParser.parseObjectiveAnswers(match.groupValues[2])
            if (number.isBlank() || answer.isEmpty()) null else ParsedAnswerEntry(
                number = number,
                answer = answer,
                type = lineContext.type,
                category = lineContext.category,
                sequence = startSequence + offset
            )
        }.takeIf { it.size >= minPairs }
    }

    private fun compactLineContext(
        line: String,
        currentType: QuestionType?,
        currentCategory: String
    ): CompactAnswerLineContext? {
        val firstPair = compactAnswerPairRegex.find(line) ?: return null
        val prefix = line.substring(0, firstPair.range.first).trim()
        val body = line.substring(firstPair.range.first).trim()
        val explicitChapter = ChapterScopeParser.hasChapter(prefix)
        val category = ChapterScopeParser.normalizeChapter(prefix).ifBlank { currentCategory }
        val type = QuestionTypeLabelParser.extractLeading(prefix)?.type
            ?: QuestionTypeLabelParser.parseLabel(prefix.replace(Regex("""^.*章"""), "").trim().trimEnd(':', '：'))
            ?: currentType
        return CompactAnswerLineContext(body = body, type = type, category = category, explicitChapter = explicitChapter)
    }

    private fun parseTableAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val tableEntries = parseAnswerTableAt(
            context.lines,
            context.index,
            context.currentType,
            context.currentCategory,
            context.sequence
        ) ?: return null
        return AnswerRuleResult.Entries(tableEntries, consumedLines = 2)
    }

    private fun parseLabeledAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val match = labeledAnswerLineRegex.find(context.line) ?: return null
        val rawValue = match.groupValues[2].trim()
        if (rawValue.matches(Regex("""^[A-Ha-h]\s+[A-Ha-h]\s*项.*$"""))) return null
        val answer = AnswerTokenParser.parseObjectiveAnswers(rawValue)
        if (answer.isEmpty()) return null
        return AnswerRuleResult.Entries(
            listOf(
                ParsedAnswerEntry(
                    number = match.groupValues[1],
                    answer = answer,
                    analysis = match.groupValues[3].trim(),
                    type = context.currentType,
                    category = context.currentCategory,
                    sequence = context.sequence
                )
            )
        )
    }

    private fun parseExpressionAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val match = expressionAnswerLineRegex.find(context.line) ?: return null
        val answer = AnswerTokenParser.parseObjectiveAnswers(match.groupValues[2])
        if (answer.isEmpty()) return null
        return AnswerRuleResult.Entries(
            listOf(
                ParsedAnswerEntry(
                    number = match.groupValues[1],
                    answer = answer,
                    analysis = match.groupValues[3].trim(),
                    type = context.currentType,
                    category = context.currentCategory,
                    sequence = context.sequence
                )
            )
        )
    }

    private fun parseSubjectiveAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val chineseMatch = subjectiveAnswerLineRegex.find(context.line)
        val englishMatch = englishSubjectiveAnswerLineRegex.find(context.line)
        val match = chineseMatch ?: englishMatch ?: return null
        val number = normalizeQuestionIndex(match.groupValues[1].ifBlank { match.groupValues[2] })
        val answerText = match.groupValues[3].trim()
        if (number.isBlank() || answerText.isBlank()) return null
        if (englishMatch != null && isEnglishCodeFieldValue(answerText)) return null

        val preserveText = englishMatch != null && context.currentType in setOf(QuestionType.SHORT, QuestionType.BLANK)
        val objectiveAnswer = if (preserveText) emptyList() else AnswerTokenParser.parseObjectiveAnswers(answerText)
        val entry = if (objectiveAnswer.isNotEmpty()) {
            ParsedAnswerEntry(
                number = number,
                answer = objectiveAnswer,
                type = context.currentType,
                category = context.currentCategory,
                sequence = context.sequence
            )
        } else {
            ParsedAnswerEntry(
                number = number,
                answer = listOf(answerText),
                type = context.currentType ?: QuestionType.SHORT,
                category = context.currentCategory,
                sequence = context.sequence
            )
        }
        return AnswerRuleResult.Entries(listOf(entry))
    }

    private fun isEnglishCodeFieldValue(value: String): Boolean {
        val trimmed = value.trim()
        if (Regex("""^(?:while|for|do|switch|if)\h*(?:[(\{]|$)""").containsMatchIn(trimmed)) return true
        return CodeLikeTextGuard.looksLikeStandaloneCodeExpression(trimmed)
    }

    private fun parseSectionHeadingRule(context: AnswerParseContext): AnswerRuleResult? {
        val chapter = ChapterScopeParser.normalizeChapter(context.line)
        if (chapter.isNotBlank()) {
            val afterChapter = context.line.replace(Regex("""^.*?章"""), "").trim().trimEnd(':', '：')
            val type = QuestionTypeLabelParser.parseLabel(afterChapter) ?: context.currentType
            return AnswerRuleResult.ConsumeLine(nextType = type, nextCategory = chapter)
        }
        val section = SectionTitleParser.parse(context.line) ?: return null
        val nextType = if (section.isAnswerSection) context.currentType else section.forcedType
        val nextCategory = if (!section.isAnswerSection && section.forcedType == null) section.title else null
        return AnswerRuleResult.ConsumeLine(nextType = nextType, nextCategory = nextCategory)
    }

    private fun parseRangeAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val exactMatch = rangeEntryRegex.find(context.line)
        if (exactMatch != null) {
            val singleRange = parseSingleRangeGroup(
                startRaw = exactMatch.groupValues[1],
                endRaw = exactMatch.groupValues[2],
                payload = exactMatch.groupValues[3],
                context = context,
                startSequence = context.sequence
            )
            if (singleRange != null) return AnswerRuleResult.Entries(singleRange)
            // 形如 "1-5: A B C" 的不匹配区间直接按原规则拒绝，不拆分为残缺区间。
            if (!multiGroupRangeEntryRegex.containsMatchIn(exactMatch.groupValues[3])) return null
        }

        val matches = multiGroupRangeEntryRegex.findAll(context.line).toList()
        if (matches.isEmpty()) return null
        val leftover = multiGroupRangeEntryRegex.replace(context.line, "").replace(Regex("""[\s,，、;；|]+"""), "")
        if (leftover.isNotBlank()) return null

        val allEntries = mutableListOf<ParsedAnswerEntry>()
        for (match in matches) {
            val groupEntries = parseSingleRangeGroup(
                startRaw = match.groupValues[1],
                endRaw = match.groupValues[2],
                payload = match.groupValues[3],
                context = context,
                startSequence = context.sequence + allEntries.size
            ) ?: return null
            allEntries += groupEntries
        }
        return if (allEntries.isNotEmpty()) AnswerRuleResult.Entries(allEntries) else null
    }

    private fun parseSingleRangeGroup(
        startRaw: String,
        endRaw: String,
        payload: String,
        context: AnswerParseContext,
        startSequence: Int
    ): List<ParsedAnswerEntry>? {
        val start = startRaw.toIntOrNull() ?: return null
        val end = endRaw.toIntOrNull() ?: return null
        val expectedLen = end - start + 1
        if (expectedLen !in 2..50) return null

        val trimmed = payload.trim()
        val spacedTokens = trimmed.split(Regex("""[\s,，、/|]+""")).filter { it.isNotBlank() }
        val tokens: List<List<String>> = if (spacedTokens.size == expectedLen) {
            spacedTokens.mapNotNull { token -> AnswerTokenParser.parseObjectiveAnswers(token).takeIf { it.isNotEmpty() } }
        } else if (spacedTokens.size == 1 && Regex("""^[A-Ha-h]{$expectedLen}$""").matches(spacedTokens[0])) {
            spacedTokens[0].uppercase().map { listOf(it.toString()) }
        } else {
            return null
        }
        if (tokens.size != expectedLen) return null

        return (start..end).mapIndexed { offset, number ->
            ParsedAnswerEntry(
                number = number.toString(),
                answer = tokens[offset],
                type = context.currentType,
                category = context.currentCategory,
                sequence = startSequence + offset
            )
        }
    }

    private fun parseMultipleBracketAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val entries = multipleBracketEntryRegex.findAll(context.line).mapIndexedNotNull { offset, match ->
            val answer = AnswerTokenParser.parseObjectiveAnswers(match.groupValues[2])
            if (answer.isEmpty()) null else ParsedAnswerEntry(
                number = match.groupValues[1],
                answer = answer,
                type = context.currentType,
                category = context.currentCategory,
                sequence = context.sequence + offset
            )
        }.toList()
        if (entries.size < 2) return null
        return AnswerRuleResult.Entries(entries)
    }

    private fun parseBracketAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val match = bracketAnswerLineRegex.find(context.line) ?: return null
        val answer = AnswerTokenParser.parseObjectiveAnswers(match.groupValues[2])
        if (answer.isEmpty()) return null
        return AnswerRuleResult.Entries(
            listOf(
                ParsedAnswerEntry(
                    number = match.groupValues[1],
                    answer = answer,
                    analysis = match.groupValues[3].trim(),
                    type = context.currentType,
                    category = context.currentCategory,
                    sequence = context.sequence
                )
            )
        )
    }

    private fun parseInlineMultiAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val entries = parseInlineEntries(context)
        if (entries.size < 2) return null
        return AnswerRuleResult.Entries(entries)
    }

    private fun parseAnswerAnalysisRule(context: AnswerParseContext): AnswerRuleResult? {
        if (context.currentType in setOf(QuestionType.SHORT, QuestionType.BLANK)) {
            val numbered = leadingNumberedAnswerLineRegex.find(context.line)
            if (numbered != null) {
                val rawText = context.line.substring(numbered.range.last + 1).trim()
                if (rawText.isNotBlank() &&
                    !Regex("""^(?:答案|正确答案|参考答案|标准答案|解析|Explanation)\s*[:：]""", RegexOption.IGNORE_CASE).containsMatchIn(rawText) &&
                    !AnswerSectionParser.looksLikeQuestionBody(rawText)
                ) {
                    return AnswerRuleResult.Entries(
                        listOf(
                            ParsedAnswerEntry(
                                number = normalizeQuestionIndex(numbered.groupValues[1]),
                                answer = listOf(rawText),
                                type = context.currentType,
                                category = context.currentCategory,
                                sequence = context.sequence
                            )
                        )
                    )
                }
            }
        }
        val match = answerAnalysisLineRegex.find(context.line) ?: return null
        val answer = AnswerTokenParser.parseObjectiveAnswers(match.groupValues[2])
        if (answer.isEmpty()) return null
        return AnswerRuleResult.Entries(
            listOf(
                ParsedAnswerEntry(
                    number = match.groupValues[1],
                    answer = answer,
                    analysis = match.groupValues[3].trim(),
                    type = context.currentType,
                    category = context.currentCategory,
                    sequence = context.sequence
                )
            )
        )
    }

    private fun parseInlineSingleAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val entries = parseInlineEntries(context)
        if (entries.isEmpty()) return null
        return AnswerRuleResult.Entries(entries)
    }

    private fun parseSimpleTailAnswerRule(context: AnswerParseContext): AnswerRuleResult? {
        val match = simpleAnswerTailRegex.find(context.line) ?: return null
        val answerPrefix = match.groupValues[2].trim()
        val tail = match.groupValues[3].trim()
        if (context.currentType in setOf(QuestionType.SHORT, QuestionType.BLANK)) {
            val textAnswer = (answerPrefix + tail).trim()
            if (textAnswer.isBlank() || AnswerSectionParser.looksLikeQuestionBody(textAnswer)) return null
            return AnswerRuleResult.Entries(
                listOf(
                    ParsedAnswerEntry(
                        number = match.groupValues[1],
                        answer = listOf(textAnswer),
                        type = context.currentType,
                        category = context.currentCategory,
                        sequence = context.sequence
                    )
                )
            )
        }
        val answer = AnswerTokenParser.parseObjectiveAnswers(answerPrefix)
        if (answer.isEmpty() || tail.length < 2) return null
        return AnswerRuleResult.Entries(
            listOf(
                ParsedAnswerEntry(
                    number = match.groupValues[1],
                    answer = answer,
                    analysis = tail,
                    type = context.currentType,
                    category = context.currentCategory,
                    sequence = context.sequence
                )
            )
        )
    }

    private fun parseInlineEntries(context: AnswerParseContext): List<ParsedAnswerEntry> {
        return inlineEntryRegex.findAll(context.line).mapIndexedNotNull { offset, match ->
            val answer = AnswerTokenParser.parseObjectiveAnswers(match.groupValues[2])
            if (answer.isEmpty()) null else ParsedAnswerEntry(
                number = match.groupValues[1],
                answer = answer,
                type = context.currentType,
                category = context.currentCategory,
                sequence = context.sequence + offset
            )
        }.toList()
    }

    private fun parseAnswerTableAt(
        lines: List<String>,
        index: Int,
        currentType: QuestionType?,
        currentCategory: String,
        startSequence: Int
    ): List<ParsedAnswerEntry>? {
        if (index + 1 >= lines.size) return null
        val numberRow = tableQuestionNumberRowRegex.find(lines[index]) ?: return null
        val answerRow = tableAnswerRowRegex.find(lines[index + 1]) ?: return null
        val numbers = tableNumberTokenRegex.findAll(numberRow.groupValues[1])
            .mapNotNull { match -> normalizeQuestionIndex(match.groupValues[1]).takeIf { it.isNotBlank() } }
            .toList()
        if (numbers.isEmpty()) return null

        val answers = answerRow.groupValues[1]
            .split(Regex("""\s+"""))
            .mapNotNull { token ->
                val parsed = AnswerTokenParser.parseObjectiveAnswers(token)
                parsed.takeIf { it.isNotEmpty() }
            }
        if (answers.size != numbers.size) return null

        return numbers.mapIndexed { offset, number ->
            ParsedAnswerEntry(
                number = number,
                answer = answers[offset],
                type = currentType,
                category = currentCategory,
                sequence = startSequence + offset
            )
        }
    }
}
