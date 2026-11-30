package com.shiti.quiz.importer.parser

import com.shiti.quiz.core.study.AnswerTokenParser

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.importer.model.WordBankSupport
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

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
        val subQuestionsColumn: Int? = null,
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
        var recognizedTable = false
        val rows = csvRows(text.removePrefix("\uFEFF")) { recognizedTable }
            .filter { row -> row.size >= 2 && row.any { it.isNotBlank() } }
            .iterator()
        repeat(MaxHeaderScanRows) {
            if (!rows.hasNext()) return null
            val header = rows.next()
            if (buildHeaderMapping(header, 0) != null) {
                recognizedTable = true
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
        val rawSub = mapping.subQuestionsColumn?.let { row.cell(it) }?.trim().orEmpty()
        val rawCombined = mapping.combinedOptionsColumn?.let { row.cell(it) }?.trim().orEmpty()
        val score = mapping.scoreColumn?.let { row.cell(it) }?.trim()?.toDoubleOrNull()

        val optionMap = linkedMapOf<String, String>()
        mapping.optionColumns.toSortedMap().forEach { (key, index) ->
            val text = cleanupOptionText(row.cell(index), key)
            if (text.isNotBlank()) optionMap[key] = text
        }
        if (explicitType != QuestionType.CLOZE) {
            mapping.combinedOptionsColumn?.let { index ->
                parseCombinedOptions(row.cell(index)).forEach { option ->
                    optionMap.putIfAbsent(option.key, option.text)
                }
            }
        }
        val options = optionMap.map { (key, value) -> Option(key, value) }
        val normalizedAnswerText = QuestionTextNormalizer.normalize(rawAnswer)
        val cleanNumber = cleanupNumber(number)

        val inferredCloze by lazy(LazyThreadSafetyMode.NONE) {
            parseTableClozeItems(rawSub.ifBlank { rawCombined }, rawAnswer)
        }
        val type = when {
            explicitType != null -> explicitType
            rawSub.isNotBlank() && inferredCloze.isNotEmpty() -> QuestionType.CLOZE
            rawSub.isNotBlank() && options.size >= 2 -> QuestionType.MATCHING
            rawSub.isNotBlank() -> QuestionType.READING
            else -> inferQuestionType(
                explicitType = null,
                stem = stem,
                options = options,
                answerText = normalizedAnswerText
            )
        }

        if (type == QuestionType.CLOZE) {
            val items = inferredCloze
            val clozeAnswers = items.map { it.answer }
            val warnings = buildList {
                if (items.isEmpty()) add("表格完形填空缺少完形选项组，请在“完形选项/子题”列填写各空选项")
                else if (items.any { it.answer.isBlank() }) add("表格完形填空存在未识别答案的空位")
            }
            return Question(
                number = cleanNumber,
                type = QuestionType.CLOZE,
                question = stem,
                clozeItems = items,
                answer = clozeAnswers,
                analysis = analysis,
                category = category,
                score = score,
                warnings = warnings
            )
        }

        if (type == QuestionType.READING) {
            val subs = parseTableReadingSubQuestions(rawSub, rawAnswer)
            return Question(
                number = cleanNumber,
                type = QuestionType.READING,
                question = stem,
                subQuestions = subs,
                answer = subs.map { ReadingSupport.encodeSubAnswer(it.answer) },
                analysis = analysis,
                category = category,
                score = score,
                warnings = if (subs.isEmpty()) listOf("表格阅读理解缺少子题内容") else emptyList()
            )
        }

        if (type == QuestionType.MATCHING) {
            val leftItems = parseTableMatchingSubQuestions(rawSub, rawAnswer, options)
            val answers = leftItems.map { it.answer.firstOrNull().orEmpty() }
            return Question(
                number = cleanNumber,
                type = QuestionType.MATCHING,
                question = stem,
                options = options,
                subQuestions = leftItems,
                answer = if (answers.all { it.isBlank() }) emptyList() else answers,
                analysis = analysis,
                category = category,
                score = score
            )
        }

        val normalizedOptions = normalizeOptionsForType(options, type)
        val answer = normalizeAnswer(
            if (type in setOf(
                    QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE,
                    QuestionType.JUDGE, QuestionType.WORD_BANK, QuestionType.ORDERING
                )) normalizedAnswerText else rawAnswer,
            type,
            normalizedOptions
        )
        val multiBlank = MultiBlankQuestionParser.extract(
            stem = stem,
            type = type,
            options = normalizedOptions,
            answerText = rawAnswer,
            normalizedAnswer = answer
        )

        return Question(
            number = cleanNumber,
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
        var subQuestionsColumn: Int? = null
        var answerColumn: Int? = null
        var analysisColumn: Int? = null
        var categoryColumn: Int? = null
        var scoreColumn: Int? = null
        val optionColumns = linkedMapOf<String, Int>()

        header.forEachIndexed { index, raw ->
            val normalized = normalizeHeader(raw)
            if (normalized.isBlank()) return@forEachIndexed

            when {
                numberColumn == null && normalized in numberHeaders -> numberColumn = index
                typeColumn == null && normalized in typeHeaders -> typeColumn = index
                stemColumn == null && normalized in stemHeaders -> stemColumn = index
                subQuestionsColumn == null && normalized in subQuestionsHeaders -> subQuestionsColumn = index
                combinedOptionsColumn == null && normalized in combinedOptionHeaders -> combinedOptionsColumn = index
                answerColumn == null && normalized in answerHeaders -> answerColumn = index
                analysisColumn == null && normalized in analysisHeaders -> analysisColumn = index
                categoryColumn == null && normalized in categoryHeaders -> categoryColumn = index
                scoreColumn == null && normalized in scoreHeaders -> scoreColumn = index
                else -> optionColumnKey(normalized)?.let { optionKey -> optionColumns[optionKey] = index }
            }
        }

        val stem = stemColumn ?: return null
        val hasAnswer = answerColumn != null
        val hasOptions = optionColumns.isNotEmpty() || combinedOptionsColumn != null || subQuestionsColumn != null
        val hasTypeOrAnalysis = typeColumn != null || analysisColumn != null
        if (!hasAnswer && !hasOptions && !hasTypeOrAnalysis) return null

        return HeaderMapping(
            headerIndex = headerIndex,
            numberColumn = numberColumn,
            typeColumn = typeColumn,
            stemColumn = stem,
            optionColumns = optionColumns,
            combinedOptionsColumn = combinedOptionsColumn,
            subQuestionsColumn = subQuestionsColumn,
            answerColumn = answerColumn,
            analysisColumn = analysisColumn,
            categoryColumn = categoryColumn,
            scoreColumn = scoreColumn
        )
    }

    private fun csvRows(text: String, isRecognizedTable: () -> Boolean): Sequence<List<String>> = sequence {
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
        // 普通文本也会探测 CSV；仅已识别表头的表格必须拒绝未闭合字段。
        require(!inQuotes || !isRecognizedTable()) { "CSV 字段引号未闭合，请补齐双引号后重新导入。" }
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
        val markerRegex = Regex("""(?:^|[\n;；\s])([A-Za-zＡ-Ｚａ-ｚ])\s*[.、．:：)）]\s*""")
        val matches = markerRegex.findAll(text).toList()
        if (matches.isEmpty()) return emptyList()
        val firstKey = Normalizer.normalize(matches.first().groupValues[1], Normalizer.Form.NFKC).uppercase(Locale.ROOT)
        if (matches.size == 1 && firstKey != "A") return emptyList()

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
        QuestionTypeSupport.parseExternalType(text)?.let { return it }
        return QuestionTypeLabelParser.parseLabel(text)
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
            val answers = AnswerTokenParser.parseObjectiveAnswers(normalizedAnswer, optionKeys)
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

    private fun normalizeAnswer(raw: String, type: QuestionType, options: List<Option> = emptyList()): List<String> {
        if (raw.isBlank()) return emptyList()
        val optionKeys = options.map { it.key.uppercase() }
        return when (type) {
            QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE ->
                AnswerTokenParser.parseObjectiveAnswers(raw, optionKeys)
            QuestionType.ORDERING ->
                AnswerTokenParser.parseOrderedSequence(raw, optionKeys)
            QuestionType.WORD_BANK, QuestionType.MATCHING ->
                parseWordBankTableAnswer(raw, optionKeys)
            QuestionType.JUDGE -> AnswerTokenParser.parseJudgeAnswer(raw)
            QuestionType.BLANK, QuestionType.SHORT, QuestionType.CLOZE, QuestionType.READING ->
                AnswerTokenParser.parseTextAnswer(raw)
        }
    }

    private fun parseWordBankTableAnswer(raw: String, optionKeys: List<String>): List<String> {
        val numbered = Regex("""(?<![0-9A-Za-z])(\d{1,3})\s*[.、:：)）=-]?\s*([A-Za-z])\b""").findAll(raw).toList()
        val valid = optionKeys.map { it.uppercase() }.toSet()
        if (numbered.isNotEmpty()) {
            return numbered.sortedBy { it.groupValues[1].toIntOrNull() ?: 0 }
                .map { it.groupValues[2].uppercase() }
                .filter { valid.isEmpty() || it in valid }
        }
        val separated = raw.trim().split(Regex("""[\s,，、;；/|]+"""))
            .map { it.trim().uppercase() }
            .filter { Regex("""^[A-Z]$""").matches(it) && (valid.isEmpty() || it in valid) }
        if (separated.isNotEmpty()) return separated
        val compact = raw.replace(Regex("""[\s,，、;；/|]+"""), "").uppercase()
        return if (Regex("""^[A-Z]{2,26}$""").matches(compact)) {
            compact.map(Char::toString).filter { valid.isEmpty() || it in valid }
        } else AnswerTokenParser.parseTextAnswer(raw)
    }

    private fun parseTableClozeItems(rawItems: String, rawAnswer: String): List<ClozeItem> {
        if (rawItems.isBlank()) return emptyList()
        val jsonItems = if (rawItems.trimStart().startsWith("[")) {
            SimpleJsonParser.parseObjectList(rawItems)?.mapIndexedNotNull { idx, obj ->
                val number = (obj["number"] as? Number)?.toInt() ?: (idx + 1)
                val opts = (obj["options"] as? List<*>)?.mapNotNull { entry ->
                    val map = entry as? Map<*, *> ?: return@mapNotNull null
                    val key = map["key"]?.toString()?.trim()?.uppercase().orEmpty()
                    val text = map["text"]?.toString()?.trim().orEmpty()
                    if (key.isBlank()) null else Option(key, text)
                }.orEmpty()
                if (opts.size < 2) null else ClozeItem(
                    number = number,
                    options = opts,
                    answer = obj["answer"]?.toString()?.trim()?.uppercase().orEmpty(),
                    analysis = obj["analysis"]?.toString()?.trim().orEmpty()
                )
            }
        } else null

        val parsedItems = if (!jsonItems.isNullOrEmpty()) jsonItems else {
            val groupRegex = Regex("""^\s*(?:[（(]\s*)?(\d{1,3})\s*(?:[）).、:：]|\s+)\s*(.+)$""")
            val rows = rawItems.lines().map { it.trim() }.filter { it.isNotBlank() }
                .flatMap { line -> if ('|' in line) line.split('|') else listOf(line) }
                .map { it.trim() }
                .filter { it.isNotBlank() }
            rows.mapIndexedNotNull { idx, entry ->
                val match = groupRegex.find(entry)
                val num = match?.groupValues?.get(1)?.toIntOrNull() ?: (idx + 1)
                val body = match?.groupValues?.get(2)?.trim() ?: entry
                val opts = parseCombinedOptions(body)
                if (opts.size < 2) null else ClozeItem(number = num, options = opts)
            }
        }
        if (parsedItems.isEmpty()) return emptyList()

        val numberedAns = Regex("""(?<![0-9A-Za-z])(\d{1,3})\s*[.、:：)）=-]?\s*([A-Da-d])\b""")
            .findAll(rawAnswer)
            .associate { (it.groupValues[1].toIntOrNull() ?: -1) to it.groupValues[2].uppercase() }
        val flatAns = rawAnswer.replace(Regex("""[\s,，、;；/|]+"""), "").uppercase()
        return parsedItems.mapIndexed { idx, item ->
            if (item.answer.isNotBlank()) item else {
                val ans = numberedAns[item.number]
                    ?: flatAns.getOrNull(idx)?.takeIf { it in 'A'..'D' }?.toString().orEmpty()
                item.copy(answer = ans)
            }
        }
    }

    private fun parseTableReadingSubQuestions(rawSubs: String, rawAnswer: String): List<SubQuestion> {
        if (rawSubs.isBlank()) return emptyList()
        val fromJson = if (rawSubs.trimStart().startsWith("[")) {
            SimpleJsonParser.parseObjectList(rawSubs)?.mapIndexedNotNull { idx, obj ->
                val stem = obj["question"]?.toString()?.trim().orEmpty()
                if (stem.isBlank()) return@mapIndexedNotNull null
                val type = obj["type"]?.toString()?.let { QuestionTypeSupport.parseExternalType(it) }
                    ?.takeIf { it in ReadingSupport.allowedSubTypes } ?: QuestionType.SINGLE
                val opts = (obj["options"] as? List<*>)?.mapNotNull { entry ->
                    val map = entry as? Map<*, *> ?: return@mapNotNull null
                    val key = map["key"]?.toString()?.trim()?.uppercase().orEmpty()
                    val text = map["text"]?.toString()?.trim().orEmpty()
                    if (key.isBlank()) null else Option(key, text)
                }.orEmpty()
                val ansList = (obj["answer"] as? List<*>)?.map { it?.toString().orEmpty().trim() }
                    ?.filter { it.isNotBlank() } ?: obj["answer"]?.toString()?.trim()?.takeIf { it.isNotBlank() }?.let(::listOf).orEmpty()
                SubQuestion(
                    id = obj["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
                    number = obj["number"]?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: (idx + 1).toString(),
                    type = type,
                    question = stem,
                    options = opts,
                    answer = ansList,
                    analysis = obj["analysis"]?.toString()?.trim().orEmpty()
                )
            }
        } else null

        val rawParsed = if (!fromJson.isNullOrEmpty()) fromJson else {
            QuestionParser.parseStandardFirst(rawSubs, allowUnnumbered = true).mapIndexed { idx, q ->
                SubQuestion(
                    number = q.number.ifBlank { (idx + 1).toString() },
                    type = q.type.takeIf { it in ReadingSupport.allowedSubTypes } ?: QuestionType.SINGLE,
                    question = q.question,
                    options = q.options,
                    answer = q.answer,
                    blankAnswers = q.blankAnswers,
                    analysis = q.analysis
                )
            }
        }
        if (rawParsed.isEmpty() || rawAnswer.isBlank()) return rawParsed

        val parsedEntries = (AnswerParser.parse(rawAnswer) + AnswerSectionParser.parse(rawAnswer))
            .associateBy { normalizeQuestionIndex(it.number) }
        return rawParsed.mapIndexed { idx, sub ->
            if (sub.answer.isNotEmpty()) sub else {
                val entry = parsedEntries[normalizeQuestionIndex(sub.number)]
                    ?: parsedEntries[(idx + 1).toString()]
                if (entry != null) sub.copy(answer = entry.answer, analysis = sub.analysis.ifBlank { entry.analysis })
                else sub
            }
        }
    }

    private fun parseTableMatchingSubQuestions(rawSubs: String, rawAnswer: String, options: List<Option>): List<SubQuestion> {
        val optionKeys = options.map { it.key.uppercase() }.toSet()
        val parsedAnswers = parseWordBankTableAnswer(rawAnswer, optionKeys.toList())
        if (rawSubs.isBlank()) return emptyList()
        val rawItems = if (rawSubs.trimStart().startsWith("[")) {
            SimpleJsonParser.parseObjectList(rawSubs)?.mapIndexedNotNull { idx, obj ->
                val text = obj["question"]?.toString()?.trim().orEmpty()
                if (text.isBlank()) null else SubQuestion(
                    number = obj["number"]?.toString()?.trim()?.ifBlank { (idx + 1).toString() } ?: (idx + 1).toString(),
                    type = QuestionType.SINGLE,
                    question = text,
                    options = options,
                    answer = (obj["answer"] as? List<*>)?.map { it.toString().uppercase() }
                        ?: obj["answer"]?.toString()?.trim()?.uppercase()?.takeIf { it.isNotBlank() }?.let(::listOf).orEmpty()
                )
            }.orEmpty()
        } else {
            rawSubs.lines().flatMap { it.split('|', ';', '；') }
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .mapIndexed { idx, line ->
                    val cleaned = line.replace(Regex("""^\s*(?:\(\s*\d+\s*\)|（\s*\d+\s*）|\d+\s*[.、:：)）])\s*"""), "").trim()
                    SubQuestion(number = (idx + 1).toString(), type = QuestionType.SINGLE, question = cleaned, options = options)
                }
        }
        return rawItems.mapIndexed { idx, sub ->
            if (sub.answer.isNotEmpty()) sub else {
                val key = parsedAnswers.getOrNull(idx).orEmpty()
                if (key.isNotBlank()) sub.copy(answer = listOf(key)) else sub
            }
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
        val direct = Regex("""^(?:选项)?([a-z])(?:选项|项)?$""").find(normalizedHeader)
            ?: Regex("""^(?:option|choice)([a-z])$""").find(normalizedHeader)
        return direct?.groupValues?.get(1)?.uppercase(Locale.ROOT)
    }

    private val numberHeaders = setOf("序号", "题号", "编号", "no", "number", "id", "index")
    private val typeHeaders = setOf("题型", "类型", "题目类型", "试题类型", "questiontype", "type")
    private val stemHeaders = setOf("题干", "题目", "问题", "试题", "试题内容", "题目内容", "内容", "question", "stem", "title")
    private val combinedOptionHeaders = setOf("选项", "选项内容", "备选项", "候选项", "choices", "options", "choice", "option")
    private val subQuestionsHeaders = setOf("子题", "小题", "完形选项", "左侧条目", "匹配项", "subquestions", "subquestion", "clozeitems", "clozeoptions", "leftitems", "items")
    private val answerHeaders = setOf("答案", "正确答案", "标准答案", "参考答案", "正确选项", "answer", "answers", "correctanswer")
    private val analysisHeaders = setOf("解析", "答案解析", "试题解析", "说明", "解释", "analysis", "explanation", "reason")
    private val categoryHeaders = setOf("分类", "章节", "知识点", "标签", "科目", "目录", "category", "tag", "chapter", "subject")
    private val scoreHeaders = setOf("分值", "分数", "得分", "score", "point", "points")
    private val tableHeaders = numberHeaders + typeHeaders + stemHeaders + combinedOptionHeaders +
        subQuestionsHeaders + answerHeaders + analysisHeaders + categoryHeaders + scoreHeaders
    private val blankHints = listOf("填空", "填入", "补全", "空白处", "____", "()", "（）")
}
