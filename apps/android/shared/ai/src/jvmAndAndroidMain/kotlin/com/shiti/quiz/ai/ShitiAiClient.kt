package com.shiti.quiz.ai

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.model.ReadingSupport
import com.shiti.quiz.importer.model.SubQuestion
import com.shiti.quiz.core.study.AnswerTokenParser
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

private const val DEFAULT_AI_TIMEOUT_SECONDS = 60

data class AiReviewSuggestion(
    val questionId: String,
    val status: String,
    val issueTypes: List<String>,
    val reason: String,
    val suggestion: String,
    val suggestedType: String?,
    val suggestedAnswer: List<String>,
    val suggestedQuestion: String?,
    val suggestedOptions: List<Option>,
    val suggestedAnalysis: String?,
    val riskLevel: String,
    val canApply: Boolean,
    val needHumanReview: Boolean,
    val confidence: Double
)

data class AiAnalysisSuggestion(
    val questionId: String,
    val analysis: String,
    val needHumanReview: Boolean,
    val confidence: Double
)

data class AiAnswerSuggestion(
    val questionId: String,
    val answer: List<String>,
    val blankAnswers: List<List<String>>,
    val confidence: Double,
    val needHumanReview: Boolean,
    val warning: String
) {
    val hasAnswer: Boolean
        get() = answer.isNotEmpty() || blankAnswers.any { it.isNotEmpty() }
}

data class AiSingleQuestionAnalysis(
    val questionId: String,
    val suggestedAnswer: String,
    val matchesLocalAnswer: Boolean?,
    val analysis: String,
    val confidence: String,
    val needsReview: Boolean,
    val warning: String
)

data class AiSingleQuestionConversationMessage(
    val role: String,
    val content: String
)

data class AiSingleQuestionFollowUpResult(
    val reply: String,
    val revisedAnalysis: String,
    val confidence: String,
    val needsReview: Boolean,
    val warning: String
)

data class AiRefactorResult(
    val mode: String,
    val cleanedText: String?,
    val cleanedAnswerText: String?,
    val questions: List<Question>,
    val notes: List<String>,
    val structuredUsable: Boolean = false,
    val structuredValidationIssues: List<String> = emptyList(),
    val usedCleanTextFallback: Boolean = false
)

object ShitiAiClient {
    internal fun requestFeature(profile: AiProfile, systemPrompt: String, payload: JSONObject): String {
        validateConfig(profile.apiBaseUrl, profile.apiKey, profile.modelName)
        return requestChatCompletion(
            profile.apiBaseUrl, profile.apiKey, profile.modelName,
            systemPrompt, payload.toString(), profile.timeoutSeconds
        )
    }

    fun testConnection(
        apiBaseUrl: String,
        apiKey: String,
        modelName: String,
        timeoutSeconds: Int = DEFAULT_AI_TIMEOUT_SECONDS
    ): String {
        validateConfig(apiBaseUrl, apiKey, modelName)
        val content = requestChatCompletion(
            apiBaseUrl = apiBaseUrl,
            apiKey = apiKey,
            modelName = modelName,
            systemPrompt = "你是拾题的接口连通性测试助手，只返回简短确认。",
            userPayload = "请只回复 JSON：{\"ok\":true,\"message\":\"connected\"}",
            timeoutSeconds = timeoutSeconds.coerceIn(15, 180),
            maxTokens = 64
        )
        return if (content.isBlank()) "连接成功。" else "连接成功：${content.take(40)}"
    }

    fun reviewQuestions(
        apiBaseUrl: String,
        apiKey: String,
        modelName: String,
        questions: List<Question>,
        timeoutSeconds: Int = DEFAULT_AI_TIMEOUT_SECONDS
    ): List<AiReviewSuggestion> {
        validateConfig(apiBaseUrl, apiKey, modelName)
        if (questions.isEmpty()) return emptyList()
        val content = requestChatCompletion(
            apiBaseUrl = apiBaseUrl,
            apiKey = apiKey,
            modelName = modelName,
            systemPrompt = AiPrompts.AI_REVIEW_SYSTEM_PROMPT,
            userPayload = JSONObject()
                .put("task", "review_questions")
                .put("outputFormat", reviewOutputContract())
                .put("questions", questionsToJson(questions))
                .toString(),
            timeoutSeconds = timeoutSeconds.coerceIn(15, 180)
        )
        return parseReviewSuggestions(content)
    }

    fun generateAnalysis(
        apiBaseUrl: String,
        apiKey: String,
        modelName: String,
        questions: List<Question>,
        timeoutSeconds: Int = DEFAULT_AI_TIMEOUT_SECONDS
    ): List<AiAnalysisSuggestion> {
        validateConfig(apiBaseUrl, apiKey, modelName)
        if (questions.isEmpty()) return emptyList()
        val content = requestChatCompletion(
            apiBaseUrl = apiBaseUrl,
            apiKey = apiKey,
            modelName = modelName,
            systemPrompt = AiPrompts.AI_ANALYSIS_SYSTEM_PROMPT,
            userPayload = JSONObject()
                .put("task", "generate_analysis")
                .put("outputFormat", analysisOutputContract())
                .put("questions", questionsToJson(questions))
                .toString(),
            timeoutSeconds = timeoutSeconds.coerceIn(15, 180)
        )
        return parseAnalysisSuggestions(content)
    }

    fun generateAnswers(
        apiBaseUrl: String,
        apiKey: String,
        modelName: String,
        questions: List<Question>,
        timeoutSeconds: Int = DEFAULT_AI_TIMEOUT_SECONDS
    ): List<AiAnswerSuggestion> {
        validateConfig(apiBaseUrl, apiKey, modelName)
        if (questions.isEmpty()) return emptyList()
        val content = requestChatCompletion(
            apiBaseUrl = apiBaseUrl,
            apiKey = apiKey,
            modelName = modelName,
            systemPrompt = AiPrompts.AI_ANSWER_SYSTEM_PROMPT,
            userPayload = JSONObject()
                .put("task", "generate_answers")
                .put("outputFormat", answerOutputContract())
                .put("questions", questionsToJson(questions))
                .toString(),
            timeoutSeconds = timeoutSeconds.coerceIn(15, 180)
        )
        return parseAnswerSuggestions(content, questions)
    }

    fun recognizeQuestions(
        apiBaseUrl: String,
        apiKey: String,
        modelName: String,
        rawText: String,
        answerText: String = "",
        timeoutSeconds: Int = DEFAULT_AI_TIMEOUT_SECONDS
    ): AiRefactorResult {
        validateConfig(apiBaseUrl, apiKey, modelName)
        checkAiInput(rawText.trim().isNotBlank()) { "AI 识别需要原始内容。" }
        val content = requestChatCompletion(
            apiBaseUrl = apiBaseUrl,
            apiKey = apiKey,
            modelName = modelName,
            systemPrompt = AiPrompts.AI_RECOGNIZE_SYSTEM_PROMPT,
            userPayload = JSONObject()
                .put("task", "recognize_questions")
                .put("outputFormat", refactorOutputContract("direct_questions"))
                .put("sourceText", rawText)
                .put("answerText", answerText)
                .toString(),
            timeoutSeconds = timeoutSeconds.coerceIn(15, 180)
        )
        val result = parseRefactorResult(content)
        val recognized = result.questions
        if (recognized.isEmpty()) {
            throw IllegalStateException(
                "AI 未识别出可用题目：" + (
                    result.structuredValidationIssues.take(3).joinToString("；").ifBlank { "返回内容不符合结构化题目格式" }
                    )
            )
        }
        if (!result.structuredUsable || result.structuredValidationIssues.isNotEmpty()) {
            val reason = result.structuredValidationIssues.take(3).joinToString("；")
                .ifBlank { "部分题目未能完整识别" }
            throw IllegalStateException("AI 识别结果含无效或不完整题目，未采纳本批结果：$reason")
        }
        return result.copy(
            mode = "recognition",
            cleanedText = null,
            cleanedAnswerText = null,
            notes = (result.notes + result.structuredValidationIssues.map { "结构化校验：$it" }).distinct(),
            structuredUsable = true,
            usedCleanTextFallback = false
        )
    }

    fun analyzeSingleQuestion(
        apiBaseUrl: String,
        apiKey: String,
        modelName: String,
        question: Question,
        userAnswer: List<String> = emptyList(),
        timeoutSeconds: Int = DEFAULT_AI_TIMEOUT_SECONDS
    ): AiSingleQuestionAnalysis {
        validateConfig(apiBaseUrl, apiKey, modelName)
        val content = requestChatCompletion(
            apiBaseUrl = apiBaseUrl,
            apiKey = apiKey,
            modelName = modelName,
            systemPrompt = AiPrompts.AI_SINGLE_QUESTION_ANALYSIS_SYSTEM_PROMPT,
            userPayload = JSONObject()
                .put("task", "single_question_analysis")
                .put("outputFormat", singleQuestionAnalysisOutputContract())
                .put("question", questionsToJson(listOf(question)).optJSONObject(0))
                .put("userAnswer", JSONArray().also { array -> userAnswer.forEach { array.put(it) } })
                .put("note", "AI 结果只用于练习复盘参考，不会自动修改题库答案或解析。")
                .toString(),
            timeoutSeconds = timeoutSeconds.coerceIn(15, 180)
        )
        return parseSingleQuestionAnalysis(content, question.id)
    }

    fun followUpSingleQuestion(
        apiBaseUrl: String,
        apiKey: String,
        modelName: String,
        question: Question,
        userAnswer: List<String> = emptyList(),
        initialAnalysis: AiSingleQuestionAnalysis,
        currentAnalysisDraft: String,
        conversation: List<AiSingleQuestionConversationMessage>,
        followUp: String,
        timeoutSeconds: Int = DEFAULT_AI_TIMEOUT_SECONDS
    ): AiSingleQuestionFollowUpResult {
        validateConfig(apiBaseUrl, apiKey, modelName)
        val normalizedFollowUp = followUp.trim()
        checkAiInput(normalizedFollowUp.isNotBlank()) { "追问内容不能为空。" }
        val history = JSONArray().also { array ->
            conversation.forEach { message ->
                val normalizedRole = when (message.role.trim().lowercase()) {
                    "assistant" -> "assistant"
                    else -> "user"
                }
                val content = message.content.trim()
                if (content.isNotBlank()) {
                    array.put(
                        JSONObject()
                            .put("role", normalizedRole)
                            .put("content", content)
                    )
                }
            }
        }
        val initialAnalysisJson = JSONObject()
            .put("questionId", initialAnalysis.questionId)
            .put("suggestedAnswer", initialAnalysis.suggestedAnswer)
            .put("matchesLocalAnswer", initialAnalysis.matchesLocalAnswer)
            .put("analysis", initialAnalysis.analysis)
            .put("confidence", initialAnalysis.confidence)
            .put("needsReview", initialAnalysis.needsReview)
            .put("warning", initialAnalysis.warning)
        val content = requestChatCompletion(
            apiBaseUrl = apiBaseUrl,
            apiKey = apiKey,
            modelName = modelName,
            systemPrompt = AiPrompts.AI_SINGLE_QUESTION_FOLLOW_UP_SYSTEM_PROMPT,
            userPayload = JSONObject()
                .put("task", "follow_up_single_question")
                .put("outputFormat", singleQuestionFollowUpOutputContract())
                .put("question", questionsToJson(listOf(question)).optJSONObject(0))
                .put("userAnswer", JSONArray().also { array -> userAnswer.forEach { array.put(it) } })
                .put("initialAnalysis", initialAnalysisJson)
                .put("currentAnalysisDraft", currentAnalysisDraft.trim())
                .put("conversation", history)
                .put("followUp", normalizedFollowUp)
                .put("note", "reply 用于继续对话；revisedAnalysis 必须是可独立保存到题库的完整解析。")
                .toString(),
            timeoutSeconds = timeoutSeconds.coerceIn(15, 180)
        )
        return parseSingleQuestionFollowUp(content, currentAnalysisDraft)
    }

    fun refactorQuestions(
        apiBaseUrl: String,
        apiKey: String,
        modelName: String,
        rawText: String,
        answerText: String,
        currentQuestions: List<Question>,
        warnings: List<String>,
        timeoutSeconds: Int = DEFAULT_AI_TIMEOUT_SECONDS
    ): AiRefactorResult {
        validateConfig(apiBaseUrl, apiKey, modelName)
        checkAiInput(rawText.trim().isNotBlank()) { "AI 重构需要原始文本。" }

        fun request(mode: String, fallbackReason: String = ""): String {
            return requestChatCompletion(
                apiBaseUrl = apiBaseUrl,
                apiKey = apiKey,
                modelName = modelName,
                systemPrompt = AiPrompts.AI_REFACTOR_SYSTEM_PROMPT,
                userPayload = JSONObject()
                    .put("task", "refactor_questions")
                    .put("requestedMode", mode)
                    .put("fallbackReason", fallbackReason)
                    .put("outputFormat", refactorOutputContract(mode))
                    .put("sourceText", rawText)
                    .put("answerText", answerText)
                    .put("currentQuestionCount", currentQuestions.size)
                    .put("currentQuestions", questionsToJson(currentQuestions))
                    .put("warnings", JSONArray().also { array -> warnings.forEach { array.put(it) } })
                    .toString(),
                timeoutSeconds = timeoutSeconds.coerceIn(15, 180)
            )
        }

        var primaryParseError: String? = null
        val primary = runCatching {
            parseRefactorResult(request("direct_questions"))
        }.getOrElse { error ->
            primaryParseError = error.message ?: "结构化 JSON 无法解析"
            null
        }

        if (primary != null && primary.structuredUsable) {
            return primary.copy(
                mode = "direct_questions",
                usedCleanTextFallback = false
            )
        }

        if (primary != null && !primary.cleanedText.isNullOrBlank()) {
            val reason = buildList {
                addAll(primary.structuredValidationIssues)
                if (primary.questions.isEmpty()) add("AI 未返回可用结构化题目")
            }.distinct()
            return primary.copy(
                mode = "clean_text",
                questions = emptyList(),
                notes = (primary.notes + reason.map { "结构化校验：$it" }).distinct(),
                usedCleanTextFallback = true
            )
        }

        val fallbackReason = buildList {
            primaryParseError?.takeIf { it.isNotBlank() }?.let { add(it) }
            primary?.structuredValidationIssues?.let(::addAll)
            if (primary != null && primary.questions.isEmpty()) add("AI 未返回可用结构化题目")
        }.distinct().joinToString("；").ifBlank { "结构化结果不可用" }

        val fallback = runCatching {
            parseRefactorResult(request("clean_text", fallbackReason))
        }.getOrElse { error ->
            throw IllegalStateException(
                "AI 结构化结果不可用，文本兜底也失败：${error.message ?: fallbackReason}",
                error
            )
        }
        if (fallback.cleanedText.isNullOrBlank()) {
            throw IllegalStateException("AI 结构化结果不可用，文本兜底未返回 cleanedText：$fallbackReason")
        }
        return fallback.copy(
            mode = "clean_text",
            questions = emptyList(),
            notes = (
                fallback.notes +
                    listOf("已自动从结构化 JSON 切换到 clean_text 兜底。") +
                    listOf("结构化失败原因：$fallbackReason")
                ).distinct(),
            structuredUsable = false,
            usedCleanTextFallback = true
        )
    }

    private fun requestChatCompletion(
        apiBaseUrl: String,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        userPayload: String,
        timeoutSeconds: Int,
        maxTokens: Int? = null
    ): String {
        val endpoint = AiEndpointPolicy.endpoint(apiBaseUrl)
        val timeoutMillis = timeoutSeconds.coerceIn(15, 180) * 1000
        val client = AiEndpointPolicy.client(endpoint, timeoutMillis.toLong())

        return try {
            val body = JSONObject()
                .put("model", modelName.trim())
                .put("temperature", 0.1)
                .put(
                    "messages",
                    JSONArray()
                        .put(JSONObject().put("role", "system").put("content", systemPrompt.trim()))
                        .put(JSONObject().put("role", "user").put("content", userPayload))
                )
            if (maxTokens != null) body.put("max_tokens", maxTokens)

            val request = AiEndpointPolicy.request(endpoint, apiKey)
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            val call = client.newCall(request)
            val cancellation = AiRequestRunner.cancellation()
            cancellation?.register(call)
            val (code, responseText) = try {
                call.execute().use { response ->
                    val text = response.body?.source()?.let { source ->
                        check(!source.request(2_000_001L)) { "AI 接口响应超过 2 MB，请减少本批题量后重试。" }
                        source.readUtf8()
                    }.orEmpty()
                    response.code to text
                }
            } finally {
                cancellation?.unregister(call)
            }
            cancellation?.checkActive()

            if (code !in 200..299) {
                throw IllegalStateException(formatHttpError(code, responseText))
            }

            val response = JSONObject(responseText)
            val choices = response.optJSONArray("choices") ?: JSONArray()
            val first = choices.optJSONObject(0)
                ?: throw IllegalStateException("AI 接口没有返回 choices，请检查模型名称或接口兼容性。")
            when (first.optString("finish_reason")) {
                "length", "max_tokens" -> throw IllegalStateException("AI 输出已被截断，请减少本批题量或选择输出上限更高的模型。")
                "content_filter" -> throw IllegalStateException("AI 服务过滤了本次输出，未采纳不完整结果。")
            }
            val message = first.optJSONObject("message")
            val content = message?.optString("content").orEmpty()
            if (content.isBlank()) {
                throw IllegalStateException("AI 接口返回内容为空，请检查模型是否支持 chat/completions。")
            }
            content
        } catch (error: IllegalStateException) {
            throw error
        } catch (error: SocketTimeoutException) {
            throw IllegalStateException("AI 请求超时，请检查网络或适当调大超时秒数。", error)
        } catch (error: UnknownHostException) {
            throw IllegalStateException("无法连接 AI 接口域名：${error.message.orEmpty()}。请检查地址或网络；HTTP 仅支持回环或内网。", error)
        } catch (error: IOException) {
            throw IllegalStateException("AI 网络请求失败：${error.message ?: "请检查接口地址和网络"}", error)
        } catch (error: JSONException) {
            throw IllegalStateException("AI 接口返回格式无法解析，请确认接口是否兼容 OpenAI chat/completions。", error)
        }
    }

    private fun validateConfig(apiBaseUrl: String, apiKey: String, modelName: String) {
        checkAiInput(apiBaseUrl.trim().isNotBlank()) { "请先填写 API 地址。" }
        checkAiInput(!AiEndpointPolicy.requiresApiKey(apiBaseUrl) || apiKey.trim().isNotBlank()) { "请先填写 API Key；HTTP 内网模型可留空。" }
        checkAiInput(modelName.trim().isNotBlank()) { "请先填写模型名称。" }
    }

    private inline fun checkAiInput(condition: Boolean, message: () -> String) {
        if (!condition) throw IllegalStateException(message())
    }

    private fun formatHttpError(code: Int, responseText: String): String {
        val apiMessage = extractApiErrorMessage(responseText)
        val hint = when (code) {
            in 300..399 -> "接口重定向已阻止，请直接填写最终的 HTTPS 或内网接口地址"
            400 -> "请求格式或模型参数不被接口接受"
            401, 403 -> "API Key 无效、余额不足或无权限"
            404 -> "API 地址或模型路径不正确"
            429 -> "请求过于频繁或额度受限"
            in 500..599 -> "服务商接口暂时异常"
            else -> "接口返回异常"
        }
        return "AI 接口请求失败：HTTP $code，$hint${if (apiMessage.isNotBlank()) "：$apiMessage" else ""}"
    }

    private fun extractApiErrorMessage(responseText: String): String {
        if (responseText.isBlank()) return ""
        val parsed = runCatching { JSONObject(responseText) }.getOrNull() ?: return responseText.take(160)
        val error = parsed.optJSONObject("error")
        val message = error?.optString("message").orEmpty().ifBlank { parsed.optString("message") }
        return message.take(160)
    }

    internal fun questionsToJson(questions: List<Question>): JSONArray {
        val array = JSONArray()
        questions.forEachIndexed { index, question ->
            val options = JSONArray()
            question.options.forEach { option ->
                options.put(
                    JSONObject()
                        .put("key", option.key)
                        .put("text", option.text)
                )
            }

            val answers = JSONArray()
            question.answer.forEach { answers.put(it) }
            val blankAnswers = JSONArray()
            question.blankAnswers.forEach { group -> blankAnswers.put(JSONArray(group)) }

            val clozeItems = JSONArray().apply {
                question.clozeItems.forEach { item ->
                    put(JSONObject()
                        .put("number", item.number)
                        .put("options", JSONArray().apply {
                            item.options.forEach { opt -> put(JSONObject().put("key", opt.key).put("text", opt.text)) }
                        })
                        .put("answer", item.answer)
                        .put("analysis", item.analysis))
                }
            }
            val subQuestions = JSONArray().apply {
                question.subQuestions.forEach { sub ->
                    put(JSONObject()
                        .put("id", sub.id)
                        .put("number", sub.number)
                        .put("type", sub.type.name.lowercase())
                        .put("question", sub.question)
                        .put("options", JSONArray().apply {
                            sub.options.forEach { opt -> put(JSONObject().put("key", opt.key).put("text", opt.text)) }
                        })
                        .put("answer", JSONArray(sub.answer))
                        .put("blankAnswers", JSONArray().apply { sub.blankAnswers.forEach { g -> put(JSONArray(g)) } })
                        .put("analysis", sub.analysis))
                }
            }

            array.put(
                JSONObject()
                    .put("index", index)
                    .put("questionId", question.id)
                    .put("number", question.number)
                    .put("type", question.type.name.lowercase())
                    .put("question", question.question)
                    .put("options", options)
                    .put("answer", answers)
                    .put("blankAnswers", blankAnswers)
                    .put("clozeItems", clozeItems)
                    .put("subQuestions", subQuestions)
                    .put("analysis", question.analysis)
                    .put("category", question.category)
                    .put("score", question.score ?: JSONObject.NULL)
                    .put("subject", question.subject)
                    .put("grade", question.grade)
                    .put("difficulty", question.difficulty)
                    .put("knowledgePoints", JSONArray(question.knowledgePoints))
                    .put("tags", JSONArray(question.tags))
                    .put("source", question.source)
            )
        }
        return array
    }

    private fun parseReviewSuggestions(content: String): List<AiReviewSuggestion> {
        val root = JSONObject(extractJsonObject(content))
        val items = root.optJSONArray("items") ?: JSONArray()
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val issueTypesJson = item.optJSONArray("issueTypes") ?: JSONArray()
            val suggestedQuestion = item.optString("suggestedQuestion").nullIfBlankOrLiteralNull()
            val suggestedType = item.optString("suggestedType").nullIfBlankOrLiteralNull()
            val suggestedAnswer = AiResultValidation.strings(item, "suggestedAnswer", 64, 4000)
            val suggestedOptions = AiResultValidation.options(item, "suggestedOptions")
            val suggestedAnalysis = item.optString("suggestedAnalysis").nullIfBlankOrLiteralNull()
            val status = item.optString("status", "warning").ifBlank { "warning" }
            val issueTypes = (0 until issueTypesJson.length())
                .map { issueTypesJson.optString(it) }
                .filter { it.isNotBlank() }
            val riskLevel = item.optString("riskLevel", "needs_confirm").ifBlank { "needs_confirm" }
            val hasStructuredSuggestion = suggestedType != null ||
                suggestedAnswer.isNotEmpty() ||
                suggestedQuestion != null ||
                suggestedOptions.isNotEmpty() ||
                suggestedAnalysis != null
            val defaultCanApply = hasStructuredSuggestion && !riskLevel.equals("hard_error", ignoreCase = true)
            val canApply = item.optBoolean("canApply", defaultCanApply) &&
                !riskLevel.equals("hard_error", ignoreCase = true)
            val defaultNeedHumanReview = !status.equals("ok", ignoreCase = true) ||
                issueTypes.isNotEmpty() ||
                riskLevel.equals("hard_error", ignoreCase = true) ||
                hasStructuredSuggestion
            val needHumanReview = item.optBoolean("needHumanReview", defaultNeedHumanReview)
            AiReviewSuggestion(
                questionId = item.optString("questionId"),
                status = status,
                issueTypes = issueTypes,
                reason = item.optString("reason"),
                suggestion = item.optString("suggestion"),
                suggestedType = suggestedType,
                suggestedAnswer = suggestedAnswer,
                suggestedQuestion = suggestedQuestion,
                suggestedOptions = suggestedOptions,
                suggestedAnalysis = suggestedAnalysis,
                riskLevel = riskLevel,
                canApply = canApply,
                needHumanReview = needHumanReview,
                confidence = item.optDouble("confidence", 0.0)
            ).takeIf { it.questionId.isNotBlank() }
        }
    }

    private fun parseAnalysisSuggestions(content: String): List<AiAnalysisSuggestion> {
        val root = JSONObject(extractJsonObject(content))
        val items = root.optJSONArray("items") ?: JSONArray()
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            AiAnalysisSuggestion(
                questionId = item.optString("questionId"),
                analysis = item.optString("analysis"),
                needHumanReview = item.optBoolean("needHumanReview", false),
                confidence = item.optDouble("confidence", 0.0)
            ).takeIf { it.questionId.isNotBlank() && it.analysis.isNotBlank() }
        }
    }

    private fun parseAnswerSuggestions(content: String, questions: List<Question>): List<AiAnswerSuggestion> {
        val root = JSONObject(extractJsonObject(content))
        val items = root.optJSONArray("items") ?: JSONArray()
        val byId = questions.associateBy { it.id }
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val questionId = item.optString("questionId").trim()
            val question = byId[questionId] ?: return@mapNotNull null

            val answerJson = item.optJSONArray("answer")
            val rawAnswers = when {
                answerJson != null -> (0 until answerJson.length())
                    .map { answerJson.optString(it).trim() }
                    .filter { it.isNotBlank() }
                else -> item.optString("answer").trim().takeIf { it.isNotBlank() }?.let(::listOf).orEmpty()
            }

            val blankJson = item.optJSONArray("blankAnswers")
            val blankAnswers = if (blankJson != null) {
                (0 until blankJson.length()).map { blankIndex ->
                    val group = blankJson.optJSONArray(blankIndex)
                    if (group != null) {
                        (0 until group.length())
                            .mapNotNull { (group.opt(it) as? String)?.trim() }
                            .filter { it.isNotBlank() }
                    } else {
                        (blankJson.opt(blankIndex) as? String)?.trim()?.takeIf { it.isNotBlank() }?.let(::listOf).orEmpty()
                    }
                }
            } else {
                emptyList()
            }

            val answer = when (question.type) {
                QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE,
                QuestionType.WORD_BANK, QuestionType.MATCHING -> rawAnswers
                    .flatMap { it.split(Regex("""[\s,，、;；/]+""")) }
                    .filter(String::isNotBlank).map { it.uppercase(Locale.ROOT) }
                QuestionType.ORDERING -> AnswerTokenParser.parseOrderedSequence(rawAnswers.joinToString(","), question.options.map { it.key })
                    .ifEmpty { rawAnswers.map { it.uppercase(Locale.ROOT) } }
                QuestionType.JUDGE -> AnswerTokenParser.parseJudgeAnswer(rawAnswers.joinToString(" "))
                QuestionType.BLANK ->
                    if (blankAnswers.isNotEmpty()) MultiBlankSupport.compatibilityAnswer(blankAnswers) else rawAnswers
                QuestionType.CLOZE, QuestionType.READING, QuestionType.SHORT -> rawAnswers
            }.let { list -> if (question.type in setOf(QuestionType.CLOZE, QuestionType.WORD_BANK, QuestionType.MATCHING, QuestionType.READING, QuestionType.ORDERING)) list else list.distinct() }

            AiAnswerSuggestion(
                questionId = questionId,
                answer = answer,
                blankAnswers = blankAnswers,
                confidence = item.optDouble("confidence", 0.0),
                needHumanReview = item.optBoolean("needHumanReview", false),
                warning = item.optString("warning").trim()
            )
        }
    }

    private fun parseSingleQuestionAnalysis(content: String, fallbackQuestionId: String): AiSingleQuestionAnalysis {
        val root = JSONObject(extractJsonObject(content))
        val answerJson = root.optJSONArray("suggestedAnswer")
        val suggestedAnswer = if (answerJson != null) {
            (0 until answerJson.length())
                .map { answerJson.optString(it).trim() }
                .filter { it.isNotBlank() }
                .joinToString(" / ")
        } else {
            root.optString("suggestedAnswer").trim()
        }
        val hasMatchField = root.has("matchesLocalAnswer") && !root.isNull("matchesLocalAnswer")
        val matchesLocalAnswer = if (hasMatchField) root.optBoolean("matchesLocalAnswer") else null
        val confidence = root.optString("confidence", "MEDIUM").trim().uppercase().ifBlank { "MEDIUM" }
        return AiSingleQuestionAnalysis(
            questionId = root.optString("questionId", fallbackQuestionId).ifBlank { fallbackQuestionId },
            suggestedAnswer = suggestedAnswer.ifBlank { "无法判断" },
            matchesLocalAnswer = matchesLocalAnswer,
            analysis = root.optString("analysis").trim().ifBlank { "AI 未返回有效解析。" },
            confidence = confidence,
            needsReview = root.optBoolean("needsReview", confidence == "LOW"),
            warning = root.optString("warning").trim()
        )
    }

    private fun parseSingleQuestionFollowUp(
        content: String,
        fallbackAnalysis: String
    ): AiSingleQuestionFollowUpResult {
        val trimmed = content.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("```")) {
            check(trimmed.isNotBlank() && trimmed.length <= 12_000) { "AI 追问回复为空或过长，请简化问题后重试。" }
            return AiSingleQuestionFollowUpResult(
                reply = trimmed,
                revisedAnalysis = fallbackAnalysis.trim(),
                confidence = "LOW",
                needsReview = true,
                warning = "接口返回普通文本，已保留当前解析草稿；请核对后手动编辑。"
            )
        }
        val root = JSONObject(extractJsonObject(content))
        val confidence = root.optString("confidence", "MEDIUM").trim().uppercase().let { value ->
            if (value in setOf("HIGH", "MEDIUM", "LOW")) value else "MEDIUM"
        }
        return AiSingleQuestionFollowUpResult(
            reply = root.optString("reply").trim().ifBlank { "AI 未返回有效追问回复。" },
            revisedAnalysis = root.optString("revisedAnalysis").trim().ifBlank { fallbackAnalysis.trim() },
            confidence = confidence,
            needsReview = root.optBoolean("needsReview", confidence == "LOW"),
            warning = root.optString("warning").trim()
        )
    }

    private fun parseRefactorResult(content: String): AiRefactorResult {
        val root = JSONObject(extractJsonObject(content))
        val questionsJson = root.optJSONArray("questions") ?: root.optJSONArray("items") ?: JSONArray()
        val notesJson = root.optJSONArray("notes") ?: JSONArray()
        val notes = (0 until notesJson.length())
            .map { notesJson.optString(it).trim() }
            .filter { it.isNotBlank() }

        val mode = root.optString("mode").trim().lowercase().let { raw ->
            when (raw) {
                "direct_questions", "structured_questions", "structured" -> "direct_questions"
                "clean_text", "cleantext" -> "clean_text"
                else -> if (questionsJson.length() > 0) "direct_questions" else "clean_text"
            }
        }
        val structuredIssues = mutableListOf<String>()
        val questions = mutableListOf<Question>()

        for (index in 0 until questionsJson.length()) {
            val item = questionsJson.optJSONObject(index)
            if (item == null) {
                structuredIssues += "第${index + 1}项不是题目对象"
                continue
            }
            val questionText = item.optString("question").trim()
            if (questionText.isBlank()) {
                structuredIssues += "第${index + 1}题题干为空"
                continue
            }
            val type = parseRefactorQuestionType(item.optString("type"))
            if (type == null) {
                structuredIssues += "第${index + 1}题题型无效：${item.optString("type").take(24)}"
                continue
            }

            val optionsJson = item.optJSONArray("options") ?: JSONArray()
            val options = mutableListOf<Option>()
            val seenOptionKeys = mutableSetOf<String>()
            var optionStructureInvalid = false
            for (optionIndex in 0 until optionsJson.length()) {
                val option = optionsJson.optJSONObject(optionIndex)
                if (option == null) {
                    structuredIssues += "第${index + 1}题第${optionIndex + 1}个选项不是对象"
                    optionStructureInvalid = true
                    continue
                }
                val key = option.optString("key").trim().uppercase()
                val text = option.optString("text").trim()
                when {
                    !Regex("""^[A-Z]$""").matches(key) -> {
                        structuredIssues += "第${index + 1}题存在非法选项键：${key.ifBlank { "空" }}"
                        optionStructureInvalid = true
                    }
                    text.isBlank() -> {
                        structuredIssues += "第${index + 1}题选项${key}内容为空"
                        optionStructureInvalid = true
                    }
                    !seenOptionKeys.add(key) -> {
                        structuredIssues += "第${index + 1}题选项${key}重复"
                        optionStructureInvalid = true
                    }
                    else -> options += Option(key, text)
                }
            }
            if (optionStructureInvalid) continue

            val blankAnswersJson = item.optJSONArray("blankAnswers")
            val blankAnswers = if (blankAnswersJson != null) {
                (0 until blankAnswersJson.length()).map { blankIndex ->
                    val group = blankAnswersJson.optJSONArray(blankIndex)
                    if (group != null) {
                        (0 until group.length())
                            .map { answerIndex -> group.optString(answerIndex).trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                    } else {
                        blankAnswersJson.optString(blankIndex).trim()
                            .takeIf { it.isNotBlank() }
                            ?.let(::listOf)
                            .orEmpty()
                    }
                }
            } else {
                emptyList()
            }

            val answerJson = item.optJSONArray("answer")
            val rawAnswers = if (answerJson != null) {
                (0 until answerJson.length())
                    .map { answerJson.optString(it).trim() }
                    .filter { it.isNotBlank() }
            } else {
                item.optString("answer").trim()
                    .takeIf { it.isNotBlank() }
                    ?.let(::listOf)
                    .orEmpty()
            }

            val clozeItems = if (type == QuestionType.CLOZE) {
                parseRefactorClozeItems(item.optJSONArray("clozeItems"), rawAnswers)
            } else emptyList()
            if (type == QuestionType.CLOZE && clozeItems.isEmpty()) {
                structuredIssues += "第${index + 1}题完形填空缺少有效 clozeItems"
                continue
            }

            val subQuestions = if (type in setOf(QuestionType.READING, QuestionType.MATCHING)) {
                parseRefactorSubQuestions(item.optJSONArray("subQuestions"), type, options)
            } else emptyList()
            if (type == QuestionType.READING && subQuestions.isEmpty()) {
                structuredIssues += "第${index + 1}题阅读理解缺少有效 subQuestions"
                continue
            }

            val optionKeys = options.map { it.key }
            val answers = when (type) {
                QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE -> {
                    parseStructuredChoiceAnswers(rawAnswers, allowExtendedKeys = options.any { it.key.firstOrNull()?.let { c -> c > 'H' } == true })
                }
                QuestionType.WORD_BANK -> {
                    parseStructuredSlotKeys(rawAnswers, optionKeys)
                }
                QuestionType.MATCHING -> {
                    if (subQuestions.isNotEmpty()) {
                        subQuestions.map { it.answer.firstOrNull().orEmpty() }.takeIf { list -> list.any { it.isNotBlank() } } ?: emptyList()
                    } else parseStructuredSlotKeys(rawAnswers, optionKeys)
                }
                QuestionType.ORDERING -> {
                    if (rawAnswers.isEmpty()) emptyList()
                    else AnswerTokenParser.parseOrderedSequence(rawAnswers.joinToString(","), optionKeys)
                        .takeIf { it.size >= 2 }
                }
                QuestionType.READING -> {
                    subQuestions.map { ReadingSupport.encodeSubAnswer(it.answer) }
                }
                QuestionType.JUDGE -> parseStructuredJudgeAnswer(rawAnswers, options)
                QuestionType.CLOZE -> clozeItems.map { it.answer }
                QuestionType.BLANK -> {
                    if (blankAnswers.isNotEmpty()) {
                        MultiBlankSupport.compatibilityAnswer(blankAnswers)
                    } else {
                        rawAnswers.map { it.trim() }.filter { it.isNotBlank() }
                    }
                }
                QuestionType.SHORT -> rawAnswers.map { it.trim() }.filter { it.isNotBlank() }
            }
            if (answers == null) {
                structuredIssues += "第${index + 1}题答案格式无效"
                continue
            }

            var semanticStructureInvalid = false
            if (type == QuestionType.SINGLE && answers.size > 1) {
                structuredIssues += "第${index + 1}题为单选题但返回多个答案"
                semanticStructureInvalid = true
            }
            if (type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.ORDERING, QuestionType.WORD_BANK) && options.isNotEmpty()) {
                val unknownAnswers = answers.filter { it.isNotBlank() && it !in optionKeys }
                if (unknownAnswers.isNotEmpty()) {
                    structuredIssues += "第${index + 1}题答案超出已有选项：${unknownAnswers.joinToString(",")}"
                    semanticStructureInvalid = true
                }
            }
            if (type in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.ORDERING) && options.size == 1) {
                structuredIssues += "第${index + 1}题选项数量不足"
            }
            if (type == QuestionType.JUDGE && answers.size > 1) {
                structuredIssues += "第${index + 1}题判断题返回多个答案"
                semanticStructureInvalid = true
            }
            if (semanticStructureInvalid) continue

            fun stringArray(field: String): List<String> {
                val array = item.optJSONArray(field) ?: return emptyList()
                return (0 until array.length())
                    .map { valueIndex -> array.optString(valueIndex).trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
            }
            val score = item.takeIf { it.has("score") && !it.isNull("score") }
                ?.optDouble("score")
                ?.takeIf { !it.isNaN() && !it.isInfinite() }

            val normalizedOptions = if (type == QuestionType.JUDGE) {
                listOf(Option("A", "正确"), Option("B", "错误"))
            } else {
                options
            }
            val parsedQuestion = Question(
                number = item.optString("number", (index + 1).toString()).trim().ifBlank { (index + 1).toString() },
                type = type,
                question = questionText,
                options = normalizedOptions,
                answer = answers,
                blankAnswers = if (type == QuestionType.BLANK) blankAnswers else emptyList(),
                clozeItems = clozeItems,
                subQuestions = subQuestions,
                analysis = item.optString("analysis").trim(),
                category = item.optString("category").trim(),
                score = score,
                subject = item.optString("subject").trim(),
                grade = item.optString("grade").trim(),
                difficulty = item.optString("difficulty").trim(),
                knowledgePoints = stringArray("knowledgePoints"),
                tags = stringArray("tags"),
                source = item.optString("source").trim()
            )
            val validationError = runCatching {
                AiResultValidation.structure(parsedQuestion, requireAnswer = false)
            }.exceptionOrNull()
            if (validationError != null) {
                structuredIssues += "第${index + 1}题结构无效：${validationError.message.orEmpty()}"
                continue
            }
            questions += parsedQuestion
        }

        val cleanedText = root.optString("cleanedText").nullIfBlankOrLiteralNull()
        val cleanedAnswerText = root.optString("cleanedAnswerText").nullIfBlankOrLiteralNull()
        val structuredUsable =
            mode == "direct_questions" &&
                questionsJson.length() > 0 &&
                questions.size == questionsJson.length()

        return AiRefactorResult(
            mode = mode,
            cleanedText = cleanedText,
            cleanedAnswerText = cleanedAnswerText,
            questions = questions,
            notes = notes,
            structuredUsable = structuredUsable,
            structuredValidationIssues = structuredIssues.distinct(),
            usedCleanTextFallback = false
        )
    }

    private fun parseStructuredChoiceAnswers(rawAnswers: List<String>, allowExtendedKeys: Boolean = false): List<String>? {
        val answers = mutableListOf<String>()
        val keyRegex = if (allowExtendedKeys) structuredExtendedChoiceKeys else structuredChoiceKeys
        val rangeRegex = if (allowExtendedKeys) structuredExtendedChoiceRange else structuredChoiceRange
        val minChar = 'A'
        val maxChar = if (allowExtendedKeys) 'Z' else 'H'
        for (raw in rawAnswers) {
            val token = AnswerTokenParser.parseTextAnswer(raw).singleOrNull()
                ?.trim('[', ']', '【', '】', '(', ')', '（', '）')?.trim().orEmpty()
            // 结构化字段里的每个答案都必须完整匹配，不能只提取其中看起来有效的字母。
            val keys = when {
                keyRegex.matches(token) -> token.uppercase(Locale.ROOT)
                    .filter { it in minChar..maxChar }.map(Char::toString)
                rangeRegex.matches(token) || AnswerTokenParser.isJudgeAnswerText(token) ||
                    AnswerTokenParser.isAllChoiceAnswerText(token) -> AnswerTokenParser.parseObjectiveAnswers(token, ('A'..maxChar).map(Char::toString))
                else -> return null
            }
            if (keys.isEmpty()) return null
            answers += keys
        }
        return answers.distinct()
    }

    private fun parseStructuredSlotKeys(rawAnswers: List<String>, validOptionKeys: List<String>): List<String>? {
        if (rawAnswers.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        for (raw in rawAnswers) {
            val cleaned = raw.trim().uppercase(Locale.ROOT)
            if (Regex("""^[A-Z]$""").matches(cleaned)) {
                if (validOptionKeys.isNotEmpty() && cleaned !in validOptionKeys) return null
                result += cleaned
            } else {
                val parsed = AnswerTokenParser.parseSlotAnswers(cleaned, validOptionKeys)
                if (parsed.isEmpty()) return null
                result += parsed
            }
        }
        return result
    }

    private fun parseStructuredJudgeAnswer(rawAnswers: List<String>, options: List<Option>): List<String>? {
        if (rawAnswers.isEmpty()) return emptyList()
        if (rawAnswers.size != 1) return null
        val rawAnswer = rawAnswers.single().trim()
        val answerFromOption = options.firstOrNull { it.key.equals(rawAnswer, ignoreCase = true) }
            ?.let { AnswerTokenParser.parseJudgeAnswer(it.text) }
            ?.takeIf { it.size == 1 }
        return answerFromOption ?: AnswerTokenParser.parseJudgeAnswer(rawAnswer).takeIf { it.size == 1 }
    }

    private fun parseRefactorClozeItems(array: JSONArray?, parentAnswers: List<String>): List<ClozeItem> {
        if (array == null) return emptyList()
        return (0 until array.length()).map { idx ->
            val obj = array.optJSONObject(idx) ?: error("AI 完形填空子项结构无效。")
            val optsJson = obj.optJSONArray("options") ?: error("AI 完形填空子项缺少选项。")
            val opts = (0 until optsJson.length()).map { optIdx ->
                val optObj = optsJson.optJSONObject(optIdx) ?: error("AI 完形填空选项结构无效。")
                val key = optObj.optString("key").trim().uppercase(Locale.ROOT)
                val text = optObj.optString("text").trim()
                check(Regex("""^[A-Z]$""").matches(key) && text.isNotBlank()) { "AI 完形填空选项内容无效。" }
                Option(key, text)
            }
            val rawNumber = obj.opt("number") ?: idx + 1
            check(rawNumber is Number && rawNumber.toDouble() == rawNumber.toInt().toDouble() && rawNumber.toInt() > 0) {
                "AI 完形填空编号必须是正整数。"
            }
            val itemAnswer = obj.optString("answer").trim().uppercase(Locale.ROOT)
                .ifBlank { parentAnswers.getOrNull(idx).orEmpty().trim().uppercase(Locale.ROOT) }
            ClozeItem(
                number = rawNumber.toInt(),
                options = opts,
                answer = itemAnswer,
                analysis = obj.optString("analysis").trim()
            )
        }
    }

    private fun parseRefactorSubQuestions(array: JSONArray?, parentType: QuestionType, parentOptions: List<Option>): List<SubQuestion> {
        if (array == null) return emptyList()
        return (0 until array.length()).map { idx ->
            val obj = array.optJSONObject(idx) ?: error("AI 子题结构无效。")
            val subText = obj.optString("question").trim()
            check(subText.isNotBlank()) { "AI 子题题干为空。" }
            val rawSubType = obj.optString("type").trim()
            val subType = if (parentType == QuestionType.MATCHING) {
                QuestionType.SINGLE
            } else {
                check(rawSubType.isNotBlank()) { "AI 阅读子题缺少题型。" }
                QuestionTypeSupport.parseExternalType(rawSubType)
                    ?.takeIf { it in ReadingSupport.allowedSubTypes }
                    ?: error("AI 阅读子题题型无效。")
            }
            val optsJson = obj.optJSONArray("options")
            val opts = if (parentType == QuestionType.MATCHING) {
                parentOptions
            } else if (optsJson != null) {
                (0 until optsJson.length()).map { optIdx ->
                    val optObj = optsJson.optJSONObject(optIdx) ?: error("AI 子题选项结构无效。")
                    val key = optObj.optString("key").trim().uppercase(Locale.ROOT)
                    val text = optObj.optString("text").trim()
                    check(Regex("""^[A-Z]$""").matches(key) && text.isNotBlank()) { "AI 子题选项内容无效。" }
                    Option(key, text)
                }.also { options ->
                    check(options.map { it.key }.distinct().size == options.size) { "AI 子题选项键重复。" }
                }
            } else emptyList()
            val ansJson = obj.optJSONArray("answer")
            val ans = if (ansJson != null) {
                (0 until ansJson.length()).map { ansJson.optString(it).trim() }.filter { it.isNotBlank() }
            } else {
                obj.optString("answer").trim().takeIf { it.isNotBlank() }?.let(::listOf).orEmpty()
            }
            val normalizedAnswers = if (parentType == QuestionType.MATCHING) {
                ans.map { it.uppercase(Locale.ROOT) }
            } else {
                ans
            }
            SubQuestion(
                id = obj.optString("id").trim().ifBlank { java.util.UUID.randomUUID().toString() },
                number = obj.optString("number", (idx + 1).toString()).trim().ifBlank { (idx + 1).toString() },
                type = subType,
                question = subText,
                options = opts,
                answer = normalizedAnswers,
                analysis = obj.optString("analysis").trim()
            )
        }
    }

    private val structuredChoiceKeys = Regex("""[A-H]+(?:[\s,，、;；/\\]+[A-H]+)*""", RegexOption.IGNORE_CASE)
    private val structuredChoiceRange = Regex("""[A-H]\s*[-－–—~～至到]\s*[A-H]""", RegexOption.IGNORE_CASE)
    private val structuredExtendedChoiceKeys = Regex("""[A-Z]+(?:[\s,，、;；/\\]+[A-Z]+)*""", RegexOption.IGNORE_CASE)
    private val structuredExtendedChoiceRange = Regex("""[A-Z]\s*[-－–—~～至到]\s*[A-Z]""", RegexOption.IGNORE_CASE)

    private fun parseRefactorQuestionType(value: String): QuestionType? =
        QuestionTypeSupport.parseExternalType(value)

    private fun parseQuestionType(value: String): QuestionType =
        QuestionTypeSupport.parseExternalType(value) ?: QuestionType.SHORT

    private fun String.nullIfBlankOrLiteralNull(): String? {
        val clean = trim()
        return clean.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    private fun extractJsonObject(content: String): String {
        val clean = content.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = clean.indexOf('{')
        val end = clean.lastIndexOf('}')
        if (start < 0 || end <= start) {
            throw IllegalStateException("AI 返回内容不是有效 JSON。")
        }
        return clean.substring(start, end + 1)
    }

    private fun reviewOutputContract(): JSONObject {
        return JSONObject()
            .put(
                "items",
                JSONArray().put(
                    JSONObject()
                        .put("questionId", "题目ID")
                        .put("status", "ok / warning / error")
                        .put("issueTypes", JSONArray().put("answer_mismatch"))
                        .put("reason", "发现问题的原因")
                        .put("suggestion", "建议如何人工核对或修改")
                        .put("riskLevel", "auto_safe / needs_confirm / hard_error")
                        .put("canApply", true)
                        .put("suggestedType", "single / multiple / indefinite / judge / ordering / blank / short / null")
                        .put("suggestedAnswer", JSONArray().put("A"))
                        .put("suggestedQuestion", "建议题干；无建议时返回 null")
                        .put(
                            "suggestedOptions",
                            JSONArray().put(JSONObject().put("key", "A").put("text", "建议选项文本"))
                        )
                        .put("suggestedAnalysis", "建议解析；无建议时返回 null")
                        .put("needHumanReview", true)
                        .put("confidence", 0.82)
                )
            )
    }

    private fun analysisOutputContract(): JSONObject {
        return JSONObject()
            .put(
                "items",
                JSONArray().put(
                    JSONObject()
                        .put("questionId", "题目ID")
                        .put("analysis", "生成的解析内容；简答/面试题可返回参考作答或答题思路")
                        .put("needHumanReview", false)
                        .put("confidence", 0.86)
                )
            )
    }

    private fun answerOutputContract(): JSONObject {
        return JSONObject()
            .put(
                "items",
                JSONArray().put(
                    JSONObject()
                        .put("questionId", "题目ID")
                        .put("answer", JSONArray().put("A"))
                        .put("blankAnswers", JSONArray().put(JSONArray().put("第1空答案")))
                        .put("confidence", 0.85)
                        .put("needHumanReview", false)
                        .put("warning", "无法确定答案时填写原因；否则为空")
                )
            )
    }

    private fun singleQuestionAnalysisOutputContract(): JSONObject {
        return JSONObject()
            .put("questionId", "题目ID")
            .put("suggestedAnswer", "普通题参考答案；完形按空位用分号分隔；阅读为逐子题答案 JSON 数组字符串")
            .put("matchesLocalAnswer", true)
            .put("analysis", "AI 解析、排除依据或简答题参考要点")
            .put("confidence", "HIGH / MEDIUM / LOW")
            .put("needsReview", false)
            .put("warning", "不确定或疑似题库答案异常时填写；否则为空")
    }

    private fun singleQuestionFollowUpOutputContract(): JSONObject {
        return JSONObject()
            .put("reply", "直接回答用户本次追问")
            .put("revisedAnalysis", "结合追问完善后的完整题库解析；必须可脱离对话独立阅读")
            .put("confidence", "HIGH / MEDIUM / LOW")
            .put("needsReview", false)
            .put("warning", "不确定、题库答案疑似异常或追问与题目无关时填写；否则为空")
    }

    private fun refactorOutputContract(requestedMode: String): JSONObject {
        return JSONObject()
            .put("mode", requestedMode)
            .put(
                "cleanedText",
                if (requestedMode == "clean_text") {
                    "结构化结果不可用时的标准题库文本兜底；此模式必须返回"
                } else {
                    "direct_questions 主模式通常为空；只有无法可靠结构化时才可提供兼容兜底文本"
                }
            )
            .put(
                "cleanedAnswerText",
                if (requestedMode == "clean_text") {
                    "如仍需双文件解析可返回清洗后的答案文本；否则为空"
                } else {
                    "通常为空"
                }
            )
            .put(
                "questions",
                JSONArray().put(
                    JSONObject()
                        .put("number", "1")
                        .put("type", "single / multiple / indefinite / judge / cloze / word_bank / reading / matching / ordering / blank / short")
                        .put("question", "原题干；保留图片占位标记")
                        .put("options", JSONArray().put(JSONObject().put("key", "A").put("text", "原选项文本")))
                        .put("answer", JSONArray().put("A"))
                        .put("blankAnswers", JSONArray().put(JSONArray().put("第1空主答案").put("第1空备选答案")))
                        .put("clozeItems", JSONArray())
                        .put("subQuestions", JSONArray())
                        .put("analysis", "原文解析；没有可靠来源时为空")
                        .put("category", "原章节或分区；没有可为空")
                        .put("score", JSONObject.NULL)
                        .put("subject", "原科目；没有可为空")
                        .put("grade", "原年级；没有可为空")
                        .put("difficulty", "原难度；没有可为空")
                        .put("knowledgePoints", JSONArray())
                        .put("tags", JSONArray())
                        .put("source", "原来源；没有可为空")
                )
            )
            .put("notes", JSONArray().put("只记录清洗说明和需要人工确认的点"))
    }
}
