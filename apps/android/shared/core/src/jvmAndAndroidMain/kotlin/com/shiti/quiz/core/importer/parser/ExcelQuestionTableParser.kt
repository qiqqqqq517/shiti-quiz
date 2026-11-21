package com.shiti.quiz.importer.parser

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.text.Normalizer
import java.util.Locale

/**
 * Parses common quiz-bank spreadsheet exports after TextImportDecoder has converted
 * .xlsx/.csv content into delimited plain text. Keep this parser focused on table
 * structure; rich-text symbols/subscripts are handled by TextImportDecoder.
 */
object ExcelQuestionTableParser {
    private const val MaxHeaderScanRows = 12

    private data class HeaderMapping(
        val headerIndex: Int,
        val numberColumn: Int? = null,
        val typeColumn: Int? = null,
        val stemColumn: Int,
        val optionColumns: Map<String, Int> = emptyMap(),
        val combinedOptionsColumn: Int? = null,
        val answerColumn: Int? = null,
        val analysisColumn: Int? = null,
        val categoryColumn: Int? = null,
        val scoreColumn: Int? = null
    )

    fun parseCsv(text: String): List<Question> = tryParseCsv(text).orEmpty()

    // null 表示非表格；已经识别到表头的空表不能进入普通试卷兜底。
    internal fun parseDelimited(text: String): List<Question>? = tryParseCsv(text) ?: if ('\t' in text) {
        tryParseRows(text.lineSequence().map { line -> line.split('\t').map(::cleanupCell) }.toList())
    } else null

    private fun tryParseCsv(text: String): List<Question>? {
        val rows = csvRows(text.removePrefix("\uFEFF"))
            .filter { row -> row.size >= 2 && row.any { it.isNotBlank() } }
            .iterator()
        repeat(MaxHeaderScanRows) {
            if (!rows.hasNext()) return null
            val header = rows.next()
            if (buildHeaderMapping(header, 0) != null) {
                // CSV 字段已由引号规则解码，不能再移除首尾引号或替换字面量 \n。
                return tryParseRows(listOf(header) + rows.asSequence().toList())
            }
        }
        return null
    }

    fun parse(text: String): List<Question> = parseDelimited(text) ?: run {
        val rows = text.lineSequence()
            .filter { it.isNotBlank() }
            .map { if ('\t' in it) it.split('\t') else it.split(Regex("\\s{2,}")) }
            .map { row -> row.map(::cleanupCell) }
            .filter { row -> row.any { it.isNotBlank() } }
            .toList()
        tryParseRows(rows).orEmpty()
    }

    private fun tryParseRows(rows: List<List<String>>): List<Question>? {
        var mapping = findHeaderMapping(rows) ?: return null
        val questions = mutableListOf<Question>()
        var fallbackNumber = 1

        for (rowIndex in mapping.headerIndex + 1 until rows.size) {
            val row = rows[rowIndex]
            if (isIgnorableRow(row)) continue
            val nextMapping = buildHeaderMapping(row, rowIndex)
            if (nextMapping != null && looksLikeRepeatedHeader(row, rows[mapping.headerIndex])) {
                mapping = nextMapping
            } else {
                parseQuestionRow(row, mapping, fallbackNumber)?.let { question ->
                    questions += question
                    fallbackNumber += 1
                }
            }
        }

        return questions
    }

    private fun parseQuestionRow(row: List<String>, mapping: HeaderMapping, fallbackNumber: Int): Question? {
        val stem = row.cell(mapping.stemColumn).trim()
        if (stem.isBlank()) return null

        val rawType = mapping.typeColumn?.let { row.cell(it) }.orEmpty()
        val explicitType = parseQuestionType(rawType)
        val number = mapping.numberColumn?.let { row.cell(it) }?.trim()?.takeIf { it.isNotBlank() }
            ?: fallbackNumber.toString()
        val category = mapping.categoryColumn?.let { row.cell(it) }?.trim().orEmpty()
        val analysis = mapping.analysisColumn?.let { row.cell(it) }?.trim().orEmpty()
        val rawAnswer = mapping.answerColumn?.let { row.cell(it) }?.trim().orEmpty()
        val score = mapping.scoreColumn?.let { row.cell(it) }?.trim()?.toDoubleOrNull()

        val optionMap = linkedMapOf<String, String>()
        mapping.optionColumns.toSortedMap().forEach { (key, index) ->
            val text = cleanupOptionText(row.cell(index), key)
            if (text.isNotBlank()) optionMap[key] = text
        }
        mapping.combinedOptionsColumn?.let { index ->
            parseCombinedOptions(row.cell(index)).forEach { option ->
                optionMap.putIfAbsent(option.key, option.text)
            }
        }
        val options = optionMap.map { (key, value) -> Option(key, value) }
        val normalizedAnswerText = QuestionTextNormalizer.normalize(rawAnswer)
        val type = inferQuestionType(
            explicitType = explicitType,
            stem = stem,
            options = options,
            answerText = normalizedAnswerText
        )
        val normalizedOptions = normalizeOptionsForType(options, type)
        val answer = normalizeAnswer(
            if (type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE)) normalizedAnswerText else rawAnswer,
            type
        )
        val multiBlank = MultiBlankQuestionParser.extract(
            stem = stem,
            type = type,
            options = normalizedOptions,
            answerText = rawAnswer,
            normalizedAnswer = answer
        )

        return Question(
            number = cleanupNumber(number),
            type = type,
            question = multiBlank.questionText,
            options = normalizedOptions,
            answer = multiBlank.answer,
            blankAnswers = multiBlank.blankAnswers,
            analysis = analysis,
            category = category,
            score = score,
            warnings = multiBlank.warnings
        )
    }

    private fun findHeaderMapping(rows: List<List<String>>): HeaderMapping? {
        val scanCount = rows.size.coerceAtMost(MaxHeaderScanRows)
        for (index in 0 until scanCount) {
            buildHeaderMapping(rows[index], index)?.let { return it }
        }
        return null
    }

    private fun buildHeaderMapping(header: List<String>, headerIndex: Int): HeaderMapping? {
        var numberColumn: Int? = null
        var typeColumn: Int? = null
        var stemColumn: Int? = null
        var combinedOptionsColumn: Int? = null
        var answerColumn: Int? = null
        var analysisColumn: Int? = null
        var categoryColumn: Int? = null
        var scoreColumn: Int? = null
        val optionColumns = linkedMapOf<String, Int>()

        header.forEachIndexed { index, raw ->
            val normalized = normalizeHeader(raw)
            if (normalized.isBlank()) return@forEachIndexed

            val optionKey = optionColumnKey(normalized)
            when {
                optionKey != null -> optionColumns[optionKey] = index
                numberColumn == null && normalized in numberHeaders -> numberColumn = index
                typeColumn == null && normalized in typeHeaders -> typeColumn = index
                stemColumn == null && normalized in stemHeaders -> stemColumn = index
                combinedOptionsColumn == null && normalized in combinedOptionHeaders -> combinedOptionsColumn = index
                answerColumn == null && normalized in answerHeaders -> answerColumn = index
                analysisColumn == null && normalized in analysisHeaders -> analysisColumn = index
                categoryColumn == null && normalized in categoryHeaders -> categoryColumn = index
                scoreColumn == null && normalized in scoreHeaders -> scoreColumn = index
            }
        }

        val stem = stemColumn ?: return null
        val hasAnswer = answerColumn != null
        val hasOptions = optionColumns.isNotEmpty() || combinedOptionsColumn != null
        val hasTypeOrAnalysis = typeColumn != null || analysisColumn != null
        if (!hasAnswer && !hasOptions && !hasTypeOrAnalysis) return null

        return HeaderMapping(
            headerIndex = headerIndex,
            numberColumn = numberColumn,
            typeColumn = typeColumn,
            stemColumn = stem,
            optionColumns = optionColumns,
            combinedOptionsColumn = combinedOptionsColumn,
            answerColumn = answerColumn,
            analysisColumn = analysisColumn,
            categoryColumn = categoryColumn,
            scoreColumn = scoreColumn
        )
    }

    private fun csvRows(text: String): Sequence<List<String>> = sequence {
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            when {
                ch == '"' && inQuotes && text.getOrNull(index + 1) == '"' -> {
                    current.append('"')
                    index += 1
                }
                ch == '"' && inQuotes -> inQuotes = false
                ch == '"' && current.isEmpty() -> inQuotes = true
                ch == ',' && !inQuotes -> {
                    cells += current.toString()
                    current.clear()
                }
                ch == '\n' || ch == '\r' -> {
                    if (ch == '\r' && text.getOrNull(index + 1) == '\n') index += 1
                    if (inQuotes) {
                        current.append('\n')
                    } else {
                        yield(cells + current.toString())
                        cells.clear()
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
            index += 1
        }
        if (cells.isNotEmpty() || current.isNotEmpty()) yield(cells + current.toString())
    }

    private fun cleanupCell(raw: String): String {
        return raw.trim()
            .removeSurrounding("\"")
            .replace("\\n", "\n")
            .replace("_x000D_", "\n")
            .trim()
    }

    private fun cleanupOptionText(raw: String, key: String): String {
        return raw.trim()
            .replace(Regex("""^${Regex.escape(key)}\s*[.、．:：)）]\s*""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun parseCombinedOptions(raw: String): List<Option> {
        val text = raw.trim()
        if (text.isBlank()) return emptyList()
        val markerRegex = Regex("""(?:^|[\n;；\s])([A-Ha-hＡ-Ｈａ-ｈ])\s*[.、．:：)）]\s*""")
        val matches = markerRegex.findAll(text).toList()
        if (matches.isEmpty()) return emptyList()

        return matches.mapIndexedNotNull { index, match ->
            val key = Normalizer.normalize(match.groupValues[1], Normalizer.Form.NFKC).uppercase(Locale.ROOT)
            val start = match.range.last + 1
            val end = matches.getOrNull(index + 1)?.range?.first ?: text.length
            val value = text.substring(start, end).trim().trim(';', '；').trim()
            if (value.isBlank()) null else Option(key, value)
        }.distinctBy { it.key }
    }

    private fun parseQuestionType(raw: String): QuestionType? {
        val text = raw.trim()
        if (text.isBlank()) return null
        QuestionTypeLabelParser.parseLabel(text)?.let { return it }
        val normalized = normalizeHeader(text)
        return when {
            normalized in setOf("single", "singlechoice", "danxuan", "单选", "单项选择") -> QuestionType.SINGLE
            normalized in setOf("multiple", "multiplechoice", "duoxuan", "多选", "多项选择", "不定项") -> QuestionType.MULTIPLE
            normalized in setOf("judge", "truefalse", "tf", "判断", "是非", "对错") -> QuestionType.JUDGE
            normalized in setOf("blank", "fillblank", "填空") -> QuestionType.BLANK
            normalized in setOf("short", "essay", "qa", "简答", "问答", "论述") -> QuestionType.SHORT
            else -> null
        }
    }

    private fun inferQuestionType(
        explicitType: QuestionType?,
        stem: String,
        options: List<Option>,
        answerText: String
    ): QuestionType {
        explicitType?.let { return it }
        val normalizedAnswer = answerText.trim()
        val optionKeys = options.map { it.key.uppercase(Locale.ROOT) }
        val looksLikeJudgePair = isJudgeOptionPair(
            optionKeys = optionKeys,
            optionTexts = options.map { it.text }
        )
        if (looksLikeJudgePair && shouldInferJudgeFromBinaryOptions(stem, normalizedAnswer)) return QuestionType.JUDGE
        if (options.isEmpty() && AnswerTokenParser.isJudgeAnswerText(normalizedAnswer)) return QuestionType.JUDGE
        if (options.isNotEmpty()) {
            val answers = AnswerTokenParser.parseObjectiveAnswers(normalizedAnswer)
            return if (answers.size > 1) QuestionType.MULTIPLE else QuestionType.SINGLE
        }
        if (blankHints.any { it in stem }) return QuestionType.BLANK
        return QuestionType.SHORT
    }

    private fun normalizeOptionsForType(options: List<Option>, type: QuestionType): List<Option> {
        return if (type == QuestionType.JUDGE && options.isEmpty()) {
            listOf(Option("A", "正确"), Option("B", "错误"))
        } else {
            options.distinctBy { it.key }
        }
    }

    private fun normalizeAnswer(raw: String, type: QuestionType): List<String> {
        if (raw.isBlank()) return emptyList()
        return when (type) {
            QuestionType.SINGLE, QuestionType.MULTIPLE -> AnswerTokenParser.parseObjectiveAnswers(raw)
            QuestionType.JUDGE -> {
                AnswerTokenParser.parseJudgeAnswer(raw)
            }
            QuestionType.BLANK, QuestionType.SHORT, QuestionType.CLOZE -> AnswerTokenParser.parseTextAnswer(raw)
        }
    }


    private fun looksLikeRepeatedHeader(row: List<String>, previousHeader: List<String>): Boolean =
        row.indices.all { index ->
            val value = normalizeHeader(row[index])
            value.isBlank() || value in tableHeaders || optionColumnKey(value) != null ||
                value == normalizeHeader(previousHeader.cell(index))
        }

    private fun isIgnorableRow(row: List<String>): Boolean {
        val compact = row.joinToString("").trim()
        if (compact.isBlank()) return true
        return compact in setOf("合计", "总计", "备注")
    }

    private fun cleanupNumber(raw: String): String {
        return raw.trim().removeSuffix(".0").ifBlank { "" }
    }

    private fun List<String>.cell(index: Int): String = getOrNull(index).orEmpty()

    private fun normalizeHeader(raw: String): String {
        return Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace(Regex("""[\s_\-—－:：.．()（）\[\]【】]"""), "")
    }

    private fun optionColumnKey(normalizedHeader: String): String? {
        if (normalizedHeader.length > 8) return null
        val direct = Regex("""^(?:选项)?([a-h])(?:选项|项)?$""").find(normalizedHeader)
            ?: Regex("""^(?:option|choice)([a-h])$""").find(normalizedHeader)
        return direct?.groupValues?.get(1)?.uppercase(Locale.ROOT)
    }

    private val numberHeaders = setOf("序号", "题号", "编号", "no", "number", "id", "index")
    private val typeHeaders = setOf("题型", "类型", "题目类型", "试题类型", "questiontype", "type")
    private val stemHeaders = setOf("题干", "题目", "问题", "试题", "试题内容", "题目内容", "内容", "question", "stem", "title")
    private val combinedOptionHeaders = setOf("选项", "选项内容", "备选项", "候选项", "choices", "options", "choice", "option")
    private val answerHeaders = setOf("答案", "正确答案", "标准答案", "参考答案", "正确选项", "answer", "answers", "correctanswer")
    private val analysisHeaders = setOf("解析", "答案解析", "试题解析", "说明", "解释", "analysis", "explanation", "reason")
    private val categoryHeaders = setOf("分类", "章节", "知识点", "标签", "科目", "目录", "category", "tag", "chapter", "subject")
    private val scoreHeaders = setOf("分值", "分数", "得分", "score", "point", "points")
    private val tableHeaders = numberHeaders + typeHeaders + stemHeaders + combinedOptionHeaders +
        answerHeaders + analysisHeaders + categoryHeaders + scoreHeaders
    private val blankHints = listOf("填空", "填入", "补全", "空白处", "____", "()", "（）")
}
