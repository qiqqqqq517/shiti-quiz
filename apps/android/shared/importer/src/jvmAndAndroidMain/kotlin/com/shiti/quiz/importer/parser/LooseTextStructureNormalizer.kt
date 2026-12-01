package com.shiti.quiz.importer.parser

/** Normalize only recognized structural prefixes; inline Markdown and fenced code stay intact. */
internal object LooseTextStructureNormalizer {
    private val fenceRegex = Regex("""^(`{3,}|~{3,})(.*)$""")
    private val bulletRegex = Regex("""^[-+*]\s+""")
    private val controlFlowLabelRegex = Regex("""^([A-Za-z_]\w*)\s*:\s*(?:(?:while|for|do|switch)\b|\{).*\b(?:break|continue)\s+\1\s*;.*$""")
    private val emphasisPrefixRegex = Regex("""^(\*\*|__)(.+?)\1(.*)$""")
    private val numberMarkerPattern = """(?:(?:第\s*)?\d{1,4}\s*(?:题\s*)?(?:\.(?!\d)|[、:)])|[\[(]\s*\d{1,4}\s*[\])])"""
    private val numberedPrefixRegex = Regex("""^$numberMarkerPattern\s*\S""")
    private val bareMarkerRegex = Regex("""^(?:$numberMarkerPattern|[A-Ha-h][.、:)]|[\[(][A-Ha-h][\])])\s*$""")
    private val englishQuestionRegex = Regex("""^(?:Question\s+|Q\s*)(\d{1,4})\s*[.:)]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val englishAnswerRegex = Regex("""^(?:Correct\s+Answer|Answer)\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val englishAnalysisRegex = Regex("""^(?:Explanation|Rationale)\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val englishAnswerHeadingRegex = Regex("""^(?:Answers|Answer\s+Key)\s*:?$""", RegexOption.IGNORE_CASE)
    private val chineseFieldRegex = Regex("""^(?:答案解析|正确答案|参考答案|标准答案|参考要点|参考思路|答题要点|评分要点|答案|答|解题思路|参考解析|详解|分析|理由|解答|解析|说明)\s*:""")

    fun normalize(text: String): String {
        var fenceCharacter: Char? = null
        var fenceLength = 0
        return text.lineSequence().joinToString("\n") { raw ->
            val line = raw.trimStart()
            val fence = fenceRegex.matchEntire(line)
            if (fence != null) {
                val marker = fence.groupValues[1]
                if (fenceCharacter == null) {
                    fenceCharacter = marker.first()
                    fenceLength = marker.length
                } else if (marker.first() == fenceCharacter && marker.length >= fenceLength && fence.groupValues[2].isBlank()) {
                    fenceCharacter = null
                }
                raw
            } else if (fenceCharacter != null) {
                raw
            } else {
                val clean = normalizeLine(line)
                if (clean == line) raw else raw.takeWhile(Char::isWhitespace) + clean
            }
        }
    }

    private fun normalizeLine(raw: String): String {
        if (controlFlowLabelRegex.matches(raw)) return raw
        var line = raw
        // A heading is removable only before a question/section, never a code-like '# Answer:'.
        val heading = stripMarkdownHeading(line)
        if (heading != line) {
            val candidate = unwrapStructuralEmphasis(heading)
            // Section headings retain their hashes: CET study-note parsing uses heading levels.
            if (isQuestionPrefix(candidate)) line = candidate
        }
        val withoutBullet = bulletRegex.replaceFirst(line, "")
        if (withoutBullet != line) {
            val candidate = unwrapStructuralEmphasis(withoutBullet)
            if (isStructuralLine(candidate)) line = candidate
        }
        line = unwrapStructuralEmphasis(line)
        englishQuestionRegex.matchEntire(line)?.let { return "${it.groupValues[1]}. ${it.groupValues[2]}" }
        englishAnswerRegex.matchEntire(line)?.let { return "答案: ${it.groupValues[1]}".trimEnd() }
        englishAnalysisRegex.matchEntire(line)?.let { return "解析: ${it.groupValues[1]}".trimEnd() }
        if (englishAnswerHeadingRegex.matches(line)) return "参考答案"
        return line
    }

    private fun unwrapStructuralEmphasis(line: String): String {
        val match = emphasisPrefixRegex.matchEntire(line) ?: return line
        val marker = match.groupValues[1]
        val innerPrefix = match.groupValues[2]
        val barePrefix = bareMarkerRegex.matches(innerPrefix) ||
            chineseFieldRegex.find(innerPrefix)?.range?.last == innerPrefix.trimEnd().lastIndex ||
            englishAnswerRegex.matchEntire(innerPrefix)?.groupValues?.get(1)?.isBlank() == true ||
            englishAnalysisRegex.matchEntire(innerPrefix)?.groupValues?.get(1)?.isBlank() == true
        val candidate = if (line.endsWith(marker) && !barePrefix) {
            line.removeSurrounding(marker)
        } else {
            innerPrefix + match.groupValues[3]
        }
        return if (isStructuralLine(candidate)) candidate else line
    }

    private fun isQuestionPrefix(line: String): Boolean =
        numberedPrefixRegex.containsMatchIn(line) || englishQuestionRegex.matches(line)

    private fun isStructuralLine(line: String): Boolean =
        isQuestionPrefix(line) || CompactQuestionRepair.isStandardOptionLine(line) ||
            chineseFieldRegex.containsMatchIn(line) || englishAnswerRegex.matches(line) ||
            englishAnalysisRegex.matches(line) || englishAnswerHeadingRegex.matches(line)
}
