package com.shiti.quiz.ai

import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.parser.AnswerTokenParser
import com.shiti.quiz.ai.AiResultValidation as V
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Android 和 Windows 共用的 AI 用例；所有输出先作为待人工检查的建议。 */
class DefaultAiFeatureService : AiFeatureService {
    override suspend fun testConnection(profile: AiProfile): String = AiRequestRunner.run {
        V.profile(profile)
        ShitiAiClient.testConnection(profile.apiBaseUrl, profile.apiKey, profile.modelName, profile.timeoutSeconds)
    }

    override suspend fun analyze(profile: AiProfile, question: Question, userAnswer: List<String>): AiSingleQuestionAnalysis = AiRequestRunner.run {
        V.input(profile, listOf(question)); V.answers(userAnswer)
        val result = ShitiAiClient.analyzeSingleQuestion(
            profile.apiBaseUrl, profile.apiKey, profile.modelName, question, userAnswer, profile.timeoutSeconds
        )
        check(result.questionId == question.id) { "AI 返回了其他题目的解析，请重新生成。" }
        check(result.analysis.isNotBlank() && result.analysis.length <= V.MAX_TEXT && result.suggestedAnswer.length <= V.MAX_TEXT && result.warning.length <= V.MAX_NOTE) {
            "AI 分析内容为空或过长，请精简上下文后重试。"
        }
        result.copy(warning = V.notice(profile, result.warning))
    }

    override suspend fun followUp(
        profile: AiProfile, question: Question, userAnswer: List<String>, initialAnalysis: AiSingleQuestionAnalysis,
        analysisDraft: String, conversation: List<AiSingleQuestionConversationMessage>, message: String
    ): AiSingleQuestionFollowUpResult = AiRequestRunner.run {
        V.input(profile, listOf(question)); V.answers(userAnswer)
        check(initialAnalysis.questionId == question.id) { "初始解析与当前题目不一致，请重新生成。" }
        check(analysisDraft.length <= V.MAX_TEXT && initialAnalysis.analysis.length <= V.MAX_TEXT) { "解析草稿过长，请精简后重试。" }
        check(message.isNotBlank() && message.length <= 4000) { "请输入 1–4000 字的追问。" }
        check(conversation.size <= 40 && conversation.all { it.content.length <= V.MAX_TEXT } && conversation.sumOf { it.content.length } <= 80_000) {
            "追问历史过长，请保留有用解析后重新开始会话。"
        }
        val result = ShitiAiClient.followUpSingleQuestion(
            profile.apiBaseUrl, profile.apiKey, profile.modelName, question, userAnswer,
            initialAnalysis, analysisDraft, conversation, message, profile.timeoutSeconds
        )
        check(result.reply.isNotBlank() && result.reply.length <= V.MAX_TEXT && result.revisedAnalysis.length <= V.MAX_TEXT && result.warning.length <= V.MAX_NOTE) {
            "AI 追问结果为空或过长，请精简问题后重试。"
        }
        result.copy(warning = V.notice(profile, result.warning))
    }

    override suspend fun suggest(profile: AiProfile, questions: List<Question>, task: AiEnhancementTask): List<AiQuestionSuggestion> {
        // 在切换工作线程和发送请求前复制集合，避免等待期间的原地编辑改变采纳快照。
        val originals = questions.map(V::snapshot)
        return AiRequestRunner.run {
            if (originals.isEmpty()) return@run emptyList()
            V.input(profile, originals, checkCapabilities = false)
            val unsupported = originals.mapNotNull { question ->
                runCatching { V.supportedContext(question) }.exceptionOrNull()?.let { question.id to it.message.orEmpty() }
            }.toMap()
            val supported = originals.filter { it.id !in unsupported }
            val generated = if (supported.isEmpty()) emptyList() else when (task) {
                AiEnhancementTask.ANALYSIS -> analysis(profile, supported)
                AiEnhancementTask.METADATA -> metadata(profile, supported)
                AiEnhancementTask.REVIEW -> review(profile, supported)
            }
            val byId = generated.associateBy { it.original.id }
            originals.map { original ->
                unsupported[original.id]?.let { limitation ->
                    AiQuestionSuggestion(original, original, V.notice(profile, limitation), true, false)
                } ?: byId.getValue(original.id)
            }
        }
    }

    override suspend fun coach(profile: AiProfile, question: Question, userAnswer: List<String>): AiCoachingResult = AiRequestRunner.run {
        V.input(profile, listOf(question)); V.answers(userAnswer)
        val isAnswered = userAnswer.any { it.isNotBlank() }
        val payload = V.payload("learning_coach", listOf(question))
            .put("userAnswer", JSONArray(userAnswer)).put("hasSubmittedAnswer", isAnswered)
            .put("outputFormat", JSONObject().put("questionId", question.id)
                .put("hints", JSONArray(listOf("第一层：相关知识", "第二层：思考路径", "第三层：关键步骤")))
                .put("errorCause", if (isAnswered) "基于当前作答的可能错因" else "")
                .put("reviewAdvice", if (isAnswered) "具体复习建议" else "")
                .put("warning", "不确定或缺上下文时的说明").put("needsReview", true))
        val root = V.json(ShitiAiClient.requestFeature(profile, AiFeaturePrompts.COACH, payload))
        check(root.optString("questionId") == question.id) { "AI 辅导返回了其他题目的结果，请重新生成。" }
        val hints = V.strings(root, "hints", 3, 1600)
        check(hints.size == 3) { "AI 必须返回完整的三级提示，请重新生成。" }
        val cause = V.text(root, "errorCause", 4000)
        val advice = V.text(root, "reviewAdvice", 4000)
        AiCoachingResult(
            hints = hints,
            errorCause = if (isAnswered && cause.isNotBlank()) {
                if (cause.startsWith("可能")) cause else "可能的错因：$cause"
            } else "",
            reviewAdvice = if (isAnswered) advice else "",
            warning = V.notice(profile, V.text(root, "warning", V.MAX_NOTE)), needsReview = true
        )
    }

    override suspend fun variants(profile: AiProfile, question: Question, count: Int): List<Question> = AiRequestRunner.run {
        check(count in 1..3) { "每次只能生成 1–3 道变式题。" }
        V.input(profile, listOf(question))
        val payload = V.payload("generate_variants", listOf(question)).put("count", count)
            .put("outputFormat", JSONObject().put("questions", JSONArray().put(JSONObject()
                .put("type", "single / multiple / indefinite / judge / ordering / blank / short").put("question", "新的完整题干")
                .put("options", JSONArray().put(JSONObject().put("key", "A").put("text", "选项")))
                .put("answer", JSONArray().put("A")).put("blankAnswers", JSONArray())
                .put("analysis", "独立可读的参考解析").put("knowledgePoints", JSONArray())
                .put("tags", JSONArray()).put("difficulty", "基础 / 中等 / 较难"))))
        val root = V.json(ShitiAiClient.requestFeature(profile, AiFeaturePrompts.VARIANTS, payload))
        val items = root.optJSONArray("questions") ?: error("AI 未返回变式题数组。")
        check(items.length() == count) { "AI 返回的变式题数量不正确，未保存不完整结果。" }
        (0 until items.length()).map { index ->
            val item = items.optJSONObject(index) ?: error("第 ${index + 1} 道变式题结构无效。")
            val type = V.type(V.text(item, "type", 20, required = true))
            check(type !in setOf(QuestionType.CLOZE, QuestionType.READING, QuestionType.MATCHING)) {
                "AI 变式暂不支持完形填空或阅读/匹配复合题，不能将子题降格为普通填空。"
            }
            val blankAnswers = V.blankGroups(item)
            val rawAnswer = V.strings(item, "answer", 64, 4000)
            val variant = Question(
                id = UUID.randomUUID().toString(), number = (index + 1).toString(), type = type,
                question = V.text(item, "question", V.MAX_TEXT, required = true), options = V.options(item, "options"),
                answer = when {
                    type == QuestionType.BLANK && blankAnswers.isNotEmpty() -> MultiBlankSupport.compatibilityAnswer(blankAnswers)
                    type == QuestionType.JUDGE -> normalizeSuggestedAnswer(rawAnswer, type)
                    else -> rawAnswer
                },
                blankAnswers = if (type == QuestionType.BLANK) blankAnswers else emptyList(),
                analysis = V.text(item, "analysis", V.MAX_TEXT, required = true),
                category = question.category, subject = question.subject, grade = question.grade,
                difficulty = V.text(item, "difficulty", 120),
                knowledgePoints = V.strings(item, "knowledgePoints", 16, 160).distinct(),
                tags = V.strings(item, "tags", 16, 80).distinct(),
                source = "AI 变式题（来源题 ${question.number.ifBlank { question.id.take(12) }}）",
                version = 1, reviewStatus = "draft", aiConfidence = null,
                warnings = listOf(V.notice(profile, "AI 生成的练习草稿，题干、答案和解析尚未经人工核验。"))
            )
            V.structure(variant, requireAnswer = true); V.supportedContext(variant)
            check(variant.question.trim() != question.question.trim()) { "AI 直接复制了原题，请重新生成变式。" }
            variant
        }.also { variants ->
            check(variants.map { it.question.trim() }.distinct().size == variants.size) { "AI 返回了重复变式题，请重新生成。" }
        }
    }

    private fun analysis(profile: AiProfile, questions: List<Question>): List<AiQuestionSuggestion> {
        val results = ShitiAiClient.generateAnalysis(profile.apiBaseUrl, profile.apiKey, profile.modelName, questions, profile.timeoutSeconds)
        V.resultIds(questions, results.map { it.questionId })
        val byId = results.associateBy { it.questionId }
        return questions.map { original ->
            val result = byId.getValue(original.id)
            check(result.analysis.isNotBlank() && result.analysis.length <= V.MAX_TEXT) { "AI 返回的解析为空或过长，未生成可采纳建议。" }
            val proposed = original.copy(analysis = result.analysis.trim())
            AiQuestionSuggestion(original, proposed, V.notice(profile, "仅更新解析；采纳前请核对答案与推理过程。"), true, proposed != original)
        }
    }

    private fun metadata(profile: AiProfile, questions: List<Question>): List<AiQuestionSuggestion> {
        val payload = V.payload("suggest_metadata", questions).put("outputFormat", JSONObject().put("items", JSONArray().put(JSONObject()
            .put("questionId", "原题目 ID").put("difficulty", "基础 / 中等 / 较难")
            .put("knowledgePoints", JSONArray().put("知识点")).put("tags", JSONArray().put("标签"))
            .put("note", "建议依据与不确定之处").put("needsReview", true))))
        val root = V.json(ShitiAiClient.requestFeature(profile, AiFeaturePrompts.METADATA, payload))
        val items = root.optJSONArray("items") ?: error("AI 未返回元数据建议数组。")
        val records = (0 until items.length()).map { items.optJSONObject(it) ?: error("AI 元数据建议包含无效条目。") }
        V.resultIds(questions, records.map { V.text(it, "questionId", 200, required = true) })
        val byId = records.associateBy { it.getString("questionId") }
        return questions.map { original ->
            val item = byId.getValue(original.id)
            val proposed = original.copy(
                difficulty = if (item.has("difficulty")) V.text(item, "difficulty", 120) else original.difficulty,
                knowledgePoints = if (item.has("knowledgePoints")) V.strings(item, "knowledgePoints", 16, 160).distinct() else original.knowledgePoints,
                tags = if (item.has("tags")) V.strings(item, "tags", 16, 80).distinct() else original.tags
            )
            AiQuestionSuggestion(original, proposed, V.notice(profile, V.text(item, "note", V.MAX_NOTE).ifBlank { "仅建议知识点、难度与标签，采纳前请核对。" }), true, proposed != original)
        }
    }

    private fun review(profile: AiProfile, questions: List<Question>): List<AiQuestionSuggestion> {
        val results = ShitiAiClient.reviewQuestions(profile.apiBaseUrl, profile.apiKey, profile.modelName, questions, profile.timeoutSeconds)
        V.resultIds(questions, results.map { it.questionId })
        val byId = results.associateBy { it.questionId }
        return questions.map { original ->
            val result = byId.getValue(original.id)
            val riskAllowed = result.riskLevel in setOf("auto_safe", "needs_confirm")
            val reason = listOf(result.reason, result.suggestion).filter { it.isNotBlank() }.joinToString("；")
            check(reason.length <= V.MAX_TEXT) { "AI 核对说明过长，请减少本批题量。" }
            val candidate = runCatching {
                val type = result.suggestedType?.let(V::type) ?: original.type
                check(type !in setOf(QuestionType.CLOZE, QuestionType.READING, QuestionType.MATCHING)) {
                    "暂不支持将核对建议直接应用为完形填空、阅读理解或匹配复合题。"
                }
                check(!(original.type == QuestionType.BLANK && original.blankAnswers.isNotEmpty() && result.suggestedAnswer.isNotEmpty())) {
                    "多空填空答案变更缺少逐空对应关系，请在编辑器人工核对。"
                }
                original.copy(
                    type = type, question = result.suggestedQuestion ?: original.question,
                    options = result.suggestedOptions.takeIf { it.isNotEmpty() } ?: original.options,
                    answer = result.suggestedAnswer.takeIf { it.isNotEmpty() }?.let { answers ->
                        normalizeSuggestedAnswer(answers, type)
                    } ?: original.answer,
                    blankAnswers = if (type == QuestionType.BLANK && original.type == QuestionType.BLANK) original.blankAnswers else emptyList(),
                    analysis = result.suggestedAnalysis ?: original.analysis
                ).also { V.structure(it, requireAnswer = false); V.supportedContext(it) }
            }
            val canApply = result.canApply && riskAllowed && candidate.isSuccess && candidate.getOrNull() != original
            val issues = listOf(reason, candidate.exceptionOrNull()?.message.orEmpty(),
                if (!riskAllowed) "风险为 ${result.riskLevel}，仅供查看，不可直接采纳。" else "")
                .filter { it.isNotBlank() }.joinToString("；").ifBlank { "未发现需要直接采纳的修改。" }
            AiQuestionSuggestion(original, if (canApply) candidate.getOrThrow() else original, V.notice(profile, issues), true, canApply)
        }
    }

    private fun normalizeSuggestedAnswer(answers: List<String>, type: QuestionType): List<String> = when (type) {
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.INDEFINITE,
        QuestionType.ORDERING,
        QuestionType.WORD_BANK,
        QuestionType.MATCHING -> answers.map { it.uppercase() }
        QuestionType.JUDGE -> {
            check(answers.size == 1) { "判断题必须只有一个有效答案。" }
            AnswerTokenParser.parseJudgeAnswer(answers.single()).also {
                check(it.size == 1) { "判断题答案必须为可识别的正确/错误或 A/B 标记。" }
            }
        }
        else -> answers
    }
}
