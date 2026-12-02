package com.shiti.quiz.importer.parser

object QuestionTextNormalizer {
    private val htmlNumberedBlankRegex = Regex(
        """[ \t]*<u>\s*(?:&(?:emsp|ensp|nbsp|thinsp);|\s)+\s*(\d{1,3})\s*(?:&(?:emsp|ensp|nbsp|thinsp);|\s)+\s*</u>[ \t]*""",
        RegexOption.IGNORE_CASE
    )
    private val htmlWhitespaceEntityRegex = Regex(
        """&(?:emsp|ensp|thinsp|nbsp);""",
        RegexOption.IGNORE_CASE
    )
    private val htmlUnderlineTagRegex = Regex(
        """<u>([^<\n]*)</u>""",
        RegexOption.IGNORE_CASE
    )

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace("\uFEFF", "")
            .replace("\uFE0F", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u3000', ' ')
            .replace('\u00A0', ' ')
            .let { htmlNumberedBlankRegex.replace(it, " ($1)____ ") }
            .let { htmlWhitespaceEntityRegex.replace(it, " ") }
            .let { htmlUnderlineTagRegex.replace(it, "$1") }
            .let(::normalizeFullWidthAscii)
            .replace("（", "(")
            .replace("）", ")")
            .replace("：", ":")
            .replace("．", ".")
            .replace("，", ",")
            .replace("；", ";")
            .replace("【", "[")
            .replace("】", "]")
            .replace("✔", "√")
            .replace("✅", "√")
            .replace("☑", "√")
            .replace("✘", "×")
            .replace("✖", "×")
            .replace("❌", "×")
            .replace("❎", "×")
            .replace("√", "√")
            .replace("×", "×")
            .let(LooseTextStructureNormalizer::normalize)
            .lineSequence()
            .map { stripProfileHeaderBeforeQuestion(it.trimEnd()) }
            .filterNot { isNoiseLine(it.trim()) }
            .joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }

    private fun stripProfileHeaderBeforeQuestion(line: String): String {
        val marker = Regex("""^.*?(?:姓名|单位|岗位|班级|部门)\s*[:：]\s*(?=(?:第\s*)?\d{1,4}\s*(?:题)?\s*[.、．:：)）])""")
        return marker.replace(line, "")
    }

    private fun normalizeFullWidthAscii(text: String): String {
        return buildString(text.length) {
            text.forEach { ch ->
                val code = ch.code
                append(
                    when (code) {
                        0x3000 -> ' '
                        in 0xFF01..0xFF5E -> (code - 0xFEE0).toChar()
                        else -> ch
                    }
                )
            }
        }
    }

    private fun isNoiseLine(line: String): Boolean {
        if (line.isBlank()) return false
        if (line.equals("[toc]", ignoreCase = true)) return true
        if (Regex("""^第\s*\d+\s*页\s*(?:共\s*\d+\s*页)?$""").matches(line)) return true
        if (Regex("""^(?:绝密|请勿外传|忽略此处\.\.)$""").matches(line)) return true
        return false
    }
}
