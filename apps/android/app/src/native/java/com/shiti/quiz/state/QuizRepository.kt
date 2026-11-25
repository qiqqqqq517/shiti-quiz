package com.shiti.quiz.state

import android.content.Context
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.ClozeSupport
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkGeometry
import com.shiti.quiz.importer.model.MultiBlankSupport
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.util.LauncherIconSwitcher
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.core.study.WrongBookReview
import com.shiti.quiz.core.util.SafeZipReader
import com.shiti.quiz.data.AndroidLegacyPreferencesMigration
import com.shiti.quiz.security.AiApiKeyStore
import com.shiti.quiz.security.AiKeyConfiguration
import com.shiti.quiz.security.SecureSecretStore
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

const val DEFAULT_BANK_GROUP_NAME = "未分组"

data class QuizBank(
    val id: String,
    val name: String,
    val questions: List<Question>,
    val groupName: String = DEFAULT_BANK_GROUP_NAME
)

data class ExamSummary(
    val total: Int,
    val answered: Int,
    val correct: Int,
    val durationSeconds: Int,
    val remainingSeconds: Int,
    val autoSubmitted: Boolean,
    val totalScore: Double = 0.0,
    val earnedScore: Double = 0.0
)

typealias WrongQuestionEntry = com.shiti.quiz.core.study.WrongEntry

data class SlashedQuestionEntry(
    val bankId: String,
    val questionKey: String,
    val slashedAt: Long
)

data class FavoriteQuestionEntry(
    val bankId: String,
    val bankName: String,
    val question: Question,
    val favoritedAt: Long
)

typealias WrongStatus = com.shiti.quiz.core.study.WrongStatus

data class WrongBookSmartReviewSummary(
    val total: Int,
    val notMastered: Int,
    val masteredReview: Int
)

data class StudyQuestionResult(
    val question: Question,
    val userAnswer: List<String>,
    val userBlankAnswers: List<String> = emptyList(),
    val correct: Boolean,
    val answerText: String,
    val earnedScore: Double? = null,
    val maxScore: Double? = null,
    val autoScored: Boolean = true,
    val sourceBankId: String? = null,
    val sourceBankName: String? = null
)

data class PracticeQuestionSource(
    val bankId: String,
    val bankName: String,
    val groupName: String,
    val question: Question
)

data class StudyRecord(
    val id: String,
    val bankId: String?,
    val bankName: String,
    val source: String,
    val title: String,
    val total: Int,
    val correct: Int,
    val timestamp: Long,
    val durationSeconds: Int? = null,
    val autoSubmitted: Boolean = false,
    val startedAt: Long? = null,
    val earnedScore: Double? = null,
    val totalScore: Double? = null,
    val questionResults: List<StudyQuestionResult> = emptyList(),
    val scopeType: String? = null,
    val scopeName: String? = null
)

data class QuestionCheckResult(
    val question: Question,
    val userAnswer: List<String>,
    val userBlankAnswers: List<String> = emptyList(),
    val correct: Boolean,
    val answerText: String,
    val autoScored: Boolean = true
)

object QuizRepository {
    data class JsonImportPreview(
        val banks: List<QuizBank>,
        val kind: String,
        val message: String,
        val importBanksOnly: Boolean = true
    )

    const val PRACTICE_MODE_INSTANT = "instant_feedback"
    const val PRACTICE_MODE_BATCH = "batch_review"
    const val PRACTICE_ORDER_RANDOM = "random"
    const val PRACTICE_ORDER_SEQUENTIAL = "ordered"
    const val SEQUENTIAL_START_LAST = "last"
    const val SEQUENTIAL_START_FIRST = "first"
    const val SEQUENTIAL_START_CUSTOM = "custom"
    const val WRONG_BOOK_SCOPE_CURRENT_BANK = "current_bank"
    const val WRONG_BOOK_SCOPE_ALL_BANKS = "all_banks"
    const val PRACTICE_SCOPE_BANK = "BANK"
    const val PRACTICE_SCOPE_GROUP = "GROUP"

    private const val PREFS_NAME = "shiti_quiz_native"
    private const val KEY_BANKS = "banks"
    private const val KEY_ACTIVE_BANK_ID = "active_bank_id"
    private const val KEY_PRACTICE_SCOPE_TYPE = "practice_scope_type"
    private const val KEY_PRACTICE_SCOPE_VALUE = "practice_scope_value"
    private const val KEY_WRONG_BOOK = "wrong_book"
    private const val KEY_SLASHED_QUESTIONS = "slashed_questions"
    private const val KEY_FAVORITE_QUESTIONS = "favorite_questions"
    private const val KEY_STUDY_RECORDS = "study_records"
    private const val KEY_EXAM_DRAFT = "exam_session_draft"
    private const val SEQUENTIAL_FILTER_KEY_PREFIX = "FILTER:"
    private const val KEY_PRACTICE_NEXT_REQUIRES_RESULT = "practice_next_requires_result"
    private const val KEY_REMEMBER_PRACTICE_SETTINGS = "remember_practice_settings"
    private const val KEY_SWIPE_NAVIGATION_ENABLED = "swipe_navigation_enabled"
    private const val KEY_PRACTICE_AUTO_SUBMIT_ENABLED = "practice_auto_submit_enabled"
    private const val KEY_PRACTICE_AUTO_NEXT_ENABLED = "practice_auto_next_enabled"
    private const val KEY_PRACTICE_BATCH_AUTO_NEXT_ENABLED = "practice_batch_auto_next_enabled"
    private const val KEY_PRACTICE_INLINE_ANSWER_SETTINGS_ENABLED = "practice_inline_answer_settings_enabled"
    private const val KEY_PRACTICE_RECITE_MODE_ENABLED = "practice_recite_mode_enabled"
    private const val KEY_PRACTICE_SLASH_ENABLED = "practice_slash_enabled"
    private const val KEY_PRACTICE_QUICK_EDIT_ENABLED = "practice_quick_edit_enabled"
    private const val KEY_PRACTICE_OPTION_SHUFFLE_ENABLED = "practice_option_shuffle_enabled"
    private const val KEY_PRACTICE_PREFER_UNSEEN_ENABLED = "practice_prefer_unseen_enabled"
    private const val KEY_SCREEN_READER_ASSIST_ENABLED = "screen_reader_assist_enabled"
    private const val KEY_EXAM_AUTO_NEXT_ENABLED = "exam_auto_next_enabled"
    private const val KEY_EXAM_OPTION_SHUFFLE_ENABLED = "exam_option_shuffle_enabled"
    private const val KEY_WRONG_BOOK_SMART_REVIEW_ENABLED = "wrong_book_smart_review_enabled"
    private const val KEY_WRONG_BOOK_SCOPE_MODE = "wrong_book_scope_mode"
    private const val KEY_WRONG_BOOK_ADVANCED_REVIEW_SETTINGS_ENABLED = "wrong_book_advanced_review_settings_enabled"
    private const val KEY_REMEMBER_WRONG_BOOK_STATE = "remember_wrong_book_state"
    private const val KEY_WRONG_BOOK_REMEMBERED_SCOPE_KEY = "wrong_book_remembered_scope_key"
    private const val KEY_WRONG_BOOK_REMEMBERED_FILTER = "wrong_book_remembered_filter"
    private const val KEY_WRONG_BOOK_REMEMBERED_SORT = "wrong_book_remembered_sort"
    private const val KEY_WRONG_BOOK_REMEMBERED_TYPE_NAMES = "wrong_book_remembered_type_names"
    private const val KEY_WRONG_BOOK_REMEMBERED_REVIEW_COUNT_MODE = "wrong_book_remembered_review_count_mode"
    private const val KEY_WRONG_BOOK_REMEMBERED_CUSTOM_COUNT = "wrong_book_remembered_custom_count"
    private const val KEY_PRACTICE_PREFERRED_COUNT_MODE = "practice_preferred_count_mode"
    private const val KEY_PRACTICE_PREFERRED_CUSTOM_COUNT = "practice_preferred_custom_count"
    private const val KEY_PRACTICE_PREFERRED_ORDER_MODE = "practice_preferred_order_mode"
    private const val KEY_PRACTICE_SEQUENTIAL_PROGRESS = "practice_sequential_progress"
    private const val KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS = "practice_recite_sequential_progress"
    private const val KEY_PRACTICE_PREFERRED_TYPE_NAMES = "practice_preferred_type_names"
    private const val KEY_PRACTICE_PREFERRED_MODE = "practice_preferred_mode"
    private const val KEY_PRACTICE_PREFERRED_BATCH_SIZE_MODE = "practice_preferred_batch_size_mode"
    private const val KEY_PRACTICE_PREFERRED_BATCH_CUSTOM_SIZE = "practice_preferred_batch_custom_size"
    private const val KEY_REMEMBER_EXAM_SETTINGS = "remember_exam_settings"
    private const val KEY_EXAM_PREFERRED_COUNT_MODE = "exam_preferred_count_mode"
    private const val KEY_EXAM_PREFERRED_CUSTOM_COUNT = "exam_preferred_custom_count"
    private const val KEY_EXAM_PREFERRED_DURATION_MINUTES = "exam_preferred_duration_minutes"
    private const val KEY_EXAM_PREFERRED_GROUP_MODE = "exam_preferred_group_mode"
    private const val KEY_EXAM_PREFERRED_TYPE_COUNTS = "exam_preferred_type_counts"
    private const val KEY_EXAM_PREFERRED_TYPE_SCORES = "exam_preferred_type_scores"
    private const val KEY_STARTUP_SPLASH_ENABLED = "startup_splash_enabled"
    private const val KEY_DARK_THEME_ENABLED = "dark_theme_enabled"
    private const val KEY_CARD_ANIMATION_ENABLED = "card_animation_enabled"
    private const val KEY_SHITI_MODE_ENABLED = "shiti_mode_enabled"
    private const val KEY_TABLET_SIDE_NAVIGATION_ENABLED = "tablet_side_navigation_enabled"
    private const val KEY_PHONE_INK_ANNOTATIONS_ENABLED = "phone_ink_annotations_enabled"
    private const val KEY_QUESTION_ID_INTEGRITY_MIGRATION_VERSION = "question_id_integrity_migration_version"
    private const val QUESTION_ID_INTEGRITY_MIGRATION_VERSION = 1
    private const val KEY_QUESTION_FONT_SIZE_MODE = "question_font_size_mode"
    private const val KEY_OPTION_FONT_SIZE_MODE = "option_font_size_mode"
    private const val KEY_COMPACT_OPTIONS_ENABLED = "compact_options_enabled"
    private const val KEY_AI_PROVIDER = "ai_provider"
    private const val KEY_AI_API_BASE_URL = "ai_api_base_url"
    private const val KEY_AI_MODEL_NAME = "ai_model_name"
    private const val KEY_AI_REFACTOR_ENABLED = "ai_refactor_enabled"
    private const val KEY_AI_REVIEW_ENABLED = "ai_review_enabled"
    private const val KEY_AI_ANALYSIS_ENABLED = "ai_analysis_enabled"
    private const val KEY_AI_ANSWER_ENABLED = "ai_answer_enabled"
    private const val KEY_AI_SINGLE_QUESTION_ANALYSIS_ENABLED = "ai_single_question_analysis_enabled"
    private const val KEY_AI_MISSING_ANSWER_REFERENCE_ENABLED = "ai_missing_answer_reference_enabled"
    private const val KEY_AI_ONLY_ANOMALY = "ai_only_anomaly"
    private const val KEY_AI_REQUIRE_CONFIRM = "ai_require_confirm"
    private const val KEY_AI_MAX_QUESTIONS = "ai_max_questions"
    private const val KEY_AI_TIMEOUT_SECONDS = "ai_timeout_seconds"
    private const val KEY_AI_REFACTOR_MAX_CHARS = "ai_refactor_max_chars"

    val banks = mutableStateListOf<QuizBank>()
    val wrongBook = mutableStateListOf<WrongQuestionEntry>()
    val slashedQuestions = mutableStateListOf<SlashedQuestionEntry>()
    val favoriteQuestions = mutableStateListOf<FavoriteQuestionEntry>()
    val studyRecords = mutableStateListOf<StudyRecord>()

    var activeBankId by mutableStateOf<String?>(null)
    var practiceScopeType by mutableStateOf(PRACTICE_SCOPE_BANK)
        private set
    var practiceScopeValue by mutableStateOf("")
        private set
    var practiceQuestions by mutableStateOf<List<Question>>(emptyList())
        private set
    var practiceSourceLabel by mutableStateOf("当前题库")
        private set
    var practiceIndex by mutableStateOf(0)
    var selectedAnswer by mutableStateOf<List<String>>(emptyList())
    var practiceLastResult by mutableStateOf<QuestionCheckResult?>(null)
        private set
    var practiceMode by mutableStateOf(PRACTICE_MODE_INSTANT)
        private set
    var practiceBatchSubmitted by mutableStateOf(false)
        private set
    var practiceBatchGroupSize by mutableStateOf(10)
        private set
    var practiceBatchGroupStartIndex by mutableStateOf(0)
        private set
    private var practiceBatchSubmittedSize by mutableStateOf(0)
    private var practiceBatchGroupOrdinal by mutableStateOf(0)
    val practiceDraftAnswers = mutableStateMapOf<String, List<String>>()
    var practiceNextRequiresResult by mutableStateOf(false)
        private set
    var rememberPracticeSettingsEnabled by mutableStateOf(true)
        private set
    var swipeNavigationEnabled by mutableStateOf(true)
        private set
    var practiceAutoSubmitEnabled by mutableStateOf(true)
        private set
    var practiceAutoNextEnabled by mutableStateOf(false)
        private set
    var practiceBatchAutoNextEnabled by mutableStateOf(false)
        private set
    var practiceInlineAnswerSettingsEnabled by mutableStateOf(false)
        private set
    var practiceReciteModeEnabled by mutableStateOf(false)
        private set
    var practiceSlashEnabled by mutableStateOf(false)
        private set
    var practiceQuickEditEnabled by mutableStateOf(false)
        private set
    var practiceOptionShuffleEnabled by mutableStateOf(false)
        private set
    var practicePreferUnseenEnabled by mutableStateOf(false)
        private set
    var screenReaderAssistEnabled by mutableStateOf(false)
        private set
    var examAutoNextEnabled by mutableStateOf(false)
        private set
    var examOptionShuffleEnabled by mutableStateOf(false)
        private set
    var wrongBookSmartReviewEnabled by mutableStateOf(false)
        private set
    var wrongBookScopeMode by mutableStateOf(WRONG_BOOK_SCOPE_ALL_BANKS)
        private set
    var wrongBookAdvancedReviewSettingsEnabled by mutableStateOf(true)
        private set
    var rememberWrongBookStateEnabled by mutableStateOf(false)
        private set
    var rememberedWrongBookScopeKey by mutableStateOf("all")
        private set
    var rememberedWrongBookFilter by mutableStateOf("NOT_MASTERED")
        private set
    var rememberedWrongBookSort by mutableStateOf("RECENT_WRONG")
        private set
    private var rememberedWrongBookTypeNames by mutableStateOf(defaultWrongBookTypeNames())
    var rememberedWrongBookReviewCountMode by mutableStateOf("ALL")
        private set
    var rememberedWrongBookCustomCount by mutableStateOf(10)
        private set
    var preferredPracticeQuestionCountMode by mutableStateOf("custom")
        private set
    var preferredPracticeCustomQuestionCount by mutableStateOf(20)
        private set
    var preferredPracticeOrderMode by mutableStateOf("random")
        private set
    private var preferredPracticeTypeNames by mutableStateOf("")
    var preferredPracticeMode by mutableStateOf(PRACTICE_MODE_INSTANT)
        private set
    var preferredPracticeBatchSizeMode by mutableStateOf("10")
        private set
    var preferredPracticeBatchCustomSize by mutableStateOf(10)
        private set
    var rememberExamSettingsEnabled by mutableStateOf(true)
        private set
    var preferredExamQuestionCountMode by mutableStateOf("100")
        private set
    var preferredExamCustomQuestionCount by mutableStateOf(20)
        private set
    var preferredExamDurationMinutes by mutableStateOf(30)
        private set
    var preferredExamGroupMode by mutableStateOf("random")
        private set
    private var preferredExamTypeCountsText by mutableStateOf("")
    private var preferredExamTypeScoresText by mutableStateOf("")
    var startupSplashEnabled by mutableStateOf(true)
        private set
    var darkThemeEnabled by mutableStateOf(false)
        private set
    var cardAnimationEnabled by mutableStateOf(true)
        private set
    var shitiModeEnabled by mutableStateOf(false)
        private set
    var tabletSideNavigationEnabled by mutableStateOf(false)
        private set
    var phoneInkAnnotationsEnabled by mutableStateOf(false)
        private set
    var questionFontSizeMode by mutableStateOf("standard")
        private set
    var optionFontSizeMode by mutableStateOf("standard")
        private set
    var compactOptionsEnabled by mutableStateOf(false)
        private set
    var aiProvider by mutableStateOf("DeepSeek")
        private set
    var aiApiBaseUrl by mutableStateOf("")
        private set
    var aiApiKey by mutableStateOf("")
        private set
    var aiCredentialWarning by mutableStateOf<String?>(null)
        private set
    var aiModelName by mutableStateOf("")
        private set
    var aiRefactorEnabled by mutableStateOf(false)
        private set
    var aiReviewEnabled by mutableStateOf(false)
        private set
    var aiAnalysisEnabled by mutableStateOf(false)
        private set
    var aiAnswerEnabled by mutableStateOf(false)
        private set
    var aiSingleQuestionAnalysisEnabled by mutableStateOf(false)
        private set
    var aiMissingAnswerReferenceEnabled by mutableStateOf(false)
        private set
    var aiOnlyAnomaly by mutableStateOf(true)
        private set
    var aiRequireConfirm by mutableStateOf(true)
        private set
    var aiMaxQuestions by mutableStateOf(20)
        private set
    var aiTimeoutSeconds by mutableStateOf(60)
        private set
    var aiRefactorMaxChars by mutableStateOf(30000)
        private set
    val practiceSessionResults = mutableStateMapOf<String, Boolean>()
    val practiceAnswerResults = mutableStateMapOf<String, StudyQuestionResult>()
    val practiceSequentialProgress = mutableStateMapOf<String, Int>()
    private val practiceReciteSequentialProgress = mutableStateMapOf<String, Int>()
    private val practiceQuestionBankIds = mutableStateMapOf<String, String>()
    private var practiceQuestionSessionKeys by mutableStateOf<List<String>>(emptyList())
    private var practiceStartedAt by mutableStateOf<Long?>(null)
    private var practiceRecordId: String? = null
    private var practiceSessionScopeType: String? = null
    private var practiceSessionScopeName: String? = null
    private var practiceSequentialBankId: String? = null
    private var practiceSequentialStartIndex: Int? = null
    private var practiceSequentialUsesReciteProgress = false
    var practiceOptionShuffleSeed by mutableStateOf(0L)
        private set
    private var practiceSequentialNextIndexAfterComplete: Int? = null

    private var initialized by mutableStateOf(false)
    private var appContext: Context? = null

    var examQuestions by mutableStateOf<List<Question>>(emptyList())
        private set
    var examIndex by mutableStateOf(0)
        private set
    var examDurationSeconds by mutableStateOf(0)
        private set
    var examRemainingSeconds by mutableStateOf(0)
        private set
    var examFinished by mutableStateOf(false)
        private set
    var examSubmissionFailed by mutableStateOf(false)
        private set
    var completedExamRecordId by mutableStateOf<String?>(null)
        private set
    private var pendingExamRecord by mutableStateOf<StudyRecord?>(null)
    var examAutoSubmitted by mutableStateOf(false)
        private set
    var examOptionShuffleSeed by mutableStateOf(0L)
        private set
    var examOptionShuffleSessionEnabled by mutableStateOf(false)
        private set
    val examAnswers = mutableStateMapOf<String, List<String>>()
    private val examQuestionBankIds = mutableStateMapOf<String, String>()
    private val examQuestionBankNames = mutableStateMapOf<String, String>()
    private var examQuestionScores = emptyList<Double>()
    private var examSessionScopeType by mutableStateOf<String?>(null)
    private var examSessionScopeName by mutableStateOf<String?>(null)
    private var examDeadlineElapsedRealtime: Long? = null
    internal var examElapsedRealtime: () -> Long = { SystemClock.elapsedRealtime() }
    internal var examWallClock: () -> Long = { System.currentTimeMillis() }
    var examTypeScores by mutableStateOf(defaultExamTypeScores())
        private set

    fun init(context: Context) {
        if (initialized) return
        recoverPendingCloudRestore(context)
        initialized = true
        appContext = context.applicationContext

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val needsQuestionIdIntegrityMigration =
            prefs.getInt(KEY_QUESTION_ID_INTEGRITY_MIGRATION_VERSION, 0) < QUESTION_ID_INTEGRITY_MIGRATION_VERSION
        val banksJson = prefs.getString(KEY_BANKS, null)
        val restoredBanks = runCatching { parseBanksJson(banksJson) }.getOrDefault(emptyList())
        val restoredWrongBook = runCatching {
            parseWrongBookJson(prefs.getString(KEY_WRONG_BOOK, null))
        }.getOrDefault(emptyList())
        val restoredSlashedQuestions = runCatching {
            parseSlashedQuestionsJson(prefs.getString(KEY_SLASHED_QUESTIONS, null))
        }.getOrDefault(emptyList())
        val restoredFavoriteQuestions = runCatching {
            parseFavoriteQuestionsJson(prefs.getString(KEY_FAVORITE_QUESTIONS, null))
        }.getOrDefault(emptyList())
        val restoredStudyRecords = runCatching {
            parseStudyRecordsJson(prefs.getString(KEY_STUDY_RECORDS, null))
        }.getOrDefault(emptyList())
        val restoredSequentialProgress = runCatching {
            parseSequentialProgressJson(prefs.getString(KEY_PRACTICE_SEQUENTIAL_PROGRESS, null))
        }.getOrDefault(emptyMap())
        val restoredReciteSequentialProgress = runCatching {
            parseSequentialProgressJson(prefs.getString(KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS, null))
        }.getOrDefault(emptyMap())

        banks.clear()
        wrongBook.clear()
        slashedQuestions.clear()
        favoriteQuestions.clear()
        studyRecords.clear()
        practiceSequentialProgress.clear()
        practiceReciteSequentialProgress.clear()

        val restoredBankRepairs = if (needsQuestionIdIntegrityMigration) {
            restoredBanks
                .map(::sanitizeBankWithQuestionIdRepair)
                .filterNot { result ->
                    val bank = result.bank
                    bank.id == "demo-bank" || (bank.name == "示例题库" && bank.questions.isEmpty())
                }
        } else {
            emptyList()
        }
        val sanitizedRestoredBanks = if (needsQuestionIdIntegrityMigration) {
            restoredBankRepairs.map { it.bank }
        } else {
            restoredBanks
                .map(::sanitizeBankWithoutQuestionIdRepair)
                .filterNot { bank ->
                    bank.id == "demo-bank" || (bank.name == "示例题库" && bank.questions.isEmpty())
                }
        }
        val restoredRepairByBankId = restoredBankRepairs
            .filter { it.idChanged }
            .associateBy { it.bank.id }
        val hasQuestionIdRepairs = restoredRepairByBankId.isNotEmpty()
        val migratedWrongBook = if (hasQuestionIdRepairs) {
            migrateWrongEntriesForQuestionIdRepair(restoredWrongBook, restoredRepairByBankId)
        } else {
            restoredWrongBook
        }
        val migratedSlashedQuestions = if (hasQuestionIdRepairs) {
            migrateSlashedEntriesForQuestionIdRepair(restoredSlashedQuestions, restoredRepairByBankId)
        } else {
            restoredSlashedQuestions
        }
        val migratedFavoriteQuestions = if (hasQuestionIdRepairs) {
            migrateFavoriteEntriesForQuestionIdRepair(restoredFavoriteQuestions, restoredRepairByBankId)
        } else {
            restoredFavoriteQuestions
        }
        val migratedStudyRecords = if (hasQuestionIdRepairs) {
            migrateStudyRecordsForQuestionIdRepair(restoredStudyRecords, restoredRepairByBankId)
        } else {
            restoredStudyRecords
        }
        banks.addAll(sanitizedRestoredBanks)
        activeBankId = prefs.getString(KEY_ACTIVE_BANK_ID, sanitizedRestoredBanks.firstOrNull()?.id)
            ?.takeIf { id -> sanitizedRestoredBanks.any { it.id == id } }
            ?: sanitizedRestoredBanks.firstOrNull()?.id
        practiceScopeType = normalizePracticeScopeType(prefs.getString(KEY_PRACTICE_SCOPE_TYPE, PRACTICE_SCOPE_BANK))
        practiceScopeValue = prefs.getString(KEY_PRACTICE_SCOPE_VALUE, activeBankId.orEmpty()).orEmpty()
        ensureValidPracticeScope()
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
            availableBanks = sanitizedRestoredBanks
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
        preferredPracticeBatchCustomSize = prefs.getInt(KEY_PRACTICE_PREFERRED_BATCH_CUSTOM_SIZE, 10).coerceAtLeast(1)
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

        wrongBook.addAll(migratedWrongBook.map(::sanitizeWrongEntry))
        slashedQuestions.addAll(sanitizeSlashedEntries(migratedSlashedQuestions, sanitizedRestoredBanks))
        favoriteQuestions.addAll(sanitizeFavoriteEntries(migratedFavoriteQuestions))
        practiceSequentialProgress.putAll(sanitizeSequentialProgress(restoredSequentialProgress, sanitizedRestoredBanks))
        practiceReciteSequentialProgress.putAll(sanitizeSequentialProgress(restoredReciteSequentialProgress, sanitizedRestoredBanks))
        val repairedStudyRecords = ensureUniqueStudyRecordIds(migratedStudyRecords)
        studyRecords.addAll(repairedStudyRecords)
        val questionIdIntegrityChanged = needsQuestionIdIntegrityMigration && (
            restoredBankRepairs.any { it.idChanged } ||
                migratedWrongBook != restoredWrongBook ||
                migratedSlashedQuestions != restoredSlashedQuestions ||
                migratedFavoriteQuestions != restoredFavoriteQuestions ||
                migratedStudyRecords != restoredStudyRecords
            )
        if (sanitizedRestoredBanks != restoredBanks || questionIdIntegrityChanged || repairedStudyRecords != migratedStudyRecords) persist()
        if (needsQuestionIdIntegrityMigration) {
            prefs.edit()
                .putInt(KEY_QUESTION_ID_INTEGRITY_MIGRATION_VERSION, QUESTION_ID_INTEGRITY_MIGRATION_VERSION)
                .apply()
        }
        restoreExamDraft(prefs)
    }

    fun importBank(
        context: Context,
        name: String,
        questions: List<Question>,
        groupName: String = DEFAULT_BANK_GROUP_NAME
    ) {
        appContext = context.applicationContext
        val cleanGroupName = normalizeBankGroupName(groupName)
        val cleanName = uniqueBankNameInGroup(name.trim().ifBlank { "导入题库" }, cleanGroupName)
        val importedAssetDir = File(context.filesDir, "question_assets/import_json_${System.currentTimeMillis()}").apply { mkdirs() }
        val bank = sanitizeBank(
            QuizBank(
                id = "bank_${System.currentTimeMillis()}",
                name = cleanName,
                questions = questions.map { question ->
                    normalizeImportedQuestionAssets(question, emptyMap(), importedAssetDir)
                },
                groupName = cleanGroupName
            )
        )
        banks += bank
        activeBankId = bank.id
        practiceScopeType = PRACTICE_SCOPE_BANK
        practiceScopeValue = bank.id
        saveSequentialProgressForPracticeExit()
        finishPracticeSessionIfNeeded()
        resetPracticeState()
        resetExam()
        persist()
    }

    fun appendQuestionsToBank(context: Context, bankId: String, newQuestions: List<Question>): Boolean {
        appContext = context.applicationContext
        val bankIndex = banks.indexOfFirst { it.id == bankId }
        if (bankIndex < 0) return false
        val bank = banks[bankIndex]
        val importedAssetDir = File(context.filesDir, "question_assets/import_json_${System.currentTimeMillis()}").apply { mkdirs() }
        val appendedQuestions = sanitizeBank(
            bank.copy(
                questions = bank.questions + newQuestions.map { question ->
                    normalizeImportedQuestionAssets(question, emptyMap(), importedAssetDir)
                }
            )
        ).questions
        banks[bankIndex] = bank.copy(questions = appendedQuestions)
        if (activeBankId == bankId) {
            saveSequentialProgressForPracticeExit()
            finishPracticeSessionIfNeeded()
            resetPracticeState()
            resetExam()
        }
        persist()
        return true
    }

    fun setActiveBank(context: Context, bankId: String) {
        appContext = context.applicationContext
        if (banks.none { it.id == bankId }) return
        activeBankId = bankId
        practiceScopeType = PRACTICE_SCOPE_BANK
        practiceScopeValue = bankId
        // 当前练习和考试使用开场时的题目及来源，切换默认范围只影响下一轮。
        persist()
    }

    fun setPracticeGroupScope(context: Context, groupName: String): Boolean {
        appContext = context.applicationContext
        val cleanGroupName = normalizeBankGroupName(groupName)
        if (banks.none { normalizeBankGroupName(it.groupName) == cleanGroupName }) return false
        practiceScopeType = PRACTICE_SCOPE_GROUP
        practiceScopeValue = cleanGroupName
        // Keep an already-started practice unchanged; this scope is used next time.
        persist()
        return true
    }

    fun setPracticeBankScope(context: Context, bankId: String): Boolean {
        appContext = context.applicationContext
        if (banks.none { it.id == bankId }) return false
        practiceScopeType = PRACTICE_SCOPE_BANK
        practiceScopeValue = bankId
        // Keep an already-started practice unchanged; this scope is used next time.
        persist()
        return true
    }

    /** 详情快捷入口已确认结束旧学习后调用；范围与后续练习/考试使用同一目标。 */
    fun prepareBankStudy(context: Context, bankId: String): Boolean {
        if (banks.none { it.id == bankId }) return false
        if (!PendingQuestionInkSaves.flushAll()) return false
        if (!endPracticeSessionSavingSequentialProgress()) return false
        if (examQuestions.isNotEmpty() && !examFinished) {
            submitExam()
            if (!examFinished) return false
        }
        if (!resetExam()) return false
        return setPracticeBankScope(context, bankId)
    }

    fun deleteBank(context: Context, bankId: String) {
        appContext = context.applicationContext
        val removingBank = banks.firstOrNull { it.id == bankId } ?: return
        val removedGroupName = normalizeBankGroupName(removingBank.groupName)
        val removingActive = activeBankId == bankId
        PendingQuestionInkSaves.discard(bankId)
        banks.removeAll { it.id == bankId }
        wrongBook.removeAll { it.bankId == bankId }
        slashedQuestions.removeAll { it.bankId == bankId }
        favoriteQuestions.removeAll { it.bankId == bankId }
        for (progress in listOf(practiceSequentialProgress, practiceReciteSequentialProgress)) {
            progress.keys.filter { key ->
                val scope = decodeSequentialProgressKey(key)?.first
                scope == bankId || scope == "BANK:$bankId"
            }.forEach { progress.remove(it) }
        }
        studyRecords.removeAll { it.bankId == bankId }
        if (rememberedWrongBookScopeKey == "bank:$bankId") {
            rememberedWrongBookScopeKey = "all"
        }

        if (removingActive || banks.none { it.id == activeBankId }) {
            activeBankId = banks.firstOrNull()?.id
        }
        clampGroupSequentialProgress(removedGroupName)
        ensureValidPracticeScope()
        finishPracticeSessionIfNeeded()
        resetPracticeState()
        resetExam()
        persist()
    }


    fun renameBank(context: Context, bankId: String, newName: String): Boolean {
        val currentGroup = banks.firstOrNull { it.id == bankId }?.groupName ?: DEFAULT_BANK_GROUP_NAME
        return updateBankInfo(context, bankId, currentGroup, newName)
    }

    fun updateBankInfo(context: Context, bankId: String, newGroupName: String, newName: String): Boolean {
        appContext = context.applicationContext
        val index = banks.indexOfFirst { it.id == bankId }
        if (index < 0) return false
        val cleanGroupName = normalizeBankGroupName(newGroupName)
        val cleanName = uniqueBankNameForRename(
            rawName = newName.trim().ifBlank { "未命名题库" },
            groupName = cleanGroupName,
            bankId = bankId
        )
        val current = banks[index]
        val oldGroupName = normalizeBankGroupName(current.groupName)
        banks[index] = current.copy(name = cleanName, groupName = cleanGroupName)
        if (oldGroupName != cleanGroupName) {
            clampGroupSequentialProgress(oldGroupName)
            clampGroupSequentialProgress(cleanGroupName)
        }

        for (i in wrongBook.indices) {
            val entry = wrongBook[i]
            if (entry.bankId == bankId) {
                wrongBook[i] = entry.copy(bankName = cleanName)
            }
        }
        for (i in favoriteQuestions.indices) {
            val entry = favoriteQuestions[i]
            if (entry.bankId == bankId) {
                favoriteQuestions[i] = entry.copy(bankName = cleanName)
            }
        }
        for (i in studyRecords.indices) {
            val record = studyRecords[i]
            val updatedResults = record.questionResults.map { result ->
                if (result.sourceBankId == bankId) result.copy(sourceBankName = cleanName) else result
            }
            if (record.bankId == bankId || updatedResults != record.questionResults) {
                studyRecords[i] = record.copy(
                    bankName = if (record.bankId == bankId) cleanName else record.bankName,
                    questionResults = updatedResults
                )
            }
        }
        if (practiceScopeType == PRACTICE_SCOPE_GROUP && practiceScopeValue == oldGroupName && banks.none { normalizeBankGroupName(it.groupName) == oldGroupName }) {
            fallbackPracticeScopeToActiveBank()
        }
        persist()
        return true
    }

    /** 仅采纳生成时的同一份题目快照，避免旧建议覆盖后续编辑或其他题库中的同 ID 题目。 */
    @Synchronized
    fun updateQuestionIfUnchanged(context: Context, bankId: String, expected: Question, replacement: Question): Boolean {
        if (replacement.id != expected.id || expected.version == Int.MAX_VALUE) return false
        val bankIndex = banks.indexOfFirst { it.id == bankId }
        if (bankIndex < 0) return false
        val bank = banks[bankIndex]
        val questionIndex = bank.questions.indexOfFirst { it.id == expected.id }
        if (questionIndex < 0 || bank.questions[questionIndex] != expected) return false

        val updated = replacement.copy(version = expected.version + 1)
        val hasContentChanges = replacement.copy(
            analysis = expected.analysis,
            difficulty = expected.difficulty,
            knowledgePoints = expected.knowledgePoints,
            tags = expected.tags,
            reviewStatus = expected.reviewStatus,
            aiConfidence = expected.aiConfidence,
            warnings = expected.warnings,
            version = expected.version
        ) != expected
        if (hasContentChanges) {
            // 题干、选项、答案等改变时，沿用原生编辑流程，使旧作答结果失效。
            val affectsPractice = practiceQuestions.indices.any { index ->
                practiceQuestions[index].id == expected.id && bankForPracticeIndex(index)?.id == bankId
            }
            val affectsExam = examQuestions.indices.any { index ->
                examQuestions[index].id == expected.id && bankForExamQuestion(index)?.id == bankId
            }
            if (!updateQuestion(context, bankId, updated)) return false
            // 跨题库/同组会话的来源库可以与 activeBankId 不同。
            if (affectsPractice && practiceQuestions.isNotEmpty()) {
                saveSequentialProgressForPracticeExit()
                finishPracticeSessionIfNeeded()
                resetPracticeState()
            }
            if (affectsExam && examQuestions.isNotEmpty()) resetExam()
            val stored = banks[bankIndex].questions[questionIndex]
            for (index in favoriteQuestions.indices) {
                val entry = favoriteQuestions[index]
                if (entry.bankId == bankId && entry.question.id == expected.id) {
                    favoriteQuestions[index] = entry.copy(question = stored)
                }
            }
            persist()
            return true
        }

        appContext = context.applicationContext
        banks[bankIndex] = bank.copy(questions = bank.questions.toMutableList().also { it[questionIndex] = updated })
        practiceQuestions = practiceQuestions.mapIndexed { index, question ->
            if (question.id == expected.id && bankForPracticeIndex(index)?.id == bankId) updated else question
        }
        practiceAnswerResults.keys.toList().forEach { sessionKey ->
            val entry = practiceAnswerResults[sessionKey]
            if (entry?.question?.id == expected.id && practiceQuestionBankIds[sessionKey] == bankId) {
                practiceAnswerResults[sessionKey] = entry.copy(question = updated)
            }
        }
        if (currentPracticeSourceBank()?.id == bankId) {
            practiceLastResult = practiceLastResult?.let { entry ->
                if (entry.question.id == expected.id) entry.copy(question = updated) else entry
            }
        }
        examQuestions = examQuestions.mapIndexed { index, question ->
            if (question.id == expected.id && bankForExamQuestion(index)?.id == bankId) updated else question
        }
        for (index in wrongBook.indices) {
            val entry = wrongBook[index]
            if (entry.bankId == bankId && entry.question.id == expected.id) wrongBook[index] = entry.copy(question = updated)
        }
        for (index in favoriteQuestions.indices) {
            val entry = favoriteQuestions[index]
            if (entry.bankId == bankId && entry.question.id == expected.id) favoriteQuestions[index] = entry.copy(question = updated)
        }
        persist()
        return true
    }

    /** 变式题另存新库；保持当前活动题库、练习答案和考试成绩。 */
    fun saveAiVariantBank(context: Context, sourceBankId: String, questions: List<Question>): Boolean {
        val sourceBank = banks.firstOrNull { it.id == sourceBankId } ?: return false
        if (questions.size !in 1..3 || questions.any { it.id.isBlank() || it.question.isBlank() } ||
            questions.map { it.id }.distinct().size != questions.size) return false
        appContext = context.applicationContext
        val groupName = normalizeBankGroupName(sourceBank.groupName)
        val bank = QuizBank(
            id = "ai_variants_${UUID.randomUUID()}",
            name = uniqueBankNameInGroup("AI 变式 · ${sourceBank.name}", groupName),
            questions = questions.map(::sanitizeQuestion),
            groupName = groupName
        )
        banks += bank
        persist()
        return true
    }

    fun updateQuestion(context: Context, bankId: String, updatedQuestion: Question): Boolean {
        appContext = context.applicationContext
        val bankIndex = banks.indexOfFirst { it.id == bankId }
        if (bankIndex < 0) return false
        val bank = banks[bankIndex]
        val questionIndex = bank.questions.indexOfFirst { it.id == updatedQuestion.id }
        if (questionIndex < 0) return false

        val cleanQuestion = sanitizeQuestion(updatedQuestion)
        val updatedQuestions = bank.questions.toMutableList().also { it[questionIndex] = cleanQuestion }
        banks[bankIndex] = bank.copy(questions = updatedQuestions)

        for (i in wrongBook.indices) {
            val entry = wrongBook[i]
            if (entry.bankId == bankId && entry.question.id == cleanQuestion.id) {
                wrongBook[i] = entry.copy(
                    bankName = banks[bankIndex].name,
                    question = cleanQuestion
                )
            }
        }

        if (activeBankId == bankId) {
            saveSequentialProgressForPracticeExit()
            finishPracticeSessionIfNeeded()
            resetPracticeState()
            resetExam()
        }
        persist()
        return true
    }

    fun replaceBankQuestions(context: Context, bankId: String, questions: List<Question>): Boolean {
        appContext = context.applicationContext
        val bankIndex = banks.indexOfFirst { it.id == bankId }
        if (bankIndex < 0) return false

        val bank = banks[bankIndex]
        if (activeBankId == bankId) {
            saveSequentialProgressForPracticeExit()
        }
        val cleanQuestions = sanitizeBank(bank.copy(questions = questions)).questions
        val remainingIds = cleanQuestions.map { it.id }.toSet()
        bank.questions.filter { it.id !in remainingIds }.forEach { PendingQuestionInkSaves.discard(bankId, it.id) }
        banks[bankIndex] = bank.copy(questions = cleanQuestions)

        val questionById = cleanQuestions.associateBy { it.id }
        for (i in wrongBook.indices.reversed()) {
            val entry = wrongBook[i]
            if (entry.bankId == bankId) {
                val updatedQuestion = questionById[entry.question.id]
                if (updatedQuestion == null) {
                    wrongBook.removeAt(i)
                } else {
                    wrongBook[i] = entry.copy(
                        bankName = banks[bankIndex].name,
                        question = updatedQuestion
                    )
                }
            }
        }
        for (i in favoriteQuestions.indices.reversed()) {
            val entry = favoriteQuestions[i]
            if (entry.bankId != bankId) continue
            val updatedQuestion = questionById[entry.question.id]
            if (updatedQuestion == null) {
                favoriteQuestions.removeAt(i)
            } else {
                favoriteQuestions[i] = entry.copy(
                    bankName = banks[bankIndex].name,
                    question = updatedQuestion
                )
            }
        }
        val validQuestionKeys = cleanQuestions.map(::questionKey).toSet()
        slashedQuestions.removeAll { it.bankId == bankId && it.questionKey !in validQuestionKeys }
        for (progress in listOf(practiceSequentialProgress, practiceReciteSequentialProgress)) {
            val legacy = progress.remove(bankId)
            if (legacy != null && "BANK:$bankId" !in progress) progress["BANK:$bankId"] = legacy
        }
        clampSequentialProgressInScope("BANK:$bankId", activePracticePoolQuestions(banks[bankIndex]))
        clampGroupSequentialProgress(bank.groupName)

        if (activeBankId == bankId) {
            finishPracticeSessionIfNeeded()
            resetPracticeState()
            resetExam()
        }
        persist()
        return true
    }

    fun deleteQuestion(context: Context, bankId: String, questionId: String): Boolean {
        appContext = context.applicationContext
        val bank = banks.firstOrNull { it.id == bankId } ?: return false
        val updatedQuestions = bank.questions.filterNot { it.id == questionId }
        if (updatedQuestions.size == bank.questions.size) return false
        return replaceBankQuestions(context, bankId, updatedQuestions)
    }

    fun activeBank(): QuizBank? = banks.firstOrNull { it.id == activeBankId } ?: banks.firstOrNull()

    fun isGroupPracticeScope(): Boolean = practiceScopeType == PRACTICE_SCOPE_GROUP

    fun currentPracticeScopeKey(): String {
        ensureValidPracticeScope()
        return if (practiceScopeType == PRACTICE_SCOPE_GROUP) {
            "GROUP:${normalizeBankGroupName(practiceScopeValue)}"
        } else {
            "BANK:${currentPracticeScopeBank()?.id.orEmpty()}"
        }
    }

    fun currentPracticeScopeLabel(): String {
        ensureValidPracticeScope()
        return if (practiceScopeType == PRACTICE_SCOPE_GROUP) {
            normalizeBankGroupName(practiceScopeValue)
        } else {
            currentPracticeScopeBank()?.name ?: "当前题库"
        }
    }

    fun currentPracticeScopeSummary(): String {
        val scopeBanks = currentPracticeScopeBanks()
        val total = scopeBanks.sumOf { bank -> bank.questions.count { !isQuestionSlashed(bank.id, it) } }
        return if (practiceScopeType == PRACTICE_SCOPE_GROUP) {
            "${scopeBanks.size} 个题库 · $total 题"
        } else {
            "$total 题"
        }
    }

    fun currentPracticeScopeBanks(): List<QuizBank> {
        ensureValidPracticeScope()
        return if (practiceScopeType == PRACTICE_SCOPE_GROUP) {
            val cleanGroup = normalizeBankGroupName(practiceScopeValue)
            banks.filter { normalizeBankGroupName(it.groupName) == cleanGroup }
        } else {
            listOfNotNull(currentPracticeScopeBank())
        }
    }

    private fun currentPracticeScopeBank(): QuizBank? {
        val scoped = banks.firstOrNull { it.id == practiceScopeValue }
        return scoped ?: activeBank()
    }

    fun activePracticePoolSources(bank: QuizBank? = null): List<PracticeQuestionSource> {
        val scopeBanks = bank?.let(::listOf) ?: currentPracticeScopeBanks()
        return scopeBanks.flatMap { sourceBank ->
            sourceBank.questions
                .filterNot { isQuestionSlashed(sourceBank.id, it) }
                .map { question ->
                    PracticeQuestionSource(
                        bankId = sourceBank.id,
                        bankName = sourceBank.name,
                        groupName = normalizeBankGroupName(sourceBank.groupName),
                        question = question
                    )
                }
        }
    }

    fun currentPracticeQuestion(): Question? {
        val questions = activePracticeQuestions()
        if (questions.isEmpty()) return null
        val minIndex = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchStartIndex() else 0
        val maxIndex = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchEndIndex() else questions.lastIndex
        val safeIndex = practiceIndex.coerceIn(minIndex, maxIndex)
        if (safeIndex != practiceIndex) practiceIndex = safeIndex
        return questions[safeIndex]
    }

    fun currentPracticeSessionKey(): String? = practiceSessionKeyAt(practiceIndex)

    fun practiceSessionKeyAt(index: Int): String? = practiceQuestionSessionKeys.getOrNull(index)

    fun currentPracticeSourceBank(): QuizBank? = bankForPracticeIndex(practiceIndex)

    fun currentPracticeInkBankId(): String? = currentPracticeSessionKey()?.let(practiceQuestionBankIds::get)
        ?.takeIf { bankId -> banks.any { it.id == bankId } }

    fun canSlashCurrentPracticeQuestion(): Boolean {
        if (!practiceSlashEnabled || currentPracticeQuestion() == null) return false
        return practiceSourceLabel !in setOf("错题本", "今日复习", "收藏夹")
    }

    fun activePracticeQuestions(): List<Question> {
        return practiceQuestions.ifEmpty { activePracticePoolQuestions() }
    }

    fun activePracticePoolQuestions(bank: QuizBank? = null): List<Question> {
        return activePracticePoolSources(bank).map { it.question }
    }

    fun practiceAvailableQuestionCount(bank: QuizBank? = null): Int = activePracticePoolSources(bank).size

    fun sequentialPracticeProgressValue(progressKey: String, reciteMode: Boolean = practiceReciteModeEnabled): Int {
        val progress = if (reciteMode) practiceReciteSequentialProgress else practiceSequentialProgress
        return (progress[progressKey] ?: 0).coerceAtLeast(0)
    }

    fun sequentialPracticeProgressIndex(
        bank: QuizBank? = null,
        allowedTypes: Set<QuestionType> = QuestionType.values().toSet(),
        reciteMode: Boolean = practiceReciteModeEnabled
    ): Int {
        val sourceSize = sequentialPracticeSource(bank, allowedTypes).size
        if (sourceSize <= 0) return 0
        val progressKey = sequentialProgressKey(bank, allowedTypes)
        return sequentialPracticeProgressValue(progressKey, reciteMode).coerceIn(0, sourceSize - 1)
    }

    fun sequentialPracticeRangePreview(
        questionCount: Int,
        allowedTypes: Set<QuestionType>,
        startMode: String = SEQUENTIAL_START_LAST,
        customStartNumber: Int = 1,
        bank: QuizBank? = null,
        reciteMode: Boolean = practiceReciteModeEnabled
    ): Pair<Int, Int>? {
        val source = sequentialPracticeSource(bank, allowedTypes)
        if (source.isEmpty()) return null
        val startIndex = resolveSequentialPracticeStartIndex(
            progressKey = sequentialProgressKey(bank, allowedTypes),
            sourceSize = source.size,
            startMode = startMode,
            customStartNumber = customStartNumber,
            reciteMode = reciteMode
        )
        val count = questionCount.coerceIn(1, source.size)
        val endIndex = (startIndex + count - 1).coerceAtMost(source.lastIndex)
        return (startIndex + 1) to (endIndex + 1)
    }

    fun startSequentialPracticeSession(
        questionCount: Int,
        allowedTypes: Set<QuestionType>,
        startMode: String = SEQUENTIAL_START_LAST,
        customStartNumber: Int = 1,
        practiceMode: String = PRACTICE_MODE_INSTANT,
        batchGroupSize: Int = preferredPracticeBatchGroupSize()
    ): Boolean {
        val source = sequentialPracticeSource(null, allowedTypes)
        if (source.isEmpty()) return false
        val progressKey = sequentialProgressKey(null, allowedTypes)
        val useReciteProgress = practiceReciteModeEnabled
        val startIndex = resolveSequentialPracticeStartIndex(
            progressKey = progressKey,
            sourceSize = source.size,
            startMode = startMode,
            customStartNumber = customStartNumber,
            reciteMode = useReciteProgress
        )
        val count = questionCount.coerceIn(1, source.size)
        val selectedSources = source.drop(startIndex).take(count)
        if (selectedSources.isEmpty()) return false
        val started = startPracticeSession(
            questionCount = selectedSources.size,
            allowedTypes = allowedTypes.ifEmpty { objectiveQuestionTypes() },
            sourceItems = selectedSources,
            sourceLabel = currentPracticeScopeLabel(),
            randomize = false,
            practiceMode = practiceMode,
            batchGroupSize = batchGroupSize.coerceIn(1, selectedSources.size),
            sessionScopeType = practiceScopeType,
            sessionScopeName = currentPracticeScopeLabel()
        )
        if (started) {
            val nextIndex = startIndex + selectedSources.size
            practiceSequentialBankId = progressKey
            practiceSequentialStartIndex = startIndex
            practiceSequentialUsesReciteProgress = useReciteProgress
            practiceSequentialNextIndexAfterComplete = if (nextIndex >= source.size) 0 else nextIndex
        }
        return started
    }

    fun resetSequentialPracticeProgress(
        context: Context,
        bankId: String = "",
        reciteMode: Boolean = practiceReciteModeEnabled
    ) {
        appContext = context.applicationContext
        val scope = if (bankId.isNotBlank()) "BANK:$bankId" else currentPracticeScopeKey()
        val progress = if (reciteMode) practiceReciteSequentialProgress else practiceSequentialProgress
        progress.keys.filter { decodeSequentialProgressKey(it)?.first == scope }.forEach { progress.remove(it) }
        persist()
    }

    private fun sequentialPracticeSource(bank: QuizBank?, allowedTypes: Set<QuestionType>): List<PracticeQuestionSource> {
        val selectedTypes = allowedTypes.ifEmpty { objectiveQuestionTypes() }
        return activePracticePoolSources(bank).filter { it.question.type in selectedTypes }
    }

    private fun sequentialProgressKey(bank: QuizBank?, allowedTypes: Set<QuestionType>): String {
        val scope = bank?.let { "BANK:${it.id}" } ?: currentPracticeScopeKey()
        val availableTypes = activePracticePoolSources(bank).mapTo(mutableSetOf()) { it.question.type }
        val types = availableTypes.intersect(allowedTypes.ifEmpty { objectiveQuestionTypes() })
        // 旧版没有记录筛选条件，将它的进度留给完整题池。
        return encodeSequentialProgressKey(scope, types.takeUnless { it.isEmpty() || it == availableTypes })
    }

    private fun encodeSequentialProgressKey(scope: String, types: Set<QuestionType>?): String {
        if (types == null) return scope
        return SEQUENTIAL_FILTER_KEY_PREFIX + types.map { it.name }.sorted().joinToString(",") + ":" + scope
    }

    private fun decodeSequentialProgressKey(key: String): Pair<String, Set<QuestionType>?>? {
        if (!key.startsWith(SEQUENTIAL_FILTER_KEY_PREFIX)) return key to null
        val parts = key.removePrefix(SEQUENTIAL_FILTER_KEY_PREFIX).split(':', limit = 2)
        val scope = parts.getOrNull(1) ?: return null
        if (!scope.startsWith("BANK:") && !scope.startsWith("GROUP:")) return null
        val types = parts.first().split(',').map { name ->
            QuestionType.entries.firstOrNull { it.name == name } ?: return null
        }.toSet()
        return scope to types
    }

    private fun resolveSequentialPracticeStartIndex(
        progressKey: String,
        sourceSize: Int,
        startMode: String,
        customStartNumber: Int,
        reciteMode: Boolean
    ): Int {
        if (sourceSize <= 0) return 0
        return when (startMode) {
            SEQUENTIAL_START_FIRST -> 0
            SEQUENTIAL_START_CUSTOM -> (customStartNumber - 1).coerceIn(0, sourceSize - 1)
            else -> sequentialPracticeProgressValue(progressKey, reciteMode).coerceIn(0, sourceSize - 1)
        }
    }

    fun startPracticeSession(
        questionCount: Int,
        allowedTypes: Set<QuestionType>,
        sourceQuestions: List<Question>? = null,
        sourceLabel: String = "",
        randomize: Boolean = true,
        practiceMode: String = PRACTICE_MODE_INSTANT,
        batchGroupSize: Int = preferredPracticeBatchGroupSize(),
        sourceBankIds: Map<String, String>? = null,
        sourceItems: List<PracticeQuestionSource>? = null,
        sessionScopeType: String? = null,
        sessionScopeName: String? = null
    ): Boolean {
        if (!PendingQuestionInkSaves.flushAll()) return false
        val selectedTypes = allowedTypes.ifEmpty { objectiveQuestionTypes() }
        val fallbackBank = activeBank()
        val rawItems = when {
            sourceItems != null -> sourceItems
            sourceQuestions != null -> sourceQuestions.map { question ->
                val bankId = sourceBankIds?.get(question.id) ?: fallbackBank?.id.orEmpty()
                val bank = banks.firstOrNull { it.id == bankId } ?: fallbackBank
                PracticeQuestionSource(
                    bankId = bank?.id.orEmpty(),
                    bankName = bank?.name.orEmpty(),
                    groupName = normalizeBankGroupName(bank?.groupName),
                    question = question
                )
            }
            else -> activePracticePoolSources()
        }
        val filteredItems = rawItems.filter { it.question.type in selectedTypes }.map { item ->
            // 集合入口可能在冲刷前已捕获题目，保留原题内容并刷新刚保存的笔迹。
            val latest = banks.firstOrNull { it.id == item.bankId }?.questions?.firstOrNull { it.id == item.question.id }
            if (latest == null) item else item.copy(question = item.question.copy(inkStrokes = latest.inkStrokes))
        }
        if (filteredItems.isEmpty()) return false
        val replacedSequentialProgressSaved = saveSequentialProgressForPracticeExit()
        val hadReplacedAnswers = practiceAnswerResults.isNotEmpty()
        finishPracticeSessionIfNeeded(advanceSequentialProgress = false)
        if (replacedSequentialProgressSaved && !hadReplacedAnswers) persist()
        val count = questionCount.coerceIn(1, filteredItems.size)
        val selectedItems = if (randomize) {
            val randomizedItems = if (practicePreferUnseenEnabled) {
                val practicedKeys = practicedQuestionKeys()
                val (unseenItems, seenItems) = filteredItems.partition { item ->
                    practiceHistoryKey(item.bankId, item.question.id) !in practicedKeys
                }
                unseenItems.shuffled() + seenItems.shuffled()
            } else {
                filteredItems.shuffled()
            }
            randomizedItems.take(count)
        } else {
            filteredItems.take(count)
        }
        practiceQuestions = selectedItems.map { it.question }
        practiceQuestionSessionKeys = buildPracticeSessionKeys(selectedItems)
        practiceSourceLabel = sourceLabel.ifBlank { currentPracticeScopeLabel() }
        practiceIndex = 0
        selectedAnswer = emptyList()
        practiceLastResult = null
        this.practiceMode = normalizePracticeMode(practiceMode)
        practiceBatchSubmitted = false
        practiceBatchGroupSize = batchGroupSize.coerceIn(1, count)
        practiceBatchGroupStartIndex = 0
        practiceBatchSubmittedSize = 0
        practiceBatchGroupOrdinal = 0
        practiceSessionResults.clear()
        practiceAnswerResults.clear()
        practiceDraftAnswers.clear()
        practiceQuestionBankIds.clear()
        practiceOptionShuffleSeed = System.currentTimeMillis()
        selectedItems.forEachIndexed { index, item ->
            val sessionKey = practiceQuestionSessionKeys[index]
            if (item.bankId.isNotBlank()) practiceQuestionBankIds[sessionKey] = item.bankId
        }
        practiceSessionScopeType = when {
            !sessionScopeType.isNullOrBlank() -> normalizePracticeScopeType(sessionScopeType)
            sourceItems == null && sourceQuestions == null -> practiceScopeType
            else -> null
        }
        practiceSessionScopeName = sessionScopeName?.takeIf { it.isNotBlank() } ?: when {
            practiceSessionScopeType == PRACTICE_SCOPE_GROUP -> {
                if (sourceItems == null && sourceQuestions == null) currentPracticeScopeLabel() else practiceSourceLabel
            }
            selectedItems.map { it.bankId }.distinct().size == 1 -> selectedItems.firstOrNull()?.bankName
            else -> practiceSourceLabel
        }
        practiceStartedAt = System.currentTimeMillis()
        practiceRecordId = "practice_${UUID.randomUUID()}"
        practiceSequentialBankId = null
        practiceSequentialStartIndex = null
        practiceSequentialUsesReciteProgress = false
        practiceSequentialNextIndexAfterComplete = null
        return true
    }

    private fun practiceHistoryKey(bankId: String, questionId: String): String = "$bankId#$questionId"

    private fun practicedQuestionKeys(): Set<String> = buildSet {
        studyRecords.forEach { record ->
            record.questionResults.forEach resultLoop@{ result ->
                val sourceBankId = result.sourceBankId?.takeIf { it.isNotBlank() }
                    ?: record.bankId?.takeIf { it.isNotBlank() }
                    ?: return@resultLoop
                add(practiceHistoryKey(sourceBankId, result.question.id))
            }
        }
    }

    private fun buildPracticeSessionKeys(items: List<PracticeQuestionSource>): List<String> {
        val occurrences = mutableMapOf<String, Int>()
        return items.map { item ->
            val base = "${item.bankId}#${item.question.id}"
            val occurrence = occurrences.getOrDefault(base, 0)
            occurrences[base] = occurrence + 1
            if (occurrence == 0) base else "$base#$occurrence"
        }
    }

    fun startWrongBookPractice(
        entries: List<WrongQuestionEntry> = reviewDueWrongEntries(),
        includeMastered: Boolean = false,
        sourceLabel: String = "错题本"
    ): Boolean {
        val selectedEntries = entries
            .filter { includeMastered || it.status != WrongStatus.MASTERED.label }
            .filterNot { isQuestionSlashed(it.bankId, it.question) }
        val sourceItems = selectedEntries
            .distinctBy { it.bankId + "#" + it.question.id }
            .map { entry ->
                PracticeQuestionSource(
                    bankId = entry.bankId,
                    bankName = entry.bankName,
                    groupName = banks.firstOrNull { it.id == entry.bankId }?.groupName ?: DEFAULT_BANK_GROUP_NAME,
                    question = entry.question
                )
            }
        if (sourceItems.isEmpty()) return false
        return startPracticeSession(
            questionCount = sourceItems.size,
            allowedTypes = QuestionType.values().toSet(),
            sourceItems = sourceItems,
            sourceLabel = sourceLabel,
            randomize = false
        )
    }

    fun startTodayWrongBookReview(): Boolean {
        val entries = todayWrongBookSmartReviewEntries()
        if (entries.isEmpty()) return false
        return startWrongBookPractice(
            entries = entries,
            includeMastered = true,
            sourceLabel = "今日复习"
        )
    }

    /** 旧调用入口仅解析仍在场的来源；界面回调应使用显式题库 ID 的重载。 */
    fun saveQuestionInkAnnotations(question: Question, strokes: List<InkStroke>, fromExam: Boolean): Boolean {
        val examQuestionIndex = if (fromExam) examQuestions.indexOfFirst { it === question }.takeIf { it >= 0 }
            ?: examQuestions.indexOfFirst { it == question } else -1
        if (fromExam && examQuestionIndex < 0) return false
        val bank = if (fromExam) {
            bankForExamQuestion(examQuestionIndex)
        } else if (practiceQuestions.getOrNull(practiceIndex) === question) {
            bankForPracticeIndex(practiceIndex)
        } else {
            val index = practiceQuestions.indexOfFirst { it === question }.takeIf { it >= 0 }
                ?: practiceQuestions.indexOfFirst { it == question }.takeIf { it >= 0 }
            index?.let(::bankForPracticeIndex)
                ?: banks.filter { candidate -> candidate.questions.any { it === question } }.singleOrNull()
        }
        val bankId = bank?.id ?: return false
        return saveQuestionInkAnnotations(bankId, question, strokes)
    }

    /** 来源随控制器捕获，切题、结束或清除会话后也不会回退到活动题库。 */
    fun saveQuestionInkAnnotations(bankId: String, question: Question, strokes: List<InkStroke>): Boolean {
        if (!InkGeometry.withinLimits(strokes)) return false
        val bankIndex = banks.indexOfFirst { it.id == bankId }
        if (bankIndex < 0) return false
        val questionIndex = banks[bankIndex].questions.indexOfFirst { it.id == question.id }
        if (questionIndex < 0) return false
        val updated = banks[bankIndex].questions[questionIndex].copy(inkStrokes = strokes)
        banks[bankIndex] = banks[bankIndex].copy(
            questions = banks[bankIndex].questions.toMutableList().also { it[questionIndex] = updated }
        )
        practiceQuestions = practiceQuestions.mapIndexed { index, existing ->
            val sourceId = practiceSessionKeyAt(index)?.let { practiceQuestionBankIds[it] }
            if (existing.id == question.id && sourceId == bankId) updated else existing
        }
        practiceAnswerResults.keys.toList().forEach { sessionKey ->
            val result = practiceAnswerResults[sessionKey]
            if (practiceQuestionBankIds[sessionKey] == bankId && result?.question?.id == question.id) {
                practiceAnswerResults[sessionKey] = result.copy(question = updated)
            }
        }
        examQuestions = examQuestions.mapIndexed { index, existing ->
            val sourceId = examAnswerKeyAt(index)?.let(examQuestionBankIds::get)
            if (existing.id == question.id && sourceId == bankId) updated else existing
        }
        for (index in wrongBook.indices) {
            val entry = wrongBook[index]
            if (entry.bankId == bankId && entry.question.id == question.id) {
                wrongBook[index] = entry.copy(question = updated)
            }
        }
        for (index in favoriteQuestions.indices) {
            val entry = favoriteQuestions[index]
            if (entry.bankId == bankId && entry.question.id == question.id) {
                favoriteQuestions[index] = entry.copy(question = updated)
            }
        }
        // Ink edits are debounced by the controller; do not block the UI thread on disk I/O.
        return runCatching {
            val context = appContext ?: return false
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_BANKS, banksToJson(banks))
                .putString(KEY_WRONG_BOOK, wrongBookToJson(wrongBook))
                .putString(KEY_FAVORITE_QUESTIONS, favoriteQuestionsToJson(favoriteQuestions))
                .apply()
            scheduleDatabaseMirror(context)
            true
        }.getOrDefault(false)
    }

    fun currentPracticeQuestionForEditing(): Question? {
        if (practiceQuestions.isEmpty()) return null
        val current = currentPracticeQuestion() ?: return null
        return currentPracticeSourceBank()?.questions?.firstOrNull { it.id == current.id }
    }

    fun updateCurrentPracticeQuestion(updated: Question): Boolean {
        if (practiceQuestions.isEmpty()) return false
        val current = currentPracticeQuestion() ?: return false
        val targetBank = currentPracticeSourceBank() ?: return false
        val bankIndex = banks.indexOfFirst { it.id == targetBank.id }
        if (bankIndex < 0) return false
        val questionIndex = banks[bankIndex].questions.indexOfFirst { it.id == current.id }
        if (questionIndex < 0) return false

        val sanitizedUpdated = sanitizeQuestion(
            updated.copy(
                id = current.id,
                number = current.number,
                type = current.type,
                category = current.category,
                images = current.images,
                score = current.score
            )
        )

        val updatedQuestions = banks[bankIndex].questions.toMutableList()
        updatedQuestions[questionIndex] = sanitizedUpdated
        banks[bankIndex] = banks[bankIndex].copy(questions = updatedQuestions)

        val currentIndex = practiceIndex.coerceIn(0, practiceQuestions.lastIndex)
        val currentSessionKey = practiceSessionKeyAt(currentIndex).orEmpty()
        val submitted = practiceAnswerResults[currentSessionKey]
        val changesQuestion = sanitizedUpdated.copy(analysis = current.analysis) != current
        if (!changesQuestion || submitted == null) {
            practiceQuestions = practiceQuestions.toMutableList().also { it[currentIndex] = sanitizedUpdated }
        }
        val mappedBankId = practiceQuestionBankIds[currentSessionKey] ?: targetBank.id
        for (index in wrongBook.indices) {
            val entry = wrongBook[index]
            if (entry.bankId == mappedBankId && entry.question.id == current.id) {
                wrongBook[index] = entry.copy(
                    bankName = banks[bankIndex].name,
                    question = sanitizedUpdated
                )
            }
        }
        for (index in favoriteQuestions.indices) {
            val entry = favoriteQuestions[index]
            if (entry.bankId == mappedBankId && entry.question.id == current.id) {
                favoriteQuestions[index] = entry.copy(
                    bankName = banks[bankIndex].name,
                    question = sanitizedUpdated
                )
            }
        }

        if (!changesQuestion) {
            if (submitted != null) practiceAnswerResults[currentSessionKey] = submitted.copy(question = sanitizedUpdated)
            if (practiceLastResult?.question?.id == current.id) {
                practiceLastResult = practiceLastResult?.copy(question = sanitizedUpdated)
            }
        } else if (submitted == null) {
            practiceDraftAnswers.remove(currentSessionKey)
            selectedAnswer = emptyList()
        }
        // 已交的作答和判分属于作答当时的题目，实质修改只应用到后续练习。
        persist()
        return true
    }

    fun updateCurrentPracticeQuestionAnalysis(analysis: String): Boolean {
        val normalizedAnalysis = normalizeJsonMultilineText(analysis).trim()
        if (normalizedAnalysis.isBlank()) return false
        val current = currentPracticeQuestion() ?: return false
        val targetBank = bankForPracticeQuestion(current) ?: return false
        val bankIndex = banks.indexOfFirst { it.id == targetBank.id }
        if (bankIndex < 0) return false
        val questionIndex = banks[bankIndex].questions.indexOfFirst { it.id == current.id }
        if (questionIndex < 0) return false

        val sourceQuestion = banks[bankIndex].questions[questionIndex]
        val updatedQuestion = sanitizeQuestion(sourceQuestion.copy(analysis = normalizedAnalysis))
        val updatedQuestions = banks[bankIndex].questions.toMutableList()
        updatedQuestions[questionIndex] = updatedQuestion
        banks[bankIndex] = banks[bankIndex].copy(questions = updatedQuestions)

        practiceQuestions = practiceQuestions.mapIndexed { index, practiceQuestion ->
            val sessionKey = practiceSessionKeyAt(index).orEmpty()
            val sourceBankId = practiceQuestionBankIds[sessionKey] ?: targetBank.id
            if (sourceBankId == targetBank.id && practiceQuestion.id == current.id) {
                updatedQuestion
            } else {
                practiceQuestion
            }
        }

        practiceQuestionSessionKeys.forEach { sessionKey ->
            val sourceBankId = practiceQuestionBankIds[sessionKey] ?: targetBank.id
            val existing = practiceAnswerResults[sessionKey]
            if (sourceBankId == targetBank.id && existing?.question?.id == current.id) {
                practiceAnswerResults[sessionKey] = existing.copy(question = updatedQuestion)
            }
        }
        practiceLastResult = practiceLastResult?.let { existing ->
            if (existing.question.id == current.id) existing.copy(question = updatedQuestion) else existing
        }

        for (index in wrongBook.indices) {
            val entry = wrongBook[index]
            if (entry.bankId == targetBank.id && entry.question.id == current.id) {
                wrongBook[index] = entry.copy(
                    bankName = banks[bankIndex].name,
                    question = updatedQuestion
                )
            }
        }
        for (index in favoriteQuestions.indices) {
            val entry = favoriteQuestions[index]
            if (entry.bankId == targetBank.id && entry.question.id == current.id) {
                favoriteQuestions[index] = entry.copy(
                    bankName = banks[bankIndex].name,
                    question = updatedQuestion
                )
            }
        }

        persist()
        return true
    }

    fun completePracticeSession(): Boolean {
        if (!PendingQuestionInkSaves.flushAll()) return false
        val progressSaved = syncSequentialProgressFromSession(completing = true)
        val hadResults = practiceAnswerResults.isNotEmpty()
        finishPracticeSessionIfNeeded(advanceSequentialProgress = true)
        resetPracticeState()
        if (progressSaved && !hadResults) persist()
        return true
    }

    fun endPracticeSession(): Boolean = endPracticeSessionSavingSequentialProgress()

    fun canSaveSequentialProgressOnPracticeExit(): Boolean {
        return practiceQuestions.isNotEmpty() &&
            practiceSequentialBankId != null &&
            practiceSequentialStartIndex != null
    }

    fun endPracticeSessionSavingSequentialProgress(): Boolean {
        if (!PendingQuestionInkSaves.flushAll()) return false
        val progressSaved = saveSequentialProgressForPracticeExit()
        val hadResults = practiceAnswerResults.isNotEmpty()
        finishPracticeSessionIfNeeded(advanceSequentialProgress = false)
        resetPracticeState()
        if (progressSaved && !hadResults) persist()
        return true
    }

    fun nextQuestion() {
        val questions = activePracticeQuestions()
        if (questions.isEmpty()) return
        val maxIndex = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchEndIndex() else questions.lastIndex
        practiceIndex = (practiceIndex + 1).coerceAtMost(maxIndex)
        restorePracticeSelectionForCurrentQuestion()
        syncSequentialProgressFromSession(commitToPrefs = true)
    }

    fun previousQuestion() {
        val questions = activePracticeQuestions()
        if (questions.isEmpty()) return
        val minIndex = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchStartIndex() else 0
        practiceIndex = (practiceIndex - 1).coerceAtLeast(minIndex)
        restorePracticeSelectionForCurrentQuestion()
        syncSequentialProgressFromSession(commitToPrefs = true)
    }

    fun openWrongQuestion(entry: WrongQuestionEntry) {
        val bank = banks.firstOrNull { it.id == entry.bankId } ?: return
        val index = bank.questions.indexOfFirst { it.id == entry.question.id }
        if (index >= 0) {
            activeBankId = bank.id
            practiceQuestions = listOf(bank.questions[index])
            practiceSourceLabel = "错题本"
            practiceIndex = 0
            selectedAnswer = emptyList()
            practiceLastResult = null
            practiceMode = PRACTICE_MODE_INSTANT
            practiceBatchSubmitted = false
            practiceBatchGroupSize = 10
            practiceBatchGroupStartIndex = 0
            practiceBatchSubmittedSize = 0
            practiceBatchGroupOrdinal = 0
            practiceSessionResults.clear()
            practiceAnswerResults.clear()
            practiceDraftAnswers.clear()
            practiceQuestionBankIds.clear()
            practiceQuestionSessionKeys = listOf("${entry.bankId}#${entry.question.id}")
            practiceQuestionBankIds[practiceQuestionSessionKeys.first()] = entry.bankId
            practiceSessionScopeType = PRACTICE_SCOPE_BANK
            practiceSessionScopeName = bank.name
            practiceStartedAt = System.currentTimeMillis()
            practiceRecordId = "practice_${UUID.randomUUID()}"
        }
    }

    fun removeWrongQuestion(entry: WrongQuestionEntry) {
        wrongBook.removeAll { it.bankId == entry.bankId && it.question.id == entry.question.id }
        persist()
    }

    fun markWrongQuestionMastered(
        entry: WrongQuestionEntry,
        mastered: Boolean = true,
        now: Long = System.currentTimeMillis()
    ) {
        val index = wrongBook.indexOfFirst { it.bankId == entry.bankId && it.question.id == entry.question.id }
        if (index < 0) return
        wrongBook[index] = WrongBookReview.markMastered(wrongBook[index], mastered, now)
        persist()
    }

    fun wrongBookEntriesForCurrentScope(): List<WrongQuestionEntry> {
        // 题库范围已改由错题本页面临时选择。旧设置字段仅保留数据兼容，不再裁剪全局错题数据。
        return wrongBook.toList()
    }

    fun currentWrongBookScopeLabel(): String = "全部题库"

    fun reviewDueWrongEntries(): List<WrongQuestionEntry> {
        return wrongBookEntriesForCurrentScope()
            .filter { it.status != WrongStatus.MASTERED.label }
            .filterNot { isQuestionSlashed(it.bankId, it.question) }
    }

    fun todayWrongBookSmartReviewEntries(
        now: Long = System.currentTimeMillis(),
        entries: List<WrongQuestionEntry> = wrongBookEntriesForCurrentScope()
    ): List<WrongQuestionEntry> {
        if (!wrongBookSmartReviewEnabled) return emptyList()
        return WrongBookReview.dueEntries(entries, now) { isQuestionSlashed(it.bankId, it.question) }
    }

    fun todayWrongBookSmartReviewSummary(now: Long = System.currentTimeMillis()): WrongBookSmartReviewSummary {
        val entries = todayWrongBookSmartReviewEntries(now)
        return WrongBookSmartReviewSummary(
            total = entries.size,
            notMastered = entries.count { it.status != WrongStatus.MASTERED.label },
            masteredReview = entries.count { it.status == WrongStatus.MASTERED.label }
        )
    }

    fun todayWrongBookSmartReviewCount(): Int = todayWrongBookSmartReviewSummary().total

    fun wrongBookActiveCount(): Int = reviewDueWrongEntries().size

    fun clearWrongBook() {
        wrongBook.clear()
        persist()
    }

    fun clearWrongBookForCurrentScope() {
        // 保留旧 API 兼容调用；页面已自行处理具体题库清空，因此这里统一视为全部范围。
        clearWrongBook()
    }

    fun slashedQuestionCount(bankId: String): Int {
        val bank = banks.firstOrNull { it.id == bankId } ?: return 0
        val validKeys = bank.questions.map(::questionKey).toSet()
        return slashedQuestions.count { it.bankId == bankId && it.questionKey in validKeys }
    }

    fun slashedQuestionsForBank(bankId: String): List<Question> {
        val bank = banks.firstOrNull { it.id == bankId } ?: return emptyList()
        val slashedKeys = slashedQuestions
            .filter { it.bankId == bankId }
            .map { it.questionKey }
            .toSet()
        return bank.questions.filter { questionKey(it) in slashedKeys }
    }

    fun isQuestionSlashed(bankId: String, question: Question): Boolean {
        val key = questionKey(question)
        return slashedQuestions.any { it.bankId == bankId && it.questionKey == key }
    }

    fun slashCurrentPracticeQuestion(context: Context): Boolean {
        appContext = context.applicationContext
        val question = currentPracticeQuestion() ?: return false
        val bank = currentPracticeSourceBank() ?: return false
        val key = questionKey(question)
        val now = System.currentTimeMillis()
        if (slashedQuestions.none { it.bankId == bank.id && it.questionKey == key }) {
            slashedQuestions.add(0, SlashedQuestionEntry(bank.id, key, now))
            // 顺序进度基于排除斩题后的题池索引；移除本轮的一题后续接点也前移。
            if (practiceSequentialBankId != null) {
                practiceSequentialNextIndexAfterComplete = practiceSequentialNextIndexAfterComplete?.let { next ->
                    if (next > 0) next - 1 else 0
                }
            }
        }

        val currentIndex = practiceIndex
        val currentSessionKey = practiceSessionKeyAt(currentIndex).orEmpty()
        if (practiceMode == PRACTICE_MODE_BATCH && practiceBatchSubmitted) {
            practiceBatchSubmittedSize--
        }
        practiceQuestions = practiceQuestions.toMutableList().also { if (currentIndex in it.indices) it.removeAt(currentIndex) }
        practiceQuestionSessionKeys = practiceQuestionSessionKeys.toMutableList().also { if (currentIndex in it.indices) it.removeAt(currentIndex) }
        practiceSessionResults.remove(currentSessionKey)
        practiceAnswerResults.remove(currentSessionKey)
        practiceDraftAnswers.remove(currentSessionKey)
        practiceQuestionBankIds.remove(currentSessionKey)
        practiceLastResult = null
        selectedAnswer = emptyList()

        if (practiceQuestions.isEmpty()) {
            practiceIndex = 0
            practiceBatchSubmitted = false
            practiceBatchGroupStartIndex = 0
            practiceSequentialBankId?.let { key ->
                val target = (practiceSequentialNextIndexAfterComplete ?: practiceSequentialStartIndex ?: 0).coerceAtLeast(0)
                val progress = if (practiceSequentialUsesReciteProgress) practiceReciteSequentialProgress else practiceSequentialProgress
                progress[key] = target
            }
        } else {
            practiceIndex = currentIndex.coerceAtMost(practiceQuestions.lastIndex)
            if (practiceMode == PRACTICE_MODE_BATCH) {
                if (practiceBatchSubmitted && practiceBatchSubmittedSize == 0) {
                    if (practiceBatchGroupStartIndex >= practiceQuestions.size) {
                        completePracticeSession()
                        return true
                    }
                    practiceBatchSubmitted = false
                    practiceBatchGroupOrdinal++
                }
                practiceBatchGroupStartIndex = practiceBatchGroupStartIndex.coerceAtMost(practiceQuestions.lastIndex)
                if (practiceIndex < practiceCurrentBatchStartIndex()) practiceIndex = practiceCurrentBatchStartIndex()
                if (practiceIndex > practiceCurrentBatchEndIndex()) practiceIndex = practiceCurrentBatchEndIndex()
            }
            restorePracticeSelectionForCurrentQuestion()
            syncSequentialProgressFromSession()
        }

        persist()
        return true
    }

    fun restoreSlashedQuestion(context: Context, bankId: String, question: Question): Boolean {
        appContext = context.applicationContext
        val key = questionKey(question)
        val removed = slashedQuestions.removeAll { it.bankId == bankId && it.questionKey == key }
        if (removed) persist()
        return removed
    }

    fun isQuestionFavorited(bankId: String, question: Question): Boolean {
        return favoriteQuestions.any { it.bankId == bankId && it.question.id == question.id }
    }

    fun isCurrentPracticeQuestionFavorited(): Boolean {
        val question = currentPracticeQuestion() ?: return false
        val bank = bankForPracticeQuestion(question) ?: return false
        return isQuestionFavorited(bank.id, question)
    }

    fun toggleCurrentPracticeFavorite(context: Context): Boolean {
        appContext = context.applicationContext
        val question = currentPracticeQuestion() ?: return false
        val bank = bankForPracticeQuestion(question) ?: return false
        val index = favoriteQuestions.indexOfFirst { it.bankId == bank.id && it.question.id == question.id }
        if (index >= 0) {
            favoriteQuestions.removeAt(index)
        } else {
            favoriteQuestions.add(
                0,
                FavoriteQuestionEntry(
                    bankId = bank.id,
                    bankName = bank.name,
                    question = question,
                    favoritedAt = System.currentTimeMillis()
                )
            )
        }
        persist()
        return true
    }

    fun removeFavoriteQuestion(entry: FavoriteQuestionEntry) {
        favoriteQuestions.removeAll { it.bankId == entry.bankId && it.question.id == entry.question.id }
        persist()
    }

    fun startFavoritePractice(entries: List<FavoriteQuestionEntry> = favoriteQuestions): Boolean {
        val selectedEntries = entries.distinctBy { it.bankId + "#" + it.question.id }
        val sourceItems = selectedEntries.map { entry ->
            PracticeQuestionSource(
                bankId = entry.bankId,
                bankName = entry.bankName,
                groupName = banks.firstOrNull { it.id == entry.bankId }?.groupName ?: DEFAULT_BANK_GROUP_NAME,
                question = entry.question
            )
        }
        if (sourceItems.isEmpty()) return false
        return startPracticeSession(
            questionCount = sourceItems.size,
            allowedTypes = QuestionType.values().toSet(),
            sourceItems = sourceItems,
            sourceLabel = "收藏夹",
            randomize = false
        )
    }

    fun toggleAnswer(key: String, multiple: Boolean) {
        val nextAnswer = if (multiple) {
            if (selectedAnswer.contains(key)) selectedAnswer - key else selectedAnswer + key
        } else {
            listOf(key)
        }
        updateCurrentPracticeAnswer(nextAnswer)
    }

    fun updatePracticeTextAnswer(text: String) {
        updateCurrentPracticeAnswer(listOf(text))
    }

    fun updatePracticeClozeAnswer(index: Int, key: String) {
        val question = currentPracticeQuestion() ?: return
        if (question.type != QuestionType.CLOZE || index !in question.clozeItems.indices) return
        val item = question.clozeItems[index]
        if (item.options.none { it.key.equals(key, ignoreCase = true) }) return
        val next = ClozeSupport.padAnswers(selectedAnswer, question.clozeItems.size).toMutableList()
        next[index] = key.uppercase()
        updateCurrentPracticeAnswer(next)
    }

    fun updatePracticeBlankAnswer(index: Int, text: String) {
        val question = currentPracticeQuestion() ?: return
        if (!MultiBlankSupport.hasStructuredAnswers(question)) return
        val count = question.blankAnswers.size
        if (index !in 0 until count) return
        val next = MultiBlankSupport.padUserAnswers(selectedAnswer, count).toMutableList()
        next[index] = text
        updateCurrentPracticeAnswer(next)
    }

    private fun updateCurrentPracticeAnswer(answer: List<String>) {
        val question = currentPracticeQuestion()
        val normalizedAnswer = if (question?.type == QuestionType.CLOZE) {
            ClozeSupport.padAnswers(answer, question.clozeItems.size)
        } else if (question != null && MultiBlankSupport.hasStructuredAnswers(question)) {
            MultiBlankSupport.padUserAnswers(answer, question.blankAnswers.size)
        } else {
            answer.map { it.trim() }.filter { it.isNotBlank() }
        }
        selectedAnswer = normalizedAnswer
        val sessionKey = currentPracticeSessionKey()
        if (question != null && sessionKey != null && sessionKey !in practiceAnswerResults) {
            if (normalizedAnswer.none { it.isNotBlank() }) practiceDraftAnswers.remove(sessionKey)
            else practiceDraftAnswers[sessionKey] = normalizedAnswer
        }
    }

    fun setPracticeNextRequiresResult(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceNextRequiresResult = enabled
        persist()
    }

    fun setRememberPracticeSettingsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        rememberPracticeSettingsEnabled = enabled
        persist()
    }

    fun setRememberExamSettingsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        rememberExamSettingsEnabled = enabled
        persist()
    }

    fun setSwipeNavigationEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        swipeNavigationEnabled = enabled
        persist()
    }

    fun setPracticeAutoSubmitEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceAutoSubmitEnabled = enabled
        persist()
    }

    fun setPracticeAutoNextEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceAutoNextEnabled = enabled
        persist()
    }

    fun setPracticeBatchAutoNextEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceBatchAutoNextEnabled = enabled
        persist()
    }

    fun setPracticeInlineAnswerSettingsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceInlineAnswerSettingsEnabled = enabled
        persist()
    }

    fun setPracticeReciteModeEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceReciteModeEnabled = enabled
        persist()
    }

    fun setPracticeSlashEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceSlashEnabled = enabled
        persist()
    }

    fun setPracticeQuickEditEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceQuickEditEnabled = enabled
        persist()
    }

    fun setPracticeOptionShuffleEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practiceOptionShuffleEnabled = enabled
        persist()
    }

    fun setPracticePreferUnseenEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        practicePreferUnseenEnabled = enabled
        persist()
    }

    fun setScreenReaderAssistEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        screenReaderAssistEnabled = enabled
        persist()
    }

    fun setExamAutoNextEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        examAutoNextEnabled = enabled
        persist()
    }

    fun setExamOptionShuffleEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        examOptionShuffleEnabled = enabled
        persist()
    }

    fun setWrongBookSmartReviewEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        wrongBookSmartReviewEnabled = enabled
        persist()
    }

    fun setWrongBookScopeMode(context: Context, mode: String) {
        appContext = context.applicationContext
        wrongBookScopeMode = normalizeWrongBookScopeMode(mode)
        persist()
    }

    fun setWrongBookAdvancedReviewSettingsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        wrongBookAdvancedReviewSettingsEnabled = enabled
        persist()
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
        persist()
    }

    fun setPreferredPracticeBatchSize(context: Context, mode: String, customSize: Int? = null) {
        appContext = context.applicationContext
        preferredPracticeBatchSizeMode = normalizePracticeBatchSizeMode(mode)
        customSize?.let { preferredPracticeBatchCustomSize = it.coerceAtLeast(1) }
        persist()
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
        customBatchSize?.let { preferredPracticeBatchCustomSize = it.coerceAtLeast(1) }
        types?.let { selectedTypes ->
            preferredPracticeTypeNames = selectedTypes
                .map { it.name }
                .sorted()
                .joinToString(",")
        }
        persist()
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
            saved ?: (defaultExamTypeScores()[type] ?: 1.0).toPreferenceNumberText()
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
        persist()
    }

    fun setStartupSplashEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        startupSplashEnabled = enabled
        persist()
    }

    fun setDarkThemeEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        darkThemeEnabled = enabled
        persist()
    }

    fun setCardAnimationEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        cardAnimationEnabled = enabled
        persist()
    }

    fun setShitiModeEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        shitiModeEnabled = enabled
        persist()
        LauncherIconSwitcher.applyShitiMode(context, enabled)
    }

    fun setTabletSideNavigationEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        tabletSideNavigationEnabled = enabled
        persist()
    }

    fun setPhoneInkAnnotationsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        phoneInkAnnotationsEnabled = enabled
        persist()
    }

    fun setQuestionFontSizeMode(context: Context, mode: String) {
        appContext = context.applicationContext
        questionFontSizeMode = normalizeReadingSizeMode(mode)
        persist()
    }

    fun setOptionFontSizeMode(context: Context, mode: String) {
        appContext = context.applicationContext
        optionFontSizeMode = normalizeReadingSizeMode(mode)
        persist()
    }

    fun setCompactOptionsEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        compactOptionsEnabled = enabled
        persist()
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
        persist()
        return true
    }

    fun setAiRefactorEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiRefactorEnabled = enabled
        persist()
    }

    fun setAiReviewEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiReviewEnabled = enabled
        persist()
    }

    fun setAiAnalysisEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiAnalysisEnabled = enabled
        persist()
    }

    fun setAiAnswerEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiAnswerEnabled = enabled
        persist()
    }

    fun setAiSingleQuestionAnalysisEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiSingleQuestionAnalysisEnabled = enabled
        persist()
    }

    fun setAiMissingAnswerReferenceEnabled(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiMissingAnswerReferenceEnabled = enabled
        persist()
    }

    fun setAiOnlyAnomaly(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiOnlyAnomaly = enabled
        persist()
    }

    fun setAiRequireConfirm(context: Context, enabled: Boolean) {
        appContext = context.applicationContext
        aiRequireConfirm = enabled
        persist()
    }

    fun setAiProcessingLimits(context: Context, maxQuestions: Int, timeoutSeconds: Int) {
        appContext = context.applicationContext
        aiMaxQuestions = maxQuestions.coerceIn(5, 100)
        aiTimeoutSeconds = timeoutSeconds.coerceIn(15, 180)
        persist()
    }

    fun setAiRefactorMaxChars(context: Context, maxChars: Int) {
        appContext = context.applicationContext
        aiRefactorMaxChars = maxChars.coerceIn(5000, 80000)
        persist()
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
        persist()
        return true
    }

    fun isAiConfigured(): Boolean {
        return com.shiti.quiz.ai.AiEndpointPolicy.isConfigured(aiApiBaseUrl, aiApiKey, aiModelName)
    }

    fun submitPracticeQuestion(
        temporaryReferenceAnswer: List<String>? = null,
        temporaryReferenceAnswerText: String? = null
    ): QuestionCheckResult? {
        if (practiceMode == PRACTICE_MODE_BATCH && !practiceBatchSubmitted) return null
        val question = currentPracticeQuestion() ?: return null
        val sessionKey = currentPracticeSessionKey() ?: return null
        // 连点按钮或异步回调重复到达时，同一轮已提交题目不能再次计入错题统计。
        if (sessionKey in practiceAnswerResults) return null
        val result = evaluateQuestion(
            question = question,
            userAnswer = selectedAnswer,
            temporaryReferenceAnswer = temporaryReferenceAnswer,
            temporaryReferenceAnswerText = temporaryReferenceAnswerText,
            skipAutoScoreWhenReferenceMissing = aiMissingAnswerReferenceEnabled
        )
        val bank = currentPracticeSourceBank()
        practiceLastResult = result
        practiceSessionResults[sessionKey] = result.correct
        practiceDraftAnswers.remove(sessionKey)
        practiceAnswerResults[sessionKey] = StudyQuestionResult(
            question = question,
            userAnswer = result.userAnswer,
            userBlankAnswers = result.userBlankAnswers,
            correct = result.correct,
            answerText = if (temporaryReferenceAnswer != null) "AI 临时参考答案" else result.answerText,
            autoScored = result.autoScored,
            sourceBankId = bank?.id,
            sourceBankName = bank?.name
        )

        // AI 临时答案只用于当前练习会话判定，不写回题库，也不据此改动错题本。
        if (temporaryReferenceAnswer == null) {
            if (result.autoScored && result.correct) {
                markWrongQuestionRight(bank = bank, question = question)
            } else if (result.autoScored) {
                addWrongQuestion(
                    bank = bank,
                    question = question,
                    userAnswer = result.userAnswer,
                    source = currentPracticeWrongSource()
                )
            }
        }
        syncSequentialProgressFromSession()
        upsertPracticeSessionRecord()
        persist()
        return result
    }

    fun submitPracticeBatch(
        temporaryReferenceAnswers: Map<String, List<String>> = emptyMap(),
        temporaryReferenceAnswerTexts: Map<String, String> = emptyMap()
    ): Boolean {
        if (practiceMode != PRACTICE_MODE_BATCH || practiceQuestions.isEmpty() || practiceBatchSubmitted) return false
        val batchIndexes = practiceCurrentBatchIndexes()
        batchIndexes.forEach { index ->
            val question = practiceQuestions.getOrNull(index) ?: return@forEach
            val sessionKey = practiceSessionKeyAt(index) ?: return@forEach
            val userAnswer = practiceDraftAnswers[sessionKey].orEmpty()
            val temporaryAnswer = temporaryReferenceAnswers[sessionKey]
            val result = evaluateQuestion(
                question = question,
                userAnswer = userAnswer,
                temporaryReferenceAnswer = temporaryAnswer,
                temporaryReferenceAnswerText = temporaryReferenceAnswerTexts[sessionKey],
                skipAutoScoreWhenReferenceMissing = aiMissingAnswerReferenceEnabled
            )
            val bank = bankForPracticeIndex(index)
            practiceSessionResults[sessionKey] = result.correct
            practiceDraftAnswers.remove(sessionKey)
            practiceAnswerResults[sessionKey] = StudyQuestionResult(
                question = question,
                userAnswer = result.userAnswer,
                userBlankAnswers = result.userBlankAnswers,
                correct = result.correct,
                answerText = if (temporaryAnswer != null) "AI 临时参考答案" else result.answerText,
                autoScored = result.autoScored,
                sourceBankId = bank?.id,
                sourceBankName = bank?.name
            )
            if (temporaryAnswer == null) {
                if (result.autoScored && result.correct) {
                    markWrongQuestionRight(bank = bank, question = question)
                } else if (result.autoScored) {
                    addWrongQuestion(
                        bank = bank,
                        question = question,
                        userAnswer = result.userAnswer,
                        source = currentPracticeWrongSource()
                    )
                }
            }
        }
        practiceBatchSubmittedSize = batchIndexes.size
        practiceBatchSubmitted = true
        practiceIndex = practiceCurrentBatchStartIndex()
        restorePracticeSelectionForCurrentQuestion()
        syncSequentialProgressFromSession()
        upsertPracticeSessionRecord()
        persist()
        return true
    }

    fun isPracticeDraftAnswered(index: Int): Boolean {
        val question = practiceQuestions.getOrNull(index) ?: return false
        val sessionKey = practiceSessionKeyAt(index) ?: return false
        val answer = practiceDraftAnswers[sessionKey].orEmpty()
        return if (question.type == QuestionType.CLOZE) {
            ClozeSupport.allAnswered(question, answer)
        } else {
            MultiBlankSupport.isUserAnswerComplete(question, answer)
        }
    }

    fun practiceResultCorrectAt(index: Int): Boolean? {
        return practiceSessionKeyAt(index)?.let { key -> practiceAnswerResults[key]?.correct }
    }

    fun practiceDraftAnsweredCount(): Int {
        val indexes = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchIndexes() else practiceQuestions.indices.toList()
        return indexes.count(::isPracticeDraftAnswered)
    }

    fun practiceCurrentBatchSubmittedCount(): Int {
        return practiceCurrentBatchIndexes().count { index -> practiceSessionKeyAt(index)?.let(practiceAnswerResults::containsKey) == true }
    }

    fun practiceCurrentBatchAutoScoredSubmittedCount(): Int {
        return practiceCurrentBatchIndexes().count { index -> practiceSessionKeyAt(index)?.let { practiceAnswerResults[it]?.autoScored == true } == true }
    }

    fun practiceCurrentBatchCorrectCount(): Int {
        return practiceCurrentBatchIndexes().count { index ->
            val result = practiceSessionKeyAt(index)?.let { practiceAnswerResults[it] }
            result?.autoScored == true && result.correct
        }
    }

    fun practiceWrongQuestionIndexes(): List<Int> {
        val indexes = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchIndexes() else practiceQuestions.indices.toList()
        return indexes.mapNotNull { index ->
            practiceQuestions.getOrNull(index) ?: return@mapNotNull null
            val result = practiceSessionKeyAt(index)?.let { practiceAnswerResults[it] }
            if (result?.autoScored == true && !result.correct) index else null
        }
    }

    fun practiceUnsubmittedQuestionIndexes(): List<Int> {
        if (practiceMode == PRACTICE_MODE_BATCH) return emptyList()
        return practiceQuestions.indices.filter { index ->
            val sessionKey = practiceSessionKeyAt(index) ?: return@filter true
            !practiceAnswerResults.containsKey(sessionKey)
        }
    }

    fun submitUnansweredPracticeQuestionsAsBlank(): Int {
        if (practiceMode == PRACTICE_MODE_BATCH || practiceQuestions.isEmpty()) return 0
        val unsubmittedIndexes = practiceUnsubmittedQuestionIndexes()
        if (unsubmittedIndexes.isEmpty()) return 0

        unsubmittedIndexes.forEach { index ->
            val question = practiceQuestions.getOrNull(index) ?: return@forEach
            val sessionKey = practiceSessionKeyAt(index) ?: return@forEach
            val result = evaluateQuestion(
                question,
                emptyList(),
                skipAutoScoreWhenReferenceMissing = aiMissingAnswerReferenceEnabled
            )
            val bank = bankForPracticeIndex(index)
            practiceSessionResults[sessionKey] = result.correct
            practiceDraftAnswers.remove(sessionKey)
            practiceAnswerResults[sessionKey] = StudyQuestionResult(
                question = question,
                userAnswer = result.userAnswer,
                userBlankAnswers = result.userBlankAnswers,
                correct = result.correct,
                answerText = result.answerText,
                autoScored = result.autoScored,
                sourceBankId = bank?.id,
                sourceBankName = bank?.name
            )
            if (result.autoScored && result.correct) {
                markWrongQuestionRight(bank = bank, question = question)
            } else if (result.autoScored) {
                addWrongQuestion(
                    bank = bank,
                    question = question,
                    userAnswer = result.userAnswer,
                    source = currentPracticeWrongSource()
                )
            }
        }
        restorePracticeSelectionForCurrentQuestion()
        syncSequentialProgressFromSession()
        upsertPracticeSessionRecord()
        persist()
        return unsubmittedIndexes.size
    }

    fun goToPracticeQuestion(index: Int) {
        val questions = activePracticeQuestions()
        if (questions.isEmpty()) return
        val minIndex = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchStartIndex() else 0
        val maxIndex = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchEndIndex() else questions.lastIndex
        practiceIndex = index.coerceIn(minIndex, maxIndex)
        restorePracticeSelectionForCurrentQuestion()
        syncSequentialProgressFromSession(commitToPrefs = true)
    }

    fun preferredPracticeBatchGroupSize(): Int {
        return resolvePracticeBatchGroupSize(preferredPracticeBatchSizeMode, preferredPracticeBatchCustomSize)
    }

    fun resolvePracticeBatchGroupSize(mode: String, customSize: Int): Int {
        return when (normalizePracticeBatchSizeMode(mode)) {
            "20" -> 20
            "custom" -> customSize.coerceAtLeast(1)
            else -> 10
        }
    }

    fun practiceCurrentBatchStartIndex(): Int {
        if (practiceQuestions.isEmpty()) return 0
        return practiceBatchGroupStartIndex.coerceIn(0, practiceQuestions.lastIndex)
    }

    fun practiceCurrentBatchEndIndex(): Int {
        if (practiceQuestions.isEmpty()) return 0
        val start = practiceCurrentBatchStartIndex()
        val size = if (practiceBatchSubmitted) practiceBatchSubmittedSize else practiceBatchGroupSize
        return (start + size - 1).coerceAtMost(practiceQuestions.lastIndex)
    }

    fun practiceCurrentBatchIndexes(): List<Int> {
        if (practiceQuestions.isEmpty()) return emptyList()
        return (practiceCurrentBatchStartIndex()..practiceCurrentBatchEndIndex()).toList()
    }

    fun practiceCurrentBatchQuestions(): List<Question> {
        return practiceCurrentBatchIndexes().mapNotNull { index -> practiceQuestions.getOrNull(index) }
    }

    fun practiceCurrentBatchTotal(): Int = practiceCurrentBatchQuestions().size

    fun practiceBatchGroupNumber(): Int {
        if (practiceQuestions.isEmpty()) return 0
        return practiceBatchGroupOrdinal + 1
    }

    fun practiceBatchGroupCount(): Int {
        if (practiceQuestions.isEmpty()) return 0
        val remainingAfterThis = practiceQuestions.lastIndex - practiceCurrentBatchEndIndex()
        return practiceBatchGroupNumber() + (remainingAfterThis + practiceBatchGroupSize - 1) / practiceBatchGroupSize
    }

    fun canStartNextPracticeBatchGroup(): Boolean {
        return practiceMode == PRACTICE_MODE_BATCH &&
            practiceBatchSubmitted &&
            practiceCurrentBatchEndIndex() < practiceQuestions.lastIndex
    }

    fun startNextPracticeBatchGroup(): Boolean {
        if (!canStartNextPracticeBatchGroup()) return false
        practiceBatchGroupStartIndex = practiceCurrentBatchEndIndex() + 1
        practiceIndex = practiceBatchGroupStartIndex
        selectedAnswer = emptyList()
        practiceLastResult = null
        practiceBatchSubmitted = false
        practiceBatchSubmittedSize = 0
        practiceBatchGroupOrdinal++
        restorePracticeSelectionForCurrentQuestion()
        syncSequentialProgressFromSession(commitToPrefs = true)
        return true
    }

    fun isAllPracticeBatchGroupsSubmitted(): Boolean {
        return practiceMode == PRACTICE_MODE_BATCH &&
            practiceBatchSubmitted &&
            practiceCurrentBatchEndIndex() >= practiceQuestions.lastIndex &&
            practiceQuestions.indices.all { index -> practiceSessionKeyAt(index)?.let(practiceAnswerResults::containsKey) == true }
    }


    fun startExam(questionCount: Int, durationMinutes: Int): Boolean {
        return startExam(
            questionCount = questionCount,
            durationMinutes = durationMinutes,
            allowedTypes = QuestionType.values().toSet(),
            typeScores = defaultExamTypeScores()
        )
    }

    fun startExam(
        questionCount: Int,
        durationMinutes: Int,
        allowedTypes: Set<QuestionType>,
        typeScores: Map<QuestionType, Double>,
        randomize: Boolean = false
    ): Boolean {
        val selectedTypes = allowedTypes.ifEmpty { objectiveQuestionTypes() }
        val source = activePracticePoolSources().filter { it.question.type in selectedTypes && isQuestionScorableForExam(it.question) }
        if (source.isEmpty()) return false

        val count = questionCount.coerceIn(1, source.size)
        val pickedItems = if (randomize) source.shuffled().take(count) else source.take(count)
        val questionScores = if (randomize) {
            List(pickedItems.size) { 100.0 / pickedItems.size }
        } else {
            pickedItems.map { questionScoreForType(it.question.type, typeScores) }
        }
        return beginExam(pickedItems, durationMinutes, typeScores, questionScores)
    }

    fun startExamByTypeCounts(
        typeCounts: Map<QuestionType, Int>,
        durationMinutes: Int,
        typeScores: Map<QuestionType, Double>
    ): Boolean {
        val source = activePracticePoolSources().filter { isQuestionScorableForExam(it.question) }
        val pickedItems = typeCounts.entries.flatMap { (type, count) ->
            if (count <= 0) emptyList() else source.filter { it.question.type == type }.shuffled().take(count)
        }.shuffled()
        if (pickedItems.isEmpty()) return false
        val questionScores = pickedItems.map { questionScoreForType(it.question.type, typeScores) }
        return beginExam(pickedItems, durationMinutes, typeScores, questionScores)
    }

    fun isQuestionScorableForExam(question: Question): Boolean = when (question.type) {
        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE -> AnswerEvaluator.evaluate(
            question, emptyList(), skipAutoScoreWhenReferenceMissing = true
        ).autoScored
        QuestionType.CLOZE -> ClozeSupport.hasCompleteReference(question)
        QuestionType.BLANK -> if (MultiBlankSupport.hasStructuredAnswers(question)) {
            question.blankAnswers.isNotEmpty() && question.blankAnswers.all { answers -> answers.any(String::isNotBlank) }
        } else {
            question.answer.any(String::isNotBlank)
        }
        QuestionType.SHORT -> false
    }

    private fun beginExam(
        sourceItems: List<PracticeQuestionSource>,
        durationMinutes: Int,
        typeScores: Map<QuestionType, Double>,
        questionScores: List<Double>
    ): Boolean {
        if (sourceItems.isEmpty()) return false
        if (!PendingQuestionInkSaves.flushAll()) return false
        clearExamDraft()
        examQuestions = sourceItems.map { item ->
            val latest = banks.firstOrNull { it.id == item.bankId }?.questions?.firstOrNull { it.id == item.question.id }
            item.question.copy(inkStrokes = latest?.inkStrokes ?: item.question.inkStrokes)
        }
        examTypeScores = defaultExamTypeScores() + typeScores.mapValues { it.value.coerceAtLeast(0.0) }
        examIndex = 0
        examDurationSeconds = durationMinutes.coerceAtLeast(1) * 60
        examRemainingSeconds = examDurationSeconds
        examDeadlineElapsedRealtime = examElapsedRealtime() + examDurationSeconds * 1_000L
        examFinished = false
        examSubmissionFailed = false
        completedExamRecordId = null
        pendingExamRecord = null
        examAutoSubmitted = false
        examOptionShuffleSessionEnabled = examOptionShuffleEnabled
        examOptionShuffleSeed = System.currentTimeMillis()
        examAnswers.clear()
        examQuestionScores = questionScores.take(examQuestions.size).map { it.coerceAtLeast(0.0) }
        examQuestionBankIds.clear()
        examQuestionBankNames.clear()
        sourceItems.forEachIndexed { index, item ->
            val key = "EXAM:$index:${item.question.id}"
            if (item.bankId.isNotBlank()) examQuestionBankIds[key] = item.bankId
            if (item.bankName.isNotBlank()) examQuestionBankNames[key] = item.bankName
        }
        examSessionScopeType = practiceScopeType
        examSessionScopeName = currentPracticeScopeLabel()
        return persistExamDraft()
    }

    fun resetExam(): Boolean {
        if (!PendingQuestionInkSaves.flushAll()) return false
        clearExamState()
        clearExamDraft()
        return true
    }

    private fun clearExamState() {
        examQuestions = emptyList()
        examIndex = 0
        examDurationSeconds = 0
        examRemainingSeconds = 0
        examDeadlineElapsedRealtime = null
        examFinished = false
        examSubmissionFailed = false
        completedExamRecordId = null
        pendingExamRecord = null
        examAutoSubmitted = false
        examOptionShuffleSessionEnabled = false
        examOptionShuffleSeed = 0L
        examTypeScores = defaultExamTypeScores()
        examQuestionScores = emptyList()
        examAnswers.clear()
        examQuestionBankIds.clear()
        examQuestionBankNames.clear()
        examSessionScopeType = null
        examSessionScopeName = null
    }

    private fun persistExamDraft(): Boolean {
        val context = appContext ?: return true
        if (examQuestions.isEmpty() || examFinished) {
            clearExamDraft()
            return true
        }
        return runCatching {
            val questions = JSONArray()
            examQuestions.forEachIndexed { index, question ->
                val key = examAnswerKeyAt(index) ?: error("Missing exam answer key")
                questions.put(
                    JSONObject()
                        .put("bankId", examQuestionBankIds[key].orEmpty())
                        .put("bankName", examQuestionBankNames[key].orEmpty())
                        .put("questionId", question.id)
                )
            }
            val answers = JSONObject()
            examAnswers.forEach { (key, value) -> answers.put(key, JSONArray(value)) }
            val typeScores = JSONObject()
            examTypeScores.forEach { (type, score) -> typeScores.put(type.name, score) }
            val draft = JSONObject()
                .put("version", 1)
                .put("questions", questions)
                .put("index", examIndex)
                .put("durationSeconds", examDurationSeconds)
                .put("remainingSeconds", examRemainingSeconds)
                .put("wallClockDeadline", examWallClock() + examRemainingSeconds * 1_000L)
                .put("answers", answers)
                .put("questionScores", JSONArray(examQuestionScores))
                .put("typeScores", typeScores)
                .put("optionShuffleSessionEnabled", examOptionShuffleSessionEnabled)
                .put("optionShuffleSeed", examOptionShuffleSeed)
                .put("scopeType", examSessionScopeType ?: JSONObject.NULL)
                .put("scopeName", examSessionScopeName ?: JSONObject.NULL)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_EXAM_DRAFT, draft.toString())
                .commit()
        }.getOrDefault(false)
    }

    private fun restoreExamDraft(prefs: android.content.SharedPreferences) {
        val raw = prefs.getString(KEY_EXAM_DRAFT, null) ?: return
        val restored = runCatching {
            val draft = JSONObject(raw)
            require(draft.optInt("version") == 1) { "Unsupported exam draft version" }
            val questionsJson = draft.getJSONArray("questions")
            val source = buildList {
                for (index in 0 until questionsJson.length()) {
                    val item = questionsJson.getJSONObject(index)
                    val bankId = item.optString("bankId")
                    val questionId = item.optString("questionId")
                    val bank = banks.firstOrNull { it.id == bankId } ?: return@buildList
                    val question = bank.questions.firstOrNull { it.id == questionId } ?: return@buildList
                    add(Triple(bank, question, item.optString("bankName")))
                }
            }
            require(source.size == questionsJson.length() && source.isNotEmpty()) { "Exam draft question missing" }

            val typeScoresJson = draft.optJSONObject("typeScores") ?: JSONObject()
            val typeScores = typeScoresJson.keys().asSequence().mapNotNull { name ->
                runCatching { QuestionType.valueOf(name) }.getOrNull()?.let { type ->
                    type to typeScoresJson.optDouble(name)
                }
            }.toMap()
            val questionScoresJson = draft.optJSONArray("questionScores") ?: JSONArray()
            val questionScores = buildList {
                for (index in 0 until questionScoresJson.length()) {
                    add(questionScoresJson.optDouble(index))
                }
            }
            require(questionScores.size == source.size && questionScores.all(Double::isFinite)) {
                "Invalid exam draft scores"
            }

            val restoredAnswers = draft.optJSONObject("answers") ?: JSONObject()
            val answers = buildMap {
                restoredAnswers.keys().forEach { key ->
                    val values = restoredAnswers.optJSONArray(key) ?: return@forEach
                    put(key, buildList {
                        for (index in 0 until values.length()) add(values.optString(index))
                    })
                }
            }
            RestoredExamDraft(
                source = source,
                index = draft.optInt("index"),
                durationSeconds = draft.optInt("durationSeconds"),
                wallClockDeadline = draft.optLong("wallClockDeadline"),
                answers = answers,
                questionScores = questionScores,
                typeScores = typeScores,
                optionShuffleSessionEnabled = draft.optBoolean(
                    "optionShuffleSessionEnabled",
                    examOptionShuffleEnabled
                ),
                optionShuffleSeed = draft.optLong("optionShuffleSeed", 0L),
                scopeType = draft.optString("scopeType").ifBlank { null },
                scopeName = draft.optString("scopeName").ifBlank { null }
            )
        }.getOrNull()
        if (restored == null) {
            clearExamDraft()
            return
        }

        examQuestions = restored.source.map { (_, question, _) -> question }
        examIndex = restored.index.coerceIn(0, examQuestions.lastIndex)
        examDurationSeconds = restored.durationSeconds.coerceIn(1, 999 * 60)
        examRemainingSeconds = ((restored.wallClockDeadline - examWallClock()).coerceAtLeast(0L) + 999L)
            .div(1_000L)
            .coerceAtMost(examDurationSeconds.toLong())
            .toInt()
        examDeadlineElapsedRealtime = examElapsedRealtime() + examRemainingSeconds * 1_000L
        examFinished = false
        examSubmissionFailed = false
        completedExamRecordId = null
        pendingExamRecord = null
        examAutoSubmitted = false
        examOptionShuffleSessionEnabled = restored.optionShuffleSessionEnabled
        examOptionShuffleSeed = restored.optionShuffleSeed.takeIf { it != 0L } ?: System.currentTimeMillis()
        examAnswers.clear()
        examAnswers.putAll(restored.answers)
        examQuestionScores = restored.questionScores
        examQuestionBankIds.clear()
        examQuestionBankNames.clear()
        restored.source.forEachIndexed { index, (bank, question, bankName) ->
            val key = "EXAM:$index:${question.id}"
            if (bank.id.isNotBlank()) examQuestionBankIds[key] = bank.id
            if (bankName.isNotBlank()) examQuestionBankNames[key] = bankName
        }
        examTypeScores = defaultExamTypeScores() + restored.typeScores.mapValues { it.value.coerceAtLeast(0.0) }
        examSessionScopeType = restored.scopeType
        examSessionScopeName = restored.scopeName
    }

    private data class RestoredExamDraft(
        val source: List<Triple<QuizBank, Question, String>>,
        val index: Int,
        val durationSeconds: Int,
        val wallClockDeadline: Long,
        val answers: Map<String, List<String>>,
        val questionScores: List<Double>,
        val typeScores: Map<QuestionType, Double>,
        val optionShuffleSessionEnabled: Boolean,
        val optionShuffleSeed: Long,
        val scopeType: String?,
        val scopeName: String?
    )

    private fun clearExamDraft() {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.remove(KEY_EXAM_DRAFT)
            ?.commit()
    }

    fun currentExamSourceBank(): QuizBank? = examAnswerKeyAt(examIndex)?.let(examQuestionBankIds::get)
        ?.let { bankId -> banks.firstOrNull { it.id == bankId } }

    fun currentExamQuestion(): Question? {
        if (examQuestions.isEmpty()) return null
        val safeIndex = examIndex.coerceIn(0, examQuestions.lastIndex)
        if (safeIndex != examIndex) examIndex = safeIndex
        return examQuestions[safeIndex]
    }

    fun nextExamQuestion() {
        if (examQuestions.isEmpty()) return
        examIndex = (examIndex + 1).coerceAtMost(examQuestions.lastIndex)
        persistExamDraft()
    }

    fun previousExamQuestion() {
        if (examQuestions.isEmpty()) return
        examIndex = (examIndex - 1).coerceAtLeast(0)
        persistExamDraft()
    }

    fun jumpToExamQuestion(index: Int) {
        if (examQuestions.isEmpty()) return
        examIndex = index.coerceIn(0, examQuestions.lastIndex)
        persistExamDraft()
    }

    fun examAnswerAt(index: Int): List<String> = examAnswerKeyAt(index)
        ?.let { examAnswers[it].orEmpty() }
        .orEmpty()

    fun toggleExamAnswer(key: String, multiple: Boolean) {
        if (!canEditExamAnswer()) return
        val keyAtIndex = examAnswerKeyAt(examIndex) ?: return
        val current = examAnswers[keyAtIndex].orEmpty()
        val updated = if (multiple) {
            if (current.contains(key)) current - key else current + key
        } else {
            listOf(key)
        }
        examAnswers[keyAtIndex] = updated
        persistExamDraft()
    }

    fun updateExamTextAnswer(text: String) {
        if (!canEditExamAnswer()) return
        val keyAtIndex = examAnswerKeyAt(examIndex) ?: return
        val cleanAnswer = text.trim()
        if (cleanAnswer.isBlank()) {
            examAnswers.remove(keyAtIndex)
        } else {
            examAnswers[keyAtIndex] = listOf(cleanAnswer)
        }
        persistExamDraft()
    }

    fun updateExamClozeAnswer(index: Int, key: String) {
        if (!canEditExamAnswer()) return
        val question = currentExamQuestion() ?: return
        if (question.type != QuestionType.CLOZE || index !in question.clozeItems.indices) return
        if (question.clozeItems[index].options.none { it.key.equals(key, ignoreCase = true) }) return
        val keyAtIndex = examAnswerKeyAt(examIndex) ?: return
        val next = ClozeSupport.padAnswers(examAnswers[keyAtIndex].orEmpty(), question.clozeItems.size).toMutableList()
        next[index] = key.uppercase()
        examAnswers[keyAtIndex] = next
        persistExamDraft()
    }

    fun updateExamBlankAnswer(index: Int, text: String) {
        if (!canEditExamAnswer()) return
        val question = currentExamQuestion() ?: return
        if (!MultiBlankSupport.hasStructuredAnswers(question)) return
        val count = question.blankAnswers.size
        if (index !in 0 until count) return
        val keyAtIndex = examAnswerKeyAt(examIndex) ?: return
        val next = MultiBlankSupport.padUserAnswers(examAnswers[keyAtIndex].orEmpty(), count).toMutableList()
        next[index] = text
        if (next.none { it.isNotBlank() }) {
            examAnswers.remove(keyAtIndex)
        } else {
            examAnswers[keyAtIndex] = next
        }
        persistExamDraft()
    }

    private fun canEditExamAnswer(): Boolean {
        if (examFinished || pendingExamRecord != null) return false
        if (examDeadlineElapsedRealtime?.let { examElapsedRealtime() >= it } == true) {
            submitExam(autoSubmitted = true)
            return false
        }
        return true
    }

    fun submitExam(autoSubmitted: Boolean = false) {
        if (examQuestions.isEmpty() || examFinished) return
        if (!PendingQuestionInkSaves.flushAll()) {
            examSubmissionFailed = true
            return
        }
        val record = pendingExamRecord ?: run {
            updateExamRemainingTime()
            createExamRecord(autoSubmitted || examRemainingSeconds <= 0).also { pendingExamRecord = it }
        }
        val nextWrongBook = wrongBook.toMutableList()
        for (result in record.questionResults) {
            if (!result.autoScored) continue
            val sourceBank = banks.firstOrNull { it.id == result.sourceBankId } ?: continue
            if (result.correct) {
                markWrongQuestionRight(sourceBank, result.question, nextWrongBook, record.timestamp)
            } else {
                addWrongQuestion(sourceBank, result.question, result.userAnswer, "考试", nextWrongBook, record.timestamp)
            }
        }
        if (!persistExamSettlement(listOf(record) + studyRecords, nextWrongBook)) {
            examSubmissionFailed = true
            return
        }
        Snapshot.withMutableSnapshot {
            studyRecords.add(0, record)
            wrongBook.clear()
            wrongBook.addAll(nextWrongBook)
            examFinished = true
            examAutoSubmitted = record.autoSubmitted
            completedExamRecordId = record.id
            examSubmissionFailed = false
            pendingExamRecord = null
        }
        clearExamDraft()
        appContext?.let(::scheduleDatabaseMirror)
    }

    private fun createExamRecord(autoSubmitted: Boolean): StudyRecord {
        val summary = examSummary()
        val now = System.currentTimeMillis()
        val usedSeconds = summary.durationSeconds - summary.remainingSeconds
        val involvedBankIds = examQuestions.indices.mapNotNull { examAnswerKeyAt(it)?.let(examQuestionBankIds::get) }.distinct()
        val isGroupExam = examSessionScopeType == PRACTICE_SCOPE_GROUP
        val recordBank = if (isGroupExam) null else involvedBankIds.singleOrNull()?.let { bankId -> banks.firstOrNull { it.id == bankId } }
        val recordName = if (isGroupExam) {
            examSessionScopeName ?: "分组考试"
        } else {
            recordBank?.name ?: examSessionScopeName ?: "未命名题库"
        }
        val detailResults = examQuestions.mapIndexed { index, question ->
            val key = examAnswerKeyAt(index)
            val userAnswer = key?.let { examAnswers[it].orEmpty() }.orEmpty()
            val result = evaluateQuestion(question, userAnswer)
            val maxScore = scoreForExamQuestion(index, question)
            val sourceBankId = key?.let { examQuestionBankIds[it] }
            val sourceBankName = banks.firstOrNull { it.id == sourceBankId }?.name ?: key?.let { examQuestionBankNames[it] }
            StudyQuestionResult(
                question = question,
                userAnswer = result.userAnswer,
                userBlankAnswers = result.userBlankAnswers,
                correct = result.correct,
                answerText = result.answerText,
                earnedScore = if (result.autoScored) {
                    if (question.type == QuestionType.CLOZE && question.clozeItems.isNotEmpty())
                        maxScore * ClozeSupport.correctCount(question, userAnswer) / question.clozeItems.size
                    else if (result.correct) maxScore else 0.0
                } else null,
                maxScore = if (result.autoScored) maxScore else null,
                autoScored = result.autoScored,
                sourceBankId = sourceBankId,
                sourceBankName = sourceBankName
            )
        }
        return StudyRecord(
            id = "exam_${UUID.randomUUID()}",
            bankId = if (isGroupExam) null else involvedBankIds.singleOrNull(),
            bankName = recordName,
            source = "考试",
            title = if (isGroupExam) "${recordName} · 分组考试" else "原生考试",
            total = summary.total,
            correct = summary.correct,
            timestamp = now,
            durationSeconds = usedSeconds,
            autoSubmitted = autoSubmitted,
            startedAt = now - usedSeconds * 1000L,
            earnedScore = summary.earnedScore,
            totalScore = summary.totalScore,
            questionResults = detailResults,
            scopeType = examSessionScopeType,
            scopeName = examSessionScopeName
        )
    }

    fun tickExam() {
        if (examFinished || examQuestions.isEmpty() || pendingExamRecord != null) return
        updateExamRemainingTime()
        if (examRemainingSeconds <= 0 && !examFinished) {
            submitExam(autoSubmitted = true)
        }
    }

    private fun updateExamRemainingTime() {
        val deadline = examDeadlineElapsedRealtime ?: return
        val remainingMillis = (deadline - examElapsedRealtime()).coerceAtLeast(0L)
        examRemainingSeconds = ((remainingMillis + 999L) / 1_000L)
            .coerceAtMost(examDurationSeconds.toLong()).toInt()
    }

    fun isExamQuestionAnswered(index: Int): Boolean {
        val question = examQuestions.getOrNull(index) ?: return false
        val answer = examAnswerAt(index)
        return if (question.type == QuestionType.CLOZE) {
            ClozeSupport.allAnswered(question, answer)
        } else {
            MultiBlankSupport.isUserAnswerComplete(question, answer)
        }
    }

    fun examAnsweredCount(): Int = examQuestions.indices.count(::isExamQuestionAnswered)

    fun examCorrectCount(): Int = examQuestions.indices.count { index ->
        val question = examQuestions[index]
        val result = evaluateQuestion(question, examAnswerAt(index))
        result.autoScored && result.correct
    }

    fun examSummary(): ExamSummary {
        return ExamSummary(
            total = examQuestions.size,
            answered = examAnsweredCount(),
            correct = examCorrectCount(),
            durationSeconds = examDurationSeconds,
            remainingSeconds = examRemainingSeconds,
            autoSubmitted = examAutoSubmitted,
            totalScore = examTotalScore(),
            earnedScore = examEarnedScore()
        )
    }

    fun examTotalScore(): Double = examQuestions.indices.sumOf { index ->
        val question = examQuestions[index]
        if (isQuestionScorableForExam(question)) scoreForExamQuestion(index, question) else 0.0
    }

    fun examEarnedScore(): Double = examQuestions.indices.sumOf { index ->
        val question = examQuestions[index]
        val userAnswer = examAnswerAt(index)
        val result = evaluateQuestion(question, userAnswer)
        if (!result.autoScored) 0.0
        else if (question.type == QuestionType.CLOZE && question.clozeItems.isNotEmpty())
            scoreForExamQuestion(index, question) * ClozeSupport.correctCount(question, userAnswer) / question.clozeItems.size
        else if (result.correct) scoreForExamQuestion(index, question) else 0.0
    }



    fun exportBanksBackupJson(bankIds: Set<String>): String {
        val selectedBanks = banks.filter { bankIds.contains(it.id) }
        return buildBackupJson(
            kind = "shiti_quiz_selected_banks",
            selectedBanks = selectedBanks,
            includeWrongBook = false,
            includeSlashedQuestions = false,
            includeFavorites = false,
            includeStudyRecords = false,
            assetMapping = null
        ).toString(2)
    }

    fun exportFullBackupJson(): String {
        return buildBackupJson(
            kind = "shiti_quiz_full_backup",
            selectedBanks = banks,
            includeWrongBook = true,
            includeSlashedQuestions = true,
            includeFavorites = true,
            includeStudyRecords = true,
            assetMapping = null
        ).toString(2)
    }

    fun exportBanksBackupZip(bankIds: Set<String>): ByteArray {
        val selectedBanks = banks.filter { bankIds.contains(it.id) }
        return buildBackupZip(
            kind = "shiti_quiz_selected_banks",
            selectedBanks = selectedBanks,
            includeWrongBook = false,
            includeSlashedQuestions = false,
            includeFavorites = false,
            includeStudyRecords = false
        )
    }

    fun exportFullBackupZip(): ByteArray {
        return buildBackupZip(
            kind = "shiti_quiz_full_backup",
            selectedBanks = banks,
            includeWrongBook = true,
            includeSlashedQuestions = true,
            includeFavorites = true,
            includeStudyRecords = true
        )
    }

    /** Throws IllegalArgumentException for unsafe, unsupported or lossy input; has no side effects. */
    fun previewBackupBytes(bytes: ByteArray): BackupContentPreview = readValidatedBackup(bytes).preview

    /** Call on the repository's owning (UI) thread, with no concurrent content edits. */
    fun replaceContentFromBackupBytes(bytes: ByteArray): String {
        val context = appContext ?: return "恢复失败：原生仓库尚未初始化。"
        val incoming = runCatching { readValidatedBackup(bytes) }
            .getOrElse { return "恢复失败：${it.message ?: "备份不安全或数据损坏"}。" }
        val previous = currentBackupContent()
        val restorePracticeMetadata = capturePracticeRestoreMetadata()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousPreferences = contentPreferenceKeys.associateWith { key -> prefs.getString(key, null) }
        val safetyDir = File(context.noBackupFilesDir, "cloud_restore_safety")
        val pending = File(safetyDir, "pending.json")
        val assetDir = File(context.filesDir, "question_assets/cloud_restore_${UUID.randomUUID()}")
        var journalWritten = false
        var persistenceAttempted = false
        try {
            check(!pending.exists()) { "存在未完成恢复，请重启应用完成本地回滚" }
            check(safetyDir.isDirectory || safetyDir.mkdirs()) { "无法创建安全备份目录" }
            // Unlike the append importer, verify that the safety ZIP itself loses nothing.
            val localFiles = contentQuestions(previous).flatMap { it.images }.map { File(it.localPath) }
                .filter { it.isFile }.distinctBy { it.absolutePath }
            check(localFiles.all { it.length() in 1..BACKUP_ENTRY_LIMIT.toLong() } &&
                localFiles.sumOf { it.length() } <= BACKUP_TOTAL_LIMIT) { "本地资产超过安全备份限制" }
            val safetyBytes = exportFullBackupZip()
            val safety = readValidatedBackup(safetyBytes)
            check(safety.preview.bankCount == previous.banks.size &&
                safety.preview.questionCount == previous.banks.sumOf { it.questions.size } &&
                safety.preview.wrongCount == previous.wrong.size &&
                safety.preview.favoriteCount == previous.favorites.size &&
                safety.preview.recordCount == previous.records.size &&
                safety.preview.slashedCount == previous.slashed.size) { "本地安全备份不完整" }
            val originalQuestions = contentQuestions(previous)
            val safetyQuestions = contentQuestions(safety.content)
            check(originalQuestions.size == safetyQuestions.size) { "安全备份记录明细不完整" }
            originalQuestions.zip(safetyQuestions).forEach { (original, saved) ->
                check(original.images.size == saved.images.size) { "安全备份图片不完整" }
                original.images.zip(saved.images).forEach { (image, savedImage) ->
                    val file = File(image.localPath)
                    if (file.isFile) check(safety.assets[savedImage.localPath]?.contentEquals(file.readBytes()) == true) {
                        "安全备份资产内容不一致"
                    }
                }
            }
            pruneCloudRestoreSafety(safetyDir, keep = 2)
            val token = "${System.currentTimeMillis()}_${UUID.randomUUID()}"
            val safetyFile = File(safetyDir, "$token.zip")
            writeSyncedFile(safetyFile, safetyBytes)
            readValidatedBackup(safetyFile.readBytes())
            val rollbackJson = JSONObject()
            previousPreferences.forEach { (key, value) -> rollbackJson.put(key, value ?: JSONObject.NULL) }
            rollbackJson.put("restoreAssetDirectory", assetDir.name)
            val journalBytes = rollbackJson.toString().toByteArray(Charsets.UTF_8)
            strictBackupJson(journalBytes, BACKUP_TOTAL_LIMIT)
            writeSyncedFile(File(safetyDir, "$token.preferences.json"), journalBytes)

            // New assets get a private, unique directory; old assets are never moved or deleted.
            val replacement = materializeBackupContent(incoming, assetDir)
            val replacementPreferences = contentPreferences(replacement)
            writeSyncedFile(pending, journalBytes)
            journalWritten = true
            persistenceAttempted = true
            check(writeContentPreferences(context, replacementPreferences)) { "内容持久化失败" }
            // All observable content/session changes abort together if publishing fails.
            Snapshot.withMutableSnapshot {
                publishBackupContent(replacement)
                resetPracticeState()
                clearExamState()
                clearExamDraft()
                check(pending.delete()) { "无法完成恢复事务日志" }
            }
            PendingQuestionInkSaves.discardAll()
            scheduleDatabaseMirror(context)
            return "已覆盖恢复 ${replacement.banks.size} 个题库、${replacement.wrong.size} 条错题、" +
                "${replacement.favorites.size} 条收藏、${replacement.records.size} 条记录；本机设置与密钥保持不变。"
        } catch (failure: Exception) {
            restorePracticeMetadata()
            val rolledBack = !persistenceAttempted || runCatching {
                writeContentPreferences(context, previousPreferences)
            }.getOrDefault(false)
            if (journalWritten) {
                if (rolledBack) pending.delete()
                else if (!pending.exists()) runCatching {
                    val journal = JSONObject()
                    previousPreferences.forEach { (key, value) -> journal.put(key, value ?: JSONObject.NULL) }
                    journal.put("restoreAssetDirectory", assetDir.name)
                    writeSyncedFile(pending, journal.toString().toByteArray(Charsets.UTF_8))
                }
            }
            // A failed mutable snapshot never exposes replacement objects or resets sessions.
            assetDir.deleteRecursively()
            return "恢复失败：${failure.message ?: "恢复事务失败"}；原内容和原资产未替换。" +
                if (!rolledBack) "磁盘回滚未完成，已保留恢复日志，请重启应用重试。" else ""
        }
    }

    private val legacyContentPreferenceKeys = listOf(
        KEY_BANKS, KEY_ACTIVE_BANK_ID, KEY_WRONG_BOOK, KEY_SLASHED_QUESTIONS,
        KEY_FAVORITE_QUESTIONS, KEY_STUDY_RECORDS
    )
    private val contentPreferenceKeys = legacyContentPreferenceKeys + listOf(
        KEY_PRACTICE_SEQUENTIAL_PROGRESS, KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS,
        KEY_EXAM_DRAFT
    )

    private data class BackupContent(
        val banks: List<QuizBank>,
        val wrong: List<WrongQuestionEntry>,
        val favorites: List<FavoriteQuestionEntry>,
        val records: List<StudyRecord>,
        val slashed: List<SlashedQuestionEntry>,
        val activeBankId: String?,
        val sequentialProgress: Map<String, Int> = emptyMap(),
        val reciteProgress: Map<String, Int> = emptyMap()
    )

    private data class ValidatedBackup(
        val content: BackupContent,
        val assets: Map<String, ByteArray>,
        val preview: BackupContentPreview
    )

    private fun currentBackupContent() = BackupContent(
        banks.toList(), wrongBook.toList(), favoriteQuestions.toList(), studyRecords.toList(),
        slashedQuestions.toList(), activeBankId,
        practiceSequentialProgress.toMap(), practiceReciteSequentialProgress.toMap()
    )

    // 这些会话字段不属于 Compose 状态，恢复事务失败时需要手动还原。
    private fun capturePracticeRestoreMetadata(): () -> Unit {
        val scopeType = practiceSessionScopeType
        val scopeName = practiceSessionScopeName
        val bankId = practiceSequentialBankId
        val startIndex = practiceSequentialStartIndex
        val recite = practiceSequentialUsesReciteProgress
        val nextIndex = practiceSequentialNextIndexAfterComplete
        val examDeadline = examDeadlineElapsedRealtime
        val examScores = examQuestionScores
        return {
            practiceSessionScopeType = scopeType
            practiceSessionScopeName = scopeName
            practiceSequentialBankId = bankId
            practiceSequentialStartIndex = startIndex
            practiceSequentialUsesReciteProgress = recite
            practiceSequentialNextIndexAfterComplete = nextIndex
            examDeadlineElapsedRealtime = examDeadline
            examQuestionScores = examScores
        }
    }

    private fun contentPreferences(content: BackupContent): Map<String, String?> = linkedMapOf(
        KEY_BANKS to banksToJson(content.banks), KEY_ACTIVE_BANK_ID to content.activeBankId,
        KEY_WRONG_BOOK to wrongBookToJson(content.wrong),
        KEY_SLASHED_QUESTIONS to slashedQuestionsToJson(content.slashed),
        KEY_FAVORITE_QUESTIONS to favoriteQuestionsToJson(content.favorites),
        KEY_STUDY_RECORDS to studyRecordsToJson(content.records),
        KEY_PRACTICE_SEQUENTIAL_PROGRESS to sequentialProgressToJson(content.sequentialProgress),
        KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS to sequentialProgressToJson(content.reciteProgress)
    )

    private fun writeContentPreferences(context: Context, values: Map<String, String?>): Boolean {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        values.forEach { (key, value) ->
            if (value == null) editor.remove(key) else editor.putString(key, value)
        }
        return editor.commit()
    }

    private fun publishBackupContent(content: BackupContent) {
        banks.clear()
        banks.addAll(content.banks)
        wrongBook.clear()
        wrongBook.addAll(content.wrong)
        favoriteQuestions.clear()
        favoriteQuestions.addAll(content.favorites)
        studyRecords.clear()
        studyRecords.addAll(content.records)
        slashedQuestions.clear()
        slashedQuestions.addAll(content.slashed)
        practiceSequentialProgress.clear()
        practiceSequentialProgress.putAll(content.sequentialProgress)
        practiceReciteSequentialProgress.clear()
        practiceReciteSequentialProgress.putAll(content.reciteProgress)
        activeBankId = content.activeBankId
    }

    private fun recoverPendingCloudRestore(context: Context) {
        val pending = File(context.noBackupFilesDir, "cloud_restore_safety/pending.json")
        if (!pending.exists()) return
        val root = strictBackupJson(pending.readBytes(), BACKUP_TOTAL_LIMIT) as? JSONObject
            ?: error("Invalid cloud restore rollback journal")
        // 升级后仍可回滚旧版本遗留的恢复事务。旧日志未改写练习进度。
        val rollbackKeys = if (root.length() == legacyContentPreferenceKeys.size + 1) {
            legacyContentPreferenceKeys
        } else contentPreferenceKeys
        check(root.length() == rollbackKeys.size + 1 && rollbackKeys.all(root::has)) {
            "Incomplete cloud restore rollback journal"
        }
        val assetName = root.getString("restoreAssetDirectory")
        check(assetName.matches(Regex("cloud_restore_[0-9a-fA-F-]{36}"))) { "Invalid rollback asset directory" }
        val values = rollbackKeys.associateWith { key ->
            check(root.isNull(key) || root.get(key) is String) { "Invalid rollback preference" }
            if (root.isNull(key)) null else root.getString(key)
        }
        check(writeContentPreferences(context, values)) { "Cloud restore rollback could not be persisted" }
        val assets = File(context.filesDir, "question_assets/$assetName")
        check(!assets.exists() || assets.deleteRecursively()) { "Cloud restore assets could not be rolled back" }
        check(pending.delete()) { "Cloud restore rollback journal could not be removed" }
    }

    private fun writeSyncedFile(target: File, bytes: ByteArray) {
        check(!target.exists()) { "Safety file already exists" }
        val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            FileOutputStream(temp).use { output -> output.write(bytes); output.fd.sync() }
            check(temp.renameTo(target)) { "Cannot publish safety file" }
        } finally {
            temp.delete()
        }
    }

    private fun pruneCloudRestoreSafety(directory: File, keep: Int) {
        val backups = directory.listFiles()?.filter { it.name.endsWith(".zip") }
            ?.sortedByDescending { it.name } ?: emptyList()
        backups.drop(keep).forEach { backup ->
            val preferences = File(directory, backup.name.removeSuffix(".zip") + ".preferences.json")
            check(!preferences.exists() || preferences.delete()) { "Cannot prune safety preferences" }
            check(backup.delete()) { "Cannot prune safety backup" }
        }
        directory.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    private const val BACKUP_ENTRY_LIMIT = 20 * 1024 * 1024
    internal const val BACKUP_JSON_LIMIT = 150 * 1024 * 1024
    internal const val BACKUP_TOTAL_LIMIT = 100 * 1024 * 1024
    private const val BACKUP_ASSET_COUNT_LIMIT = 1000
    private const val BACKUP_COUNT_LIMIT = BACKUP_ASSET_COUNT_LIMIT + 1 // 包括 backup.json

    private data class BackupZipEntry(
        val name: String, val size: Long, val crc: Long, val offset: Long,
        val compressedSize: Long, val payloadEnd: Long, val flags: Int
    )

    // ZipInputStream alone accepts a truncated/missing central directory. Verify both views.
    private fun validatedZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        fun u16(offset: Int): Int {
            require(offset >= 0 && offset + 2 <= bytes.size) { "ZIP header truncated" }
            return (bytes[offset].toInt() and 255) or ((bytes[offset + 1].toInt() and 255) shl 8)
        }
        fun u32(offset: Int): Long = u16(offset).toLong() or (u16(offset + 2).toLong() shl 16)
        val end = (bytes.size - 22 downTo maxOf(0, bytes.size - 65557)).firstOrNull { offset ->
            u32(offset) == 0x06054b50L && offset + 22 + u16(offset + 20) == bytes.size
        } ?: throw IllegalArgumentException("ZIP central directory missing or truncated")
        require(u16(end + 4) == 0 && u16(end + 6) == 0 && u16(end + 8) == u16(end + 10)) {
            "Multi-volume ZIP is unsupported"
        }
        val count = u16(end + 10)
        require(count in 1..BACKUP_COUNT_LIMIT) { "ZIP entry count exceeded or empty ZIP" }
        val centralOffset = u32(end + 16)
        require(centralOffset + u32(end + 12) == end.toLong()) { "Invalid ZIP directory bounds" }
        var cursor = centralOffset.toInt()
        val directory = mutableListOf<BackupZipEntry>()
        val names = mutableSetOf<String>()
        var declaredTotal = 0L
        repeat(count) {
            require(cursor >= 0 && cursor + 46 <= end && u32(cursor) == 0x02014b50L) { "Invalid ZIP directory" }
            val flags = u16(cursor + 8)
            require((flags and 1) == 0 && (flags and 64) == 0) { "Encrypted ZIP is unsupported" }
            require(u16(cursor + 10) in listOf(0, 8) && u16(cursor + 34) == 0) { "Unsupported ZIP entry" }
            val size = u32(cursor + 24)
            declaredTotal += size
            require(declaredTotal <= BACKUP_TOTAL_LIMIT) { "ZIP size limit exceeded" }
            val nameLength = u16(cursor + 28)
            val next = cursor.toLong() + 46 + nameLength + u16(cursor + 30) + u16(cursor + 32)
            require(next <= end && nameLength > 0) { "Truncated ZIP entry name" }
            val name = decodeBackupUtf8(bytes.copyOfRange(cursor + 46, cursor + 46 + nameLength))
            val cleanName = name.removeSuffix("/")
            require(size <= if (cleanName.endsWith(".json", ignoreCase = true)) BACKUP_JSON_LIMIT else BACKUP_ENTRY_LIMIT) { "ZIP entry size limit exceeded" }
            require(name == name.trim() && SafeZipReader.isSafeEntryName(cleanName) && names.add(cleanName)) {
                "Unsafe or duplicate ZIP entry name"
            }
            val localOffset = u32(cursor + 42)
            require(localOffset < centralOffset && u32(localOffset.toInt()) == 0x04034b50L) { "Invalid ZIP local header" }
            val local = localOffset.toInt()
            require(u16(local + 6) == flags && u16(local + 8) == u16(cursor + 10)) { "ZIP local flags/method mismatch" }
            val localNameLength = u16(local + 26)
            val payloadStart = localOffset + 30 + localNameLength + u16(local + 28)
            require(payloadStart <= centralOffset && decodeBackupUtf8(bytes.copyOfRange(local + 30,
                local + 30 + localNameLength)) == name) { "ZIP local name mismatch" }
            val compressedSize = u32(cursor + 20)
            val payloadEnd = payloadStart + compressedSize
            require(payloadEnd <= centralOffset) { "ZIP entry overlaps central directory" }
            val crc = u32(cursor + 16)
            if ((flags and 8) == 0) require(u32(local + 14) == crc && u32(local + 18) == compressedSize &&
                u32(local + 22) == size) { "ZIP local sizes/CRC mismatch" }
            directory += BackupZipEntry(name, size, crc, localOffset, compressedSize, payloadEnd, flags)
            cursor = next.toInt()
        }
        require(cursor == end && directory.map { it.offset }.distinct().size == count &&
            directory.minOf { it.offset } == 0L) { "Ambiguous ZIP directory" }
        val ordered = directory.sortedBy { it.offset }
        ordered.forEachIndexed { index, entry ->
            val nextOffset = ordered.getOrNull(index + 1)?.offset ?: centralOffset
            val gap = nextOffset - entry.payloadEnd
            if ((entry.flags and 8) == 0) require(gap == 0L) { "Unindexed ZIP data" }
            else {
                val descriptor = entry.payloadEnd.toInt()
                val start = when (gap) {
                    12L -> descriptor
                    16L -> { require(u32(descriptor) == 0x08074b50L) { "Invalid ZIP data descriptor" }; descriptor + 4 }
                    else -> throw IllegalArgumentException("Invalid ZIP data descriptor length")
                }
                require(u32(start) == entry.crc && u32(start + 4) == entry.compressedSize && u32(start + 8) == entry.size) {
                    "ZIP data descriptor mismatch"
                }
            }
        }
        val entries = linkedMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(bytes.inputStream()).use { zip ->
            ordered.forEach { expected ->
                val entry = zip.nextEntry ?: throw IllegalArgumentException("ZIP local entries missing")
                require(entry.name == expected.name) { "ZIP directory/local name mismatch" }
                val entryLimit = if (entry.name.endsWith(".json", ignoreCase = true)) BACKUP_JSON_LIMIT else BACKUP_ENTRY_LIMIT
                val data = SafeZipReader.readEntryBytes(zip, entry, entryLimit.toLong(), BACKUP_TOTAL_LIMIT - total)
                total += data.size
                require(data.size.toLong() == expected.size && entry.crc == expected.crc) { "ZIP entry size/CRC mismatch" }
                zip.closeEntry()
                if (entry.isDirectory) require(data.isEmpty()) { "ZIP directory contains data" }
                else entries[entry.name] = data
            }
            require(zip.nextEntry == null) { "ZIP entries absent from central directory" }
        }
        return entries
    }

    private fun decodeBackupUtf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes)).toString()

    private fun strictBackupJson(bytes: ByteArray, limit: Int = BACKUP_JSON_LIMIT): Any {
        require(bytes.isNotEmpty() && bytes.size <= limit) { "JSON empty or size limit exceeded" }
        val text = decodeBackupUtf8(bytes).removePrefix("\uFEFF")
        StrictBackupJsonSyntax(text).validate()
        return JSONTokener(text).nextValue()
    }

    // Android's org.json accepts comments, duplicate keys and trailing garbage: destructive
    // restore must reject these before using the existing canonical model parsers.
    private class StrictBackupJsonSyntax(private val text: String) {
        private var cursor = 0
        fun validate() {
            value(0)
            whitespace()
            require(cursor == text.length) { "Trailing JSON data" }
        }
        private fun whitespace() {
            while (cursor < text.length && text[cursor] in " \t\r\n") cursor++
        }
        private fun take(ch: Char): Boolean {
            whitespace()
            if (cursor >= text.length || text[cursor] != ch) return false
            cursor++
            return true
        }
        private fun value(depth: Int) {
            require(depth <= 64) { "JSON nesting limit exceeded" }
            whitespace()
            require(cursor < text.length) { "Truncated JSON" }
            when (text[cursor]) {
                '{' -> {
                    cursor++
                    val keys = mutableSetOf<String>()
                    if (!take('}')) {
                        do {
                            whitespace()
                            require(keys.add(string())) { "Duplicate JSON key" }
                            require(take(':')) { "Invalid JSON object" }
                            value(depth + 1)
                            if (take('}')) return
                            require(take(',')) { "Invalid JSON object separator" }
                        } while (true)
                    }
                }
                '[' -> {
                    cursor++
                    if (!take(']')) {
                        do {
                            value(depth + 1)
                            if (take(']')) return
                            require(take(',')) { "Invalid JSON array separator" }
                        } while (true)
                    }
                }
                '"' -> string()
                else -> {
                    val start = cursor
                    while (cursor < text.length && text[cursor] !in " \t\r\n,]}:") cursor++
                    val token = text.substring(start, cursor)
                    require(token in listOf("true", "false", "null") ||
                        token.matches(Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) &&
                        token.toDoubleOrNull()?.isFinite() == true) { "Invalid JSON value" }
                }
            }
        }
        private fun string(): String {
            val start = cursor
            require(cursor < text.length && text[cursor++] == '"') { "JSON string expected" }
            while (cursor < text.length) {
                val ch = text[cursor++]
                require(ch >= ' ') { "Unescaped JSON control character" }
                if (ch == '"') return JSONTokener(text.substring(start, cursor)).nextValue() as String
                if (ch == '\\') {
                    require(cursor < text.length) { "Truncated JSON escape" }
                    val escaped = text[cursor++]
                    require(escaped in "\"\\/bfnrtu") { "Invalid JSON escape" }
                    if (escaped == 'u') {
                        require(cursor + 4 <= text.length && text.substring(cursor, cursor + 4)
                            .all { it in "0123456789abcdefABCDEF" }) { "Invalid Unicode escape" }
                        cursor += 4
                    }
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }
    }

    private fun readValidatedBackup(bytes: ByteArray): ValidatedBackup {
        try {
            require(bytes.isNotEmpty() && bytes.size <= if (looksLikeZip(bytes)) BACKUP_TOTAL_LIMIT else BACKUP_JSON_LIMIT) { "Backup empty or size limit exceeded" }
            val entries = if (looksLikeZip(bytes)) validatedZipEntries(bytes) else emptyMap()
            val json = if (entries.isEmpty()) bytes else entries["backup.json"] ?: run {
                val candidates = entries.filterKeys { it.endsWith(".json", ignoreCase = true) }
                require(candidates.size == 1) { "ZIP must contain one unambiguous backup JSON" }
                candidates.values.single()
            }
            val raw = strictBackupJson(json)
            val root = when (raw) {
                is JSONObject -> raw
                is JSONArray -> if (looksLikeBankArray(raw)) JSONObject().put("banks", raw)
                    else JSONObject().put("id", "bank_json_preview").put("name", "导入题库").put("questions", raw)
                else -> throw IllegalArgumentException("Backup JSON must be an object or array")
            }
            validateBackupFields(root, strings = listOf("kind", "app", "exportedBy", "activeBankId"),
                integers = listOf("version", "schemaVersion", "crossPlatformSchemaVersion"))
            listOf("version", "schemaVersion").forEach { key ->
                if (root.has(key) && !root.isNull(key)) require(root.getInt(key) in 1..3) { "Unsupported backup version" }
            }
            if (root.has("crossPlatformSchemaVersion")) require(root.getInt("crossPlatformSchemaVersion") == 1) {
                "Unsupported cross-platform schema"
            }
            require(!root.has("crossPlatform") || root.optJSONObject("crossPlatform") != null) { "Invalid canonical state" }
            val bankArray = if (root.has("questions")) {
                validateQuestionArray(root.getJSONArray("questions"))
                JSONArray().put(JSONObject().put("id", root.optString("id").ifBlank { "bank_json_preview" })
                    .put("name", root.optString("name", root.optString("bankName", root.optString("title", "导入题库"))))
                    .put("groupName", root.optString("groupName", root.optString("group", DEFAULT_BANK_GROUP_NAME)))
                    .put("questions", root.getJSONArray("questions")))
            } else optionalBackupArray(root, "banks")
            val canonical = root.optJSONObject("crossPlatform") ?: root
            require(root.has("banks") || root.has("questions") ||
                listOf("wrongBook", "favoriteQuestions", "studyRecords", "favorites", "records")
                    .any(canonical::has)) { "No recognized backup content" }
            val bankIds = mutableSetOf<String>()
            for (i in 0 until bankArray.length()) {
                val bank = bankArray.getJSONObject(i)
                validateBackupFields(bank, strings = listOf("id", "name", "groupName"))
                require(bank.opt("id") is String && bank.optString("id").isNotBlank() && bankIds.add(bank.getString("id"))) { "Missing/duplicate bank ID" }
                val questions = bank.getJSONArray("questions")
                validateQuestionArray(questions)
                require(bank.optString("id") != "demo-bank" &&
                    !(bank.optString("name") == "示例题库" && questions.length() == 0)) { "Legacy demo bank would be discarded on restart" }
            }
            val parsedBanks = parseBanksJson(bankArray.toString())
            require(parsedBanks.size == bankArray.length()) { "Bank parsing would discard content" }
            val state = if (root.optJSONObject("crossPlatform") == null && isWebBackupJson(root) &&
                (root.optJSONObject("wrongBook") != null || root.has("favorites") || root.has("records"))) {
                canonicalizeLegacyWebContent(root, parsedBanks)
            } else canonical
            require(!state.has("favorites") && !state.has("records")) { "Unsupported or conflicting noncanonical state" }
            val wrongArray = optionalBackupArray(state, "wrongBook")
            val favoriteArray = optionalBackupArray(state, "favoriteQuestions")
            val recordArray = optionalBackupArray(state, "studyRecords")
            val slashedArray = optionalBackupArray(state, "slashedQuestions")
            validateBackupEntries(wrongArray, favoriteArray, recordArray, slashedArray)
            val wrong = parseWrongBookJson(wrongArray.toString())
            val favorites = parseFavoriteQuestionsJson(favoriteArray.toString())
            val records = parseStudyRecordsJson(recordArray.toString())
            val slashed = parseSlashedQuestionsJson(slashedArray.toString())
            require(wrong.size == wrongArray.length() && favorites.size == favoriteArray.length() &&
                records.size == recordArray.length() && slashed.size == slashedArray.length()) { "State parsing would discard content" }
            val repairs = parsedBanks.map(::sanitizeBankWithQuestionIdRepair).associateBy { it.bank.id }
            fun resolve(reference: Question, bankId: String?): Question {
                val repair = repairs[bankId]
                if (repair != null && reference.id in repair.affectedLegacyIds) {
                    val candidates = repair.repairs.filter { it.original.id == reference.id &&
                        questionMigrationFingerprint(it.original) == questionMigrationFingerprint(reference) }
                    require(candidates.size == 1) { "Ambiguous repaired question reference" }
                    return reference.copy(id = candidates.single().repaired.id)
                }
                return if (reference.id.isBlank()) reference.copy(id = UUID.randomUUID().toString()) else reference
            }
            // Preserve embedded snapshots, even when their source bank no longer exists.
            val repairedWrong = wrong.map { it.copy(question = resolve(it.question, it.bankId)) }.map(::sanitizeWrongEntry)
            val repairedFavorites = favorites.map { it.copy(question = resolve(it.question, it.bankId)) }.map(::sanitizeFavoriteEntry)
            require(repairedFavorites.map { it.bankId + "#" + it.question.id }.distinct().size == favorites.size) {
                "Duplicate favorites would be discarded on restart"
            }
            val repairedRecords = ensureUniqueStudyRecordIds(records).map { record -> record.copy(questionResults = record.questionResults.map { result ->
                result.copy(question = resolve(result.question, result.sourceBankId ?: record.bankId))
            }) }
            val repairedSlashed = slashed.map { entry ->
                val repair = repairs[entry.bankId]
                require(repair != null) { "Slashed question source bank missing" }
                if (entry.questionKey in repair.affectedLegacyIds) require(repair.repairs.count {
                    it.original.id == entry.questionKey
                } == 1) { "Ambiguous slashed question ID" }
                entry.copy(questionKey = resolveRepairedQuestionByLegacyId(entry.questionKey, repair)?.id ?: entry.questionKey)
            }
            val repairedBanks = parsedBanks.map { repairs.getValue(it.id).bank }
            require(sanitizeSlashedEntries(repairedSlashed, repairedBanks).size == slashed.size) { "Slashed state would be discarded" }
            val content = BackupContent(repairedBanks, repairedWrong, repairedFavorites, repairedRecords, repairedSlashed,
                root.optString("activeBankId").takeIf { it in bankIds } ?: repairedBanks.firstOrNull()?.id,
                sanitizeSequentialProgress(readBackupProgress(canonical, "practiceSequentialProgress"), repairedBanks),
                sanitizeSequentialProgress(readBackupProgress(canonical, "practiceReciteSequentialProgress"), repairedBanks))
            val assets = entries.filterKeys { it.startsWith("assets/") }
            contentQuestions(content).forEach { validateBackupQuestionAssets(it, assets) }
            val sourceVersion = listOf("schemaVersion", "version").firstOrNull { root.has(it) && !root.isNull(it) }
                ?.let(root::getInt)
            return ValidatedBackup(content, assets, BackupContentPreview(
                bankCount = content.banks.size, questionCount = content.banks.sumOf { it.questions.size },
                wrongCount = content.wrong.size, favoriteCount = content.favorites.size, recordCount = content.records.size,
                sourceVersion = sourceVersion, sourceKind = root.optString("kind").ifBlank { "unversioned_content" },
                exportedBy = root.optString("exportedBy").ifBlank { null },
                exportedAt = parseBackupTimeMillis(root.opt("exportedAt")), assetCount = assets.size,
                slashedCount = content.slashed.size
            ))
        } catch (failure: Exception) {
            if (failure is IllegalArgumentException) throw failure
            throw IllegalArgumentException("Backup validation failed: ${failure.message}", failure)
        }
    }

    private fun optionalBackupArray(root: JSONObject, key: String): JSONArray {
        if (!root.has(key)) return JSONArray()
        return root.optJSONArray(key) ?: throw IllegalArgumentException("$key must be an array")
    }

    private fun readBackupProgress(root: JSONObject, key: String): Map<String, Int> {
        if (!root.has(key)) return emptyMap()
        val progress = root.getJSONObject(key)
        return progress.keys().asSequence().associateWith { scope ->
            val index = when (val value = progress.get(scope)) {
                is Int -> value.toLong()
                is Long -> value
                else -> -1L
            }
            require(scope.isNotBlank() && index in 0L..Int.MAX_VALUE.toLong()) { "Invalid practice progress" }
            index.toInt()
        }
    }

    private fun validateBackupFields(
        root: JSONObject,
        strings: List<String> = emptyList(),
        integers: List<String> = emptyList(),
        numbers: List<String> = emptyList(),
        booleans: List<String> = emptyList(),
        stringArrays: List<String> = emptyList()
    ) {
        strings.forEach { key ->
            require(!root.has(key) || root.isNull(key) || root.get(key) is String) { "$key must be a string" }
        }
        (integers + numbers).forEach { key ->
            if (root.has(key) && !root.isNull(key)) {
                val value = root.get(key)
                require(value is Number && value.toDouble().isFinite()) { "$key must be a finite number" }
                if (key in integers) {
                    require(value is Int || value is Long) { "$key must be an integer" }
                    val intKeys = listOf("version", "schemaVersion", "crossPlatformSchemaVersion", "order", "width", "height",
                        "total", "correct", "wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount", "reviewLevel",
                        "durationSeconds", "duration")
                    if (key in intKeys) require(value.toLong() in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) { "$key exceeds integer range" }
                }
            }
        }
        booleans.forEach { key ->
            require(!root.has(key) || root.isNull(key) || root.get(key) is Boolean) { "$key must be boolean" }
        }
        stringArrays.forEach { key ->
            if (root.has(key)) {
                val array = root.getJSONArray(key)
                for (i in 0 until array.length()) require(array.get(i) is String) { "$key must contain only strings" }
            }
        }
    }

    private fun validateQuestionArray(array: JSONArray) {
        for (i in 0 until array.length()) validateBackupQuestion(array.getJSONObject(i))
        require(parseQuestionsArray(array).size == array.length()) { "Question parsing would discard content" }
    }

    private fun validateBackupQuestion(question: JSONObject) {
        validateBackupFields(question,
            strings = listOf("id", "number", "type", "question", "analysis", "category", "group", "volume", "subject", "grade",
                "difficulty", "source", "sourceFileId", "reviewStatus"),
            integers = listOf("version"), numbers = listOf("score", "aiConfidence"),
            stringArrays = listOf("knowledgePoints", "tags", "warnings"))
        require(!question.has("question") || question.opt("question") is String) { "Invalid question text" }
        if (question.has("type")) {
            val type = question.optString("type").trim().lowercase(Locale.ROOT).replace("-", "_").replace(" ", "_")
            require(type in listOf("", "single", "single_choice", "singlechoice", "choice", "radio", "multiple",
                "multiple_choice", "multiplechoice", "multi", "checkbox", "judge", "judgement", "judgment", "true_false",
                "truefalse", "boolean", "cloze", "cloze_test", "clozetest", "blank", "fill_blank", "fillblank", "fill_in_blank", "short", "subjective", "essay", "qa", "question_answer")) {
                "Unknown question type would fall back to single choice"
            }
        }
        val options = question.opt("options")
        if (question.has("options")) {
            require(options is JSONArray || options is JSONObject) { "Invalid question options" }
            fun option(value: Any) {
                require(value is String && value.isNotBlank() || value is JSONObject) { "Invalid option" }
                if (value is JSONObject) {
                    validateBackupFields(value, strings = listOf("key", "text", "value", "content", "label"))
                    require(listOf("text", "value", "content", "label").any { value.optString(it).isNotBlank() }) { "Empty option would be lost" }
                }
            }
            if (options is JSONArray) for (i in 0 until options.length()) option(options.get(i))
            if (options is JSONObject) options.keys().forEach { key -> require(key.isNotBlank()); option(options.get(key)) }
        }
        listOf("answer", "answers", "correctAnswer", "correctAnswers").forEach { key ->
            if (question.has(key)) {
                val value = question.get(key)
                require(value is String || value is JSONArray) { "Invalid answer" }
                if (value is JSONArray) for (i in 0 until value.length()) require(value.get(i) is String) { "Invalid answer element" }
            }
        }
        if (question.has("clozeItems")) {
            require(parseQuestionType(question.optString("type")) == QuestionType.CLOZE) { "Cloze items on non-cloze question" }
            val items = question.getJSONArray("clozeItems")
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                validateBackupFields(item, strings = listOf("answer", "analysis"), integers = listOf("number"))
                require(item.getInt("number") > 0) { "Invalid cloze number" }
                val opts = item.getJSONArray("options")
                require(opts.length() >= 2) { "Incomplete cloze options" }
                for (j in 0 until opts.length()) {
                    val option = opts.getJSONObject(j)
                    validateBackupFields(option, strings = listOf("key", "text"))
                    require(option.optString("key").isNotBlank()) { "Invalid cloze option key" }
                }
            }
        }
        // Handwriting is optional metadata. Corrupt/oversized ink must never make the entire
        // bank restore fail: parseQuestion filters it and records an import warning.
        if (question.has("blankAnswers")) {
            val blanks = question.getJSONArray("blankAnswers")
            require(blanks.length() == 0 || parseQuestionType(question.optString("type")) == QuestionType.BLANK) {
                "Structured blank answers on non-blank question would be lost"
            }
            for (i in 0 until blanks.length()) {
                val value = blanks.get(i)
                require(value is String || value is JSONArray) { "Invalid structured blank answer" }
                if (value is JSONArray) {
                    for (j in 0 until value.length()) require(value.get(j) is String) { "Invalid blank answer element" }
                    require((0 until value.length()).map { value.getString(it).trim() }.filter { it.isNotBlank() }
                        .distinct().size <= 3) { "Blank answer alternatives would be truncated" }
                }
            }
        }
        val images = optionalBackupArray(question, "images")
        for (i in 0 until images.length()) {
            val image = images.getJSONObject(i)
            validateBackupFields(image, strings = listOf("id", "localPath", "dataUrl", "dataUri", "src", "url", "sourceName", "name", "alt"),
                integers = listOf("order", "width", "height", "sizeBytes"))
            require(listOf("localPath", "dataUrl", "dataUri", "src", "url").any { image.optString(it).isNotBlank() }) { "Image path missing" }
        }
        val parsed = parseQuestion(question)
        require(parsed.images.size == images.length()) { "Image parsing would discard content" }
        require(parsed.question.isNotBlank() || parsed.images.isNotEmpty()) { "Empty question snapshot" }
        if (options is JSONArray) require(parsed.options.size == options.length()) { "Option parsing would discard content" }
        if (options is JSONObject) require(parsed.options.size == options.length()) { "Option parsing would discard content" }
    }

    private fun validateBackupEntries(wrong: JSONArray, favorites: JSONArray, records: JSONArray, slashed: JSONArray) {
        for (i in 0 until wrong.length()) {
            val entry = wrong.getJSONObject(i)
            validateBackupFields(entry, strings = listOf("bankId", "bankName", "source", "status"),
                integers = listOf("timestamp", "wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount", "lastWrongAt",
                    "lastCorrectAt", "lastReviewedAt", "nextReviewAt", "reviewLevel"), stringArrays = listOf("lastAnswer"))
            require(entry.opt("bankId") is String && entry.optString("bankId").isNotBlank()) { "Wrong question bank ID missing" }
            listOf("wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount").forEach { key ->
                require(!entry.has(key) || entry.getInt(key) >= 0) { "Negative wrong/review counter" }
            }
            require(!entry.has("reviewLevel") || entry.getInt("reviewLevel") in 0..5) { "Review level would be clamped" }
            require(!entry.has("status") || WrongStatus.values().any { it.label == entry.optString("status") }) { "Unknown wrong question status" }
            validateBackupQuestion(entry.getJSONObject("question"))
        }
        for (i in 0 until favorites.length()) {
            val entry = favorites.getJSONObject(i)
            validateBackupFields(entry, strings = listOf("bankId", "bankName"), integers = listOf("favoritedAt"))
            require(entry.opt("bankId") is String && entry.optString("bankId").isNotBlank()) { "Favorite bank ID missing" }
            validateBackupQuestion(entry.getJSONObject("question"))
        }
        for (i in 0 until records.length()) {
            val record = records.getJSONObject(i)
            validateBackupFields(record, strings = listOf("id", "bankId", "bankName", "source", "title", "scopeType", "scopeName"),
                integers = listOf("total", "correct", "timestamp", "durationSeconds", "startedAt"),
                numbers = listOf("earnedScore", "totalScore"), booleans = listOf("autoSubmitted"))
            require(record.opt("id") is String && record.optString("id").isNotBlank()) { "Record ID missing" }
            require(record.optInt("total") >= 0 && record.optInt("correct") in 0..record.optInt("total")) { "Invalid record counts" }
            val results = optionalBackupArray(record, "questionResults")
            for (j in 0 until results.length()) {
                val result = results.getJSONObject(j)
                validateBackupFields(result, strings = listOf("answerText", "sourceBankId", "sourceBankName"),
                    numbers = listOf("earnedScore", "maxScore"), booleans = listOf("correct", "autoScored"),
                    stringArrays = listOf("userAnswer", "userBlankAnswers"))
                validateBackupQuestion(result.getJSONObject("question"))
            }
            require(parseStudyQuestionResults(results).size == results.length()) { "Record detail parsing would discard content" }
        }
        for (i in 0 until slashed.length()) {
            val entry = slashed.getJSONObject(i)
            validateBackupFields(entry, strings = listOf("bankId", "questionKey"), integers = listOf("slashedAt"))
            require(entry.optString("bankId").isNotBlank() && entry.optString("questionKey").isNotBlank()) { "Invalid slashed reference" }
        }
    }

    private fun canonicalizeLegacyWebContent(root: JSONObject, importedBanks: List<QuizBank>): JSONObject {
        require(!root.has("favoriteQuestions") && !root.has("studyRecords")) { "Conflicting legacy/canonical content" }
        val result = JSONObject()
        fun bankQuestion(bankId: String, questionId: String): Question {
            val candidates = importedBanks.firstOrNull { it.id == bankId }?.questions?.filter { it.id == questionId }.orEmpty()
            require(candidates.size == 1) { "Legacy state references missing/ambiguous question" }
            return candidates.single()
        }
        val wrong = JSONArray()
        if (root.has("wrongBook")) {
            val source = root.getJSONObject("wrongBook")
            source.keys().forEach { bankId ->
                val entries = source.getJSONArray(bankId)
                for (i in 0 until entries.length()) {
                    val entry = entries.getJSONObject(i)
                    validateBackupFields(entry, strings = listOf("id", "status"),
                        integers = listOf("wrongCount", "rightCount", "reviewRightCount", "streakCorrectCount", "reviewLevel"))
                    val question = bankQuestion(bankId, entry.getString("id"))
                    val now = System.currentTimeMillis()
                    val time = if (entry.has("lastWrongAt")) requireBackupTime(entry.get("lastWrongAt")) else now
                    val item = JSONObject(entry.toString()).put("bankId", bankId)
                        .put("bankName", importedBanks.first { it.id == bankId }.name)
                        .put("question", questionToJson(question)).put("lastAnswer", JSONArray())
                        .put("source", "web-backup").put("timestamp", time).put("lastWrongAt", time)
                    listOf("lastCorrectAt", "lastReviewedAt", "nextReviewAt").forEach { key ->
                        if (entry.has(key) && !entry.isNull(key)) item.put(key, requireBackupTime(entry.get(key)))
                    }
                    wrong.put(item)
                }
            }
        }
        val favorites = JSONArray()
        if (root.has("favorites")) {
            val source = root.getJSONObject("favorites")
            source.keys().forEach { bankId ->
                val ids = source.getJSONArray(bankId)
                for (i in 0 until ids.length()) {
                    require(ids.get(i) is String) { "Legacy favorite ID must be a string" }
                    val question = bankQuestion(bankId, ids.getString(i))
                    favorites.put(JSONObject().put("bankId", bankId)
                        .put("bankName", importedBanks.first { it.id == bankId }.name)
                        .put("question", questionToJson(question)).put("favoritedAt", System.currentTimeMillis()))
                }
            }
        }
        val records = JSONArray()
        val sourceRecords = optionalBackupArray(root, "records")
        for (i in 0 until sourceRecords.length()) {
            val record = sourceRecords.getJSONObject(i)
            validateBackupFields(record, strings = listOf("id", "bankId", "bankName", "mode", "scopeType", "scopeName"),
                integers = listOf("total", "correct", "duration"), numbers = listOf("score", "totalScore"),
                booleans = listOf("autoSubmitted"))
            val bankId = record.optString("bankId").ifBlank { null }
            val details = optionalBackupArray(record, "details")
            val results = JSONArray()
            for (j in 0 until details.length()) {
                val detail = details.getJSONObject(j)
                validateBackupFields(detail, strings = listOf("questionId", "type", "category", "sourceBankId", "sourceBankName"),
                    numbers = listOf("score", "fullScore"), booleans = listOf("correct", "autoScored"),
                    stringArrays = listOf("chosen", "userBlankAnswers"))
                val sourceBankId = detail.optString("sourceBankId").ifBlank { bankId }
                val nested = detail.optJSONObject("nativeQuestion") ?: detail.optJSONObject("question")
                val question = when {
                    nested != null -> { validateBackupQuestion(nested); parseQuestion(nested) }
                    importedBanks.any { it.id == sourceBankId && it.questions.any { q -> q.id == detail.optString("questionId") } } ->
                        bankQuestion(sourceBankId.orEmpty(), detail.optString("questionId"))
                    else -> {
                        require(detail.opt("question") is String && detail.getString("question").isNotBlank()) { "Legacy record detail has no usable question" }
                        val snapshot = JSONObject(detail.toString()).put("id", detail.optString("questionId").ifBlank { "record_question_${i}_$j" })
                        validateBackupQuestion(snapshot)
                        parseQuestion(snapshot)
                    }
                }
                val answers = detail.optJSONArray("answer") ?: JSONArray(question.answer)
                for (a in 0 until answers.length()) require(answers.get(a) is String) { "Legacy record answer invalid" }
                results.put(JSONObject().put("question", questionToJson(question))
                    .put("userAnswer", detail.optJSONArray("chosen") ?: JSONArray())
                    .put("userBlankAnswers", detail.optJSONArray("userBlankAnswers") ?: JSONArray())
                    .put("correct", detail.optBoolean("correct"))
                    .put("answerText", if (MultiBlankSupport.hasStructuredAnswers(question))
                        MultiBlankSupport.expectedAnswerText(question.blankAnswers) else
                        (0 until answers.length()).joinToString(" / ") { answers.getString(it) })
                    .put("earnedScore", detail.opt("score")).put("maxScore", detail.opt("fullScore"))
                    .put("autoScored", detail.optBoolean("autoScored", true)).put("sourceBankId", sourceBankId)
                    .put("sourceBankName", detail.optString("sourceBankName").ifBlank {
                        importedBanks.firstOrNull { it.id == sourceBankId }?.name.orEmpty()
                    }))
            }
            val timestamp = when {
                record.has("timestamp") -> requireBackupTime(record.get("timestamp"))
                record.has("date") -> requireBackupTime(record.get("date"))
                else -> System.currentTimeMillis()
            }
            records.put(JSONObject().put("id", record.optString("id").ifBlank { "record_web_$i" })
                .put("bankId", bankId).put("bankName", record.optString("bankName"))
                .put("source", "web").put("title", record.optString("mode", "练习"))
                .put("total", record.optInt("total", results.length())).put("correct", record.optInt("correct"))
                .put("timestamp", timestamp).put("durationSeconds", record.opt("duration"))
                .put("autoSubmitted", record.optBoolean("autoSubmitted"))
                .put("startedAt", if (record.has("startedAt") && !record.isNull("startedAt")) requireBackupTime(record.get("startedAt")) else null)
                .put("earnedScore", record.opt("score")).put("totalScore", record.opt("totalScore"))
                .put("scopeType", record.opt("scopeType")).put("scopeName", record.opt("scopeName"))
                .put("questionResults", results))
        }
        return result.put("wrongBook", wrong).put("favoriteQuestions", favorites).put("studyRecords", records)
            .put("slashedQuestions", optionalBackupArray(root, "slashedQuestions"))
    }

    private fun requireBackupTime(value: Any): Long = parseBackupTimeMillis(value)
        ?: throw IllegalArgumentException("Invalid backup timestamp")

    private fun contentQuestions(content: BackupContent): List<Question> = buildList {
        content.banks.forEach { addAll(it.questions) }
        content.wrong.forEach { add(it.question) }
        content.favorites.forEach { add(it.question) }
        content.records.forEach { record -> record.questionResults.forEach { add(it.question) } }
    }

    private fun validateBackupQuestionAssets(question: Question, assets: Map<String, ByteArray>) {
        question.images.forEach { image ->
            val path = image.localPath.trim()
            when {
                path.startsWith("data:image/", ignoreCase = true) -> backupDataImage(path)
                path.startsWith("assets/") -> require(SafeZipReader.isSafeEntryName(path) && assets[path]?.isNotEmpty() == true) { "Referenced ZIP asset missing/unsafe" }
                else -> require(isRemoteBackupImage(path)) { "Backup image is not self-contained; export an asset ZIP instead" }
            }
        }
        val embedded = embeddedDataImageRegex.findAll(question.question).toList()
        require(Regex("data:image/", RegexOption.IGNORE_CASE).findAll(question.question).count() == embedded.size) { "Invalid/unsupported embedded data image" }
        embedded.forEach { backupDataImage(it.groupValues[2]) }
        (listOf(question.question, question.analysis) + question.options.map { it.text }).forEach { text ->
            backupMarkdownImageRegex.findAll(text).forEach { match ->
                val path = match.groupValues[1]
                when {
                    path.startsWith("assets/") -> throw IllegalArgumentException("Local inline images must use the standard structured images field")
                    path.startsWith("data:image/", ignoreCase = true) -> backupDataImage(path)
                    else -> require(isRemoteBackupImage(path)) { "Inline backup image is not self-contained" }
                }
            }
        }
    }

    private val backupMarkdownImageRegex = Regex("""!\[[^\]]*\]\(\s*([^\s)]+)[^)]*\)""")

    private fun backupDataImage(uri: String): ParsedDataImage {
        val data = parseDataImageUri(uri) ?: throw IllegalArgumentException("Invalid data image")
        val raw = uri.substringAfter(',').replace(Regex("\\s+"), "")
        require(raw.matches(Regex("[A-Za-z0-9+/]+={0,2}")) &&
            ('=' !in raw || raw.length % 4 == 0) && data.bytes.size <= BACKUP_ENTRY_LIMIT &&
            Base64.encodeToString(data.bytes, Base64.NO_WRAP).trimEnd('=') == raw.trimEnd('=')) { "Invalid base64 image encoding" }
        return data
    }

    private fun isRemoteBackupImage(path: String): Boolean = runCatching {
        val uri = java.net.URI(path)
        uri.scheme?.lowercase(Locale.ROOT) in listOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null
    }.getOrDefault(false)

    private fun materializeBackupContent(backup: ValidatedBackup, assetDir: File): BackupContent {
        val installedImages = mutableMapOf<String, String>()
        var installedBytes = 0L
        fun save(key: String, bytes: ByteArray, extension: String): String = installedImages.getOrPut(key) {
            installedBytes += bytes.size
            check(bytes.isNotEmpty() && bytes.size <= BACKUP_ENTRY_LIMIT && installedBytes <= BACKUP_TOTAL_LIMIT) { "Restored asset size limit exceeded" }
            check(assetDir.isDirectory || assetDir.mkdirs()) { "Cannot create restore assets" }
            val file = File(assetDir, "${UUID.randomUUID()}.$extension")
            writeSyncedFile(file, bytes)
            check(file.readBytes().contentEquals(bytes)) { "Restored asset verification failed" }
            file.absolutePath
        }
        fun install(question: Question): Question {
            val images = question.images.map { image ->
                val path = image.localPath.trim()
                val installed = when {
                    path.startsWith("assets/") -> {
                        val extension = File(path).extension.replace(Regex("[^A-Za-z0-9]"), "").take(12).ifBlank { "bin" }
                        save(path, backup.assets.getValue(path), extension)
                    }
                    path.startsWith("data:image/", ignoreCase = true) -> {
                        val data = parseDataImageUri(path) ?: error("Validated data image became invalid")
                        save(path, data.bytes, data.extension)
                    }
                    else -> path
                }
                if (installed == path) image else image.copy(localPath = installed, sizeBytes = File(installed).length())
            }
            val withImages = question.copy(images = images)
            if (!question.question.contains("data:image/", ignoreCase = true)) return withImages
            // Reuse the existing embedded-image transformation, but reject its silent failure paths.
            val directory = File(assetDir, "embedded_${UUID.randomUUID()}")
            check(directory.mkdirs()) { "Cannot create embedded image assets" }
            val matches = embeddedDataImageRegex.findAll(question.question).toList()
            val converted = convertEmbeddedDataImages(withImages, directory)
            val added = converted.images.drop(images.size)
            check(added.size == matches.size && !converted.question.contains("data:image/", ignoreCase = true)) { "Embedded image conversion would lose data" }
            added.zip(matches).forEach { (image, match) ->
                val expected = parseDataImageUri(match.groupValues[2]) ?: error("Invalid embedded data image")
                val file = File(image.localPath)
                check(file.isFile && file.readBytes().contentEquals(expected.bytes)) { "Embedded asset conversion failed" }
                FileOutputStream(file, true).use { it.fd.sync() }
                installedBytes += expected.bytes.size
                check(installedBytes <= BACKUP_TOTAL_LIMIT) { "Restored asset size limit exceeded" }
            }
            return converted
        }
        val content = backup.content
        return content.copy(
            banks = content.banks.map { it.copy(questions = it.questions.map(::install)) },
            wrong = content.wrong.map { it.copy(question = install(it.question)) },
            favorites = content.favorites.map { it.copy(question = install(it.question)) },
            records = content.records.map { record -> record.copy(questionResults = record.questionResults.map {
                it.copy(question = install(it.question))
            }) }
        )
    }

    fun importBackupJson(context: Context, rawText: String): String {
        return importBackupBytes(
            context = context,
            fileName = "backup.json",
            bytes = rawText.toByteArray(Charsets.UTF_8)
        )
    }

    fun importBackupBytes(context: Context, fileName: String, bytes: ByteArray): String {
        appContext = context.applicationContext
        if (bytes.isEmpty()) return "导入失败：文件内容为空。"
        val isZip = isZipBackup(fileName, bytes)
        val limit = if (isZip) BACKUP_TOTAL_LIMIT else BACKUP_JSON_LIMIT
        if (bytes.size > limit) return "导入失败：备份超过 ${limit / (1024 * 1024)} MiB。"
        if (File(context.noBackupFilesDir, "cloud_restore_safety/pending.json").exists()) {
            return "导入失败：请重启应用，完成上次恢复回滚后重试。"
        }
        return if (isZip) {
            importBackupZip(context, bytes)
        } else {
            importBackupJsonInternal(context, bytes.toString(Charsets.UTF_8), emptyMap())
        }
    }

    internal fun isZipBackup(fileName: String, bytes: ByteArray): Boolean =
        fileName.endsWith(".zip", ignoreCase = true) || looksLikeZip(bytes)

    fun parseImportJsonBank(rawText: String): QuizBank? {
        return parseImportJsonPreview(rawText)?.banks?.singleOrNull()
    }

    fun parseImportJsonPreview(rawText: String): JsonImportPreview? {
        return runCatching { parseStandaloneJsonPreview(rawText) }.getOrNull()
    }

    private fun parseStandaloneJsonPreview(rawText: String): JsonImportPreview? {
        val text = rawText.trim()
        if (text.isBlank()) return null

        return if (text.startsWith("[")) {
            val array = JSONArray(text)
            if (looksLikeBankArray(array)) {
                val parsedBanks = parseBanksJson(array.toString())
                if (parsedBanks.isEmpty()) return null
                JsonImportPreview(
                    banks = parsedBanks,
                    kind = "multi_bank_array",
                    message = "检测到多题库 JSON：共 ${parsedBanks.size} 个题库，将只导入题库内容。"
                )
            } else {
                val bank = parseStandaloneQuestionArrayBank(array) ?: return null
                JsonImportPreview(
                    banks = listOf(bank),
                    kind = "question_array",
                    message = "检测到题目数组 JSON：共 ${bank.questions.size} 题，将导入为一个新题库。"
                )
            }
        } else {
            val root = JSONObject(text)
            val banksArray = root.optJSONArray("banks")
            val standaloneBank = parseStandaloneBankJsonObject(root)
            when {
                standaloneBank != null -> JsonImportPreview(
                    banks = listOf(standaloneBank),
                    kind = "single_bank",
                    message = "检测到 JSON 单题库：${standaloneBank.name}，共 ${standaloneBank.questions.size} 题。"
                )
                banksArray != null -> {
                    val parsedBanks = parseBanksJson(banksArray.toString())
                    if (parsedBanks.isEmpty()) return null
                    val webBackup = isWebBackupJson(root)
                    JsonImportPreview(
                        banks = parsedBanks,
                        kind = if (webBackup) "web_backup" else "multi_bank_backup",
                        message = if (webBackup) {
                            "检测到 Web 备份包：共 ${parsedBanks.size} 个题库；将同步可映射的错题本、收藏夹和学习记录，平台专用设置不会跨端覆盖。"
                        } else {
                            "检测到多题库 JSON：共 ${parsedBanks.size} 个题库，将只导入题库内容。"
                        }
                    )
                }
                else -> null
            }
        }
    }

    private fun parseStandaloneJsonBanks(rawText: String): List<QuizBank> {
        return parseStandaloneJsonPreview(rawText)?.banks.orEmpty()
    }

    private fun looksLikeBankArray(array: JSONArray): Boolean {
        if (array.length() == 0) return false
        val firstObject = array.optJSONObject(0) ?: return false
        return firstObject.optJSONArray("questions") != null
    }

    private fun isWebBackupJson(root: JSONObject): Boolean {
        if (!root.has("banks")) return false
        val kind = root.optString("kind")
        if (kind.startsWith("shiti_quiz_web") || root.has("crossPlatform")) return true
        if (kind.startsWith("shiti_quiz")) return false
        if (root.optJSONArray("favoriteQuestions") != null || root.optJSONArray("studyRecords") != null) return false
        val appName = root.optString("app")
        return appName.equals("拾题", ignoreCase = true) ||
            root.has("schemaVersion") ||
            root.has("exportType") ||
            root.has("settings") ||
            root.has("favorites") ||
            root.has("records")
    }

    private fun parseStandaloneQuestionArrayBank(array: JSONArray): QuizBank? {
        val questions = parseQuestionsArray(array)
        if (questions.isEmpty()) return null
        return sanitizeBank(
            QuizBank(
                id = "bank_json_${System.currentTimeMillis()}",
                name = "导入题库",
                groupName = DEFAULT_BANK_GROUP_NAME,
                questions = questions
            )
        )
    }

    private fun parseStandaloneBankJsonObject(root: JSONObject): QuizBank? {
        val questionsArray = root.optJSONArray("questions") ?: return null
        val questions = parseQuestionsArray(questionsArray)
        if (questions.isEmpty()) return null

        val rawName = listOf(
            root.optString("name"),
            root.optString("bankName"),
            root.optString("title")
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        val rawGroupName = listOf(
            root.optString("groupName"),
            root.optString("group"),
            root.optString("category")
        ).firstOrNull { it.isNotBlank() }.orEmpty()

        return sanitizeBank(
            QuizBank(
                id = root.optString("id").ifBlank { "bank_json_${System.currentTimeMillis()}" },
                name = rawName.ifBlank { "导入题库" },
                groupName = rawGroupName.ifBlank { DEFAULT_BANK_GROUP_NAME },
                questions = questions
            )
        )
    }

    private data class BackupAsset(
        val backupPath: String,
        val file: File
    )

    private fun buildBackupZip(
        kind: String,
        selectedBanks: List<QuizBank>,
        includeWrongBook: Boolean,
        includeSlashedQuestions: Boolean,
        includeFavorites: Boolean,
        includeStudyRecords: Boolean
    ): ByteArray {
        val assetMapping = mutableMapOf<String, BackupAsset>()
        val root = buildBackupJson(
            kind = kind,
            selectedBanks = selectedBanks,
            includeWrongBook = includeWrongBook,
            includeSlashedQuestions = includeSlashedQuestions,
            includeFavorites = includeFavorites,
            includeStudyRecords = includeStudyRecords,
            assetMapping = assetMapping
        )
        val assets = assetMapping.values.toList()
        if (assets.size > BACKUP_ASSET_COUNT_LIMIT) {
            throw BackupExportException("一个备份最多包含 $BACKUP_ASSET_COUNT_LIMIT 张不同的图片。请分批导出题库。")
        }
        val jsonBytes = root.toString(2).toByteArray(Charsets.UTF_8)
        if (jsonBytes.size > BACKUP_JSON_LIMIT) {
            throw BackupExportException("备份中的题库和学习记录过大。请分批导出题库。")
        }
        var totalSize = jsonBytes.size.toLong()
        for (asset in assets) {
            if (!asset.file.isFile) throw BackupExportException("备份所需的图片已无法读取。请检查题库图片后重试。")
            val size = asset.file.length()
            if (size > BACKUP_ENTRY_LIMIT) {
                throw BackupExportException("单张图片超过 20 MiB。请压缩图片或更换后重试。")
            }
            totalSize += size
        }
        if (totalSize > BACKUP_TOTAL_LIMIT) {
            throw BackupExportException("备份内容超过 100 MiB。请分批导出题库。")
        }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(jsonBytes)
            zip.closeEntry()

            for (asset in assets) {
                zip.putNextEntry(ZipEntry(asset.backupPath))
                asset.file.inputStream().use { input -> input.copyTo(zip) }
                zip.closeEntry()
            }
        }
        if (output.size() > BACKUP_TOTAL_LIMIT) throw BackupExportException("备份文件超过 100 MiB。请分批导出题库。")
        return output.toByteArray()
    }

    private fun buildBackupJson(
        kind: String,
        selectedBanks: List<QuizBank>,
        includeWrongBook: Boolean,
        includeSlashedQuestions: Boolean,
        includeFavorites: Boolean,
        includeStudyRecords: Boolean,
        assetMapping: MutableMap<String, BackupAsset>?
    ): JSONObject {
        val root = JSONObject()
        root.put("app", "拾题")
        root.put("kind", kind)
        root.put("version", 3)
        root.put("schemaVersion", 3)
        root.put("crossPlatformSchemaVersion", 1)
        root.put("exportedBy", "native")
        root.put("exportedAt", System.currentTimeMillis())
        root.put("activeBankId", activeBankId)
        root.put("banks", JSONArray(banksToJson(selectedBanks, assetMapping)))
        if (includeWrongBook) root.put("wrongBook", JSONArray(wrongBookToJson(wrongBook, assetMapping)))
        if (includeSlashedQuestions) root.put("slashedQuestions", JSONArray(slashedQuestionsToJson(slashedQuestions)))
        if (includeFavorites) root.put("favoriteQuestions", JSONArray(favoriteQuestionsToJson(favoriteQuestions, assetMapping)))
        if (includeStudyRecords) {
            root.put("studyRecords", JSONArray(studyRecordsToJson(studyRecords, assetMapping)))
            root.put("practiceSequentialProgress", JSONObject(sequentialProgressToJson(practiceSequentialProgress)))
            root.put("practiceReciteSequentialProgress", JSONObject(sequentialProgressToJson(practiceReciteSequentialProgress)))
        }
        return root
    }

    private fun importBackupZip(context: Context, bytes: ByteArray): String {
        val entries = mutableMapOf<String, ByteArray>()
        var totalSize = 0L
        var entryCount = 0
        runCatching {
            ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    if (++entryCount > BACKUP_COUNT_LIMIT) return "导入失败：备份文件中的条目超过 $BACKUP_COUNT_LIMIT 个。"
                    val name = SafeZipReader.normalizeEntryName(entry.name)
                    val data = SafeZipReader.readEntryBytes(
                        zip = zip,
                        entry = entry,
                        maxSize = (if (name.endsWith(".json", ignoreCase = true)) BACKUP_JSON_LIMIT else BACKUP_ENTRY_LIMIT).toLong(),
                        maxTotalRemaining = BACKUP_TOTAL_LIMIT - totalSize
                    )
                    totalSize += data.size
                    entries[name] = data
                    zip.closeEntry()
                }
            }
        }.getOrElse { return "导入失败：ZIP 备份无法读取。" }

        val jsonBytes = entries["backup.json"]
            ?: entries.entries.firstOrNull { it.key.endsWith(".json", ignoreCase = true) }?.value
            ?: return "导入失败：ZIP 备份中没有 backup.json。"
        val assetEntries = entries.filterKeys { it.startsWith("assets/") }
        return importBackupJsonInternal(context, jsonBytes.toString(Charsets.UTF_8), assetEntries)
    }

    private fun parseBackupTimeMillis(value: Any?, fallback: Long? = null): Long? {
        if (value == null || value == JSONObject.NULL) return fallback
        if (value is Number) return value.toLong().takeIf { it > 0 } ?: fallback
        val raw = value.toString().trim()
        if (raw.isBlank()) return fallback
        raw.toLongOrNull()?.takeIf { it > 0 }?.let { return it }
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd HH:mm:ss"
        )
        patterns.forEach { pattern ->
            val parsed = runCatching {
                java.text.SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.parse(raw)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return fallback
    }

    private fun importBackupJsonInternal(
        context: Context,
        rawText: String,
        zipAssets: Map<String, ByteArray>
    ): String {
        appContext = context.applicationContext
        val text = rawText.trim()
        if (text.isBlank()) return "导入失败：文件内容为空。"

        val root = runCatching {
            if (text.startsWith("[")) {
                val array = JSONArray(text)
                if (looksLikeBankArray(array)) {
                    JSONObject().put("banks", array)
                } else {
                    JSONObject()
                        .put("name", "导入题库")
                        .put("groupName", DEFAULT_BANK_GROUP_NAME)
                        .put("questions", array)
                }
            } else {
                JSONObject(text)
            }
        }.getOrElse { return "导入失败：不是有效的 JSON / ZIP 备份文件。" }

        val isWebBackup = isWebBackupJson(root)
        val crossPlatformRoot = root.optJSONObject("crossPlatform")
        val canonicalStateRoot = crossPlatformRoot ?: root
        val preview = runCatching { parseStandaloneJsonPreview(text) }
            .getOrElse { return "导入失败：题库数据无法解析。" }
        if (preview == null) {
            val noBanks = !root.has("banks") || root.optJSONArray("banks")?.length() == 0
            val canonicalRecords = canonicalStateRoot.optJSONArray("studyRecords")
            val validRecords = canonicalRecords != null && canonicalRecords.length() > 0 && runCatching {
                validateBackupEntries(JSONArray(), JSONArray(), canonicalRecords, JSONArray())
            }.isSuccess
            val legacyRecords = root.optJSONArray("records")
            val validLegacyRecords = isWebBackup && crossPlatformRoot == null && legacyRecords != null &&
                (0 until legacyRecords.length()).any { legacyRecords.optJSONObject(it) != null }
            if (!noBanks || root.has("questions") || (!validRecords && !validLegacyRecords)) {
                return "导入失败：备份中没有可用题库或学习记录。"
            }
        }

        val assetDir = File(context.filesDir, "question_assets/backup_${UUID.randomUUID()}")
        try {
            check(assetDir.isDirectory || assetDir.mkdirs()) { "无法创建备份图片目录" }
            stageImportedZipAssets(zipAssets, assetDir)
        } catch (_: Exception) {
            assetDir.deleteRecursively()
            return "导入失败：备份图片无法写入，请检查可用存储空间后重试。"
        }
        // 导入副本会重置当前练习；先把已作答题目和顺序进度结算保留，记录会随本次合并一起保存。
        saveSequentialProgressForPracticeExit()
        finishPracticeSessionIfNeeded()
        val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previous = contentPreferenceKeys.associateWith { preferences.getString(it, null) }
        var writeAttempted = false
        val message = try {
            Snapshot.withMutableSnapshot {
                val result = mergeBackupCopy(root, preview?.banks.orEmpty(), zipAssets, assetDir)
                val replacement = contentPreferences(currentBackupContent())
                writeAttempted = true
                check(writeContentPreferences(context, replacement)) { "无法保存本地变更" }
                result
            }
        } catch (_: Exception) {
            val rolledBack = !writeAttempted || runCatching { writeContentPreferences(context, previous) }.getOrDefault(false)
            if (rolledBack) assetDir.deleteRecursively()
            return if (rolledBack) "导入失败：无法保存备份副本，请检查文件和可用存储空间后重试。"
            else "导入失败：磁盘写入状态无法确认，请释放存储空间并重启应用后检查。"
        }
        resetPracticeState()
        resetExam()
        scheduleDatabaseMirror(context)
        return message
    }

    private fun mergeBackupCopy(
        root: JSONObject,
        previewBanks: List<QuizBank>,
        zipAssets: Map<String, ByteArray>,
        assetDir: File
    ): String {
        val crossPlatformRoot = root.optJSONObject("crossPlatform")
        val canonicalStateRoot = crossPlatformRoot ?: root
        val importedBankRepairs = previewBanks
            .map { bank -> normalizeImportedBankAssets(bank, zipAssets, assetDir) }
            .map(::sanitizeBankWithQuestionIdRepair)
        val importedBanks = importedBankRepairs.map { it.bank }
        val importedRepairByBankId = importedBankRepairs.associateBy { it.bank.id }
        val idMap = mutableMapOf<String, String>()
        val now = System.currentTimeMillis()
        val importedNamesByGroup = mutableMapOf<String, MutableSet<String>>()
        val addedBanks = importedBanks.mapIndexed { index, bank ->
            val newId = "bank_${now}_$index"
            idMap[bank.id] = newId
            val cleanGroupName = normalizeBankGroupName(bank.groupName)
            val reservedNames = importedNamesByGroup.getOrPut(cleanGroupName) { mutableSetOf() }
            val cleanName = uniqueImportedBankName(
                rawName = bank.name,
                groupName = cleanGroupName,
                reservedNames = reservedNames
            )
            reservedNames += cleanName
            bank.copy(
                id = newId,
                name = cleanName,
                groupName = cleanGroupName
            )
        }
        val existingGroups = banks.mapTo(mutableSetOf()) { normalizeBankGroupName(it.groupName) }
        banks.addAll(addedBanks)
        importPracticeProgress(canonicalStateRoot, idMap, addedBanks, existingGroups)
        val importedActiveBankId = root.optString("activeBankId")
        val mappedActiveBankId = idMap[importedActiveBankId]
        if (mappedActiveBankId != null) activeBankId = mappedActiveBankId
        else if (activeBankId == null && addedBanks.isNotEmpty()) activeBankId = addedBanks.first().id

        // 旧 Web 备份没有 crossPlatform 时，按旧对象结构映射状态。
        var importedStateCount = 0
        if (crossPlatformRoot == null && isWebBackupJson(root)) {
            // Web wrongBook: {bankId: [{id, wrongCount, rightCount, lastWrongAt, lastCorrectAt, status}]}
            val webWrongBookObj = root.optJSONObject("wrongBook")
            if (webWrongBookObj != null) {
                val importedWrongBook = mutableListOf<WrongQuestionEntry>()
                val bankIdKeys = webWrongBookObj.keys()
                while (bankIdKeys.hasNext()) {
                    val originalBankId = bankIdKeys.next()
                    val mappedBankId = idMap[originalBankId] ?: continue
                    val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId } ?: continue
                    val entries = webWrongBookObj.optJSONArray(originalBankId) ?: continue
                    for (k in 0 until entries.length()) {
                        val entry = entries.optJSONObject(k) ?: continue
                        val qid = entry.optString("id")
                        val repair = importedRepairByBankId[originalBankId]
                        val repairedQuestion = resolveRepairedQuestionByLegacyId(qid, repair)
                        val question = repairedQuestion
                            ?.let { repaired -> mappedBank.questions.firstOrNull { it.id == repaired.id } }
                            ?: mappedBank.questions.firstOrNull { it.id == qid }
                            ?: continue
                        importedWrongBook.add(
                            WrongQuestionEntry(
                                bankId = mappedBankId,
                                bankName = mappedBank.name,
                                question = question,
                                lastAnswer = emptyList(),
                                source = "web-backup",
                                timestamp = parseBackupTimeMillis(entry.opt("lastWrongAt"), System.currentTimeMillis()) ?: System.currentTimeMillis(),
                                wrongCount = entry.optInt("wrongCount", 1),
                                rightCount = entry.optInt("rightCount", 0),
                                reviewRightCount = entry.optInt("reviewRightCount", 0),
                                streakCorrectCount = entry.optInt("streakCorrectCount", 0),
                                lastWrongAt = parseBackupTimeMillis(entry.opt("lastWrongAt"), System.currentTimeMillis()) ?: System.currentTimeMillis(),
                                lastCorrectAt = if (entry.has("lastCorrectAt") && !entry.isNull("lastCorrectAt")) parseBackupTimeMillis(entry.opt("lastCorrectAt")) else null,
                                status = entry.optString("status", "未掌握").ifBlank { "未掌握" },
                                lastReviewedAt = if (entry.has("lastReviewedAt") && !entry.isNull("lastReviewedAt")) parseBackupTimeMillis(entry.opt("lastReviewedAt")) else null,
                                nextReviewAt = if (entry.has("nextReviewAt") && !entry.isNull("nextReviewAt")) parseBackupTimeMillis(entry.opt("nextReviewAt")) else null,
                                reviewLevel = entry.optInt("reviewLevel", 0)
                            )
                        )
                    }
                }
                wrongBook.addAll(0, importedWrongBook)
                importedStateCount += importedWrongBook.size
            }
            // Web favorites: {bankId: [questionId, ...]}
            val webFavoritesObj = root.optJSONObject("favorites")
            if (webFavoritesObj != null) {
                val importedFavorites = mutableListOf<FavoriteQuestionEntry>()
                val bankIdKeys = webFavoritesObj.keys()
                while (bankIdKeys.hasNext()) {
                    val originalBankId = bankIdKeys.next()
                    val mappedBankId = idMap[originalBankId] ?: continue
                    val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId } ?: continue
                    val qids = webFavoritesObj.optJSONArray(originalBankId) ?: continue
                    for (k in 0 until qids.length()) {
                        val qid = qids.optString(k)
                        val repair = importedRepairByBankId[originalBankId]
                        val repairedQuestion = resolveRepairedQuestionByLegacyId(qid, repair)
                        val question = repairedQuestion
                            ?.let { repaired -> mappedBank.questions.firstOrNull { it.id == repaired.id } }
                            ?: mappedBank.questions.firstOrNull { it.id == qid }
                            ?: continue
                        importedFavorites.add(FavoriteQuestionEntry(question = question, bankId = mappedBankId, bankName = mappedBank.name, favoritedAt = System.currentTimeMillis()))
                    }
                }
                favoriteQuestions.addAll(0, importedFavorites)
                importedStateCount += importedFavorites.size
            }
            // Web records: resolve questionId back to the imported bank so record details remain usable.
            val webRecords = root.optJSONArray("records")
            if (webRecords != null) {
                val importedRecords = mutableListOf<StudyRecord>()
                for (k in 0 until webRecords.length()) {
                    val rec = webRecords.optJSONObject(k) ?: continue
                    val originalBankId = rec.optString("bankId")
                    val mappedBankId = idMap[originalBankId] ?: originalBankId
                    val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId }
                    val details = rec.optJSONArray("details")
                    val questionResults = if (details != null) {
                        buildList {
                            for (d in 0 until details.length()) {
                                val detail = details.optJSONObject(d) ?: continue
                                val nestedQuestion = (detail.optJSONObject("nativeQuestion") ?: detail.optJSONObject("question"))
                                    ?.let { runCatching { parseQuestion(it) }.getOrNull() }
                                val questionId = detail.optString("questionId")
                                val originalSourceBankId = detail.optString("sourceBankId").ifBlank { originalBankId }
                                val mappedSourceBankId = idMap[originalSourceBankId] ?: originalSourceBankId
                                val detailSourceBank = addedBanks.firstOrNull { it.id == mappedSourceBankId }
                                val repair = importedRepairByBankId[originalSourceBankId]
                                val resolvedQuestion = nestedQuestion?.let { reference ->
                                    val repaired = resolveRepairedQuestion(reference, repair)
                                    normalizeImportedQuestionAssets(reference.copy(id = repaired?.id ?: reference.id), zipAssets, assetDir)
                                }
                                    ?: resolveRepairedQuestionByLegacyId(questionId, repair)
                                        ?.let { repaired -> detailSourceBank?.questions?.firstOrNull { it.id == repaired.id } }
                                    ?: detailSourceBank?.questions?.firstOrNull { it.id == questionId }
                                    ?: Question(
                                        id = questionId.ifBlank { "record_question_${k}_$d" },
                                        type = parseQuestionType(detail.optString("type")),
                                        question = detail.optString("question"),
                                        answer = detail.optJSONArray("answer")?.let { arr ->
                                            buildList { for (i in 0 until arr.length()) add(arr.optString(i)) }
                                        }.orEmpty(),
                                        blankAnswers = parseNestedStringArray(detail.optJSONArray("blankAnswers")),
                                        category = detail.optString("category")
                                    )
                                val chosen = detail.optJSONArray("chosen")?.let { arr ->
                                    buildList { for (i in 0 until arr.length()) add(arr.optString(i)) }
                                }.orEmpty()
                                val referenceAnswer = detail.optJSONArray("answer")?.let { arr ->
                                    buildList { for (i in 0 until arr.length()) add(arr.optString(i)) }
                                }.orEmpty()
                                add(
                                    StudyQuestionResult(
                                        question = resolvedQuestion,
                                        userAnswer = chosen,
                                        userBlankAnswers = parseOrderedStringArray(detail.optJSONArray("userBlankAnswers")).ifEmpty {
                                            if (MultiBlankSupport.hasStructuredAnswers(resolvedQuestion)) chosen else emptyList()
                                        },
                                        correct = detail.optBoolean("correct"),
                                        answerText = if (MultiBlankSupport.hasStructuredAnswers(resolvedQuestion)) {
                                            MultiBlankSupport.expectedAnswerText(resolvedQuestion.blankAnswers)
                                        } else {
                                            referenceAnswer.joinToString(" / ")
                                        },
                                        earnedScore = if (detail.has("score") && !detail.isNull("score")) detail.optDouble("score") else null,
                                        maxScore = if (detail.has("fullScore") && !detail.isNull("fullScore")) detail.optDouble("fullScore") else null,
                                        autoScored = detail.optBoolean("autoScored", true),
                                        sourceBankId = detailSourceBank?.id ?: mappedSourceBankId.ifBlank { mappedBankId },
                                        sourceBankName = detailSourceBank?.name ?: detail.optString("sourceBankName")
                                            .ifBlank { mappedBank?.name.orEmpty() }
                                    )
                                )
                            }
                        }
                    } else emptyList()
                    importedRecords.add(
                        StudyRecord(
                            id = rec.optString("id", "rec_${System.currentTimeMillis()}_$k"),
                            bankId = mappedBankId.ifBlank { null },
                            bankName = rec.optString("bankName").ifBlank { mappedBank?.name.orEmpty() },
                            source = "web",
                            title = rec.optString("mode", "练习"),
                            total = rec.optInt("total", questionResults.size),
                            correct = rec.optInt("correct", questionResults.count { it.correct }),
                            timestamp = parseBackupTimeMillis(rec.opt("timestamp"), null)
                                ?: parseBackupTimeMillis(rec.opt("date"), System.currentTimeMillis())
                                ?: System.currentTimeMillis(),
                            durationSeconds = rec.optInt("duration").takeIf { it > 0 },
                            autoSubmitted = rec.optBoolean("autoSubmitted"),
                            startedAt = if (rec.has("startedAt") && !rec.isNull("startedAt")) parseBackupTimeMillis(rec.opt("startedAt")) else null,
                            earnedScore = if (rec.has("score") && !rec.isNull("score")) rec.optDouble("score") else null,
                            totalScore = if (rec.has("totalScore") && !rec.isNull("totalScore")) rec.optDouble("totalScore") else null,
                            questionResults = questionResults,
                            scopeType = rec.optString("scopeType").ifBlank { null },
                            scopeName = rec.optString("scopeName").ifBlank { null }
                        )
                    )
                }
                addImportedStudyRecords(importedRecords)
                importedStateCount += importedRecords.size
            }
            return if (importedStateCount > 0) {
                "已导入 ${addedBanks.size} 个题库；已同步错题本、收藏夹和记录。"
            } else {
                "已导入 ${addedBanks.size} 个题库。"
            }
        }

        val importedWrongBook = canonicalStateRoot.optJSONArray("wrongBook")?.let { array ->
            runCatching { parseWrongBookJson(array.toString()) }.getOrDefault(emptyList())
        }.orEmpty()
        val mappedWrongBook = importedWrongBook.mapNotNull { entry ->
            val mappedBankId = idMap[entry.bankId] ?: return@mapNotNull null
            val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId }
            val mappedBankName = mappedBank?.name ?: entry.bankName
            val originalBankId = entry.bankId
            val repair = importedRepairByBankId[originalBankId]
            val mappedQuestion = resolveRepairedQuestion(entry.question, repair)
                ?.let { repaired -> mappedBank?.questions?.firstOrNull { it.id == repaired.id } }
                ?: mappedBank?.questions?.firstOrNull { it.id == entry.question.id }
                ?: normalizeImportedQuestionAssets(entry.question, zipAssets, assetDir)
            sanitizeWrongEntry(
                entry.copy(
                    bankId = mappedBankId,
                    bankName = mappedBankName,
                    question = mappedQuestion
                )
            )
        }
        wrongBook.addAll(0, mappedWrongBook)

        val importedSlashedQuestions = canonicalStateRoot.optJSONArray("slashedQuestions")?.let { array ->
            runCatching { parseSlashedQuestionsJson(array.toString()) }.getOrDefault(emptyList())
        }.orEmpty()
        val mappedSlashedQuestions = importedSlashedQuestions.mapNotNull { entry ->
            val mappedBankId = idMap[entry.bankId] ?: return@mapNotNull null
            val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId } ?: return@mapNotNull null
            val repair = importedRepairByBankId[entry.bankId]
            val repairedQuestionKey = resolveRepairedQuestionByLegacyId(entry.questionKey, repair)?.id ?: entry.questionKey
            if (mappedBank.questions.none { question -> questionKey(question) == repairedQuestionKey }) return@mapNotNull null
            entry.copy(bankId = mappedBankId, questionKey = repairedQuestionKey)
        }.let { sanitizeSlashedEntries(it, addedBanks) }
        slashedQuestions.addAll(0, mappedSlashedQuestions)

        val importedFavorites = canonicalStateRoot.optJSONArray("favoriteQuestions")?.let { array ->
            runCatching { parseFavoriteQuestionsJson(array.toString()) }.getOrDefault(emptyList())
        }.orEmpty()
        val mappedFavorites = importedFavorites.mapNotNull { entry ->
            val mappedBankId = idMap[entry.bankId] ?: return@mapNotNull null
            val mappedBank = addedBanks.firstOrNull { it.id == mappedBankId }
            val mappedBankName = mappedBank?.name ?: entry.bankName
            val originalBankId = entry.bankId
            val repair = importedRepairByBankId[originalBankId]
            val mappedQuestion = resolveRepairedQuestion(entry.question, repair)
                ?.let { repaired -> mappedBank?.questions?.firstOrNull { it.id == repaired.id } }
                ?: mappedBank?.questions?.firstOrNull { it.id == entry.question.id }
                ?: normalizeImportedQuestionAssets(entry.question, zipAssets, assetDir)
            sanitizeFavoriteEntry(
                entry.copy(
                    bankId = mappedBankId,
                    bankName = mappedBankName,
                    question = mappedQuestion
                )
            )
        }
        favoriteQuestions.addAll(0, mappedFavorites)

        val importedRecords = canonicalStateRoot.optJSONArray("studyRecords")?.let { array ->
            runCatching { parseStudyRecordsJson(array.toString()) }.getOrDefault(emptyList())
        }.orEmpty()
        val mappedRecords = importedRecords.map { record ->
            val mappedBankId = record.bankId?.let { originalId -> idMap[originalId] ?: originalId }
            val mappedBank = mappedBankId?.let { id -> addedBanks.firstOrNull { it.id == id } }
            val mappedBankName = mappedBank?.name ?: record.bankName
            record.copy(
                bankId = mappedBankId,
                bankName = mappedBankName,
                questionResults = record.questionResults.map { result ->
                    val mappedSourceBankId = result.sourceBankId?.let { originalId -> idMap[originalId] ?: originalId }
                        ?: mappedBankId
                    val mappedSourceBank = mappedSourceBankId?.let { id -> addedBanks.firstOrNull { it.id == id } }
                    val originalSourceBankId = result.sourceBankId ?: record.bankId
                    val repair = originalSourceBankId?.let { importedRepairByBankId[it] }
                    // 记录里的题目是交卷时的快照，只调整引用的编号和图片路径。
                    val repaired = resolveRepairedQuestion(result.question, repair)
                    val snapshot = result.question.copy(id = repaired?.id ?: result.question.id)
                    val mappedQuestion = normalizeImportedQuestionAssets(snapshot, zipAssets, assetDir)
                    result.copy(
                        question = mappedQuestion,
                        sourceBankId = mappedSourceBank?.id ?: mappedSourceBankId,
                        sourceBankName = mappedSourceBank?.name ?: result.sourceBankName
                    )
                }
            )
        }
        addImportedStudyRecords(mappedRecords)

        return "已导入 ${addedBanks.size} 个题库" +
            if (mappedWrongBook.isNotEmpty() || mappedSlashedQuestions.isNotEmpty() || mappedFavorites.isNotEmpty() || mappedRecords.isNotEmpty()) {
                "，同时恢复 ${mappedWrongBook.size} 条错题、${mappedSlashedQuestions.size} 条斩题、${mappedFavorites.size} 条收藏、${mappedRecords.size} 条记录。"
            } else {
                "。"
            }
    }

    private fun remapBankAssets(bank: QuizBank, zipAssets: Map<String, ByteArray>, assetDir: File): QuizBank {
        return bank.copy(questions = bank.questions.map { remapQuestionAssets(it, zipAssets, assetDir) })
    }

    private fun importPracticeProgress(
        state: JSONObject,
        bankIds: Map<String, String>,
        addedBanks: List<QuizBank>,
        existingGroups: Set<String>
    ) {
        for ((field, destination) in listOf(
            "practiceSequentialProgress" to practiceSequentialProgress,
            "practiceReciteSequentialProgress" to practiceReciteSequentialProgress
        )) {
            val saved = runCatching { readBackupProgress(state, field) }.getOrDefault(emptyMap())
            val mapped = saved.mapNotNull { (key, index) ->
                val (scope, types) = decodeSequentialProgressKey(key) ?: return@mapNotNull null
                val newScope = if (scope.startsWith("GROUP:")) {
                    val group = normalizeBankGroupName(scope.removePrefix("GROUP:"))
                    // 已有分组的题序由本机题库决定，保留该组原有游标。
                    if (group in existingGroups) return@mapNotNull null
                    "GROUP:$group"
                } else {
                    val newId = bankIds[scope.removePrefix("BANK:")] ?: return@mapNotNull null
                    "BANK:$newId"
                }
                encodeSequentialProgressKey(newScope, types) to index
            }.toMap()
            destination.putAll(sanitizeSequentialProgress(mapped, addedBanks))
        }
    }

    private fun normalizeImportedBankAssets(bank: QuizBank, zipAssets: Map<String, ByteArray>, assetDir: File): QuizBank {
        return bank.copy(questions = bank.questions.map { normalizeImportedQuestionAssets(it, zipAssets, assetDir) })
    }

    private fun normalizeImportedQuestionAssets(question: Question, zipAssets: Map<String, ByteArray>, assetDir: File): Question {
        val convertedQuestionText = convertEmbeddedDataImages(question, assetDir)
        val convertedStructuredImages = convertDataUriQuestionImages(convertedQuestionText, assetDir)
        return remapQuestionAssets(convertedStructuredImages, zipAssets, assetDir)
    }

    private fun stageImportedZipAssets(zipAssets: Map<String, ByteArray>, assetDir: File) {
        zipAssets.forEach { (path, bytes) ->
            require(path.startsWith("assets/") && SafeZipReader.isSafeEntryName(path)) { "Invalid backup asset path" }
            val outFile = File(assetDir, path)
            val parent = checkNotNull(outFile.parentFile)
            check(parent.isDirectory || parent.mkdirs()) { "Cannot create backup asset directory" }
            outFile.writeBytes(bytes)
            check(outFile.isFile && outFile.length() == bytes.size.toLong()) { "Backup asset write incomplete" }
        }
    }

    private fun remapQuestionAssets(question: Question, zipAssets: Map<String, ByteArray>, assetDir: File): Question {
        if (question.images.isEmpty() || zipAssets.isEmpty()) return question
        return question.copy(
            images = question.images.map { image ->
                val backupPath = image.localPath.replace("\\", "/").removePrefix("/")
                val imageBytes = zipAssets[backupPath]
                if (imageBytes == null) {
                    image
                } else {
                    // ZIP 中不同子目录的同名图片必须保留各自归属；所有写入已在发布题库前完成。
                    val outFile = File(assetDir, backupPath)
                    check(outFile.isFile && outFile.length() == imageBytes.size.toLong()) { "Backup asset missing after staging" }
                    image.copy(localPath = outFile.absolutePath, sizeBytes = outFile.length())
                }
            }
        )
    }

    private val embeddedDataImageRegex = Regex(
        """!\[([^\]]*)\]\((data:image/([A-Za-z0-9.+-]+);base64,([A-Za-z0-9+/=\r\n]+))\)""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private fun convertEmbeddedDataImages(question: Question, assetDir: File): Question {
        val rawQuestion = question.question
        if (!rawQuestion.contains("data:image/", ignoreCase = true)) return question

        var nextOrder = (question.images.maxOfOrNull { it.order } ?: question.images.size) + 1
        val addedImages = mutableListOf<QuestionImage>()
        val cleanedQuestion = embeddedDataImageRegex.replace(rawQuestion) { match ->
            val alt = match.groupValues[1].ifBlank { "题目图片$nextOrder" }
            val mimeSuffix = match.groupValues[3].lowercase(Locale.ROOT)
            val base64Text = match.groupValues[4].replace(Regex("""\s+"""), "")
            val bytes = runCatching { Base64.decode(base64Text, Base64.DEFAULT) }.getOrNull()
            if (bytes == null || bytes.isEmpty()) {
                "【$alt】"
            } else {
                val ext = imageExtensionForMimeSuffix(mimeSuffix)
                val safeQuestionId = question.id.ifBlank { "question" }.replace(Regex("[^A-Za-z0-9_.-]"), "_")
                val imageId = "web_${safeQuestionId}_${nextOrder}_${System.currentTimeMillis()}"
                    .replace(Regex("[^A-Za-z0-9_.-]"), "_")
                    .take(96)
                val outFile = File(assetDir, "$imageId.$ext")
                val saved = runCatching { outFile.writeBytes(bytes) }.isSuccess
                if (saved) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    addedImages.add(
                        QuestionImage(
                            id = imageId,
                            localPath = outFile.absolutePath,
                            sourceName = "$alt.$ext",
                            order = nextOrder,
                            width = bounds.outWidth.takeIf { it > 0 },
                            height = bounds.outHeight.takeIf { it > 0 },
                            sizeBytes = outFile.length()
                        )
                    )
                    nextOrder++
                    "\n【$alt】\n"
                } else {
                    "【$alt】"
                }
            }
        }.replace(Regex("""\n{3,}"""), "\n\n").trim()

        if (addedImages.isEmpty()) return question
        return question.copy(
            question = cleanedQuestion,
            images = question.images + addedImages
        )
    }

    private fun convertDataUriQuestionImages(question: Question, assetDir: File): Question {
        if (question.images.isEmpty()) return question
        var changed = false
        val convertedImages = question.images.mapIndexed { index, image ->
            val dataUri = image.localPath.trim()
            if (!dataUri.startsWith("data:image/", ignoreCase = true)) {
                image
            } else {
                val parsed = parseDataImageUri(dataUri)
                if (parsed == null) {
                    image
                } else {
                    val safeImageId = image.id.ifBlank { "json_image_${index + 1}" }
                        .replace(Regex("[^A-Za-z0-9_.-]"), "_")
                        .take(96)
                        .ifBlank { "json_image_${index + 1}" }
                    val outFile = File(assetDir, "$safeImageId.${parsed.extension}")
                    val saved = runCatching { outFile.writeBytes(parsed.bytes) }.isSuccess
                    if (saved) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(parsed.bytes, 0, parsed.bytes.size, bounds)
                        changed = true
                        image.copy(
                            localPath = outFile.absolutePath,
                            sourceName = image.sourceName.ifBlank { "题目图片${index + 1}.${parsed.extension}" },
                            order = image.order.takeIf { it > 0 } ?: (index + 1),
                            width = image.width ?: bounds.outWidth.takeIf { it > 0 },
                            height = image.height ?: bounds.outHeight.takeIf { it > 0 },
                            sizeBytes = outFile.length()
                        )
                    } else {
                        image
                    }
                }
            }
        }
        return if (changed) question.copy(images = convertedImages) else question
    }

    private data class ParsedDataImage(
        val extension: String,
        val bytes: ByteArray
    )

    private fun parseDataImageUri(dataUri: String): ParsedDataImage? {
        val match = Regex(
            "^data:image/([A-Za-z0-9.+-]+);base64,([A-Za-z0-9+/=\\r\\n\\s]+)$",
            RegexOption.IGNORE_CASE
        ).find(dataUri.trim()) ?: return null
        val mimeSuffix = match.groupValues[1].lowercase(Locale.ROOT)
        if (!isAllowedDataImageMimeSuffix(mimeSuffix)) return null
        val base64Text = match.groupValues[2].replace(Regex("\\s+"), "")
        val bytes = runCatching { Base64.decode(base64Text, Base64.DEFAULT) }.getOrNull()
        if (bytes == null || bytes.isEmpty()) return null
        return ParsedDataImage(
            extension = imageExtensionForMimeSuffix(mimeSuffix),
            bytes = bytes
        )
    }

    private fun imageExtensionForMimeSuffix(mimeSuffix: String): String {
        return when (mimeSuffix.lowercase(Locale.ROOT)) {
            "jpeg", "jpg" -> "jpg"
            "png" -> "png"
            "gif" -> "gif"
            "webp" -> "webp"
            "bmp" -> "bmp"
            else -> "bin"
        }
    }

    private fun isAllowedDataImageMimeSuffix(mimeSuffix: String): Boolean {
        return when (mimeSuffix.lowercase(Locale.ROOT)) {
            "jpeg", "jpg", "png", "gif", "webp", "bmp" -> true
            else -> false
        }
    }

    private fun looksLikeZip(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 'P'.code.toByte() &&
            bytes[1] == 'K'.code.toByte() &&
            bytes[2] == 3.toByte() &&
            bytes[3] == 4.toByte()
    }

    fun findStudyRecord(recordId: String?): StudyRecord? {
        if (recordId.isNullOrBlank()) return null
        return studyRecords.firstOrNull { it.id == recordId }
    }

    private fun addImportedStudyRecords(records: List<StudyRecord>) {
        studyRecords.addAll(0, ensureUniqueStudyRecordIds(records, studyRecords.map { it.id }))
    }

    private fun ensureUniqueStudyRecordIds(
        records: List<StudyRecord>,
        existingIds: List<String> = emptyList()
    ): List<StudyRecord> {
        val used = existingIds.toMutableSet()
        val reserved = records.mapTo(mutableSetOf()) { it.id }
        return records.map { record ->
            if (record.id.isNotBlank() && used.add(record.id)) {
                record
            } else {
                var id: String
                do {
                    id = "record_${UUID.randomUUID()}"
                } while (id in reserved || !used.add(id))
                record.copy(id = id)
            }
        }
    }

    fun deleteStudyRecord(recordId: String): Boolean {
        if (recordId.isBlank()) return false
        val removed = studyRecords.removeAll { record -> record.id == recordId }
        if (removed) persist()
        return removed
    }

    fun clearAllLocalData(context: Context): String {
        appContext = context.applicationContext
        val pending = File(context.noBackupFilesDir, "cloud_restore_safety/pending.json")
        if (pending.exists()) return "清除失败：请重启应用，完成上次恢复回滚后重试。"
        val previous = currentBackupContent()
        val cleared = BackupContent(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), null)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previousPreferences = contentPreferenceKeys.associateWith { prefs.getString(it, null) }
        val committed = runCatching { writeContentPreferences(context, contentPreferences(cleared)) }.getOrDefault(false)
        if (!committed) {
            runCatching { writeContentPreferences(context, previousPreferences) }
            return "清除失败：无法保存本地变更，请检查可用存储空间后重试。"
        }
        PendingQuestionInkSaves.discardAll()
        publishBackupContent(cleared)
        resetRememberedWrongBookState()
        resetPracticeState()
        resetExam()
        persist()
        return if (removeClearedQuestionPictures(context, previous)) "已清除本地全部数据。"
        else "部分题图文件清理失败。题库和学习记录已清除。"
    }

    private fun removeClearedQuestionPictures(context: Context, before: BackupContent): Boolean {
        val declaredRoot = context.filesDir.absoluteFile.toPath().normalize()
        val canonicalRoot = runCatching { context.filesDir.canonicalFile.toPath() }.getOrElse { return false }
        val managedDirectories = setOf("question_assets", "review_images")
        val paths = contentQuestions(before).flatMap { it.images }.map { it.localPath }.distinct()
        var removed = true
        for (path in paths) {
            val file = File(path)
            if (!file.isAbsolute) continue
            try {
                val absolute = file.absoluteFile.toPath().normalize()
                val relative = when {
                    absolute.startsWith(declaredRoot) -> declaredRoot.relativize(absolute)
                    absolute.startsWith(canonicalRoot) -> canonicalRoot.relativize(absolute)
                    else -> continue
                }
                if (relative.nameCount < 2 || relative.getName(0).toString() !in managedDirectories) continue
                val target = file.canonicalFile
                // 只清理已保存题目引用的应用私有文件。预览、识别任务和备份目录另行管理。
                if (target.toPath() != canonicalRoot.resolve(relative) || !target.isFile) continue
                if (!target.delete()) removed = false
            } catch (_: java.io.IOException) {
                removed = false
            } catch (_: SecurityException) {
                removed = false
            } catch (_: java.nio.file.InvalidPathException) {
                // 外部或旧数据中的路径无法定位到应用管理的文件。
            }
        }
        return removed
    }

    internal fun resetForTesting() {
        PendingQuestionInkSaves.clearForTesting()
        banks.clear()
        wrongBook.clear()
        slashedQuestions.clear()
        favoriteQuestions.clear()
        practiceSequentialProgress.clear()
        practiceReciteSequentialProgress.clear()
        studyRecords.clear()
        resetRememberedWrongBookState()
        activeBankId = null
        resetPracticeState()
        initialized = false
        appContext = null
        clearExamState()
        examElapsedRealtime = { SystemClock.elapsedRealtime() }
        examWallClock = { System.currentTimeMillis() }
    }


    private fun computeSequentialProgressForActiveSession(completing: Boolean = false): Int? {
        val startIndex = practiceSequentialStartIndex ?: return null
        if (practiceSequentialBankId == null || practiceQuestions.isEmpty()) return null

        if (practiceSequentialUsesReciteProgress) {
            if (completing) {
                return (practiceSequentialNextIndexAfterComplete ?: (startIndex + practiceQuestions.size)).coerceAtLeast(0)
            }
            val currentIndex = practiceIndex.coerceIn(0, practiceQuestions.lastIndex)
            return (startIndex + currentIndex).coerceAtLeast(0)
        }

        val allSubmitted = practiceQuestions.indices.all { index ->
            practiceSessionKeyAt(index)?.let(practiceAnswerResults::containsKey) == true
        }
        if (completing || allSubmitted) {
            return (practiceSequentialNextIndexAfterComplete ?: (startIndex + practiceQuestions.size)).coerceAtLeast(0)
        }

        val targetInCurrentSession = if (practiceMode == PRACTICE_MODE_BATCH) {
            val batchStart = practiceCurrentBatchStartIndex()
            if (practiceBatchSubmitted) {
                (practiceCurrentBatchEndIndex() + 1).coerceAtMost(practiceQuestions.size)
            } else {
                batchStart
            }
        } else {
            val currentIndex = practiceIndex.coerceIn(0, practiceQuestions.lastIndex)
            val currentSubmitted = practiceSessionKeyAt(currentIndex)?.let(practiceAnswerResults::containsKey) == true
            val currentTarget = if (currentSubmitted) {
                (currentIndex + 1).coerceAtMost(practiceQuestions.size)
            } else {
                currentIndex
            }
            val highestSubmittedNext = (practiceQuestions.indices.lastOrNull { index ->
                practiceSessionKeyAt(index)?.let(practiceAnswerResults::containsKey) == true
            }?.plus(1)) ?: 0
            maxOf(currentTarget, highestSubmittedNext).coerceAtMost(practiceQuestions.lastIndex)
        }

        return if (targetInCurrentSession >= practiceQuestions.size) {
            (practiceSequentialNextIndexAfterComplete ?: (startIndex + practiceQuestions.size)).coerceAtLeast(0)
        } else {
            (startIndex + targetInCurrentSession).coerceAtLeast(0)
        }
    }

    private fun syncSequentialProgressFromSession(
        completing: Boolean = false,
        commitToPrefs: Boolean = false
    ): Boolean {
        val bankId = practiceSequentialBankId ?: return false
        val target = computeSequentialProgressForActiveSession(completing = completing) ?: return false
        val progress = if (practiceSequentialUsesReciteProgress) practiceReciteSequentialProgress else practiceSequentialProgress
        val changed = progress[bankId] != target
        progress[bankId] = target
        if (commitToPrefs && changed) {
            persistSequentialProgressNow()
        }
        return true
    }

    private fun saveSequentialProgressForPracticeExit(): Boolean {
        return syncSequentialProgressFromSession(completing = false, commitToPrefs = false)
    }

    private fun upsertPracticeSessionRecord(now: Long = System.currentTimeMillis()) {
        if (practiceQuestions.isEmpty() || practiceAnswerResults.isEmpty()) return
        val startedAt = practiceStartedAt ?: now
        val orderedResults = practiceQuestions.indices.mapNotNull { index ->
            practiceSessionKeyAt(index)?.let { practiceAnswerResults[it] }
        }
        if (orderedResults.isEmpty()) return
        val involvedBankIds = practiceQuestionSessionKeys.mapNotNull { practiceQuestionBankIds[it] }.distinct()
        val isGroupSession = practiceSessionScopeType == PRACTICE_SCOPE_GROUP
        val recordBank = if (isGroupSession) null else involvedBankIds.singleOrNull()?.let { bankId -> banks.firstOrNull { it.id == bankId } }
        val recordSource = when (practiceSourceLabel) {
            "错题本" -> "错题练习"
            "今日复习" -> "今日复习"
            "收藏夹" -> "收藏练习"
            else -> "练习"
        }
        // 同一轮逐题更新同一条记录；不同轮次即使同毫秒开始也不能互相覆盖。
        val recordId = practiceRecordId ?: "practice_${UUID.randomUUID()}".also { practiceRecordId = it }
        val record = StudyRecord(
            id = recordId,
            bankId = recordBank?.id,
            bankName = if (isGroupSession) {
                practiceSessionScopeName ?: practiceSourceLabel.ifBlank { "分组练习" }
            } else {
                recordBank?.name ?: practiceSessionScopeName ?: practiceSourceLabel.ifBlank { "未命名题库" }
            },
            source = recordSource,
            title = if (practiceSessionScopeType == PRACTICE_SCOPE_GROUP) "${practiceSessionScopeName.orEmpty()} · 分组练习" else practiceSourceLabel.ifBlank { "练习记录" },
            total = orderedResults.size,
            correct = orderedResults.count { it.autoScored && it.correct },
            timestamp = now,
            durationSeconds = ((now - startedAt) / 1000L).toInt().coerceAtLeast(0),
            autoSubmitted = false,
            startedAt = startedAt,
            questionResults = orderedResults,
            scopeType = practiceSessionScopeType,
            scopeName = practiceSessionScopeName
        )
        val existingIndex = studyRecords.indexOfFirst { it.id == record.id }
        if (existingIndex >= 0) studyRecords[existingIndex] = record else studyRecords.add(0, record)
    }

    private fun finishPracticeSessionIfNeeded(advanceSequentialProgress: Boolean = false) {
        if (practiceQuestions.isEmpty() || practiceAnswerResults.isEmpty()) return
        if (advanceSequentialProgress) {
            advanceSequentialProgressAfterComplete()
        }
        upsertPracticeSessionRecord()
        persist()
    }

    private fun advanceSequentialProgressAfterComplete() {
        val bankId = practiceSequentialBankId ?: return
        val nextIndex = practiceSequentialNextIndexAfterComplete ?: return
        val progress = if (practiceSequentialUsesReciteProgress) practiceReciteSequentialProgress else practiceSequentialProgress
        progress[bankId] = nextIndex.coerceAtLeast(0)
    }

    private fun resetPracticeState() {
        practiceQuestions = emptyList()
        practiceSourceLabel = "当前题库"
        practiceIndex = 0
        selectedAnswer = emptyList()
        practiceLastResult = null
        practiceMode = PRACTICE_MODE_INSTANT
        practiceBatchSubmitted = false
        practiceBatchGroupSize = 10
        practiceBatchGroupStartIndex = 0
        practiceBatchSubmittedSize = 0
        practiceBatchGroupOrdinal = 0
        practiceSessionResults.clear()
        practiceAnswerResults.clear()
        practiceDraftAnswers.clear()
        practiceQuestionBankIds.clear()
        practiceQuestionSessionKeys = emptyList()
        practiceOptionShuffleSeed = System.currentTimeMillis()
        practiceStartedAt = null
        practiceRecordId = null
        practiceSessionScopeType = null
        practiceSessionScopeName = null
        practiceSequentialBankId = null
        practiceSequentialStartIndex = null
        practiceSequentialUsesReciteProgress = false
        practiceSequentialNextIndexAfterComplete = null
    }

    private fun restorePracticeSelectionForCurrentQuestion() {
        val question = currentPracticeQuestion()
        val sessionKey = currentPracticeSessionKey()
        selectedAnswer = sessionKey?.let { practiceAnswerResults[it]?.userAnswer ?: practiceDraftAnswers[it] }.orEmpty()
        practiceLastResult = if (question != null && practiceMode == PRACTICE_MODE_BATCH && practiceBatchSubmitted) {
            currentPracticeSessionKey()?.let { practiceAnswerResults[it] }?.let { result ->
                QuestionCheckResult(
                    question = question,
                    userAnswer = result.userAnswer,
                    userBlankAnswers = result.userBlankAnswers,
                    correct = result.correct,
                    answerText = result.answerText,
                    autoScored = result.autoScored
                )
            }
        } else {
            null
        }
    }


    fun objectiveQuestionTypes(): Set<QuestionType> = setOf(
        QuestionType.SINGLE,
        QuestionType.MULTIPLE,
        QuestionType.JUDGE,
        QuestionType.CLOZE
    )

    fun questionTypeCounts(questions: List<Question> = activePracticePoolQuestions()): Map<QuestionType, Int> {
        return QuestionType.values().associateWith { type -> questions.count { it.type == type } }
    }

    fun practiceAnsweredCount(): Int = practiceSessionResults.size

    fun practiceAutoScoredAnsweredCount(): Int = practiceAnswerResults.values.count { it.autoScored }

    fun practiceCorrectCount(): Int = practiceAnswerResults.values.count { it.autoScored && it.correct }

    private data class QuestionIdRepair(
        val original: Question,
        val repaired: Question
    )

    private data class BankQuestionIdRepair(
        val bank: QuizBank,
        val repairs: List<QuestionIdRepair>,
        val affectedLegacyIds: Set<String>,
        val idChanged: Boolean
    )

    private fun sanitizeBank(bank: QuizBank): QuizBank {
        return sanitizeBankWithQuestionIdRepair(bank).bank
    }

    private fun sanitizeBankWithoutQuestionIdRepair(bank: QuizBank): QuizBank {
        return bank.copy(
            name = bank.name.ifBlank { "未命名题库" },
            groupName = normalizeBankGroupName(bank.groupName),
            questions = bank.questions.map(::sanitizeQuestion)
        )
    }

    private fun sanitizeBankWithQuestionIdRepair(bank: QuizBank): BankQuestionIdRepair {
        val cleanQuestions = bank.questions.map(::sanitizeQuestion)
        val idCounts = cleanQuestions.groupingBy { it.id }.eachCount()
        val affectedLegacyIds = idCounts
            .filter { (id, count) -> id.isBlank() || count > 1 }
            .keys
        val usedIds = mutableSetOf<String>()
        val repairs = bank.questions.zip(cleanQuestions).map { (originalQuestion, cleanQuestion) ->
            val repairedId = if (cleanQuestion.id.isNotBlank() && usedIds.add(cleanQuestion.id)) {
                cleanQuestion.id
            } else {
                generateUniqueQuestionId(usedIds)
            }
            val repairedQuestion = if (repairedId == cleanQuestion.id) cleanQuestion else cleanQuestion.copy(id = repairedId)
            QuestionIdRepair(
                original = originalQuestion,
                repaired = repairedQuestion
            )
        }
        val repairedBank = bank.copy(
            name = bank.name.ifBlank { "未命名题库" },
            groupName = normalizeBankGroupName(bank.groupName),
            questions = repairs.map { it.repaired }
        )
        return BankQuestionIdRepair(
            bank = repairedBank,
            repairs = repairs,
            affectedLegacyIds = affectedLegacyIds,
            idChanged = affectedLegacyIds.isNotEmpty()
        )
    }

    private fun generateUniqueQuestionId(usedIds: MutableSet<String>): String {
        while (true) {
            val candidate = UUID.randomUUID().toString()
            if (usedIds.add(candidate)) return candidate
        }
    }

    private fun questionMigrationFingerprint(question: Question): String {
        fun normalize(value: String): String {
            return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replace(Regex("""\s+"""), " ")
                .trim()
                .lowercase(Locale.ROOT)
        }
        return listOf(
            normalize(question.number),
            question.type.name,
            normalize(question.question),
            question.options.joinToString("|") { option -> "${normalize(option.key)}:${normalize(option.text)}" },
            question.answer.joinToString("|") { normalize(it) },
            question.blankAnswers.joinToString("||") { answers -> answers.joinToString("|") { normalize(it) } },
            normalize(question.category),
            question.images.sortedBy { it.order }.joinToString("|") { image ->
                listOf(image.order.toString(), normalize(image.sourceName), image.width.orEmptyText(), image.height.orEmptyText())
                    .joinToString(":")
            }
        ).joinToString("#")
    }

    private fun Int?.orEmptyText(): String = this?.toString().orEmpty()

    private fun resolveRepairedQuestion(
        reference: Question,
        repair: BankQuestionIdRepair?
    ): Question? {
        if (repair == null) return null
        if (reference.id.isNotBlank() && reference.id !in repair.affectedLegacyIds) return null
        val sameLegacyId = repair.repairs.filter { item -> item.original.id == reference.id }
        val candidates = sameLegacyId.ifEmpty { repair.repairs }
        val fingerprint = questionMigrationFingerprint(reference)
        val exactMatches = candidates.filter { item -> questionMigrationFingerprint(item.original) == fingerprint }
        if (exactMatches.isNotEmpty()) return exactMatches.first().repaired

        val normalizedStem = Normalizer.normalize(reference.question, Normalizer.Form.NFKC).trim()
        if (normalizedStem.isNotBlank()) {
            val stemMatches = candidates.filter { item ->
                item.original.type == reference.type &&
                    Normalizer.normalize(item.original.question, Normalizer.Form.NFKC).trim() == normalizedStem
            }
            if (stemMatches.size == 1) return stemMatches.single().repaired
        }

        if (reference.number.isNotBlank()) {
            val numberMatches = candidates.filter { item ->
                item.original.type == reference.type && item.original.number.trim() == reference.number.trim()
            }
            if (numberMatches.size == 1) return numberMatches.single().repaired
        }

        if (reference.id.isNotBlank()) {
            repair.repairs.firstOrNull { item -> item.repaired.id == reference.id }?.let { return it.repaired }
            if (sameLegacyId.isNotEmpty()) return sameLegacyId.first().repaired
        }
        return null
    }

    private fun resolveRepairedQuestionByLegacyId(
        legacyId: String,
        repair: BankQuestionIdRepair?
    ): Question? {
        if (repair == null || legacyId !in repair.affectedLegacyIds) return null
        return repair.repairs.firstOrNull { item -> item.original.id == legacyId }?.repaired
    }

    private fun migrateWrongEntriesForQuestionIdRepair(
        entries: List<WrongQuestionEntry>,
        repairsByBankId: Map<String, BankQuestionIdRepair>
    ): List<WrongQuestionEntry> {
        return entries.map { entry ->
            val repair = repairsByBankId[entry.bankId] ?: return@map entry
            val repairedQuestion = resolveRepairedQuestion(entry.question, repair) ?: return@map entry
            entry.copy(
                bankName = repair.bank.name,
                question = repairedQuestion
            )
        }
    }

    private fun migrateFavoriteEntriesForQuestionIdRepair(
        entries: List<FavoriteQuestionEntry>,
        repairsByBankId: Map<String, BankQuestionIdRepair>
    ): List<FavoriteQuestionEntry> {
        return entries.map { entry ->
            val repair = repairsByBankId[entry.bankId] ?: return@map entry
            val repairedQuestion = resolveRepairedQuestion(entry.question, repair) ?: return@map entry
            entry.copy(
                bankName = repair.bank.name,
                question = repairedQuestion
            )
        }
    }

    private fun migrateStudyRecordsForQuestionIdRepair(
        records: List<StudyRecord>,
        repairsByBankId: Map<String, BankQuestionIdRepair>
    ): List<StudyRecord> {
        return records.map recordLoop@ { record ->
            val migratedResults = record.questionResults.map resultLoop@ { result ->
                val sourceBankId = result.sourceBankId ?: record.bankId
                val repair = sourceBankId?.let { repairsByBankId[it] } ?: return@resultLoop result
                val repairedQuestion = resolveRepairedQuestion(result.question, repair) ?: return@resultLoop result
                result.copy(
                    question = repairedQuestion,
                    sourceBankId = result.sourceBankId ?: repair.bank.id,
                    sourceBankName = result.sourceBankName?.takeIf { it.isNotBlank() } ?: repair.bank.name
                )
            }
            if (migratedResults == record.questionResults) record else record.copy(questionResults = migratedResults)
        }
    }

    private fun migrateSlashedEntriesForQuestionIdRepair(
        entries: List<SlashedQuestionEntry>,
        repairsByBankId: Map<String, BankQuestionIdRepair>
    ): List<SlashedQuestionEntry> {
        return entries.map { entry ->
            val repair = repairsByBankId[entry.bankId] ?: return@map entry
            val candidates = repair.repairs.filter { item ->
                item.original.id in repair.affectedLegacyIds && questionKey(item.original) == entry.questionKey
            }
            val repairedQuestion = when {
                candidates.size == 1 -> candidates.single().repaired
                candidates.isNotEmpty() && candidates.first().repaired.id == entry.questionKey -> candidates.first().repaired
                else -> null
            } ?: return@map entry
            entry.copy(questionKey = repairedQuestion.id)
        }
    }

    private fun sanitizeWrongEntry(entry: WrongQuestionEntry): WrongQuestionEntry {
        val normalizedStatus = WrongStatus.normalize(entry.status)
        val normalizedReviewRightCount = entry.reviewRightCount.coerceAtLeast(0)
        val normalizedStreakCorrectCount = entry.streakCorrectCount.coerceAtLeast(0)
        val sanitizedStatus = when {
            normalizedStatus == WrongStatus.MASTERED.label -> WrongStatus.MASTERED.label
            WrongBookReview.hasMastered(normalizedStreakCorrectCount) -> WrongStatus.MASTERED.label
            else -> normalizedStatus
        }
        return entry.copy(
            question = sanitizeQuestion(entry.question),
            wrongCount = entry.wrongCount.coerceAtLeast(0),
            rightCount = entry.rightCount.coerceAtLeast(0),
            reviewRightCount = if (sanitizedStatus == WrongStatus.MASTERED.label && normalizedReviewRightCount == 0 && normalizedStreakCorrectCount == 0) 2 else normalizedReviewRightCount,
            streakCorrectCount = if (sanitizedStatus == WrongStatus.MASTERED.label && normalizedReviewRightCount == 0 && normalizedStreakCorrectCount == 0) 2 else normalizedStreakCorrectCount,
            lastWrongAt = if (entry.lastWrongAt > 0L) entry.lastWrongAt else entry.timestamp,
            status = sanitizedStatus,
            lastReviewedAt = entry.lastReviewedAt?.takeIf { it > 0L },
            nextReviewAt = entry.nextReviewAt?.takeIf { it > 0L },
            reviewLevel = entry.reviewLevel.coerceIn(0, 5)
        )
    }

    private fun sanitizeSlashedEntries(entries: List<SlashedQuestionEntry>, banks: List<QuizBank>): List<SlashedQuestionEntry> {
        val validKeysByBank = banks.associate { bank -> bank.id to bank.questions.map(::questionKey).toSet() }
        return entries
            .filter { entry -> entry.questionKey.isNotBlank() && validKeysByBank[entry.bankId]?.contains(entry.questionKey) == true }
            .distinctBy { it.bankId + "#" + it.questionKey }
    }

    private fun sanitizeFavoriteEntry(entry: FavoriteQuestionEntry): FavoriteQuestionEntry {
        return entry.copy(
            question = sanitizeQuestion(entry.question),
            favoritedAt = entry.favoritedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
    }

    private fun sanitizeFavoriteEntries(entries: List<FavoriteQuestionEntry>): List<FavoriteQuestionEntry> {
        // An embedded favorite snapshot remains usable after its source bank was removed.
        return entries
            .filter { entry -> entry.bankId.isNotBlank() && entry.question.id.isNotBlank() }
            .map(::sanitizeFavoriteEntry)
            .distinctBy { it.bankId + "#" + it.question.id }
    }

    private fun sanitizeSequentialProgress(progress: Map<String, Int>, banks: List<QuizBank>): Map<String, Int> {
        val bankById = banks.associateBy { it.id }
        val groups = banks.groupBy { normalizeBankGroupName(it.groupName) }
        return progress.mapNotNull { (rawKey, index) ->
            val decoded = decodeSequentialProgressKey(rawKey)
            val (rawScope, types) = decoded ?: (rawKey.takeIf(bankById::containsKey)?.let { it to null }
                ?: return@mapNotNull null)
            val (scope, scopeBanks) = if (rawScope.startsWith("GROUP:")) {
                val name = normalizeBankGroupName(rawScope.removePrefix("GROUP:"))
                "GROUP:$name" to groups[name].orEmpty()
            } else {
                val id = rawScope.removePrefix("BANK:")
                "BANK:$id" to listOfNotNull(bankById[id])
            }
            val count = scopeBanks.sumOf { bank -> bank.questions.count { types == null || it.type in types } }
            if (count == 0) return@mapNotNull null
            encodeSequentialProgressKey(scope, types) to index.coerceIn(0, count - 1)
        }.toMap()
    }

    private fun questionKey(question: Question): String {
        return question.id.ifBlank {
            listOf(
                question.type.name,
                question.question.trim(),
                question.options.joinToString("|") { option -> "${option.key}:${option.text}" },
                question.answer.joinToString("|"),
                question.blankAnswers.joinToString("||") { it.joinToString("|") }
            ).joinToString("#").lowercase(Locale.ROOT)
        }
    }

    private fun sanitizeQuestion(question: Question): Question {
        val blankSanitized = MultiBlankSupport.sanitizeQuestion(question)
        if (blankSanitized.type !in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.JUDGE)) return blankSanitized
        val cleanQuestion = stripEmbeddedAnswerBracket(blankSanitized.question, blankSanitized.answer)
        return if (cleanQuestion == blankSanitized.question) blankSanitized else blankSanitized.copy(question = cleanQuestion)
    }

    private fun stripEmbeddedAnswerBracket(stem: String, answer: List<String>): String {
        if (stem.isBlank() || answer.isEmpty()) return stem
        val expected = answer.flatMap(::answerToObjectiveKeys).filter { it.isNotBlank() }.sorted()
        if (expected.isEmpty()) return stem

        val match = Regex(
            """(?:[（(]\s*(?:正确答案|参考答案|答案)\s*[:：]?\s*|(?:正确答案|参考答案|答案)\s*[:：]\s*[（(]\s*)([A-Ha-h]{1,8}|正确|错误|对|错|是|否|√|×|True|False)\s*[）)]\s*[。.!！?？]?\s*$""",
            RegexOption.IGNORE_CASE
        ).findAll(stem).toList().asReversed().firstOrNull { hit ->
            embeddedAnswerToKeys(hit.groupValues[1]) == expected
        } ?: return stem

        return stem.removeRange(match.range).trimEnd()
    }

    private fun embeddedAnswerToKeys(raw: String): List<String> {
        return answerToObjectiveKeys(raw)
    }

    private fun answerToObjectiveKeys(raw: String): List<String> {
        val value = raw.trim().uppercase()
        return when {
            value.matches(Regex("""^[A-H]{1,8}$""")) -> value.map { it.toString() }.distinct().sorted()
            value in listOf("正确", "对", "是", "√", "TRUE", "T") -> listOf("A")
            value in listOf("错误", "错", "否", "×", "X", "FALSE", "F") -> listOf("B")
            else -> emptyList()
        }
    }

    private fun questionScoreForType(type: QuestionType, typeScores: Map<QuestionType, Double>): Double {
        return (typeScores[type] ?: defaultExamTypeScores()[type] ?: 1.0).coerceAtLeast(0.0)
    }

    private fun scoreForExamQuestion(index: Int, question: Question): Double =
        examQuestionScores.getOrNull(index) ?: questionScoreForType(question.type, examTypeScores)

    private fun examAnswerKeyAt(index: Int): String? = examQuestions.getOrNull(index)?.let { "EXAM:$index:${it.id}" }

    private fun defaultExamTypeScores(): Map<QuestionType, Double> = mapOf(
        QuestionType.SINGLE to 1.0,
        QuestionType.MULTIPLE to 2.0,
        QuestionType.JUDGE to 1.0,
        QuestionType.CLOZE to 1.0,
        QuestionType.BLANK to 2.0,
        QuestionType.SHORT to 5.0
    )

    private fun evaluateQuestion(
        question: Question,
        userAnswer: List<String>,
        temporaryReferenceAnswer: List<String>? = null,
        temporaryReferenceAnswerText: String? = null,
        skipAutoScoreWhenReferenceMissing: Boolean = false
    ): QuestionCheckResult {
        val structuredBlank = MultiBlankSupport.hasStructuredAnswers(question)
        val evaluation = AnswerEvaluator.evaluate(
            question = question,
            userAnswer = userAnswer,
            temporaryReferenceAnswer = temporaryReferenceAnswer,
            temporaryReferenceAnswerText = temporaryReferenceAnswerText,
            skipAutoScoreWhenReferenceMissing = skipAutoScoreWhenReferenceMissing
        )
        return QuestionCheckResult(
            question = question,
            userAnswer = evaluation.normalizedAnswer,
            userBlankAnswers = if (structuredBlank) evaluation.normalizedAnswer else emptyList(),
            correct = evaluation.correct,
            answerText = evaluation.answerText,
            autoScored = evaluation.autoScored
        )
    }

    private fun recordPracticeResult(bank: QuizBank?, question: Question, result: QuestionCheckResult) {
        studyRecords.add(
            0,
            StudyRecord(
                id = "practice_${question.id}_${System.currentTimeMillis()}",
                bankId = bank?.id,
                bankName = bank?.name ?: "未命名题库",
                source = "练习",
                title = question.question.take(24),
                total = 1,
                correct = if (result.correct) 1 else 0,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    private fun addWrongQuestion(
        bank: QuizBank?,
        question: Question,
        userAnswer: List<String>,
        source: String,
        entries: MutableList<WrongQuestionEntry> = wrongBook,
        now: Long = System.currentTimeMillis()
    ) {
        if (bank == null) return
        val index = entries.indexOfFirst { it.bankId == bank.id && it.question.id == question.id }
        val next = WrongBookReview.recordMistake(entries.getOrNull(index), bank.id, bank.name, question, userAnswer, source, now)
        if (index >= 0) entries[index] = next else entries.add(0, next)
    }

    private fun markWrongQuestionRight(
        bank: QuizBank?,
        question: Question,
        entries: MutableList<WrongQuestionEntry> = wrongBook,
        now: Long = System.currentTimeMillis()
    ) {
        val bankId = bank?.id ?: return
        val index = entries.indexOfFirst { it.bankId == bankId && it.question.id == question.id }
        if (index < 0) return
        entries[index] = WrongBookReview.recordCorrect(entries[index], question, now)
    }

    private fun clampGroupSequentialProgress(groupName: String) {
        val cleanGroup = normalizeBankGroupName(groupName)
        val questions = banks
            .filter { normalizeBankGroupName(it.groupName) == cleanGroup }
            .flatMap { bank -> bank.questions.filterNot { isQuestionSlashed(bank.id, it) } }
        clampSequentialProgressInScope("GROUP:$cleanGroup", questions)
    }

    private fun clampSequentialProgressInScope(scope: String, questions: List<Question>) {
        for (progress in listOf(practiceSequentialProgress, practiceReciteSequentialProgress)) {
            for ((key, index) in progress.toMap()) {
                val (keyScope, types) = decodeSequentialProgressKey(key) ?: continue
                if (keyScope != scope) continue
                val count = questions.count { types == null || it.type in types }
                if (count == 0) progress.remove(key)
                else progress[key] = index.coerceIn(0, count - 1)
            }
        }
    }

    private fun normalizePracticeScopeType(value: String?): String {
        return if (value == PRACTICE_SCOPE_GROUP) PRACTICE_SCOPE_GROUP else PRACTICE_SCOPE_BANK
    }

    private fun ensureValidPracticeScope() {
        if (practiceScopeType == PRACTICE_SCOPE_GROUP) {
            val cleanGroup = normalizeBankGroupName(practiceScopeValue)
            if (banks.any { normalizeBankGroupName(it.groupName) == cleanGroup }) {
                practiceScopeValue = cleanGroup
                return
            }
        } else if (banks.any { it.id == practiceScopeValue }) {
            return
        }
        fallbackPracticeScopeToActiveBank()
    }

    private fun fallbackPracticeScopeToActiveBank() {
        val fallbackBank = activeBank()
        practiceScopeType = PRACTICE_SCOPE_BANK
        practiceScopeValue = fallbackBank?.id.orEmpty()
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

    private fun resetRememberedWrongBookState() {
        rememberedWrongBookScopeKey = "all"
        rememberedWrongBookFilter = "NOT_MASTERED"
        rememberedWrongBookSort = "RECENT_WRONG"
        rememberedWrongBookTypeNames = defaultWrongBookTypeNames()
        rememberedWrongBookReviewCountMode = "ALL"
        rememberedWrongBookCustomCount = 10
    }

    private fun persistWrongBookRememberedStatePreferences() {
        val context = appContext ?: return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_REMEMBER_WRONG_BOOK_STATE, rememberWrongBookStateEnabled)
            .putString(KEY_WRONG_BOOK_REMEMBERED_SCOPE_KEY, rememberedWrongBookScopeKey)
            .putString(KEY_WRONG_BOOK_REMEMBERED_FILTER, rememberedWrongBookFilter)
            .putString(KEY_WRONG_BOOK_REMEMBERED_SORT, rememberedWrongBookSort)
            .putString(KEY_WRONG_BOOK_REMEMBERED_TYPE_NAMES, rememberedWrongBookTypeNames)
            .putString(KEY_WRONG_BOOK_REMEMBERED_REVIEW_COUNT_MODE, rememberedWrongBookReviewCountMode)
            .putInt(KEY_WRONG_BOOK_REMEMBERED_CUSTOM_COUNT, rememberedWrongBookCustomCount)
            .apply()
    }

    private fun currentPracticeWrongSource(): String {
        return when (practiceSourceLabel) {
            "错题本" -> "错题练习"
            "今日复习" -> "今日复习"
            "收藏夹" -> "收藏练习"
            else -> "练习"
        }
    }

    private fun bankForPracticeIndex(index: Int): QuizBank? {
        val sessionKey = practiceSessionKeyAt(index)
        val mappedBankId = sessionKey?.let { practiceQuestionBankIds[it] }
        return mappedBankId?.let { bankId -> banks.firstOrNull { it.id == bankId } } ?: activeBank()
    }

    private fun bankForPracticeQuestion(question: Question): QuizBank? {
        val index = practiceQuestions.indices.firstOrNull { practiceQuestions[it] === question }
            ?: practiceQuestions.indexOfFirst { it == question }.takeIf { it >= 0 }
        return index?.let(::bankForPracticeIndex) ?: activeBank()
    }

    private fun bankForExamQuestion(index: Int): QuizBank? {
        val mappedBankId = examAnswerKeyAt(index)?.let(examQuestionBankIds::get)
        return mappedBankId?.let { bankId -> banks.firstOrNull { it.id == bankId } } ?: activeBank()
    }

    private fun normalizeBankGroupName(rawName: String?): String {
        return rawName?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_BANK_GROUP_NAME
    }

    private fun uniqueBankNameForRename(rawName: String, groupName: String, bankId: String): String {
        val cleanGroupName = normalizeBankGroupName(groupName)
        val baseName = rawName.ifBlank { "未命名题库" }
        val existingNames = banks
            .filterNot { it.id == bankId }
            .filter { normalizeBankGroupName(it.groupName) == cleanGroupName }
            .map { it.name }
            .toSet()
        if (baseName !in existingNames) return baseName
        var index = 2
        var candidate: String
        do {
            candidate = "$baseName $index"
            index += 1
        } while (candidate in existingNames)
        return candidate
    }

    private fun uniqueBankNameInGroup(rawName: String, groupName: String): String {
        val cleanGroupName = normalizeBankGroupName(groupName)
        val baseName = rawName.ifBlank { "导入题库" }
        val existingNames = banks
            .filter { normalizeBankGroupName(it.groupName) == cleanGroupName }
            .map { it.name }
            .toSet()
        if (baseName !in existingNames) return baseName
        var index = 2
        var candidate: String
        do {
            candidate = "$baseName $index"
            index += 1
        } while (candidate in existingNames)
        return candidate
    }

    private fun uniqueImportedBankName(
        rawName: String,
        groupName: String,
        reservedNames: Set<String> = emptySet()
    ): String {
        val cleanGroupName = normalizeBankGroupName(groupName)
        val baseName = rawName.ifBlank { "导入题库" }
        val existingNames = banks
            .filter { normalizeBankGroupName(it.groupName) == cleanGroupName }
            .map { it.name }
            .toSet()
            .plus(reservedNames)
        if (baseName !in existingNames) return baseName
        var index = 2
        var candidate: String
        do {
            candidate = "$baseName 导入$index"
            index += 1
        } while (candidate in existingNames)
        return candidate
    }

    private fun normalizeReadingSizeMode(mode: String?): String {
        return when (mode) {
            "small", "standard", "large" -> mode
            else -> "standard"
        }
    }

    private fun normalizePracticeMode(mode: String): String {
        return when (mode) {
            PRACTICE_MODE_BATCH -> PRACTICE_MODE_BATCH
            else -> PRACTICE_MODE_INSTANT
        }
    }

    private fun normalizePracticeBatchSizeMode(mode: String): String {
        return when (mode) {
            "20", "custom" -> mode
            else -> "10"
        }
    }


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

    private fun persistExamSettlement(records: List<StudyRecord>, errors: List<WrongQuestionEntry>): Boolean {
        val context = appContext ?: return true
        return runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val nextRecords = studyRecordsToJson(records)
            val nextWrongBook = wrongBookToJson(errors)
            val previousRecords = prefs.getString(KEY_STUDY_RECORDS, null)
            val previousWrongBook = prefs.getString(KEY_WRONG_BOOK, null)
            val saved = runCatching {
                prefs.edit()
                    .putString(KEY_STUDY_RECORDS, nextRecords)
                    .putString(KEY_WRONG_BOOK, nextWrongBook)
                    .commit()
            }.getOrDefault(false)
            if (!saved) {
                // SharedPreferences 写盘失败也可能先更新内存，撤回后再允许用户重试。
                prefs.edit()
                    .putString(KEY_STUDY_RECORDS, previousRecords)
                    .putString(KEY_WRONG_BOOK, previousWrongBook)
                    .commit()
            }
            saved
        }.getOrDefault(false)
    }

    private fun persist() {
        val context = appContext ?: return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_BANKS, banksToJson(banks))
            .putString(KEY_ACTIVE_BANK_ID, activeBankId)
            .putString(KEY_PRACTICE_SCOPE_TYPE, practiceScopeType)
            .putString(KEY_PRACTICE_SCOPE_VALUE, practiceScopeValue)
            .putString(KEY_WRONG_BOOK, wrongBookToJson(wrongBook))
            .putString(KEY_SLASHED_QUESTIONS, slashedQuestionsToJson(slashedQuestions))
            .putString(KEY_FAVORITE_QUESTIONS, favoriteQuestionsToJson(favoriteQuestions))
            .putString(KEY_STUDY_RECORDS, studyRecordsToJson(studyRecords))
            .putString(KEY_PRACTICE_SEQUENTIAL_PROGRESS, sequentialProgressToJson(practiceSequentialProgress))
            .putString(KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS, sequentialProgressToJson(practiceReciteSequentialProgress))
            .putBoolean(KEY_PRACTICE_NEXT_REQUIRES_RESULT, practiceNextRequiresResult)
            .putBoolean(KEY_REMEMBER_PRACTICE_SETTINGS, rememberPracticeSettingsEnabled)
            .putBoolean(KEY_SWIPE_NAVIGATION_ENABLED, swipeNavigationEnabled)
            .putBoolean(KEY_PRACTICE_AUTO_SUBMIT_ENABLED, practiceAutoSubmitEnabled)
            .putBoolean(KEY_PRACTICE_AUTO_NEXT_ENABLED, practiceAutoNextEnabled)
            .putBoolean(KEY_PRACTICE_BATCH_AUTO_NEXT_ENABLED, practiceBatchAutoNextEnabled)
            .putBoolean(KEY_PRACTICE_INLINE_ANSWER_SETTINGS_ENABLED, practiceInlineAnswerSettingsEnabled)
            .putBoolean(KEY_PRACTICE_RECITE_MODE_ENABLED, practiceReciteModeEnabled)
            .putBoolean(KEY_PRACTICE_SLASH_ENABLED, practiceSlashEnabled)
            .putBoolean(KEY_PRACTICE_QUICK_EDIT_ENABLED, practiceQuickEditEnabled)
            .putBoolean(KEY_PRACTICE_OPTION_SHUFFLE_ENABLED, practiceOptionShuffleEnabled)
            .putBoolean(KEY_PRACTICE_PREFER_UNSEEN_ENABLED, practicePreferUnseenEnabled)
            .putBoolean(KEY_SCREEN_READER_ASSIST_ENABLED, screenReaderAssistEnabled)
            .putBoolean(KEY_EXAM_AUTO_NEXT_ENABLED, examAutoNextEnabled)
            .putBoolean(KEY_EXAM_OPTION_SHUFFLE_ENABLED, examOptionShuffleEnabled)
            .putBoolean(KEY_WRONG_BOOK_SMART_REVIEW_ENABLED, wrongBookSmartReviewEnabled)
            .putString(KEY_WRONG_BOOK_SCOPE_MODE, wrongBookScopeMode)
            .putBoolean(KEY_WRONG_BOOK_ADVANCED_REVIEW_SETTINGS_ENABLED, wrongBookAdvancedReviewSettingsEnabled)
            .putBoolean(KEY_REMEMBER_WRONG_BOOK_STATE, rememberWrongBookStateEnabled)
            .putString(KEY_WRONG_BOOK_REMEMBERED_SCOPE_KEY, rememberedWrongBookScopeKey)
            .putString(KEY_WRONG_BOOK_REMEMBERED_FILTER, rememberedWrongBookFilter)
            .putString(KEY_WRONG_BOOK_REMEMBERED_SORT, rememberedWrongBookSort)
            .putString(KEY_WRONG_BOOK_REMEMBERED_TYPE_NAMES, rememberedWrongBookTypeNames)
            .putString(KEY_WRONG_BOOK_REMEMBERED_REVIEW_COUNT_MODE, rememberedWrongBookReviewCountMode)
            .putInt(KEY_WRONG_BOOK_REMEMBERED_CUSTOM_COUNT, rememberedWrongBookCustomCount)
            .putString(KEY_PRACTICE_PREFERRED_COUNT_MODE, preferredPracticeQuestionCountMode)
            .putInt(KEY_PRACTICE_PREFERRED_CUSTOM_COUNT, preferredPracticeCustomQuestionCount)
            .putString(KEY_PRACTICE_PREFERRED_ORDER_MODE, preferredPracticeOrderMode)
            .putString(KEY_PRACTICE_PREFERRED_TYPE_NAMES, preferredPracticeTypeNames)
            .putString(KEY_PRACTICE_PREFERRED_MODE, preferredPracticeMode)
            .putString(KEY_PRACTICE_PREFERRED_BATCH_SIZE_MODE, preferredPracticeBatchSizeMode)
            .putInt(KEY_PRACTICE_PREFERRED_BATCH_CUSTOM_SIZE, preferredPracticeBatchCustomSize)
            .putBoolean(KEY_REMEMBER_EXAM_SETTINGS, rememberExamSettingsEnabled)
            .putString(KEY_EXAM_PREFERRED_COUNT_MODE, preferredExamQuestionCountMode)
            .putInt(KEY_EXAM_PREFERRED_CUSTOM_COUNT, preferredExamCustomQuestionCount)
            .putInt(KEY_EXAM_PREFERRED_DURATION_MINUTES, preferredExamDurationMinutes)
            .putString(KEY_EXAM_PREFERRED_GROUP_MODE, preferredExamGroupMode)
            .putString(KEY_EXAM_PREFERRED_TYPE_COUNTS, preferredExamTypeCountsText)
            .putString(KEY_EXAM_PREFERRED_TYPE_SCORES, preferredExamTypeScoresText)
            .putBoolean(KEY_STARTUP_SPLASH_ENABLED, startupSplashEnabled)
            .putBoolean(KEY_DARK_THEME_ENABLED, darkThemeEnabled)
            .putBoolean(KEY_CARD_ANIMATION_ENABLED, cardAnimationEnabled)
            .putBoolean(KEY_SHITI_MODE_ENABLED, shitiModeEnabled)
            .putBoolean(KEY_TABLET_SIDE_NAVIGATION_ENABLED, tabletSideNavigationEnabled)
            .putBoolean(KEY_PHONE_INK_ANNOTATIONS_ENABLED, phoneInkAnnotationsEnabled)
            .putString(KEY_QUESTION_FONT_SIZE_MODE, questionFontSizeMode)
            .putString(KEY_OPTION_FONT_SIZE_MODE, optionFontSizeMode)
            .putBoolean(KEY_COMPACT_OPTIONS_ENABLED, compactOptionsEnabled)
            .putString(KEY_AI_PROVIDER, aiProvider)
            .putString(KEY_AI_API_BASE_URL, aiApiBaseUrl)
            .putString(KEY_AI_MODEL_NAME, aiModelName)
            .putBoolean(KEY_AI_REFACTOR_ENABLED, aiRefactorEnabled)
            .putBoolean(KEY_AI_REVIEW_ENABLED, aiReviewEnabled)
            .putBoolean(KEY_AI_ANALYSIS_ENABLED, aiAnalysisEnabled)
            .putBoolean(KEY_AI_ANSWER_ENABLED, aiAnswerEnabled)
            .putBoolean(KEY_AI_SINGLE_QUESTION_ANALYSIS_ENABLED, aiSingleQuestionAnalysisEnabled)
            .putBoolean(KEY_AI_MISSING_ANSWER_REFERENCE_ENABLED, aiMissingAnswerReferenceEnabled)
            .putBoolean(KEY_AI_ONLY_ANOMALY, aiOnlyAnomaly)
            .putBoolean(KEY_AI_REQUIRE_CONFIRM, aiRequireConfirm)
            .putInt(KEY_AI_MAX_QUESTIONS, aiMaxQuestions)
            .putInt(KEY_AI_TIMEOUT_SECONDS, aiTimeoutSeconds)
            .putInt(KEY_AI_REFACTOR_MAX_CHARS, aiRefactorMaxChars)
            .commit()
        scheduleDatabaseMirror(context)
    }

    private fun persistSequentialProgressNow() {
        val context = appContext ?: return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_PRACTICE_SEQUENTIAL_PROGRESS, sequentialProgressToJson(practiceSequentialProgress))
            .putString(KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS, sequentialProgressToJson(practiceReciteSequentialProgress))
            .commit()
        scheduleDatabaseMirror(context)
    }

    private fun scheduleDatabaseMirror(context: Context) {
        runCatching { AndroidLegacyPreferencesMigration.scheduleSnapshotSync(context, banks.toList()) }
            .onFailure { android.util.Log.w("ShitiMigration", "数据库镜像排队失败，当前本地数据已保留。", it) }
    }

    private fun banksToJson(banks: List<QuizBank>, assetMapping: MutableMap<String, BackupAsset>? = null): String {
        val bankArray = JSONArray()
        banks.forEach { bank ->
            val bankJson = JSONObject()
            bankJson.put("id", bank.id)
            bankJson.put("name", bank.name)
            bankJson.put("groupName", normalizeBankGroupName(bank.groupName))
            bankJson.put("questions", questionsToJsonArray(bank.questions, assetMapping))
            bankArray.put(bankJson)
        }
        return bankArray.toString()
    }

    private fun wrongBookToJson(entries: List<WrongQuestionEntry>, assetMapping: MutableMap<String, BackupAsset>? = null): String {
        val array = JSONArray()
        entries.forEach { entry ->
            val item = JSONObject()
            item.put("bankId", entry.bankId)
            item.put("bankName", entry.bankName)
            item.put("source", entry.source)
            item.put("timestamp", entry.timestamp)
            item.put("lastAnswer", JSONArray(entry.lastAnswer))
            item.put("wrongCount", entry.wrongCount)
            item.put("rightCount", entry.rightCount)
            item.put("reviewRightCount", entry.reviewRightCount)
            item.put("streakCorrectCount", entry.streakCorrectCount)
            item.put("lastWrongAt", entry.lastWrongAt)
            if (entry.lastCorrectAt != null) item.put("lastCorrectAt", entry.lastCorrectAt)
            if (entry.lastReviewedAt != null) item.put("lastReviewedAt", entry.lastReviewedAt)
            if (entry.nextReviewAt != null) item.put("nextReviewAt", entry.nextReviewAt)
            item.put("reviewLevel", entry.reviewLevel)
            item.put("status", entry.status)
            item.put("question", questionToJson(entry.question, assetMapping))
            array.put(item)
        }
        return array.toString()
    }

    private fun slashedQuestionsToJson(entries: List<SlashedQuestionEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            val item = JSONObject()
            item.put("bankId", entry.bankId)
            item.put("questionKey", entry.questionKey)
            item.put("slashedAt", entry.slashedAt)
            array.put(item)
        }
        return array.toString()
    }

    private fun favoriteQuestionsToJson(entries: List<FavoriteQuestionEntry>, assetMapping: MutableMap<String, BackupAsset>? = null): String {
        val array = JSONArray()
        entries.forEach { entry ->
            val item = JSONObject()
            item.put("bankId", entry.bankId)
            item.put("bankName", entry.bankName)
            item.put("favoritedAt", entry.favoritedAt)
            item.put("question", questionToJson(entry.question, assetMapping))
            array.put(item)
        }
        return array.toString()
    }

    private fun sequentialProgressToJson(progress: Map<String, Int>): String {
        val root = JSONObject()
        progress.forEach { (bankId, index) ->
            if (bankId.isNotBlank()) root.put(bankId, index.coerceAtLeast(0))
        }
        return root.toString()
    }

    private fun studyRecordsToJson(records: List<StudyRecord>, assetMapping: MutableMap<String, BackupAsset>? = null): String {
        val array = JSONArray()
        records.forEach { record ->
            val item = JSONObject()
            item.put("id", record.id)
            item.put("bankId", record.bankId)
            item.put("bankName", record.bankName)
            item.put("source", record.source)
            item.put("title", record.title)
            item.put("total", record.total)
            item.put("correct", record.correct)
            item.put("timestamp", record.timestamp)
            item.put("durationSeconds", record.durationSeconds)
            item.put("autoSubmitted", record.autoSubmitted)
            item.put("startedAt", record.startedAt)
            item.put("earnedScore", record.earnedScore)
            item.put("totalScore", record.totalScore)
            item.put("scopeType", record.scopeType)
            item.put("scopeName", record.scopeName)
            item.put("questionResults", studyQuestionResultsToJson(record.questionResults, assetMapping))
            array.put(item)
        }
        return array.toString()
    }


    private fun studyQuestionResultsToJson(results: List<StudyQuestionResult>, assetMapping: MutableMap<String, BackupAsset>? = null): JSONArray {
        val array = JSONArray()
        results.forEach { result ->
            val item = JSONObject()
            item.put("question", questionToJson(result.question, assetMapping))
            item.put("userAnswer", JSONArray(result.userAnswer))
            if (result.userBlankAnswers.isNotEmpty() || MultiBlankSupport.hasStructuredAnswers(result.question)) {
                item.put("userBlankAnswers", JSONArray(result.userBlankAnswers))
            }
            item.put("correct", result.correct)
            item.put("answerText", result.answerText)
            item.put("earnedScore", result.earnedScore)
            item.put("maxScore", result.maxScore)
            item.put("autoScored", result.autoScored)
            item.put("sourceBankId", result.sourceBankId)
            item.put("sourceBankName", result.sourceBankName)
            array.put(item)
        }
        return array
    }

    private fun parseBanksJson(text: String?): List<QuizBank> {
        if (text.isNullOrBlank()) return emptyList()
        val bankArray = JSONArray(text)

        return buildList {
            for (i in 0 until bankArray.length()) {
                val bankJson = bankArray.optJSONObject(i) ?: continue
                add(
                    QuizBank(
                        id = bankJson.optString("id"),
                        name = bankJson.optString("name"),
                        questions = parseQuestionsArray(bankJson.optJSONArray("questions")),
                        groupName = normalizeBankGroupName(bankJson.optString("groupName", DEFAULT_BANK_GROUP_NAME))
                    )
                )
            }
        }
    }

    private fun parseWrongBookJson(text: String?): List<WrongQuestionEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val array = JSONArray(text)
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val questionJson = item.optJSONObject("question") ?: continue
                val answerArray = item.optJSONArray("lastAnswer") ?: JSONArray()
                val lastAnswer = buildList {
                    for (index in 0 until answerArray.length()) {
                        add(answerArray.optString(index))
                    }
                }
                val normalizedStatus = WrongStatus.normalize(item.optString("status", WrongStatus.NOT_MASTERED.label))
                val fallbackReviewRightCount = if (normalizedStatus == WrongStatus.MASTERED.label) 2 else 0
                val fallbackStreakCorrectCount = if (normalizedStatus == WrongStatus.MASTERED.label) 2 else 0
                add(
                    WrongQuestionEntry(
                        bankId = item.optString("bankId"),
                        bankName = item.optString("bankName"),
                        question = parseQuestion(questionJson),
                        lastAnswer = lastAnswer,
                        source = item.optString("source"),
                        timestamp = item.optLong("timestamp"),
                        wrongCount = item.optInt("wrongCount", 1),
                        rightCount = item.optInt("rightCount", 0),
                        reviewRightCount = item.optInt("reviewRightCount", fallbackReviewRightCount),
                        streakCorrectCount = item.optInt("streakCorrectCount", fallbackStreakCorrectCount),
                        lastWrongAt = item.optLong("lastWrongAt", item.optLong("timestamp")),
                        lastCorrectAt = if (item.has("lastCorrectAt") && !item.isNull("lastCorrectAt")) item.optLong("lastCorrectAt") else null,
                        status = normalizedStatus,
                        lastReviewedAt = if (item.has("lastReviewedAt") && !item.isNull("lastReviewedAt")) item.optLong("lastReviewedAt") else null,
                        nextReviewAt = if (item.has("nextReviewAt") && !item.isNull("nextReviewAt")) item.optLong("nextReviewAt") else null,
                        reviewLevel = item.optInt("reviewLevel", if (normalizedStatus == WrongStatus.MASTERED.label) 2 else 0)
                    )
                )
            }
        }
    }

    private fun parseSlashedQuestionsJson(text: String?): List<SlashedQuestionEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val array = JSONArray(text)
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val bankId = item.optString("bankId")
                val key = item.optString("questionKey")
                if (bankId.isBlank() || key.isBlank()) continue
                add(
                    SlashedQuestionEntry(
                        bankId = bankId,
                        questionKey = key,
                        slashedAt = item.optLong("slashedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun parseFavoriteQuestionsJson(text: String?): List<FavoriteQuestionEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val array = JSONArray(text)
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val questionJson = item.optJSONObject("question") ?: continue
                val bankId = item.optString("bankId")
                if (bankId.isBlank()) continue
                add(
                    FavoriteQuestionEntry(
                        bankId = bankId,
                        bankName = item.optString("bankName"),
                        question = parseQuestion(questionJson),
                        favoritedAt = item.optLong("favoritedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun parseSequentialProgressJson(text: String?): Map<String, Int> {
        if (text.isNullOrBlank()) return emptyMap()
        val root = JSONObject(text)
        val result = mutableMapOf<String, Int>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key.isNotBlank()) result[key] = root.optInt(key, 0).coerceAtLeast(0)
        }
        return result
    }

    private fun parseStudyRecordsJson(text: String?): List<StudyRecord> {
        if (text.isNullOrBlank()) return emptyList()
        val array = JSONArray(text)
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(
                    StudyRecord(
                        id = item.optString("id"),
                        bankId = if (item.has("bankId") && !item.isNull("bankId")) {
                            item.optString("bankId").ifBlank { null }
                        } else {
                            null
                        },
                        bankName = item.optString("bankName"),
                        source = item.optString("source"),
                        title = item.optString("title"),
                        total = item.optInt("total"),
                        correct = item.optInt("correct"),
                        timestamp = item.optLong("timestamp"),
                        durationSeconds = if (item.has("durationSeconds") && !item.isNull("durationSeconds")) {
                            item.optInt("durationSeconds")
                        } else {
                            null
                        },
                        autoSubmitted = item.optBoolean("autoSubmitted"),
                        startedAt = if (item.has("startedAt") && !item.isNull("startedAt")) {
                            item.optLong("startedAt")
                        } else {
                            val durationSeconds = if (item.has("durationSeconds") && !item.isNull("durationSeconds")) item.optInt("durationSeconds") else 0
                            item.optLong("timestamp") - durationSeconds * 1000L
                        },
                        earnedScore = if (item.has("earnedScore") && !item.isNull("earnedScore")) item.optDouble("earnedScore") else null,
                        totalScore = if (item.has("totalScore") && !item.isNull("totalScore")) item.optDouble("totalScore") else null,
                        questionResults = parseStudyQuestionResults(item.optJSONArray("questionResults")),
                        scopeType = item.optString("scopeType").ifBlank { null },
                        scopeName = item.optString("scopeName").ifBlank { null }
                    )
                )
            }
        }
    }


    private fun parseStudyQuestionResults(array: JSONArray?): List<StudyQuestionResult> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val questionJson = item.optJSONObject("question") ?: continue
                val userAnswerArray = item.optJSONArray("userAnswer") ?: JSONArray()
                val userAnswer = buildList {
                    for (index in 0 until userAnswerArray.length()) {
                        add(userAnswerArray.optString(index))
                    }
                }
                val question = parseQuestion(questionJson)
                val userBlankAnswers = parseOrderedStringArray(item.optJSONArray("userBlankAnswers")).ifEmpty {
                    if (MultiBlankSupport.hasStructuredAnswers(question)) userAnswer else emptyList()
                }
                add(
                    StudyQuestionResult(
                        question = question,
                        userAnswer = userAnswer,
                        userBlankAnswers = userBlankAnswers,
                        correct = item.optBoolean("correct"),
                        answerText = item.optString("answerText"),
                        earnedScore = if (item.has("earnedScore") && !item.isNull("earnedScore")) item.optDouble("earnedScore") else null,
                        maxScore = if (item.has("maxScore") && !item.isNull("maxScore")) item.optDouble("maxScore") else null,
                        autoScored = item.optBoolean("autoScored", true),
                        sourceBankId = item.optString("sourceBankId").ifBlank { null },
                        sourceBankName = item.optString("sourceBankName").ifBlank { null }
                    )
                )
            }
        }
    }

    private fun parseQuestionsArray(array: JSONArray?): List<Question> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val questionJson = array.optJSONObject(i) ?: continue
                add(parseQuestion(questionJson))
            }
        }
    }

    private fun optionKeyForIndex(index: Int): String {
        return ('A'.code + index).toChar().toString()
    }

    private fun parseFlexibleAnswer(questionJson: JSONObject, questionType: QuestionType): List<String> {
        val answerArray = listOf(
            questionJson.optJSONArray("answer"),
            questionJson.optJSONArray("answers"),
            questionJson.optJSONArray("correctAnswer"),
            questionJson.optJSONArray("correctAnswers")
        ).firstOrNull { it != null }
        if (answerArray != null) {
            return buildList {
                for (k in 0 until answerArray.length()) {
                    val value = normalizeJsonAnswerText(answerArray.optString(k))
                    if (value.isNotBlank()) add(value)
                }
            }
        }
        val answerText = listOf(
            questionJson.optString("answer"),
            questionJson.optString("answers"),
            questionJson.optString("correctAnswer"),
            questionJson.optString("correctAnswers")
        ).firstOrNull { it.isNotBlank() }.orEmpty().let(::normalizeJsonAnswerText)
        if (answerText.isBlank()) return emptyList()
        if (questionType == QuestionType.SHORT) return listOf(answerText)
        return answerText
            .split(Regex("[\\s,，;；/|]+"))
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    private fun parseQuestion(questionJson: JSONObject): Question {
        val questionType = parseQuestionType(questionJson.optString("type"))
        val optionsArray = questionJson.optJSONArray("options")
        val optionsObject = questionJson.optJSONObject("options")

        val options = buildList {
            when {
                optionsArray != null -> {
                    for (k in 0 until optionsArray.length()) {
                        val optionJson = optionsArray.optJSONObject(k)
                        if (optionJson != null) {
                            val key = optionJson.optString("key").ifBlank { optionKeyForIndex(k) }
                            val text = listOf(
                                optionJson.optString("text"),
                                optionJson.optString("value"),
                                optionJson.optString("content"),
                                optionJson.optString("label")
                            ).firstOrNull { it.isNotBlank() }.orEmpty()
                            add(Option(key = key, text = text))
                        } else {
                            val text = optionsArray.optString(k).trim()
                            if (text.isNotBlank()) add(Option(key = optionKeyForIndex(k), text = text))
                        }
                    }
                }
                optionsObject != null -> {
                    val keys = optionsObject.keys()
                    while (keys.hasNext()) {
                        val key = keys.next().toString()
                        val value = optionsObject.opt(key)
                        val text = when (value) {
                            is JSONObject -> listOf(
                                value.optString("text"),
                                value.optString("value"),
                                value.optString("content"),
                                value.optString("label")
                            ).firstOrNull { it.isNotBlank() }.orEmpty()
                            else -> value?.toString().orEmpty()
                        }.trim()
                        if (key.isNotBlank() && text.isNotBlank()) add(Option(key = key, text = text))
                    }
                }
            }
        }

        val answers = parseFlexibleAnswer(questionJson, questionType)
        val clozeItems = buildList {
            val array = questionJson.optJSONArray("clozeItems") ?: JSONArray()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val optionArray = obj.optJSONArray("options") ?: JSONArray()
                val itemOptions = buildList {
                    for (j in 0 until optionArray.length()) {
                        val choice = optionArray.optJSONObject(j) ?: continue
                        val key = choice.optString("key").trim().uppercase()
                        if (key.isNotBlank()) add(Option(key, choice.optString("text")))
                    }
                }
                add(ClozeItem(
                    number = obj.optInt("number", i + 1),
                    options = itemOptions,
                    answer = obj.optString("answer").trim().uppercase(),
                    analysis = obj.optString("analysis")
                ))
            }
        }

        val imagesArray = questionJson.optJSONArray("images") ?: JSONArray()
        val images = buildList {
            for (k in 0 until imagesArray.length()) {
                val imageJson = imagesArray.optJSONObject(k) ?: continue
                val path = listOf(
                    imageJson.optString("localPath"),
                    imageJson.optString("dataUrl"),
                    imageJson.optString("dataUri"),
                    imageJson.optString("src"),
                    imageJson.optString("url")
                ).firstOrNull { it.isNotBlank() }.orEmpty()
                if (path.isBlank()) continue
                add(
                    QuestionImage(
                        id = imageJson.optString("id"),
                        localPath = path,
                        sourceName = listOf(
                            imageJson.optString("sourceName"),
                            imageJson.optString("name"),
                            imageJson.optString("alt")
                        ).firstOrNull { it.isNotBlank() }.orEmpty(),
                        order = imageJson.optInt("order", k + 1),
                        width = if (imageJson.has("width") && !imageJson.isNull("width")) imageJson.optInt("width") else null,
                        height = if (imageJson.has("height") && !imageJson.isNull("height")) imageJson.optInt("height") else null,
                        sizeBytes = imageJson.optLong("sizeBytes")
                    )
                )
            }
        }

        val rawInk = questionJson.optJSONArray("inkStrokes")
        val cleanInk = parseInkStrokes(rawInk)
        val inkWarning = if (questionJson.has("inkStrokes") &&
            (rawInk == null || cleanInk.size != rawInk.length())) {
            listOf("部分无效或超限手写批注已跳过，题目及答案已正常导入")
        } else emptyList()
        return sanitizeQuestion(
            Question(
                id = questionJson.optString("id"),
                number = questionJson.optString("number"),
                type = questionType,
                question = normalizeJsonMultilineText(questionJson.optString("question")),
                options = options,
                answer = if (questionType == QuestionType.CLOZE) clozeItems.map { it.answer } else answers,
                clozeItems = clozeItems,
                blankAnswers = parseNestedStringArray(questionJson.optJSONArray("blankAnswers")),
                inkStrokes = cleanInk,
                analysis = normalizeJsonMultilineText(questionJson.optString("analysis")),
                category = listOf(
                    questionJson.optString("category"),
                    questionJson.optString("group"),
                    questionJson.optString("volume")
                ).firstOrNull { it.isNotBlank() }.orEmpty(),
                images = images,
                score = parseNullableFiniteDouble(questionJson, "score"),
                subject = questionJson.optString("subject"),
                grade = questionJson.optString("grade"),
                difficulty = questionJson.optString("difficulty"),
                knowledgePoints = parseStringArray(questionJson.optJSONArray("knowledgePoints")),
                tags = parseStringArray(questionJson.optJSONArray("tags")),
                source = questionJson.optString("source"),
                sourceFileId = questionJson.optString("sourceFileId"),
                version = questionJson.optInt("version", 1),
                reviewStatus = questionJson.optString("reviewStatus", "approved"),
                aiConfidence = parseNullableFiniteDouble(questionJson, "aiConfidence"),
                warnings = (parseStringArray(questionJson.optJSONArray("warnings")) + inkWarning).distinct()
            )
        )
    }

    private fun normalizeJsonMultilineText(value: String): String {
        return value.replace("\r\n", "\n").replace('\r', '\n')
    }

    private fun normalizeJsonAnswerText(value: String): String {
        val normalized = normalizeJsonMultilineText(value)
        if ('\n' !in normalized && '\t' !in normalized && "```" !in normalized) {
            return normalized.trim()
        }
        val rows = normalized.split('\n').toMutableList()
        while (rows.isNotEmpty() && rows.first().isBlank()) rows.removeAt(0)
        while (rows.isNotEmpty() && rows.last().isBlank()) rows.removeAt(rows.lastIndex)
        return rows.joinToString("\n")
    }

    private fun parseNullableFiniteDouble(json: JSONObject, key: String): Double? {
        if (!json.has(key) || json.isNull(key)) return null
        return json.optDouble(key).takeIf { it.isFinite() }
    }

    private fun parseQuestionType(rawType: String?): QuestionType {
        val value = rawType.orEmpty().trim()
        if (value.isBlank()) return QuestionType.SINGLE
        return when (value.lowercase(Locale.ROOT).replace("-", "_").replace(" ", "_")) {
            "single", "single_choice", "singlechoice", "choice", "radio" -> QuestionType.SINGLE
            "multiple", "multiple_choice", "multiplechoice", "multi", "checkbox" -> QuestionType.MULTIPLE
            "judge", "judgement", "judgment", "true_false", "truefalse", "boolean" -> QuestionType.JUDGE
            "cloze", "cloze_test", "clozetest" -> QuestionType.CLOZE
            "blank", "fill_blank", "fillblank", "fill_in_blank" -> QuestionType.BLANK
            "short", "subjective", "essay", "qa", "question_answer" -> QuestionType.SHORT
            else -> runCatching { QuestionType.valueOf(value.uppercase(Locale.ROOT)) }.getOrDefault(QuestionType.SINGLE)
        }
    }

    private fun parseStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val value = array.optString(i).trim()
                if (value.isNotBlank()) add(value)
            }
        }
    }

    private fun parseOrderedStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                add(array.optString(i))
            }
        }
    }

    private fun parseInkStrokes(array: JSONArray?): List<InkStroke> {
        if (array == null) return emptyList()
        var totalPoints = 0
        return buildList {
            for (index in 0 until minOf(array.length(), InkGeometry.MAX_STROKES)) {
                val item = array.optJSONObject(index) ?: continue
                val pointsJson = item.optJSONArray("points") ?: continue
                if (pointsJson.length() !in 1..InkGeometry.MAX_POINTS_PER_STROKE) continue
                if (totalPoints + pointsJson.length() > InkGeometry.MAX_TOTAL_POINTS) continue
                val points = buildList {
                    for (pointIndex in 0 until pointsJson.length()) {
                        val coords = pointsJson.optJSONArray(pointIndex) ?: continue
                        if (coords.length() != 2) continue
                        add(InkPoint(coords.optDouble(0).toFloat(), coords.optDouble(1).toFloat()))
                    }
                }
                val stroke = InkStroke(
                    tool = item.optString("tool", "pen"),
                    argb = item.optLong("argb", 0xFF2855B1L),
                    widthDp = item.optDouble("widthDp", 2.6).toFloat(),
                    points = points,
                    anchor = item.optString("anchor", ""),
                    referenceHeightDp = item.optDouble("referenceHeightDp", 0.0).toFloat()
                )
                if (InkGeometry.isValid(stroke)) {
                    add(stroke)
                    totalPoints += points.size
                }
            }
        }
    }

    private fun parseNestedStringArray(array: JSONArray?): List<List<String>> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val inner = array.optJSONArray(i)
                if (inner != null) {
                    add(buildList {
                        for (j in 0 until inner.length()) {
                            add(inner.optString(j))
                        }
                    })
                } else {
                    val value = array.optString(i)
                    add(if (value.isBlank()) emptyList() else listOf(value))
                }
            }
        }
    }

    private fun questionsToJsonArray(questions: List<Question>, assetMapping: MutableMap<String, BackupAsset>? = null): JSONArray {
        val questionsArray = JSONArray()
        questions.forEach { question ->
            questionsArray.put(questionToJson(question, assetMapping))
        }
        return questionsArray
    }

    private fun questionToJson(question: Question, assetMapping: MutableMap<String, BackupAsset>? = null): JSONObject {
        val questionJson = JSONObject()
        questionJson.put("id", question.id)
        questionJson.put("number", question.number)
        questionJson.put("type", question.type.name)
        questionJson.put("question", question.question)
        questionJson.put("analysis", question.analysis)
        questionJson.put("category", question.category)
        question.score?.takeIf { it.isFinite() }?.let { questionJson.put("score", it) }

        val optionsArray = JSONArray()
        question.options.forEach { option ->
            val optionJson = JSONObject()
            optionJson.put("key", option.key)
            optionJson.put("text", option.text)
            optionsArray.put(optionJson)
        }
        questionJson.put("options", optionsArray)

        val answersArray = JSONArray()
        question.answer.forEach { answersArray.put(it) }
        questionJson.put("answer", answersArray)
        if (question.inkStrokes.isNotEmpty()) {
            val ink = JSONArray()
            question.inkStrokes.forEach { stroke ->
                val points = JSONArray()
                stroke.points.forEach { point ->
                    points.put(JSONArray()
                        .put(kotlin.math.round(point.x * 1000f) / 1000.0)
                        .put(kotlin.math.round(point.yDp * 4f) / 4.0))
                }
                ink.put(JSONObject()
                    .put("tool", stroke.tool)
                    .put("argb", stroke.argb)
                    .put("widthDp", stroke.widthDp.toDouble())
                    .put("points", points)
                    .also { item ->
                        if (stroke.anchor.isNotEmpty()) {
                            item.put("anchor", stroke.anchor)
                            item.put("referenceHeightDp", stroke.referenceHeightDp.toDouble())
                        }
                    })
            }
            questionJson.put("inkStrokes", ink)
        }
        if (question.clozeItems.isNotEmpty()) {
            questionJson.put("clozeItems", JSONArray().also { array ->
                question.clozeItems.forEach { item ->
                    array.put(JSONObject()
                        .put("number", item.number)
                        .put("answer", item.answer)
                        .put("analysis", item.analysis)
                        .put("options", JSONArray().also { opts ->
                            item.options.forEach { option ->
                                opts.put(JSONObject().put("key", option.key).put("text", option.text))
                            }
                        }))
                }
            })
        }
        if (question.blankAnswers.isNotEmpty()) {
            val blankAnswersArray = JSONArray()
            question.blankAnswers.forEach { answers ->
                blankAnswersArray.put(JSONArray(answers))
            }
            questionJson.put("blankAnswers", blankAnswersArray)
        }

        val imagesArray = JSONArray()
        question.images.forEach { image ->
            val imageJson = JSONObject()
            imageJson.put("id", image.id)
            val exportPath = registerBackupAsset(image, assetMapping, question.id)
            imageJson.put("localPath", exportPath ?: image.localPath)
            imageJson.put("sourceName", image.sourceName)
            imageJson.put("order", image.order)
            imageJson.put("width", image.width)
            imageJson.put("height", image.height)
            imageJson.put("sizeBytes", image.sizeBytes)
            imagesArray.put(imageJson)
        }
        questionJson.put("images", imagesArray)
        if (question.subject.isNotBlank()) questionJson.put("subject", question.subject)
        if (question.grade.isNotBlank()) questionJson.put("grade", question.grade)
        if (question.difficulty.isNotBlank()) questionJson.put("difficulty", question.difficulty)
        if (question.knowledgePoints.isNotEmpty()) questionJson.put("knowledgePoints", JSONArray(question.knowledgePoints))
        if (question.tags.isNotEmpty()) questionJson.put("tags", JSONArray(question.tags))
        if (question.source.isNotBlank()) questionJson.put("source", question.source)
        if (question.sourceFileId.isNotBlank()) questionJson.put("sourceFileId", question.sourceFileId)
        questionJson.put("version", question.version)
        if (question.reviewStatus != "approved") questionJson.put("reviewStatus", question.reviewStatus)
        question.aiConfidence?.takeIf { it.isFinite() }?.let { questionJson.put("aiConfidence", it) }
        if (question.warnings.isNotEmpty()) questionJson.put("warnings", JSONArray(question.warnings))
        return questionJson
    }
    private fun registerBackupAsset(image: QuestionImage, assetMapping: MutableMap<String, BackupAsset>?, questionId: String): String? {
        if (assetMapping == null || image.localPath.isBlank()) return null
        // Repeated snapshots may share a file but have different question/image IDs.
        // Every JSON reference must use the one path actually included in the ZIP.
        assetMapping[image.localPath]?.let { return it.backupPath }
        val file = File(image.localPath)
        if (!file.exists() || !file.isFile) return null
        val ext = file.extension.ifBlank { File(image.sourceName).extension.ifBlank { "bin" } }
        val safeQuestionId = questionId.ifBlank { "question" }
            .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            .take(80)
            .ifBlank { "question" }
        val safeId = image.id.ifBlank { file.nameWithoutExtension }
            .replace(Regex("[^A-Za-z0-9_.-]"), "_")
            .take(80)
            .ifBlank { "asset" }
        val pathHash = java.lang.Integer.toUnsignedString(image.localPath.hashCode(), 36)
        val basePath = "assets/${safeQuestionId}_${image.order.coerceAtLeast(1)}_${safeId}_${pathHash}"
        var backupPath = "$basePath.$ext"
        if (assetMapping.values.any { it.backupPath == backupPath }) {
            backupPath = "${basePath}_${UUID.randomUUID()}.$ext"
        }
        assetMapping[image.localPath] = BackupAsset(backupPath = backupPath, file = file)
        return backupPath
    }

}
