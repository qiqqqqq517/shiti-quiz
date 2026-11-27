package com.shiti.quiz.core.study

object AnswerTokenParser {
    private const val ANSWER_LABEL_PATTERN = "答案|正确答案|参考答案|标准答案|参考要点|参考思路|答题要点|答题思路|作答思路|评分要点|参考作答|答"
    private const val ANSWER_SEPARATOR_PATTERN = """(?:\s*(?:[:：,，、.．;；]|为)\s*|\s+|(?=\s*[\(（]))"""
    private val judgeTrueRegex = Regex("""^(正确|对|是|√|✓|✔|☑|true|t)$""", RegexOption.IGNORE_CASE)
    private val judgeFalseRegex = Regex("""^(错误|错|否|×|✗|✖|❌|x|false|f)$""", RegexOption.IGNORE_CASE)
    private val leadingChoiceRegex = Regex("""^\s*([A-Ha-h]{1,8})(?=\s*(?:[.、．:：)）;；\]\}]|[\u4e00-\u9fa5]|$))""")
    private val choiceRangeRegex = Regex("""^\s*([A-Ha-h])\s*(?:-|－|–|—|~|～|至|到)\s*([A-Ha-h])\s*$""")
    private val allChoiceRegex = Regex("""^(?:全选|全部|全部选|以上全选|所有选项|全都选|都选)$""")
    private val textAnswerLabelRegex = Regex(
        """^\s*(?:[\[【]\s*(?:$ANSWER_LABEL_PATTERN)\s*[\]】]\s*[:：]?|(?:本题)?(?:$ANSWER_LABEL_PATTERN)\s*[:：])\s*"""
    )

    fun isObjectiveAnswerText(raw: String): Boolean {
        val value = cleanup(raw)
        if (value.isBlank()) return false
        if (isJudgeAnswerText(value)) return true
        if (parseChoiceRange(value).isNotEmpty()) return true
        if (allChoiceRegex.matches(value)) return true
        val separated = parseSeparatedChoiceLetters(value)
        if (separated.isNotEmpty()) return true
        if (leadingChoiceRegex.find(value) != null) return true
        val compact = value.replace(Regex("""[,，、;；/\\s]+"""), "").uppercase()
        return Regex("""^[A-H]{1,8}$""").matches(compact)
    }

    fun isJudgeAnswerText(raw: String): Boolean {
        val value = cleanup(raw)
        if (value.isBlank()) return false
        if (judgeTrueRegex.matches(value) || judgeFalseRegex.matches(value)) return true
        return Regex(
            """^[ABab]\s*[.、．:：)）]?\s*(?:正确|错误|对|错|是|否|√|✓|✔|☑|×|✗|✖|❌|True|False)$""",
            RegexOption.IGNORE_CASE
        ).matches(value)
    }

    fun parseJudgeAnswer(raw: String): List<String> {
        val value = cleanup(raw)
        if (value.isBlank()) return emptyList()
        if (judgeTrueRegex.matches(value)) return listOf("正确")
        if (judgeFalseRegex.matches(value)) return listOf("错误")
        when (value.uppercase()) {
            "A" -> return listOf("正确")
            "B" -> return listOf("错误")
        }
        val labeled = Regex(
            """^([ABab])\s*[.、．:：)）]?\s*(?:正确|错误|对|错|是|否|√|✓|✔|☑|×|✗|✖|❌|True|False)$""",
            RegexOption.IGNORE_CASE
        ).find(value)?.groupValues?.getOrNull(1)?.uppercase()
        return when (labeled) {
            "A" -> listOf("正确")
            "B" -> listOf("错误")
            else -> emptyList()
        }
    }

    fun parseObjectiveAnswers(raw: String, availableOptionKeys: List<String> = emptyList()): List<String> {
        val value = cleanup(raw)
        if (value.isBlank()) return emptyList()
        val normalizedOptionKeys = availableOptionKeys
            .map { it.trim().uppercase() }
            .filter { Regex("""^[A-Z]$""").matches(it) }
            .distinct()
        val maxKeyChar = normalizedOptionKeys.mapNotNull { it.firstOrNull() }.maxOrNull() ?: 'H'
        val allowUpperRange = normalizedOptionKeys.isNotEmpty() && maxKeyChar > 'H'
        val letterRegex = if (allowUpperRange) Regex("""^[A-Za-z]$""") else Regex("""^[A-Ha-h]$""")

        // F is a valid objective choice, but judgeFalseRegex also matches f/False.
        // Resolve explicit choice letters first; JUDGE questions use parseJudgeAnswer.
        if (letterRegex.matches(value)) {
            return filterAnswersByAvailableOptions(listOf(value.uppercase()), normalizedOptionKeys)
        }
        if (judgeTrueRegex.matches(value)) return listOf("A")
        if (judgeFalseRegex.matches(value)) return listOf("B")

        if (allChoiceRegex.matches(value)) {
            return if (normalizedOptionKeys.isNotEmpty()) normalizedOptionKeys else listOf("全选")
        }

        parseChoiceRange(value, allowUpperRange).takeIf { it.isNotEmpty() }?.let { rangeAnswers ->
            return filterAnswersByAvailableOptions(rangeAnswers, normalizedOptionKeys)
        }

        parseSeparatedChoiceLetters(value, allowUpperRange).takeIf { it.isNotEmpty() }?.let { separatedAnswers ->
            return filterAnswersByAvailableOptions(separatedAnswers, normalizedOptionKeys)
        }

        val leadingPattern = if (allowUpperRange) {
            Regex("""^\s*([A-Za-z]{1,26})(?=\s*(?:[.、．:：)）;；\]\}]|[\u4e00-\u9fa5]|$))""")
        } else leadingChoiceRegex
        leadingPattern.find(value)?.let { match ->
            val letters = match.groupValues[1].uppercase()
            val expectedLenOk = if (allowUpperRange) Regex("""^[A-Z]{1,26}$""").matches(letters) else Regex("""^[A-H]{1,8}$""").matches(letters)
            if (expectedLenOk) {
                return filterAnswersByAvailableOptions(letters.map { it.toString() }.distinct(), normalizedOptionKeys)
            }
        }

        val compact = value.replace(Regex("""[,，、;；/\\\s]+"""), "").uppercase()
        val compactRegex = if (allowUpperRange) Regex("""^[A-Z]{1,26}$""") else Regex("""^[A-H]{1,8}$""")
        if (compactRegex.matches(compact)) {
            return filterAnswersByAvailableOptions(compact.map { it.toString() }.distinct(), normalizedOptionKeys)
        }

        val singleLetterPattern = if (allowUpperRange) Regex("""^[A-Z]$""") else Regex("""^[A-H]$""")
        return filterAnswersByAvailableOptions(
            value.split(Regex("""[,，、;；/\\]+"""))
                .map { it.trim().uppercase() }
                .filter { singleLetterPattern.matches(it) }
                .distinct(),
            normalizedOptionKeys
        )
    }

    /** 逐槽答案保留重复，非法文本或未知选项使整段失败，不能压缩槽位。 */
    fun parseSlotAnswers(raw: String, availableOptionKeys: List<String> = emptyList()): List<String> {
        val value = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFKC).uppercase(java.util.Locale.ROOT)
        if (value.isBlank() || !Regex("""[A-Z]+(?:[\s,，、;；/\\→>\-－—]+[A-Z]+)*""").matches(value)) return emptyList()
        val keys = value.filter { it in 'A'..'Z' }.map(Char::toString)
        val allowed = availableOptionKeys.map { it.trim().uppercase(java.util.Locale.ROOT) }.toSet()
        if (allowed.isNotEmpty() && keys.any { it !in allowed }) return emptyList()
        return keys
    }

    /** 按出现顺序解析排序题答案（支持 C→A→D→B、C-A-D-B、CADB、3-1-4-2、③①④②），保持原始顺序且不按字母重排。 */
    fun parseOrderedSequence(raw: String, availableOptionKeys: List<String> = emptyList()): List<String> {
        val value = cleanup(raw)
        if (value.isBlank()) return emptyList()
        val normalizedKeys = availableOptionKeys
            .map { it.trim().uppercase() }
            .filter { Regex("""^[A-Z]$""").matches(it) }
            .distinct()
        val circledDigits = "①②③④⑤⑥⑦⑧⑨⑩"
        val normalizedSymbols = buildString {
            value.forEach { ch ->
                val circledIdx = circledDigits.indexOf(ch)
                when {
                    circledIdx >= 0 -> append('A' + circledIdx)
                    ch in '1'..'9' && (normalizedKeys.isEmpty() || ch.digitToInt() <= normalizedKeys.size.coerceAtLeast(1)) ->
                        append('A' + (ch.digitToInt() - 1))
                    else -> append(ch)
                }
            }
        }
        val tokens = normalizedSymbols
            .split(Regex("""[\s,，、;；/\\→\->－—]+"""))
            .flatMap { part ->
                val clean = part.trim().uppercase()
                when {
                    clean.isEmpty() -> emptyList()
                    Regex("""^[A-Z]{2,26}$""").matches(clean) -> clean.map(Char::toString)
                    Regex("""^[A-Z]$""").matches(clean) -> listOf(clean)
                    else -> emptyList()
                }
            }
        val distinctOrdered = linkedSetOf<String>()
        tokens.forEach { key ->
            if (normalizedKeys.isEmpty() || key in normalizedKeys) {
                distinctOrdered += key
            }
        }
        return distinctOrdered.toList()
    }

    fun isAllChoiceAnswerText(raw: String): Boolean {
        return allChoiceRegex.matches(cleanup(raw))
    }

    fun parseTextAnswer(raw: String): List<String> {
        // 括号、区间端点和数组符号都是文本答案的一部分。
        val value = textAnswerLabelRegex.replaceFirst(raw.trim(), "").trim()
        return if (value.isBlank()) emptyList() else listOf(value)
    }

    private fun cleanup(raw: String): String {
        return raw.trim()
            .trim('[', ']', '【', '】', '(', ')', '（', '）')
            .replace(Regex("""^\s*(?:本题)?(?:$ANSWER_LABEL_PATTERN)(?:$ANSWER_SEPARATOR_PATTERN)?"""), "")
            .replace(Regex("""^\s*(?:应选|故选)\s*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^\s*选\s*(?=[A-Ha-h](?:\b|[.、．:：)）;；,，]))"""), "")
            .trim()
            .trim('[', ']', '【', '】', '(', ')', '（', '）')
            .trim()
    }

    private fun parseChoiceRange(value: String, allowUpperRange: Boolean = false): List<String> {
        val pattern = if (allowUpperRange) Regex("""^\s*([A-Za-z])\s*(?:-|－|–|—|~|～|至|到)\s*([A-Za-z])\s*$""") else choiceRangeRegex
        val match = pattern.find(value) ?: return emptyList()
        val start = match.groupValues[1].uppercase().first()
        val end = match.groupValues[2].uppercase().first()
        if (end < start) return emptyList()
        return (start..end).map { it.toString() }
    }

    private fun parseSeparatedChoiceLetters(value: String, allowUpperRange: Boolean = false): List<String> {
        val pattern = if (allowUpperRange) {
            Regex("""^[A-Za-z](?:\s*[,，、;；/\\]\s*[A-Za-z]|\s+[A-Za-z]){1,25}$""")
        } else {
            Regex("""^[A-Ha-h](?:\s*[,，、;；/\\]\s*[A-Ha-h]|\s+[A-Ha-h]){1,7}$""")
        }
        if (!pattern.matches(value)) {
            return emptyList()
        }
        val singlePattern = if (allowUpperRange) Regex("""^[A-Z]$""") else Regex("""^[A-H]$""")
        return value
            .split(Regex("""[,，、;；/\\\s]+"""))
            .map { it.trim().uppercase() }
            .filter { singlePattern.matches(it) }
            .distinct()
    }

    private fun filterAnswersByAvailableOptions(answers: List<String>, availableOptionKeys: List<String>): List<String> {
        if (answers.isEmpty()) return emptyList()
        if (availableOptionKeys.isEmpty()) return answers
        return answers.filter { it in availableOptionKeys }.distinct()
    }
}
