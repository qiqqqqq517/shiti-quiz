package com.shiti.quiz.importer.parser

import com.shiti.quiz.importer.model.Option

private val markdownHeadingPrefixRegex = Regex("""^\s*#{1,6}\s+""")
private val markdownBoldRegex = Regex("""\*\*([^*\n]+)\*\*""")
private val markdownItalicUnderscoreRegex = Regex("""(?<![A-Za-z0-9_])_([^_\n]*[A-Za-z0-9\u4e00-\u9fa5][^_\n]*)_(?![A-Za-z0-9_])""")
private val markdownTrailingSpaceRegex = Regex("""(?m)[ \t]+$""")

internal fun stripMarkdownHeading(raw: String): String =
    markdownHeadingPrefixRegex.replaceFirst(raw, "")

internal fun stripMarkdownEmphasis(raw: String): String {
    if (raw.isEmpty()) return raw
    return raw
        .let { markdownBoldRegex.replace(it, "$1") }
        .let { markdownItalicUnderscoreRegex.replace(it, "$1") }
        .let { markdownTrailingSpaceRegex.replace(it, "") }
}

internal fun cleanMarkdownHeadingLine(raw: String): String =
    stripMarkdownEmphasis(stripMarkdownHeading(raw)).trim()

/** 统一还原双栏排版造成的乱序字母选项（如 A/C/B/D -> A/B/C/D），不改动非单字母选项顺序。 */
internal fun normalizeSequentialAlphaOptions(options: List<Option>): List<Option> {
    if (options.size < 2) return options
    val singleUpperKeys = options.all { opt ->
        val key = opt.key.trim()
        key.length == 1 && key[0] in 'A'..'Z'
    }
    if (!singleUpperKeys) return options
    val distinctCount = options.map { it.key.trim() }.distinct().size
    if (distinctCount != options.size) return options
    val sorted = options.sortedBy { it.key.trim() }
    return if (sorted == options) options else sorted
}

/** 拆解同一行中的多个选择题选项（如 `[A] ... [B] ...` 或两栏排版 `[A] ... [C] ...`）。 */
internal fun splitInlineOptionSegments(line: String): List<String> {
    val markerRegex = Regex("""(?:^|\s+)(?:[\(（\[【]\s*([A-Ha-h])\s*[\)）\]】]|([A-Ha-h])\s*[.、．:：)）])\s*""")
    val markers = markerRegex.findAll(line).filterNot { match ->
        val raw = match.value.trim()
        raw.endsWith('.') && Regex("""^\s*[A-Za-z]\.\s*[A-Z]\.""").containsMatchIn(line.substring(match.range.first).trimStart())
    }.toList()
    if (markers.size < 2) return listOf(line)

    val keys = markers.map {
        (it.groupValues[1].ifBlank { it.groupValues[2] }).uppercase()
    }
    if (keys.distinct().size != keys.size) return listOf(line)
    val usesExplicitParenOrBracket = markers.all { m ->
        val raw = m.value.trim()
        raw.endsWith(')') || raw.endsWith('）') || raw.endsWith(']') || raw.endsWith('】')
    }
    val strictlySequentialFromFirst = keys.zipWithNext().all { (a, b) -> b[0] == a[0] + 1 }
    val firstMarkerStart = markers.first().range.first
    val startsWithLineLead = line.substring(0, firstMarkerStart).isBlank()
    if (!usesExplicitParenOrBracket && !strictlySequentialFromFirst) return listOf(line)
    if (!startsWithLineLead && keys.first() != "A") return listOf(line)

    val segments = mutableListOf<String>()
    val prefix = line.substring(0, firstMarkerStart).trim()
    if (prefix.isNotBlank()) segments += prefix
    markers.forEachIndexed { idx, marker ->
        val start = marker.range.first.let { pos ->
            if (pos < line.length && line[pos].isWhitespace()) pos + 1 else pos
        }
        val end = markers.getOrNull(idx + 1)?.range?.first ?: line.length
        val chunk = line.substring(start, end).trim()
        if (chunk.isNotBlank()) segments += chunk
    }
    return if (segments.isEmpty()) listOf(line) else segments
}

internal fun normalizeQuestionIndex(raw: String): String {
    val clean = raw.trim()
    if (clean.all { it.isDigit() }) return clean
    return chineseNumberToInt(clean)?.toString().orEmpty()
}

internal fun chineseNumberToInt(raw: String): Int? {
    if (raw.isBlank()) return null
    val normalized = raw.trim().replace("零", "").replace("〇", "")
    if (normalized.isBlank()) return 0
    val digitMap = mapOf(
        '零' to 0, '〇' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
    )
    if ('百' in normalized) {
        val parts = normalized.split('百', limit = 2)
        val hundreds = parts.getOrNull(0)?.takeIf { it.isNotBlank() }?.let { digitMap[it.first()] } ?: 1
        val tail = parts.getOrNull(1).orEmpty()
        return hundreds * 100 + (chineseNumberToInt(tail) ?: 0)
    }
    if ('十' in normalized) {
        val parts = normalized.split('十', limit = 2)
        val tens = parts.getOrNull(0)?.takeIf { it.isNotBlank() }?.let { digitMap[it.first()] } ?: 1
        val ones = parts.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { digitMap[it.first()] } ?: 0
        return tens * 10 + ones
    }
    return digitMap[normalized.first()]
}

private val binaryJudgeStrongPromptRegex = Regex("""(判断|判定|正误|对错|是非|是否|能否|可否|正确与否|错误与否|对还是错|对不对|错不错|正确吗|错误吗)""")
private val binaryOptionChoicePromptRegex = Regex("""(下列|以下|哪(?:一)?(?:项|个|些|种|条)|选择|选出|应选|正确的是|错误的是|不正确的是|不属于|属于|包括|不包括|符合|不符合|最佳|最合适|最恰当)""")
private val binaryJudgeLoosePromptRegex = Regex("""(判断|正确|错误|对错|是非|是否|正误|√|✓|✔|☑|×|✗|✖)""")
private val judgeOptionTextSet = setOf("正确", "错误", "对", "错", "是", "否", "√", "✓", "✔", "☑", "×", "✗", "✖", "❌", "True", "False", "true", "false")

internal fun isJudgeOptionPair(optionKeys: List<String>, optionTexts: List<String>): Boolean {
    return optionKeys.map { it.uppercase() } == listOf("A", "B") &&
        optionTexts.map { it.trim() }.all { it in judgeOptionTextSet }
}

internal fun shouldInferJudgeFromBinaryOptions(stem: String, answerText: String = ""): Boolean {
    val cleanStem = stem.trim()
    if (binaryJudgeStrongPromptRegex.containsMatchIn(cleanStem)) return true
    if (binaryOptionChoicePromptRegex.containsMatchIn(cleanStem)) return false
    return binaryJudgeLoosePromptRegex.containsMatchIn(cleanStem + answerText)
}
