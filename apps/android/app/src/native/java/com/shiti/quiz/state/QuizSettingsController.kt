package com.shiti.quiz.state

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shiti.quiz.core.study.PracticeBatchLimits
import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.data.AndroidSettingsStore
import com.shiti.quiz.data.StoredStateValues
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.security.AiApiKeyStore
import com.shiti.quiz.security.AiKeyConfiguration
import com.shiti.quiz.security.SecureSecretStore
import com.shiti.quiz.util.LauncherIconSwitcher
import com.shiti.quiz.state.QuizRepository.PRACTICE_MODE_INSTANT
import com.shiti.quiz.state.QuizRepository.PRACTICE_MODE_BATCH
import com.shiti.quiz.state.QuizRepository.PRACTICE_ORDER_RANDOM
import com.shiti.quiz.state.QuizRepository.PRACTICE_ORDER_SEQUENTIAL
import com.shiti.quiz.state.QuizRepository.WRONG_BOOK_SCOPE_ALL_BANKS
import com.shiti.quiz.state.QuizRepository.WRONG_BOOK_SCOPE_CURRENT_BANK

/** Owns settings, normalization and credential writes; content writes are a separate port. */
internal class QuizSettingsController(private val host: QuizSettingsHost) : QuizSettingsHost by host {
    var practiceNextRequiresResult by mutableStateOf(false)
    var rememberPracticeSettingsEnabled by mutableStateOf(true)
    var swipeNavigationEnabled by mutableStateOf(true)
    var practiceAutoSubmitEnabled by mutableStateOf(true)
    var practiceAutoNextEnabled by mutableStateOf(false)
    var practiceBatchAutoNextEnabled by mutableStateOf(false)
    var practiceInlineAnswerSettingsEnabled by mutableStateOf(false)
    var practiceReciteModeEnabled by mutableStateOf(false)
    var practiceSlashEnabled by mutableStateOf(false)
    var practiceQuickEditEnabled by mutableStateOf(false)
    var practiceOptionShuffleEnabled by mutableStateOf(false)
    var practicePreferUnseenEnabled by mutableStateOf(false)
    var screenReaderAssistEnabled by mutableStateOf(false)
    var examAutoNextEnabled by mutableStateOf(false)
    var examOptionShuffleEnabled by mutableStateOf(false)
    var wrongBookSmartReviewEnabled by mutableStateOf(false)
    var wrongBookScopeMode by mutableStateOf(WRONG_BOOK_SCOPE_ALL_BANKS)
    var wrongBookAdvancedReviewSettingsEnabled by mutableStateOf(true)
    var rememberWrongBookStateEnabled by mutableStateOf(false)
    var rememberedWrongBookScopeKey by mutableStateOf("all")
    var rememberedWrongBookFilter by mutableStateOf("NOT_MASTERED")
    var rememberedWrongBookSort by mutableStateOf("RECENT_WRONG")
    var rememberedWrongBookTypeNames by mutableStateOf(defaultWrongBookTypeNames())
    var rememberedWrongBookReviewCountMode by mutableStateOf("ALL")
    var rememberedWrongBookCustomCount by mutableStateOf(10)
    var preferredPracticeQuestionCountMode by mutableStateOf("custom")
    var preferredPracticeCustomQuestionCount by mutableStateOf(20)
    var preferredPracticeOrderMode by mutableStateOf("random")
    var preferredPracticeTypeNames by mutableStateOf("")
    var preferredPracticeMode by mutableStateOf(PRACTICE_MODE_INSTANT)
    var preferredPracticeBatchSizeMode by mutableStateOf("10")
    var preferredPracticeBatchCustomSize by mutableStateOf(10)
    var rememberExamSettingsEnabled by mutableStateOf(true)
    var preferredExamQuestionCountMode by mutableStateOf("100")
    var preferredExamCustomQuestionCount by mutableStateOf(20)
    var preferredExamDurationMinutes by mutableStateOf(30)
    var preferredExamGroupMode by mutableStateOf("random")
    var preferredExamTypeCountsText by mutableStateOf("")
    var preferredExamTypeScoresText by mutableStateOf("")
    var startupSplashEnabled by mutableStateOf(true)
    var darkThemeEnabled by mutableStateOf(false)
    var cardAnimationEnabled by mutableStateOf(true)
    var shitiModeEnabled by mutableStateOf(false)
    var tabletSideNavigationEnabled by mutableStateOf(false)
    var phoneInkAnnotationsEnabled by mutableStateOf(false)
    var questionFontSizeMode by mutableStateOf("standard")
    var optionFontSizeMode by mutableStateOf("standard")
    var compactOptionsEnabled by mutableStateOf(false)
    var aiProvider by mutableStateOf("DeepSeek")
    var aiApiBaseUrl by mutableStateOf("")
    var aiApiKey by mutableStateOf("")
    var aiCredentialWarning by mutableStateOf<String?>(null)
    var aiModelName by mutableStateOf("")
    var aiRefactorEnabled by mutableStateOf(false)
    var aiReviewEnabled by mutableStateOf(false)
    var aiAnalysisEnabled by mutableStateOf(false)
    var aiAnswerEnabled by mutableStateOf(false)
    var aiSingleQuestionAnalysisEnabled by mutableStateOf(false)
    var aiMissingAnswerReferenceEnabled by mutableStateOf(false)
    var aiOnlyAnomaly by mutableStateOf(true)
    var aiRequireConfirm by mutableStateOf(true)
    var aiMaxQuestions by mutableStateOf(20)
    var aiTimeoutSeconds by mutableStateOf(60)
    var aiRefactorMaxChars by mutableStateOf(30000)

    fun load(context: Context, prefs: StoredStateValues, availableBanks: List<QuizBank>) {
        practiceNextRequiresResult = prefs.getBoolean(KEY_PRACTICE_NEXT_REQUIRES_RESULT, false)
        rememberPracticeSettingsEnabled = prefs.getBoolean(KEY_REMEMBER_PRACTICE_SETTINGS, true)
        swipeNavigationEnabled = prefs.getBoolean(KEY_SWIPE_NAVIGATION_ENABLED, true)
        practiceAutoSubmitEnabled = prefs.getBoolean(KEY_PRACTICE_AUTO_SUBMIT_ENABLED, true)
        practiceAutoNextEnabled = prefs.getBoolean(KEY_PRACTICE_AUTO_NEXT_ENABLED, false)
        practiceBatchAutoNextEnabled = prefs.getBoolean(KEY_PRACTICE_BATCH_AUTO_NEXT_ENABLED, false)
        practiceInlineAnswerSettingsEnabled = prefs.getBoolean(KEY_PRACTICE_INLINE_ANSWER_SETTINGS_ENABLED, false)
        practiceReciteModeEnabled = prefs.getBoolean(KEY_PRACTICE_RECITE_MODE_ENABLED, false)
        practiceSlashEnabled = prefs.getBoolean(KEY_PRACTICE_SLASH_ENABLED, false)
        practiceQuickEditEnabled = prefs.getBoolean(KEY_PRACTICE_QUICK_EDIT_ENABLED, false)
        practiceOptionShuffleEnabled = prefs.getBoolean(KEY_PRACTICE_OPTION_SHUFFLE_ENABLED, false)
        practicePreferUnseenEnabled = prefs.getBoolean(KEY_PRACTICE_PREFER_UNSEEN_ENABLED, false)
        screenReaderAssistEnabled = prefs.getBoolean(KEY_SCREEN_READER_ASSIST_ENABLED, false)
        examAutoNextEnabled = prefs.getBoolean(KEY_EXAM_AUTO_NEXT_ENABLED, false)
        examOptionShuffleEnabled = prefs.getBoolean(KEY_EXAM_OPTION_SHUFFLE_ENABLED, false)
        wrongBookSmartReviewEnabled = prefs.getBoolean(KEY_WRONG_BOOK_SMART_REVIEW_ENABLED, false)
        wrongBookScopeMode = normalizeWrongBookScopeMode(
            prefs.getString(KEY_WRONG_BOOK_SCOPE_MODE, WRONG_BOOK_SCOPE_ALL_BANKS) ?: WRONG_BOOK_SCOPE_ALL_BANKS
        )
        wrongBookAdvancedReviewSettingsEnabled = prefs.getBoolean(
            KEY_WRONG_BOOK_ADVANCED_REVIEW_SETTINGS_ENABLED,
            true
        )
        rememberWrongBookStateEnabled = prefs.getBoolean(KEY_REMEMBER_WRONG_BOOK_STATE, false)
        rememberedWrongBookScopeKey = normalizeRememberedWrongBookScopeKey(
            value = prefs.getString(KEY_WRONG_BOOK_REMEMBERED_SCOPE_KEY, "all"),
            availableBanks = availableBanks
        )
        rememberedWrongBookFilter = normalizeRememberedWrongBookFilter(
            prefs.getString(KEY_WRONG_BOOK_REMEMBERED_FILTER, "NOT_MASTERED")
        )
        rememberedWrongBookSort = normalizeRememberedWrongBookSort(
            prefs.getString(KEY_WRONG_BOOK_REMEMBERED_SORT, "RECENT_WRONG")
        )
        rememberedWrongBookTypeNames = normalizeRememberedWrongBookTypeNames(
            prefs.getString(KEY_WRONG_BOOK_REMEMBERED_TYPE_NAMES, defaultWrongBookTypeNames())
        )
        rememberedWrongBookReviewCountMode = normalizeRememberedWrongBookReviewCountMode(
            prefs.getString(KEY_WRONG_BOOK_REMEMBERED_REVIEW_COUNT_MODE, "ALL")
        )
        rememberedWrongBookCustomCount = prefs
            .getInt(KEY_WRONG_BOOK_REMEMBERED_CUSTOM_COUNT, 10)
            .coerceAtLeast(1)
        preferredPracticeQuestionCountMode = normalizePracticeCountMode(
            prefs.getString(KEY_PRACTICE_PREFERRED_COUNT_MODE, "custom") ?: "custom"
        )
        preferredPracticeCustomQuestionCount = prefs.getInt(KEY_PRACTICE_PREFERRED_CUSTOM_COUNT, 20).coerceAtLeast(1)
        preferredPracticeOrderMode = normalizePracticeOrderMode(
            prefs.getString(KEY_PRACTICE_PREFERRED_ORDER_MODE, "random") ?: "random"
        )
        preferredPracticeTypeNames = prefs.getString(KEY_PRACTICE_PREFERRED_TYPE_NAMES, "") ?: ""
        preferredPracticeMode = normalizePracticeMode(
            prefs.getString(KEY_PRACTICE_PREFERRED_MODE, PRACTICE_MODE_INSTANT) ?: PRACTICE_MODE_INSTANT
        )
        preferredPracticeBatchSizeMode = normalizePracticeBatchSizeMode(
            prefs.getString(KEY_PRACTICE_PREFERRED_BATCH_SIZE_MODE, "10") ?: "10"
        )
        preferredPracticeBatchCustomSize = PracticeBatchLimits.normalize(
            prefs.getInt(KEY_PRACTICE_PREFERRED_BATCH_CUSTOM_SIZE, 10)
        )
        rememberExamSettingsEnabled = prefs.getBoolean(KEY_REMEMBER_EXAM_SETTINGS, true)
        preferredExamQuestionCountMode = normalizeExamCountMode(
            prefs.getString(KEY_EXAM_PREFERRED_COUNT_MODE, "100") ?: "100"
        )
        preferredExamCustomQuestionCount = prefs.getInt(KEY_EXAM_PREFERRED_CUSTOM_COUNT, 20).coerceAtLeast(1)
        preferredExamDurationMinutes = prefs.getInt(KEY_EXAM_PREFERRED_DURATION_MINUTES, 30).coerceIn(1, 999)
        preferredExamGroupMode = normalizeExamGroupMode(
            prefs.getString(KEY_EXAM_PREFERRED_GROUP_MODE, "random") ?: "random"
        )
        preferredExamTypeCountsText = prefs.getString(KEY_EXAM_PREFERRED_TYPE_COUNTS, "") ?: ""
        preferredExamTypeScoresText = prefs.getString(KEY_EXAM_PREFERRED_TYPE_SCORES, "") ?: ""
        startupSplashEnabled = prefs.getBoolean(KEY_STARTUP_SPLASH_ENABLED, true)
        darkThemeEnabled = prefs.getBoolean(KEY_DARK_THEME_ENABLED, false)
        cardAnimationEnabled = prefs.getBoolean(KEY_CARD_ANIMATION_ENABLED, true)
        shitiModeEnabled = prefs.getBoolean(KEY_SHITI_MODE_ENABLED, false)
        tabletSideNavigationEnabled = prefs.getBoolean(KEY_TABLET_SIDE_NAVIGATION_ENABLED, false)
        phoneInkAnnotationsEnabled = prefs.getBoolean(KEY_PHONE_INK_ANNOTATIONS_ENABLED, false)
        questionFontSizeMode = normalizeReadingSizeMode(prefs.getString(KEY_QUESTION_FONT_SIZE_MODE, "standard"))
        optionFontSizeMode = normalizeReadingSizeMode(prefs.getString(KEY_OPTION_FONT_SIZE_MODE, "standard"))
        compactOptionsEnabled = prefs.getBoolean(KEY_COMPACT_OPTIONS_ENABLED, false)
        aiProvider = prefs.getString(KEY_AI_PROVIDER, "DeepSeek") ?: "DeepSeek"
        aiApiBaseUrl = prefs.getString(KEY_AI_API_BASE_URL, "") ?: ""
        val loadedAiKey = aiKeyStore(context).load()
        aiApiKey = loadedAiKey.apiKey
        aiCredentialWarning = loadedAiKey.warning
        aiModelName = prefs.getString(KEY_AI_MODEL_NAME, "") ?: ""
        loadedAiKey.configuration?.let { configuration ->
            aiProvider = configuration.provider
            aiApiBaseUrl = configuration.apiBaseUrl
            aiModelName = configuration.modelName
        }
        aiRefactorEnabled = prefs.getBoolean(KEY_AI_REFACTOR_ENABLED, false)
        aiReviewEnabled = prefs.getBoolean(KEY_AI_REVIEW_ENABLED, false)
        aiAnalysisEnabled = prefs.getBoolean(KEY_AI_ANALYSIS_ENABLED, false)
        aiAnswerEnabled = prefs.getBoolean(KEY_AI_ANSWER_ENABLED, false)
        aiSingleQuestionAnalysisEnabled = prefs.getBoolean(KEY_AI_SINGLE_QUESTION_ANALYSIS_ENABLED, false)
        aiMissingAnswerReferenceEnabled = prefs.getBoolean(KEY_AI_MISSING_ANSWER_REFERENCE_ENABLED, false)
        aiOnlyAnomaly = prefs.getBoolean(KEY_AI_ONLY_ANOMALY, true)
        aiRequireConfirm = prefs.getBoolean(KEY_AI_REQUIRE_CONFIRM, true)
        aiMaxQuestions = prefs.getInt(KEY_AI_MAX_QUESTIONS, 20).coerceIn(5, 100)
        aiTimeoutSeconds = prefs.getInt(KEY_AI_TIMEOUT_SECONDS, 60).coerceIn(15, 180)
        aiRefactorMaxChars = prefs.getInt(KEY_AI_REFACTOR_MAX_CHARS, 30000).coerceIn(5000, 80000)

    }

    fun backupSettings(): Map<String, String> =
        AndroidSettingsStore.safeBackupValues(AndroidSettingsStore.encode(settingsValues()))

    /** Apply only a typed allowlist; credentials and the local connection profile are retained. */
    fun applyBackupSettings(values: Map<String, String>) {
        val context = appContext ?: return
        val merged = AndroidSettingsStore.encode(settingsValues()) + AndroidSettingsStore.safeBackupValues(values)
        load(context, StoredStateValues(merged), banks)
    }

    fun setPracticeNextRequiresResult(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceNextRequiresResult = enabled
        persistSettings()
    }

    fun setRememberPracticeSettingsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        rememberPracticeSettingsEnabled = enabled
        persistSettings()
    }

    fun setRememberExamSettingsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        rememberExamSettingsEnabled = enabled
        persistSettings()
    }

    fun setSwipeNavigationEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        swipeNavigationEnabled = enabled
        persistSettings()
    }

    fun setPracticeAutoSubmitEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceAutoSubmitEnabled = enabled
        persistSettings()
    }

    fun setPracticeAutoNextEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceAutoNextEnabled = enabled
        persistSettings()
    }

    fun setPracticeBatchAutoNextEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceBatchAutoNextEnabled = enabled
        persistSettings()
    }

    fun setPracticeInlineAnswerSettingsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceInlineAnswerSettingsEnabled = enabled
        persistSettings()
    }

    fun setPracticeReciteModeEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceReciteModeEnabled = enabled
        persistSettings()
    }

    fun setPracticeSlashEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceSlashEnabled = enabled
        persistSettings()
    }

    fun setPracticeQuickEditEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceQuickEditEnabled = enabled
        persistSettings()
    }

    fun setPracticeOptionShuffleEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceOptionShuffleEnabled = enabled
        persistSettings()
    }

    fun setPracticePreferUnseenEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practicePreferUnseenEnabled = enabled
        persistSettings()
    }

    fun setScreenReaderAssistEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        screenReaderAssistEnabled = enabled
        persistSettings()
    }

    fun setExamAutoNextEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        examAutoNextEnabled = enabled
        persistSettings()
    }

    fun setExamOptionShuffleEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        examOptionShuffleEnabled = enabled
        persistSettings()
    }

    fun setWrongBookSmartReviewEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        wrongBookSmartReviewEnabled = enabled
        persistSettings()
    }

    fun setWrongBookScopeMode(context: Context, mode: String) {
        appContext = context.applicationContext
        wrongBookScopeMode = normalizeWrongBookScopeMode(mode)
        persistSettings()
    }

    fun setWrongBookAdvancedReviewSettingsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        wrongBookAdvancedReviewSettingsEnabled = enabled
        persistSettings()
    }

    fun setRememberWrongBookStateEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        rememberWrongBookStateEnabled = enabled
        if (!enabled) resetRememberedWrongBookState()
        persistWrongBookRememberedStatePreferences()
    }

    fun rememberedWrongBookTypes(): Set<QuestionType> {
        return rememberedWrongBookTypeNames
            .split(',')
            .mapNotNull { raw -> runCatching { QuestionType.valueOf(raw.trim()) }.getOrNull() }
            .toSet()
    }

    fun rememberWrongBookState(
        context: Context,
        scopeKey: String,
        filter: String,
        sort: String,
        types: Set<QuestionType>,
        reviewCountMode: String,
        customCount: Int
    ) {
        if (!rememberWrongBookStateEnabled) return
        appContext = context.applicationContext
        rememberedWrongBookScopeKey = normalizeRememberedWrongBookScopeKey(scopeKey, banks)
        rememberedWrongBookFilter = normalizeRememberedWrongBookFilter(filter)
        rememberedWrongBookSort = normalizeRememberedWrongBookSort(sort)
        rememberedWrongBookTypeNames = types
            .map { it.name }
            .sorted()
            .joinToString(",")
        rememberedWrongBookReviewCountMode = normalizeRememberedWrongBookReviewCountMode(reviewCountMode)
        rememberedWrongBookCustomCount = customCount.coerceAtLeast(1)
        persistWrongBookRememberedStatePreferences()
    }

    fun setPreferredPracticeMode(context: Context, mode: String) {
        appContext = context.applicationContext
        preferredPracticeMode = normalizePracticeMode(mode)
        persistSettings()
    }

    fun setPreferredPracticeBatchSize(context: Context, mode: String, customSize: Int? = null) {
        appContext = context.applicationContext
        preferredPracticeBatchSizeMode = normalizePracticeBatchSizeMode(mode)
        customSize?.let { preferredPracticeBatchCustomSize = PracticeBatchLimits.normalize(it) }
        persistSettings()
    }

    fun preferredPracticeTypes(): Set<QuestionType> {
        if (preferredPracticeTypeNames.isBlank()) return emptySet()
        return preferredPracticeTypeNames
            .split(',')
            .mapNotNull { raw -> runCatching { QuestionType.valueOf(raw.trim()) }.getOrNull() }
            .toSet()
    }

    fun rememberPracticeSettings(
        context: Context,
        questionCountMode: String? = null,
        customQuestionCount: Int? = null,
        orderMode: String? = null,
        types: Set<QuestionType>? = null,
        practiceMode: String? = null,
        batchSizeMode: String? = null,
        customBatchSize: Int? = null
    ) {
        if (!rememberPracticeSettingsEnabled) return
        appContext = context.applicationContext
        questionCountMode?.let { preferredPracticeQuestionCountMode = normalizePracticeCountMode(it) }
        customQuestionCount?.let { preferredPracticeCustomQuestionCount = it.coerceAtLeast(1) }
        orderMode?.let { preferredPracticeOrderMode = normalizePracticeOrderMode(it) }
        practiceMode?.let { preferredPracticeMode = normalizePracticeMode(it) }
        batchSizeMode?.let { preferredPracticeBatchSizeMode = normalizePracticeBatchSizeMode(it) }
        customBatchSize?.let { preferredPracticeBatchCustomSize = PracticeBatchLimits.normalize(it) }
        types?.let { selectedTypes ->
            preferredPracticeTypeNames = selectedTypes
                .map { it.name }
                .sorted()
                .joinToString(",")
        }
        persistSettings()
    }

    fun preferredExamTypeCountTexts(typeAvailableCounts: Map<QuestionType, Int>): Map<QuestionType, String> {
        val savedCounts = decodeQuestionTypeTextMap(preferredExamTypeCountsText)
        return QuestionType.values().associateWith { type ->
            val max = typeAvailableCounts[type] ?: 0
            val count = savedCounts[type]?.toIntOrNull()?.coerceIn(0, max) ?: 0
            count.toString()
        }
    }

    fun preferredExamTypeScoreTexts(): Map<QuestionType, String> {
        val savedScores = decodeQuestionTypeTextMap(preferredExamTypeScoresText)
        return QuestionType.values().associateWith { type ->
            val saved = savedScores[type]?.takeIf { it.toDoubleOrNull() != null }
            saved ?: (QuestionType.entries.associateWith(QuestionTypeSupport::defaultExamScore)[type] ?: 1.0).toPreferenceNumberText()
        }
    }

    fun rememberExamSettings(
        context: Context,
        questionCountMode: String? = null,
        customQuestionCount: Int? = null,
        durationMinutes: Int? = null,
        groupMode: String? = null,
        typeCountTexts: Map<QuestionType, String>? = null,
        typeScoreTexts: Map<QuestionType, String>? = null
    ) {
        if (!rememberExamSettingsEnabled) return
        appContext = context.applicationContext
        questionCountMode?.let { preferredExamQuestionCountMode = normalizeExamCountMode(it) }
        customQuestionCount?.let { preferredExamCustomQuestionCount = it.coerceAtLeast(1) }
        durationMinutes?.let { preferredExamDurationMinutes = it.coerceIn(1, 999) }
        groupMode?.let { preferredExamGroupMode = normalizeExamGroupMode(it) }
        typeCountTexts?.let { preferredExamTypeCountsText = encodeQuestionTypeTextMap(it) }
        typeScoreTexts?.let { preferredExamTypeScoresText = encodeQuestionTypeTextMap(it) }
        persistSettings()
    }

    fun setStartupSplashEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        startupSplashEnabled = enabled
        persistSettings()
    }

    fun setDarkThemeEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        darkThemeEnabled = enabled
        persistSettings()
    }

    fun setCardAnimationEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        cardAnimationEnabled = enabled
        persistSettings()
    }

    fun setShitiModeEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        shitiModeEnabled = enabled
        persistSettings()
        LauncherIconSwitcher.applyShitiMode(context, enabled)
    }

    fun setTabletSideNavigationEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        tabletSideNavigationEnabled = enabled
        persistSettings()
    }

    fun setPhoneInkAnnotationsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        phoneInkAnnotationsEnabled = enabled
        persistSettings()
    }

    fun setQuestionFontSizeMode(context: Context, mode: String) {
        appContext = context.applicationContext
        questionFontSizeMode = normalizeReadingSizeMode(mode)
        persistSettings()
    }

    fun setOptionFontSizeMode(context: Context, mode: String) {
        appContext = context.applicationContext
        optionFontSizeMode = normalizeReadingSizeMode(mode)
        persistSettings()
    }

    fun setCompactOptionsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        compactOptionsEnabled = enabled
        persistSettings()
    }

    fun questionFontSizeSp(): Int = when (questionFontSizeMode) {
        "small" -> 18
        "large" -> 26
        else -> 22
    }

    fun questionLineHeightSp(): Int = when (questionFontSizeMode) {
        "small" -> 25
        "large" -> 34
        else -> 29
    }

    fun optionFontSizeSp(): Int = when (optionFontSizeMode) {
        "small" -> 14
        "large" -> 19
        else -> 16
    }

    fun optionLineHeightSp(): Int = when (optionFontSizeMode) {
        "small" -> 19
        "large" -> 25
        else -> 21
    }

    private fun aiKeyStore(context: Context): AiApiKeyStore = AiApiKeyStore(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE), SecureSecretStore(context)
    )

    fun setAiInterfaceConfig(
        context: Context,
        provider: String,
        apiBaseUrl: String,
        apiKey: String,
        modelName: String
    ): Boolean {
        val configuration = AiKeyConfiguration(provider.ifBlank { "DeepSeek" }, apiBaseUrl.trim(), modelName.trim())
        val result = aiKeyStore(context).save(apiKey, configuration)
        aiCredentialWarning = result.warning
        if (!result.success) return false
        appContext = context.applicationContext
        aiProvider = provider.ifBlank { "DeepSeek" }
        aiApiBaseUrl = apiBaseUrl.trim()
        aiApiKey = apiKey.trim()
        aiModelName = modelName.trim()
        persistSettings()
        return true
    }

    fun setAiRefactorEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiRefactorEnabled = enabled
        persistSettings()
    }

    fun setAiReviewEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiReviewEnabled = enabled
        persistSettings()
    }

    fun setAiAnalysisEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiAnalysisEnabled = enabled
        persistSettings()
    }

    fun setAiAnswerEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiAnswerEnabled = enabled
        persistSettings()
    }

    fun setAiSingleQuestionAnalysisEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiSingleQuestionAnalysisEnabled = enabled
        persistSettings()
    }

    fun setAiMissingAnswerReferenceEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiMissingAnswerReferenceEnabled = enabled
        persistSettings()
    }

    fun setAiOnlyAnomaly(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiOnlyAnomaly = enabled
        persistSettings()
    }

    fun setAiRequireConfirm(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiRequireConfirm = enabled
        persistSettings()
    }

    fun setAiProcessingLimits(context: Context, maxQuestions: Int, timeoutSeconds: Int) {
        appContext = context.applicationContext
        aiMaxQuestions = maxQuestions.coerceIn(5, 100)
        aiTimeoutSeconds = timeoutSeconds.coerceIn(15, 180)
        persistSettings()
    }

    fun setAiRefactorMaxChars(context: Context, maxChars: Int) {
        appContext = context.applicationContext
        aiRefactorMaxChars = maxChars.coerceIn(5000, 80000)
        persistSettings()
    }

    fun clearAiConfig(context: Context): Boolean {
        val result = aiKeyStore(context).clear()
        aiCredentialWarning = result.warning
        if (!result.success) return false
        appContext = context.applicationContext
        aiApiBaseUrl = ""
        aiApiKey = ""
        aiModelName = ""
        aiRefactorEnabled = false
        aiReviewEnabled = false
        aiAnalysisEnabled = false
        aiAnswerEnabled = false
        aiSingleQuestionAnalysisEnabled = false
        aiMissingAnswerReferenceEnabled = false
        persistSettings()
        return true
    }

    fun isAiConfigured(): Boolean {
        return com.shiti.quiz.ai.AiEndpointPolicy.isConfigured(aiApiBaseUrl, aiApiKey, aiModelName)
    }

    private fun normalizeWrongBookScopeMode(mode: String?): String {
        return when (mode) {
            WRONG_BOOK_SCOPE_CURRENT_BANK -> WRONG_BOOK_SCOPE_CURRENT_BANK
            WRONG_BOOK_SCOPE_ALL_BANKS -> WRONG_BOOK_SCOPE_ALL_BANKS
            else -> WRONG_BOOK_SCOPE_ALL_BANKS
        }
    }

    private fun defaultWrongBookTypeNames(): String = QuestionType.entries
        .map { it.name }
        .sorted()
        .joinToString(",")

    private fun normalizeRememberedWrongBookScopeKey(value: String?, availableBanks: List<QuizBank>): String {
        val normalized = value?.trim().orEmpty()
        if (normalized == "all") return "all"
        if (!normalized.startsWith("bank:")) return "all"
        val bankId = normalized.removePrefix("bank:")
        return normalized.takeIf { bankId.isNotBlank() && availableBanks.any { it.id == bankId } } ?: "all"
    }

    private fun normalizeRememberedWrongBookFilter(value: String?): String = when (value) {
        "MASTERED" -> "MASTERED"
        "ALL" -> "ALL"
        else -> "NOT_MASTERED"
    }

    private fun normalizeRememberedWrongBookSort(value: String?): String = when (value) {
        "WRONG_COUNT" -> "WRONG_COUNT"
        "MASTERY" -> "MASTERY"
        else -> "RECENT_WRONG"
    }

    private fun normalizeRememberedWrongBookTypeNames(value: String?): String {
        val raw = value ?: return defaultWrongBookTypeNames()
        return raw
            .split(',')
            .mapNotNull { name -> runCatching { QuestionType.valueOf(name.trim()) }.getOrNull() }
            .map { it.name }
            .distinct()
            .sorted()
            .joinToString(",")
    }

    private fun normalizeRememberedWrongBookReviewCountMode(value: String?): String = when (value) {
        "TEN" -> "TEN"
        "TWENTY" -> "TWENTY"
        "CUSTOM" -> "CUSTOM"
        else -> "ALL"
    }

    fun resetRememberedWrongBookState() {
        rememberedWrongBookScopeKey = "all"
        rememberedWrongBookFilter = "NOT_MASTERED"
        rememberedWrongBookSort = "RECENT_WRONG"
        rememberedWrongBookTypeNames = defaultWrongBookTypeNames()
        rememberedWrongBookReviewCountMode = "ALL"
        rememberedWrongBookCustomCount = 10
    }

    private fun persistWrongBookRememberedStatePreferences() {
        persistSettings()
    }

    private fun normalizeReadingSizeMode(mode: String?): String {
        return when (mode) {
            "small", "standard", "large" -> mode
            else -> "standard"
        }
    }

    private fun normalizePracticeMode(mode: String): String = if (mode == PRACTICE_MODE_BATCH) PRACTICE_MODE_BATCH else PRACTICE_MODE_INSTANT

    private fun normalizePracticeBatchSizeMode(mode: String): String = if (mode in setOf("20", "custom")) mode else "10"


    private fun normalizePracticeCountMode(mode: String): String {
        return when (mode) {
            "50", "100", "half", "all" -> mode
            else -> "custom"
        }
    }

    private fun normalizePracticeOrderMode(mode: String): String {
        return when (mode) {
            PRACTICE_ORDER_SEQUENTIAL -> PRACTICE_ORDER_SEQUENTIAL
            else -> PRACTICE_ORDER_RANDOM
        }
    }

    private fun normalizeExamCountMode(mode: String): String {
        return when (mode) {
            "50", "100", "all" -> mode
            else -> "custom"
        }
    }

    private fun normalizeExamGroupMode(mode: String): String {
        return when (mode) {
            "custom" -> "custom"
            else -> "random"
        }
    }

    private fun encodeQuestionTypeTextMap(values: Map<QuestionType, String>): String {
        return values.entries
            .sortedBy { it.key.name }
            .joinToString(";") { (type, value) -> "${type.name}=${value.trim()}" }
    }

    private fun decodeQuestionTypeTextMap(raw: String): Map<QuestionType, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split(';')
            .mapNotNull { pair ->
                val index = pair.indexOf('=')
                if (index <= 0) return@mapNotNull null
                val type = runCatching { QuestionType.valueOf(pair.substring(0, index)) }.getOrNull() ?: return@mapNotNull null
                type to pair.substring(index + 1)
            }
            .toMap()
    }

    private fun Double.toPreferenceNumberText(): String {
        return if (this % 1.0 == 0.0) this.toInt().toString() else this.toString().trimEnd('0').trimEnd('.')
    }

    fun settingsValues(): Map<String, Any> = mapOf(
        KEY_PRACTICE_NEXT_REQUIRES_RESULT to practiceNextRequiresResult,
        KEY_REMEMBER_PRACTICE_SETTINGS to rememberPracticeSettingsEnabled,
        KEY_SWIPE_NAVIGATION_ENABLED to swipeNavigationEnabled,
        KEY_PRACTICE_AUTO_SUBMIT_ENABLED to practiceAutoSubmitEnabled,
        KEY_PRACTICE_AUTO_NEXT_ENABLED to practiceAutoNextEnabled,
        KEY_PRACTICE_BATCH_AUTO_NEXT_ENABLED to practiceBatchAutoNextEnabled,
        KEY_PRACTICE_INLINE_ANSWER_SETTINGS_ENABLED to practiceInlineAnswerSettingsEnabled,
        KEY_PRACTICE_RECITE_MODE_ENABLED to practiceReciteModeEnabled,
        KEY_PRACTICE_SLASH_ENABLED to practiceSlashEnabled,
        KEY_PRACTICE_QUICK_EDIT_ENABLED to practiceQuickEditEnabled,
        KEY_PRACTICE_OPTION_SHUFFLE_ENABLED to practiceOptionShuffleEnabled,
        KEY_PRACTICE_PREFER_UNSEEN_ENABLED to practicePreferUnseenEnabled,
        KEY_SCREEN_READER_ASSIST_ENABLED to screenReaderAssistEnabled,
        KEY_EXAM_AUTO_NEXT_ENABLED to examAutoNextEnabled,
        KEY_EXAM_OPTION_SHUFFLE_ENABLED to examOptionShuffleEnabled,
        KEY_WRONG_BOOK_SMART_REVIEW_ENABLED to wrongBookSmartReviewEnabled,
        KEY_WRONG_BOOK_SCOPE_MODE to wrongBookScopeMode,
        KEY_WRONG_BOOK_ADVANCED_REVIEW_SETTINGS_ENABLED to wrongBookAdvancedReviewSettingsEnabled,
        KEY_REMEMBER_WRONG_BOOK_STATE to rememberWrongBookStateEnabled,
        KEY_WRONG_BOOK_REMEMBERED_SCOPE_KEY to rememberedWrongBookScopeKey,
        KEY_WRONG_BOOK_REMEMBERED_FILTER to rememberedWrongBookFilter,
        KEY_WRONG_BOOK_REMEMBERED_SORT to rememberedWrongBookSort,
        KEY_WRONG_BOOK_REMEMBERED_TYPE_NAMES to rememberedWrongBookTypeNames,
        KEY_WRONG_BOOK_REMEMBERED_REVIEW_COUNT_MODE to rememberedWrongBookReviewCountMode,
        KEY_WRONG_BOOK_REMEMBERED_CUSTOM_COUNT to rememberedWrongBookCustomCount,
        KEY_PRACTICE_PREFERRED_COUNT_MODE to preferredPracticeQuestionCountMode,
        KEY_PRACTICE_PREFERRED_CUSTOM_COUNT to preferredPracticeCustomQuestionCount,
        KEY_PRACTICE_PREFERRED_ORDER_MODE to preferredPracticeOrderMode,
        KEY_PRACTICE_PREFERRED_TYPE_NAMES to preferredPracticeTypeNames,
        KEY_PRACTICE_PREFERRED_MODE to preferredPracticeMode,
        KEY_PRACTICE_PREFERRED_BATCH_SIZE_MODE to preferredPracticeBatchSizeMode,
        KEY_PRACTICE_PREFERRED_BATCH_CUSTOM_SIZE to preferredPracticeBatchCustomSize,
        KEY_REMEMBER_EXAM_SETTINGS to rememberExamSettingsEnabled,
        KEY_EXAM_PREFERRED_COUNT_MODE to preferredExamQuestionCountMode,
        KEY_EXAM_PREFERRED_CUSTOM_COUNT to preferredExamCustomQuestionCount,
        KEY_EXAM_PREFERRED_DURATION_MINUTES to preferredExamDurationMinutes,
        KEY_EXAM_PREFERRED_GROUP_MODE to preferredExamGroupMode,
        KEY_EXAM_PREFERRED_TYPE_COUNTS to preferredExamTypeCountsText,
        KEY_EXAM_PREFERRED_TYPE_SCORES to preferredExamTypeScoresText,
        KEY_STARTUP_SPLASH_ENABLED to startupSplashEnabled,
        KEY_DARK_THEME_ENABLED to darkThemeEnabled,
        KEY_CARD_ANIMATION_ENABLED to cardAnimationEnabled,
        KEY_SHITI_MODE_ENABLED to shitiModeEnabled,
        KEY_TABLET_SIDE_NAVIGATION_ENABLED to tabletSideNavigationEnabled,
        KEY_PHONE_INK_ANNOTATIONS_ENABLED to phoneInkAnnotationsEnabled,
        KEY_QUESTION_FONT_SIZE_MODE to questionFontSizeMode,
        KEY_OPTION_FONT_SIZE_MODE to optionFontSizeMode,
        KEY_COMPACT_OPTIONS_ENABLED to compactOptionsEnabled,
        KEY_AI_PROVIDER to aiProvider,
        KEY_AI_API_BASE_URL to aiApiBaseUrl,
        KEY_AI_MODEL_NAME to aiModelName,
        KEY_AI_REFACTOR_ENABLED to aiRefactorEnabled,
        KEY_AI_REVIEW_ENABLED to aiReviewEnabled,
        KEY_AI_ANALYSIS_ENABLED to aiAnalysisEnabled,
        KEY_AI_ANSWER_ENABLED to aiAnswerEnabled,
        KEY_AI_SINGLE_QUESTION_ANALYSIS_ENABLED to aiSingleQuestionAnalysisEnabled,
        KEY_AI_MISSING_ANSWER_REFERENCE_ENABLED to aiMissingAnswerReferenceEnabled,
        KEY_AI_ONLY_ANOMALY to aiOnlyAnomaly,
        KEY_AI_REQUIRE_CONFIRM to aiRequireConfirm,
        KEY_AI_MAX_QUESTIONS to aiMaxQuestions,
        KEY_AI_TIMEOUT_SECONDS to aiTimeoutSeconds,
        KEY_AI_REFACTOR_MAX_CHARS to aiRefactorMaxChars,
    )

    fun persistSettings() {
        val context = appContext ?: return
        AndroidQuizStorage.open(context).onFailure = ::reportPersistenceFailure
        AndroidSettingsStore(context).save(settingsValues())
    }

}
