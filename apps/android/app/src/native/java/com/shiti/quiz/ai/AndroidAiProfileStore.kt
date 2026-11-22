package com.shiti.quiz.ai

import android.content.Context
import com.shiti.quiz.state.QuizRepository

/** 共享 AI 功能沿用原生配置与 Keystore，不另存一份密钥。 */
class AndroidAiProfileStore(context: Context) : AiProfileStore {
    private val applicationContext = context.applicationContext

    override fun load(): AiProfile? {
        if (QuizRepository.aiApiBaseUrl.isBlank() && QuizRepository.aiModelName.isBlank()) return null
        return AiProfile(
            apiBaseUrl = QuizRepository.aiApiBaseUrl,
            apiKey = QuizRepository.aiApiKey,
            modelName = QuizRepository.aiModelName,
            timeoutSeconds = QuizRepository.aiTimeoutSeconds
        )
    }

    override fun save(profile: AiProfile) {
        require(AiEndpointPolicy.isConfigured(profile.apiBaseUrl, profile.apiKey, profile.modelName)) {
            "请填写有效的 API 地址、模型名称及所需的 API Key。"
        }
        check(QuizRepository.setAiInterfaceConfig(
            applicationContext, QuizRepository.aiProvider,
            profile.apiBaseUrl, profile.apiKey, profile.modelName
        )) { QuizRepository.aiCredentialWarning ?: "AI 配置安全保存失败，请重试。" }
        QuizRepository.setAiProcessingLimits(applicationContext, QuizRepository.aiMaxQuestions, profile.timeoutSeconds)
    }

    override fun clear() {
        check(QuizRepository.clearAiConfig(applicationContext)) {
            QuizRepository.aiCredentialWarning ?: "AI 配置清除失败，请重试。"
        }
    }
}
