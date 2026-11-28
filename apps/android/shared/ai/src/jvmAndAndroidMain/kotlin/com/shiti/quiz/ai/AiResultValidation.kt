package com.shiti.quiz.ai

import com.shiti.quiz.importer.assets.QuestionImageMarker
import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.MatchingSupport
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.importer.model.WordBankSupport
import com.shiti.quiz.importer.parser.AnswerTokenParser
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.UUID

/** 共享边界校验：拒绝缺失上下文与无效结构，不用模型自报置信度代替人工核验。 */
internal object AiResultValidation {
    const val MAX_TEXT = 12_000
    const val MAX_NOTE = 2000
    private val imageText = Regex("<img\\b|!\\[[^]]*]\\(", RegexOption.IGNORE_CASE)

    fun snapshot(question: Question): Question = question.copy(
        options = question.options.toList(), answer = question.answer.toList(),
        blankAnswers = question.blankAnswers.map { it.toList() },
        clozeItems = question.clozeItems.map { it.copy(options = it.options.toList()) },
        subQuestions = question.subQuestions.map {
            it.copy(options = it.options.toList(), answer = it.answer.toList(), blankAnswers = it.blankAnswers.map { g -> g.toList() })
        },
        images = question.images.toList(), knowledgePoints = question.knowledgePoints.toList(),
        tags = question.tags.toList(), warnings = question.warnings.toList(),
        inkStrokes = question.inkStrokes.map { it.copy(points = it.points.toList()) }
    )

    fun profile(profile: AiProfile) {
        check(profile.apiBaseUrl.length <= 2000 && profile.modelName.isNotBlank() && profile.modelName.length <= 200) { "AI 地址或模型名称无效。" }
        check(AiEndpointPolicy.isConfigured(profile.apiBaseUrl, profile.apiKey, profile.modelName)) { "请先配置有效的 AI 地址、模型名称与 API Key；本机或内网 HTTP 接口可留空密钥。" }
    }

    fun input(profile: AiProfile, questions: List<Question>, checkCapabilities: Boolean = true) {
        profile(profile)
        check(questions.size in 1..100) { "每批最多处理 100 道题，请缩小范围。" }
        check(questions.all { it.id.isNotBlank() } && questions.map { it.id }.distinct().size == questions.size) { "本批题目 ID 为空或重复，请逐题处理。" }
        questions.forEach { question ->
            if (checkCapabilities) supportedContext(question)
            check(question.question.isNotBlank() && question.question.length <= MAX_TEXT && question.analysis.length <= MAX_TEXT) { "题目内容为空或过长，请在编辑器检查。" }
            check(question.options.size <= 26 && question.options.all { it.text.length <= 8000 }) { "选项过多或过长，请缩小输入。" }
        }
        check(ShitiAiClient.questionsToJson(questions).toString().length <= 160_000) { "本批题目内容过长，请减少题量。" }
    }

    fun supportedContext(question: Question) {
        if (question.type == QuestionType.CLOZE) {
            check(question.clozeItems.size in 1..64 && question.clozeItems.all { item ->
                item.options.size in 2..26 && item.options.all { it.key.matches(Regex("[A-Z]")) && it.text.isNotBlank() } &&
                    item.options.map { it.key }.distinct().size == item.options.size
            }) { "完形填空缺少有效逐空选项，请在编辑器补齐完整上下文。" }
        }
        if (question.type == QuestionType.READING) {
            check(question.subQuestions.size in 1..64 && question.subQuestions.all { sub ->
                sub.type in ReadingSupport.allowedSubTypes && sub.question.isNotBlank() &&
                    (sub.type !in QuestionTypeSupport.optionSelectionTypes - QuestionType.JUDGE + QuestionType.ORDERING ||
                        sub.options.size >= 2 && sub.options.all { it.text.isNotBlank() })
            }) { "阅读理解缺少完整的小题题干或选项，请在编辑器补齐上下文。" }
        }
        val texts = listOf(question.question, question.analysis) + question.answer + question.blankAnswers.flatten() + question.options.map { it.text } +
            question.clozeItems.flatMap { listOf(it.analysis, it.answer) + it.options.map { option -> option.text } } +
            question.subQuestions.flatMap { listOf(it.question, it.analysis) + it.answer + it.blankAnswers.flatten() + it.options.map { option -> option.text } }
        check(question.images.isEmpty() && texts.none { QuestionImageMarker.contains(it) || imageText.containsMatchIn(it) }) {
            "当前 AI 请求只发送文字，尚不能读取题目图片；请先补齐图片中的文字和条件。"
        }
    }

    fun answers(answers: List<String>) {
        check(answers.size <= 64 && answers.all { it.length <= 4000 }) { "作答内容过长，请精简后重试。" }
    }

    fun resultIds(questions: List<Question>, ids: List<String>) {
        check(ids.size == ids.distinct().size) { "AI 返回了重复题目 ID，未采纳本批结果。" }
        check(ids.toSet() == questions.map { it.id }.toSet()) { "AI 返回了未知题目或遗漏题目，未采纳本批结果；请缩小题量后重试。" }
    }

    fun structure(question: Question, requireAnswer: Boolean) {
        check(question.question.isNotBlank() && question.question.length <= MAX_TEXT && question.analysis.length <= MAX_TEXT) { "题干或解析为空或过长。" }
        val keys = question.options.map { it.key }
        check(keys.size <= 26 && keys.distinct().size == keys.size && keys.all { it.matches(Regex("[A-Z]")) }) { "选项键必须是互不重复的 A–Z。" }
        check(question.options.all { it.text.isNotBlank() && it.text.length <= 8000 }) { "选项内容为空或过长。" }
        val positionalAnswers = question.type in setOf(QuestionType.CLOZE, QuestionType.READING, QuestionType.MATCHING, QuestionType.WORD_BANK)
        check(question.answer.size <= 64 && question.answer.all { (it.isNotBlank() || positionalAnswers && !requireAnswer) && it.length <= 4000 }) { "答案为空或过长。" }
        if (question.type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.ORDERING, QuestionType.JUDGE)) {
            check(question.answer.distinct().size == question.answer.size) { "本题型答案不能重复。" }
        }
        when (question.type) {
            QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.ORDERING -> {
                check(question.options.size >= 2) { "选择题或排序题必须至少有两个选项。" }
                check(question.answer.all { it in keys }) { "AI 答案不在真实选项中。" }
                if (question.type == QuestionType.SINGLE) check(question.answer.size <= 1) { "单选题不能包含多个答案。" }
                if (question.type == QuestionType.ORDERING && requireAnswer) check(question.answer.size >= 2) { "排序题需要至少两项排序答案。" }
                if (requireAnswer) check(question.answer.isNotEmpty()) { "变式题缺少答案。" }
            }
            QuestionType.WORD_BANK -> {
                check(question.options.size >= 2) { "选词填空必须至少有两个候选项。" }
                check(question.answer.all { it in keys || !requireAnswer && it.isBlank() }) { "选词填空答案不在候选项中。" }
                val blanks = WordBankSupport.countBlankMarkers(question.question)
                if ((requireAnswer || question.answer.isNotEmpty()) && blanks > 0) check(question.answer.size == blanks) { "选词答案数量与题空不一致。" }
                if (requireAnswer) check(question.answer.isNotEmpty()) { "变式选词填空缺少答案。" }
            }
            QuestionType.MATCHING -> {
                check(question.options.size >= 2) { "匹配题必须至少有两个候选项。" }
                check(question.subQuestions.size <= 64 && question.subQuestions.all { it.id.isNotBlank() } && question.subQuestions.map { it.id }.distinct().size == question.subQuestions.size) { "匹配子题数量过多或 ID 重复。" }
                check(question.subQuestions.all { it.question.isNotBlank() && it.question.length <= MAX_TEXT && it.analysis.length <= MAX_TEXT &&
                    it.answer.size <= 1 && it.answer.all { value -> value in keys || !requireAnswer && value.isBlank() } }) { "匹配子题题干或答案无效。" }
                if (question.subQuestions.isNotEmpty() && question.answer.isNotEmpty()) check(question.answer == question.subQuestions.map { it.answer.firstOrNull().orEmpty() }) { "匹配总答案与子题答案不一致。" }
                val expected = MatchingSupport.expectedKeys(question)
                check(expected.all { it.isBlank() || it in keys }) { "匹配题答案不在候选项中。" }
                if (requireAnswer) check(expected.isNotEmpty() && expected.all { it.isNotBlank() }) { "匹配题缺少答案。" }
            }
            QuestionType.READING -> {
                check(question.subQuestions.size in 1..64 && question.subQuestions.all { it.id.isNotBlank() } && question.subQuestions.map { it.id }.distinct().size == question.subQuestions.size) { "阅读理解子题缺失、过多或 ID 重复。" }
                if (question.answer.isNotEmpty()) check(question.answer == question.subQuestions.map { ReadingSupport.encodeSubAnswer(it.answer) }) { "阅读总答案与子题答案不一致。" }
                question.subQuestions.forEachIndexed { idx, sub ->
                    check(sub.type in ReadingSupport.allowedSubTypes) { "阅读理解子题类型无效。" }
                    structure(ReadingSupport.subQuestionToLeafQuestion(sub, idx), requireAnswer)
                }
            }
            QuestionType.JUDGE -> {
                check(question.answer.isEmpty() || (question.answer.size == 1 && AnswerTokenParser.parseJudgeAnswer(question.answer.single()).size == 1)) {
                    "判断题答案必须是可识别的正确/错误或 A/B 标记。"
                }
                if (requireAnswer) check(question.answer.size == 1) { "变式判断题缺少答案。" }
            }
            QuestionType.BLANK -> {
                val detected = MultiBlankSupport.countExplicitBlanks(question.question)
                check(question.blankAnswers.size <= 64 && question.blankAnswers.all { (!requireAnswer || it.isNotEmpty()) && it.size <= 8 && it.all { value -> value.isNotBlank() && value.length <= 4000 } }) { "填空题逐空答案不完整。" }
                if (question.blankAnswers.isNotEmpty() && detected > 0) check(detected == question.blankAnswers.size) { "逐空答案数量与题干空位不一致。" }
                if (requireAnswer && detected > 1) check(question.blankAnswers.size == detected) { "多空变式题必须包含逐空答案。" }
                if (requireAnswer) check(question.answer.isNotEmpty() || question.blankAnswers.isNotEmpty()) { "变式填空题缺少参考答案。" }
            }
            QuestionType.SHORT -> if (requireAnswer) check(question.answer.isNotEmpty()) { "变式简答题缺少参考作答。" }
            QuestionType.CLOZE -> {
                check(question.clozeItems.size in 1..64 && question.clozeItems.map { it.number }.distinct().size == question.clozeItems.size) { "完形填空空位缺失、过多或编号重复。" }
                question.clozeItems.forEach { item ->
                    check(item.number > 0 && item.analysis.length <= MAX_TEXT) { "完形填空编号或解析无效。" }
                    val itemKeys = item.options.map { it.key }
                    check(itemKeys.size in 2..26 && itemKeys.distinct().size == itemKeys.size && itemKeys.all { it.matches(Regex("[A-Z]")) }) { "完形填空每空必须包含有效且不重复的选项。" }
                    check(item.options.all { it.text.isNotBlank() && it.text.length <= 8000 }) { "完形填空选项为空或过长。" }
                    check(item.answer.isEmpty() || item.answer in itemKeys) { "完形填空答案不在本空选项中。" }
                    if (requireAnswer) check(item.answer.isNotBlank()) { "变式完形填空缺少逐空答案。" }
                }
                if (question.answer.isNotEmpty()) check(question.answer == question.clozeItems.map { it.answer }) { "完形填空总答案与逐空答案不一致。" }
            }
        }
    }

    fun json(content: String): JSONObject {
        check(content.length <= 250_000) { "AI 结果过长，请减少题量后重试。" }
        val clean = content.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return try {
            val tokenizer = JSONTokener(clean)
            val root = tokenizer.nextValue()
            check(root is JSONObject && tokenizer.nextClean() == '\u0000') { "AI 未返回完整的单个 JSON 对象。" }
            root
        } catch (error: org.json.JSONException) {
            throw IllegalStateException("AI 结构化结果无效，请重试或更换兼容模型。", error)
        }
    }

    fun text(item: JSONObject, key: String, max: Int, required: Boolean = false): String {
        val value = if (!item.has(key) || item.isNull(key)) "" else {
            check(item.opt(key) is String) { "AI 字段 $key 必须是文本。" }
            item.getString(key).trim()
        }
        check(value.length <= max && (!required || value.isNotBlank())) { "AI 字段 $key 为空或超过长度限制。" }
        return value
    }

    fun strings(item: JSONObject, key: String, maxItems: Int, maxText: Int): List<String> {
        if (!item.has(key) || item.isNull(key)) return emptyList()
        val array = item.optJSONArray(key) ?: error("AI 字段 $key 必须是数组。")
        check(array.length() <= maxItems) { "AI 字段 $key 条目过多。" }
        return (0 until array.length()).map { index ->
            val value = array.opt(index)
            check(value is String && value.isNotBlank() && value.length <= maxText) { "AI 字段 $key 含空值或无效内容。" }
            value.trim()
        }
    }

    fun options(item: JSONObject, key: String): List<Option> {
        if (!item.has(key) || item.isNull(key)) return emptyList()
        val array = item.optJSONArray(key) ?: error("AI 选项必须是数组。")
        check(array.length() <= 26) { "AI 选项数量过多。" }
        return (0 until array.length()).map { index ->
            val option = array.optJSONObject(index) ?: error("AI 选项结构无效。")
            Option(text(option, "key", 1, required = true), text(option, "text", 8000, required = true))
        }
    }

    fun blankGroups(item: JSONObject): List<List<String>> {
        if (!item.has("blankAnswers") || item.isNull("blankAnswers")) return emptyList()
        val groups = item.optJSONArray("blankAnswers") ?: error("AI 逐空答案必须是数组。")
        check(groups.length() <= 64) { "AI 逐空答案数量过多。" }
        return (0 until groups.length()).map { index ->
            val group = groups.optJSONArray(index) ?: error("AI 每空答案必须是数组。")
            strings(JSONObject().put("answers", group), "answers", 8, 4000)
        }
    }

    fun type(value: String): QuestionType = QuestionTypeSupport.parseExternalType(value)
        ?: error("AI 返回了不支持的题型。")

    /** Reading answers may be JSON-encoded multi-select/ordering sequences; reject unknown keys before normalization. */
    fun readingAnswer(raw: String, sub: SubQuestion): List<String> {
        val tokens = if (raw.trim().startsWith("[")) {
            val tokenizer = JSONTokener(raw)
            val array = runCatching { tokenizer.nextValue() }.getOrElse { error("阅读子题答案数组无效。") }
            check(array is JSONArray && tokenizer.nextClean() == '\u0000') { "阅读子题答案必须是完整的单个数组。" }
            strings(JSONObject().put("answers", array), "answers", 64, 4000)
        } else listOf(raw.trim())
        val answer = when (sub.type) {
            QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.ORDERING -> {
                AnswerTokenParser.parseSlotAnswers(tokens.joinToString(" "), sub.options.map { it.key }).also {
                    check(it.isNotEmpty() && it.distinct().size == it.size) { "阅读子题答案含未知、重复或无效选项。" }
                }
            }
            QuestionType.JUDGE -> {
                check(tokens.size == 1) { "判断子题必须只有一个答案。" }
                AnswerTokenParser.parseJudgeAnswer(tokens.single()).also { check(it.size == 1) { "判断子题答案无效。" } }
            }
            QuestionType.BLANK, QuestionType.SHORT -> tokens
            else -> error("阅读子题类型无效。")
        }
        val leaf = ReadingSupport.subQuestionToLeafQuestion(sub.copy(answer = answer), 0)
        structure(leaf, requireAnswer = true)
        return answer
    }

    fun clozeItems(item: JSONObject): List<ClozeItem> {
        if (!item.has("clozeItems") || item.isNull("clozeItems")) return emptyList()
        val array = item.optJSONArray("clozeItems") ?: error("AI 完形填空子项必须是数组。")
        check(array.length() in 1..64) { "AI 完形填空空位数量无效。" }
        return (0 until array.length()).map { index ->
            val value = array.optJSONObject(index) ?: error("AI 完形填空子项无效。")
            val number = value.opt("number") ?: (index + 1)
            check(number is Number && number.toDouble() == number.toInt().toDouble() && number.toInt() > 0) { "AI 完形填空编号必须是正整数。" }
            ClozeItem(number.toInt(), options(value, "options"), text(value, "answer", 1, true), text(value, "analysis", MAX_TEXT))
        }
    }

    fun subQuestions(item: JSONObject, parentType: QuestionType, parentOptions: List<Option>): List<SubQuestion> {
        if (!item.has("subQuestions") || item.isNull("subQuestions")) return emptyList()
        val array = item.optJSONArray("subQuestions") ?: error("AI 子题必须是数组。")
        check(array.length() in 1..64) { "AI 子题数量无效。" }
        return (0 until array.length()).map { index ->
            val value = array.optJSONObject(index) ?: error("AI 子题结构无效。")
            val subType = if (parentType == QuestionType.MATCHING) QuestionType.SINGLE
                else type(text(value, "type", 20, true)).also { check(it in ReadingSupport.allowedSubTypes) { "AI 阅读子题类型无效。" } }
            val groups = blankGroups(value)
            val answer = strings(value, "answer", 64, 4000)
            val subOptions = if (parentType == QuestionType.MATCHING) parentOptions else options(value, "options")
            val normalizedAnswer = if (subType == QuestionType.JUDGE) {
                check(answer.size == 1) { "判断子题必须只有一个答案。" }
                AnswerTokenParser.parseJudgeAnswer(answer.single()).also { check(it.size == 1) { "判断子题答案无效。" } }
            } else answer
            SubQuestion(
                id = UUID.randomUUID().toString(), number = text(value, "number", 40).ifBlank { (index + 1).toString() },
                type = subType, question = text(value, "question", MAX_TEXT, true),
                options = subOptions,
                answer = if (subType == QuestionType.BLANK && groups.isNotEmpty()) MultiBlankSupport.compatibilityAnswer(groups) else normalizedAnswer,
                blankAnswers = if (subType == QuestionType.BLANK) groups else emptyList(),
                analysis = text(value, "analysis", MAX_TEXT)
            )
        }
    }

    fun notice(profile: AiProfile, warning: String): String = listOf(
        warning.trim(), "模型：${profile.modelName.trim()}；AI 结果须人工核验，模型自报置信度不代表准确率。"
    ).filter { it.isNotBlank() }.joinToString("\n")

    fun payload(task: String, questions: List<Question>): JSONObject = JSONObject()
        .put("task", task).put("contractVersion", 1).put("questions", ShitiAiClient.questionsToJson(questions))
}
