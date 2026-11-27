package com.shiti.quiz.importer.parser

import com.shiti.quiz.importer.model.QuestionType

object QuestionTypeLabelParser {
    data class LeadingTypeLabel(
        val type: QuestionType,
        val label: String,
        val remainder: String
    )

    private val wrappers = listOf(
        "【" to "】",
        "[" to "]",
        "（" to "）",
        "(" to ")",
        "〔" to "〕",
        "〖" to "〗",
        "《" to "》"
    )

    private val typeAliases = listOf(
        listOf("单项选择题", "单选题", "选择题", "单项选择", "单选") to QuestionType.SINGLE,
        listOf("不定项选择题", "不定项选择", "不定项") to QuestionType.INDEFINITE,
        listOf("多项选择题", "多选题", "多项选择", "多选") to QuestionType.MULTIPLE,
        listOf("判断题", "是非题", "对错题", "判断", "是非", "对错") to QuestionType.JUDGE,
        listOf("完形填空题", "完型填空题", "完形填空", "完型填空", "完形") to QuestionType.CLOZE,
        listOf(
            "选词填空题", "选词填空", "七选五", "五选五", "六选五",
            "十选十", "十二选十", "十五选十", "选句填空", "选词填句", "词汇填空"
        ) to QuestionType.WORD_BANK,
        listOf(
            "阅读理解题", "阅读理解", "材料复合题", "材料综合题", "篇章阅读", "短文理解"
        ) to QuestionType.READING,
        listOf(
            "段落信息匹配题", "段落信息匹配", "信息匹配题", "信息匹配",
            "段落匹配题", "段落匹配", "配对连线题", "匹配题", "配对题", "连线题", "搭配题",
            "匹配", "配对", "连线"
        ) to QuestionType.MATCHING,
        listOf("句子排序题", "语句排序题", "句子排序", "语句排序", "排列题", "排序题", "顺序题", "排序") to QuestionType.ORDERING,
        listOf("填空题", "补全题", "填空", "补全") to QuestionType.BLANK,
        listOf(
            "结构化面试题", "公考面试题", "公务员面试题", "材料分析题", "案例分析题",
            "综合分析题", "程序设计题", "短文改错", "书面表达", "公文写作",
            "名词解释", "论述题", "简答题", "问答题", "面试题", "综合题",
            "翻译题", "英译汉", "汉译英", "作文题", "写作题", "计算题", "改错题", "编程题", "代码题", "解答题", "证明题", "申论题",
            "结构化面试", "公考面试", "公务员面试", "材料分析", "案例分析", "综合分析",
            "论述", "简答", "问答", "面试", "综合", "翻译", "作文", "写作", "计算", "改错", "编程", "申论"
        ) to QuestionType.SHORT
    )

    private val aliasesByLength = typeAliases
        .flatMap { (aliases, type) -> aliases.map { alias -> alias to type } }
        .sortedByDescending { it.first.length }

    fun parseLabel(raw: String): QuestionType? {
        val label = unwrap(raw).trim().trimEnd(':', '：')
        return aliasesByLength.firstOrNull { (alias, _) -> label == alias }?.second
    }

    fun extractLeading(raw: String): LeadingTypeLabel? {
        val text = raw.trimStart()
        if (text.isBlank()) return null

        wrappers.forEach { (open, close) ->
            if (text.startsWith(open)) {
                val end = text.indexOf(close, startIndex = open.length)
                if (end > open.length) {
                    val label = text.substring(open.length, end).trim()
                    val type = parseLabel(label)
                    if (type != null) {
                        val remainder = cleanLeadingRemainder(text.substring(end + close.length))
                        return LeadingTypeLabel(type = type, label = label, remainder = remainder)
                    }
                }
            }
        }

        aliasesByLength.forEach { (alias, type) ->
            if (text.startsWith(alias)) {
                val next = text.getOrNull(alias.length)
                if (next == null || next.isWhitespace() || next in listOf(':', '：', '-', '－', '—', '、', '.', '．', '(', '（', '[', '【', '〔', '〖', '《')) {
                    val remainder = cleanLeadingRemainder(text.substring(alias.length))
                    return LeadingTypeLabel(type = type, label = alias, remainder = remainder)
                }
            }
        }

        return null
    }

    fun hasLeading(raw: String): Boolean = extractLeading(raw) != null

    private fun unwrap(raw: String): String {
        val text = raw.trim()
        wrappers.forEach { (open, close) ->
            if (text.startsWith(open) && text.endsWith(close) && text.length > open.length + close.length) {
                return text.substring(open.length, text.length - close.length).trim()
            }
        }
        return text
    }

    private fun cleanLeadingRemainder(raw: String): String {
        return raw.trimStart()
            .trimStart(':', '：', '-', '－', '—')
            .trimStart()
    }
}
