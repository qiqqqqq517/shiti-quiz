package com.shiti.quiz.ai

import com.shiti.quiz.importer.model.Question

data class AiProfile(
    val apiBaseUrl: String,
    val apiKey: String,
    val modelName: String,
    val timeoutSeconds: Int = 60
) {
    override fun toString(): String = "AiProfile(apiBaseUrl=$apiBaseUrl, apiKey=***, modelName=$modelName, timeoutSeconds=$timeoutSeconds)"
}

/** 平台提供同步配置存储；未配置返回 null，保存和清除失败必须抛出可显示的异常。 */
interface AiProfileStore {
    fun load(): AiProfile?
    fun save(profile: AiProfile)
    fun clear()
}

enum class AiEnhancementTask { ANALYSIS, METADATA, REVIEW }

data class AiQuestionSuggestion(
    val original: Question,
    val proposed: Question,
    val note: String,
    val needsReview: Boolean,
    val canApply: Boolean
)

data class AiCoachingResult(
    val hints: List<String>,
    val errorCause: String,
    val reviewAdvice: String,
    val warning: String,
    val needsReview: Boolean
)

interface AiFeatureService {
    suspend fun testConnection(profile: AiProfile): String
    suspend fun analyze(profile: AiProfile, question: Question, userAnswer: List<String> = emptyList()): AiSingleQuestionAnalysis
    suspend fun followUp(
        profile: AiProfile,
        question: Question,
        userAnswer: List<String>,
        initialAnalysis: AiSingleQuestionAnalysis,
        analysisDraft: String,
        conversation: List<AiSingleQuestionConversationMessage>,
        message: String
    ): AiSingleQuestionFollowUpResult
    suspend fun suggest(profile: AiProfile, questions: List<Question>, task: AiEnhancementTask): List<AiQuestionSuggestion>
    suspend fun coach(profile: AiProfile, question: Question, userAnswer: List<String> = emptyList()): AiCoachingResult
    suspend fun variants(profile: AiProfile, question: Question, count: Int = 3): List<Question>
}
