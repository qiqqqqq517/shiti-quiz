package com.shiti.quiz.importer.model

/**
 * 题型展示名称、默认分值、外部字符串映射及题型切换归一化逻辑，供核心解析、数据备份和各端界面共用。
 */
object QuestionTypeSupport {
    val optionSelectionTypes: Set<QuestionType> = setOf(
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE,
        QuestionType.JUDGE
    )

    val multiChoiceTypes: Set<QuestionType> = setOf(
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE
    )

    val objectiveFilterTypes: Set<QuestionType> = setOf(
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE,
        QuestionType.JUDGE,
        QuestionType.CLOZE,
        QuestionType.WORD_BANK,
        QuestionType.READING,
        QuestionType.MATCHING,
        QuestionType.ORDERING
    )

    fun label(type: QuestionType): String = when (type) {
        QuestionType.SINGLE -> "单选题"
        QuestionType.MULTIPLE -> "多选题"
        QuestionType.INDEFINITE -> "不定项选择题"
        QuestionType.JUDGE -> "判断题"
        QuestionType.CLOZE -> "完形填空"
        QuestionType.WORD_BANK -> "选词填空"
        QuestionType.READING -> "阅读理解"
        QuestionType.MATCHING -> "匹配题"
        QuestionType.ORDERING -> "排序题"
        QuestionType.BLANK -> "填空题"
        QuestionType.SHORT -> "简答题"
    }

    fun compactLabel(type: QuestionType): String = when (type) {
        QuestionType.SINGLE -> "单选"
        QuestionType.MULTIPLE -> "多选"
        QuestionType.INDEFINITE -> "不定项"
        QuestionType.JUDGE -> "判断"
        QuestionType.CLOZE -> "完形"
        QuestionType.WORD_BANK -> "选词"
        QuestionType.READING -> "阅读"
        QuestionType.MATCHING -> "匹配"
        QuestionType.ORDERING -> "排序"
        QuestionType.BLANK -> "填空"
        QuestionType.SHORT -> "简答"
    }

    fun defaultExamScore(type: QuestionType): Double = when (type) {
        QuestionType.SINGLE -> 1.0
        QuestionType.MULTIPLE -> 2.0
        QuestionType.INDEFINITE -> 2.0
        QuestionType.JUDGE -> 1.0
        QuestionType.CLOZE -> 1.0
        QuestionType.WORD_BANK -> 5.0
        QuestionType.READING -> 5.0
        QuestionType.MATCHING -> 5.0
        QuestionType.ORDERING -> 2.0
        QuestionType.BLANK -> 2.0
        QuestionType.SHORT -> 5.0
    }

    /** 解析 JSON、Excel、AI 或备份中的外部题型字符串；无法识别时返回 null。 */
    fun parseExternalType(raw: String): QuestionType? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val compact = trimmed
            .lowercase()
            .replace("-", "")
            .replace("_", "")
            .replace(" ", "")
            .replace("　", "")
        return when (compact) {
            "single", "singlechoice", "choice", "radio", "danxuan",
            "单选", "单选题", "单项选择", "单项选择题", "选择题" -> QuestionType.SINGLE

            "multiple", "multiplechoice", "multi", "checkbox", "duoxuan",
            "多选", "多选题", "多项选择", "多项选择题" -> QuestionType.MULTIPLE

            "indefinite", "indefinitechoice", "uncertainchoice", "buxiang",
            "不定项", "不定项选择", "不定项选择题" -> QuestionType.INDEFINITE

            "judge", "judgement", "judgment", "truefalse", "tf", "boolean", "panduan",
            "判断", "判断题", "是非", "是非题", "对错", "对错题" -> QuestionType.JUDGE

            "cloze", "clozetest", "wanxing",
            "完形", "完形填空" -> QuestionType.CLOZE

            "wordbank", "bankedcloze", "sevenchoosefive", "selectwords", "xuanci",
            "选词填空", "七选五", "五选五", "六选五", "十选十", "十二选十", "十五选十",
            "选句填空", "选词填句", "词汇填空" -> QuestionType.WORD_BANK

            "reading", "readingcomprehension", "comprehension", "material", "compound", "yuedu",
            "阅读", "阅读理解", "材料复合题", "材料综合题", "篇章阅读", "短文理解", "阅读题" -> QuestionType.READING

            "matching", "match", "pair", "pairing", "infomatching", "pipei",
            "匹配", "匹配题", "信息匹配", "段落匹配", "段落信息匹配", "配对", "配对题", "连线", "连线题", "搭配题" -> QuestionType.MATCHING

            "ordering", "order", "sort", "sequence", "sequencing", "paixu",
            "排序", "排序题", "语句排序", "句子排序", "排列题", "顺序题" -> QuestionType.ORDERING

            "blank", "fillblank", "fillinblank", "tiankong",
            "填空", "填空题", "补全", "补全题" -> QuestionType.BLANK

            "short", "subjective", "essay", "qa", "questionanswer", "jianda",
            "简答", "简答题", "问答", "问答题", "论述", "论述题", "面试", "面试题",
            "结构化面试", "结构化面试题", "公考面试", "公考面试题", "公务员面试", "公务员面试题",
            "材料分析", "材料分析题", "案例分析", "案例分析题", "名词解释", "综合", "综合题",
            "翻译", "翻译题", "英译汉", "汉译英", "作文", "作文题", "写作", "写作题", "书面表达",
            "计算", "计算题", "改错", "改错题", "短文改错", "编程", "编程题", "程序设计", "程序设计题", "代码题",
            "解答", "解答题", "证明", "证明题", "公文写作", "申论", "申论题", "综合分析", "综合分析题" -> QuestionType.SHORT

            else -> null
        }
    }

    /** 切换题型时保留兼容结构并清理不适用字段，防止残留跨题型脏数据。 */
    fun normalizeAfterTypeChange(question: Question, targetType: QuestionType): Question {
        return when (targetType) {
            QuestionType.JUDGE -> question.copy(
                type = QuestionType.JUDGE,
                // 判断题的选项语义固定为“正确/错误”。切换题型时必须清掉原单选/多选题的旧选项，
                // 否则界面会继续显示 A-D，且答案键会与判断题的 A/B 约定冲突。
                options = listOf(Option("A", "正确"), Option("B", "错误")),
                answer = when (question.answer.firstOrNull()?.trim()?.uppercase()) {
                    "A", "正确", "对", "是", "TRUE", "T", "√" -> listOf("A")
                    "B", "错误", "错", "否", "FALSE", "F", "×", "X" -> listOf("B")
                    else -> emptyList()
                },
                blankAnswers = emptyList(),
                clozeItems = emptyList(),
                subQuestions = emptyList()
            )
            QuestionType.SINGLE,
            QuestionType.MULTIPLE,
            QuestionType.INDEFINITE,
            QuestionType.WORD_BANK,
            QuestionType.ORDERING -> question.copy(
                type = targetType,
                options = if (question.options.isEmpty()) listOf("A", "B", "C", "D").map { Option(it, "") } else question.options,
                blankAnswers = emptyList(),
                clozeItems = emptyList(),
                subQuestions = emptyList()
            )
            QuestionType.CLOZE -> question.copy(
                type = QuestionType.CLOZE,
                options = emptyList(),
                blankAnswers = emptyList(),
                subQuestions = emptyList()
            )
            QuestionType.READING -> question.copy(
                type = QuestionType.READING,
                options = emptyList(),
                blankAnswers = emptyList(),
                clozeItems = emptyList()
            )
            QuestionType.MATCHING -> question.copy(
                type = QuestionType.MATCHING,
                options = if (question.options.isEmpty()) listOf("A", "B", "C", "D").map { Option(it, "") } else question.options,
                blankAnswers = emptyList(),
                clozeItems = emptyList()
            )
            QuestionType.BLANK -> question.copy(
                type = QuestionType.BLANK,
                clozeItems = emptyList(),
                subQuestions = emptyList()
            )
            QuestionType.SHORT -> question.copy(
                type = QuestionType.SHORT,
                blankAnswers = emptyList(),
                clozeItems = emptyList(),
                subQuestions = emptyList()
            )
        }
    }
}
