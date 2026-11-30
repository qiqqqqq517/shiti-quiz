package com.shiti.quiz.state

import android.content.Context
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import com.shiti.quiz.application.ExamSettlementResult
import com.shiti.quiz.application.SubmitExam
import com.shiti.quiz.core.study.StudyAnswerResult as CoreStudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord as CoreStudyRecord
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.data.AndroidLegacyPreferencesMigration
import com.shiti.quiz.data.AndroidSettingsStore
import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.data.BankImportData
import com.shiti.quiz.data.SqlStudyRepository
import com.shiti.quiz.data.StoredStateValues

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

    private val settings = QuizSettingsController(object : QuizSettingsHost {
        override var appContext: Context?
            get() = QuizRepository.appContext
            set(value) { QuizRepository.appContext = value }
        override val banks: List<QuizBank>
            get() = QuizRepository.banks
        override fun reportPersistenceFailure(message: String) = QuizRepository.reportPersistenceFailure(message)
    })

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
    var practiceQuestions: List<Question>
        get() = sessions.practiceQuestions
        private set(value) { sessions.practiceQuestions = value }
    var practiceSourceLabel: String
        get() = sessions.practiceSourceLabel
        private set(value) { sessions.practiceSourceLabel = value }
    var practiceIndex: Int
        get() = sessions.practiceIndex
        set(value) { sessions.practiceIndex = value }
    var selectedAnswer: List<String>
        get() = sessions.selectedAnswer
        set(value) { sessions.selectedAnswer = value }
    var practiceLastResult: QuestionCheckResult?
        get() = sessions.practiceLastResult
        private set(value) { sessions.practiceLastResult = value }
    var practiceMode: String
        get() = sessions.practiceMode
        private set(value) { sessions.practiceMode = value }
    var practiceBatchSubmitted: Boolean
        get() = sessions.practiceBatchSubmitted
        private set(value) { sessions.practiceBatchSubmitted = value }
    var practiceBatchGroupSize: Int
        get() = sessions.practiceBatchGroupSize
        private set(value) { sessions.practiceBatchGroupSize = value }
    var practiceBatchGroupStartIndex: Int
        get() = sessions.practiceBatchGroupStartIndex
        private set(value) { sessions.practiceBatchGroupStartIndex = value }
    val practiceDraftAnswers: androidx.compose.runtime.snapshots.SnapshotStateMap<String, List<String>>
        get() = sessions.practiceDraftAnswers
    var practiceNextRequiresResult: Boolean
        get() = settings.practiceNextRequiresResult
        private set(value) { settings.practiceNextRequiresResult = value }
    var rememberPracticeSettingsEnabled: Boolean
        get() = settings.rememberPracticeSettingsEnabled
        private set(value) { settings.rememberPracticeSettingsEnabled = value }
    var swipeNavigationEnabled: Boolean
        get() = settings.swipeNavigationEnabled
        private set(value) { settings.swipeNavigationEnabled = value }
    var practiceAutoSubmitEnabled: Boolean
        get() = settings.practiceAutoSubmitEnabled
        private set(value) { settings.practiceAutoSubmitEnabled = value }
    var practiceAutoNextEnabled: Boolean
        get() = settings.practiceAutoNextEnabled
        private set(value) { settings.practiceAutoNextEnabled = value }
    var practiceBatchAutoNextEnabled: Boolean
        get() = settings.practiceBatchAutoNextEnabled
        private set(value) { settings.practiceBatchAutoNextEnabled = value }
    var practiceInlineAnswerSettingsEnabled: Boolean
        get() = settings.practiceInlineAnswerSettingsEnabled
        private set(value) { settings.practiceInlineAnswerSettingsEnabled = value }
    var practiceReciteModeEnabled: Boolean
        get() = settings.practiceReciteModeEnabled
        private set(value) { settings.practiceReciteModeEnabled = value }
    var practiceSlashEnabled: Boolean
        get() = settings.practiceSlashEnabled
        private set(value) { settings.practiceSlashEnabled = value }
    var practiceQuickEditEnabled: Boolean
        get() = settings.practiceQuickEditEnabled
        private set(value) { settings.practiceQuickEditEnabled = value }
    var practiceOptionShuffleEnabled: Boolean
        get() = settings.practiceOptionShuffleEnabled
        private set(value) { settings.practiceOptionShuffleEnabled = value }
    var practicePreferUnseenEnabled: Boolean
        get() = settings.practicePreferUnseenEnabled
        private set(value) { settings.practicePreferUnseenEnabled = value }
    var screenReaderAssistEnabled: Boolean
        get() = settings.screenReaderAssistEnabled
        private set(value) { settings.screenReaderAssistEnabled = value }
    var examAutoNextEnabled: Boolean
        get() = settings.examAutoNextEnabled
        private set(value) { settings.examAutoNextEnabled = value }
    var examOptionShuffleEnabled: Boolean
        get() = settings.examOptionShuffleEnabled
        private set(value) { settings.examOptionShuffleEnabled = value }
    var wrongBookSmartReviewEnabled: Boolean
        get() = settings.wrongBookSmartReviewEnabled
        private set(value) { settings.wrongBookSmartReviewEnabled = value }
    var wrongBookScopeMode: String
        get() = settings.wrongBookScopeMode
        private set(value) { settings.wrongBookScopeMode = value }
    var wrongBookAdvancedReviewSettingsEnabled: Boolean
        get() = settings.wrongBookAdvancedReviewSettingsEnabled
        private set(value) { settings.wrongBookAdvancedReviewSettingsEnabled = value }
    var rememberWrongBookStateEnabled: Boolean
        get() = settings.rememberWrongBookStateEnabled
        private set(value) { settings.rememberWrongBookStateEnabled = value }
    var rememberedWrongBookScopeKey: String
        get() = settings.rememberedWrongBookScopeKey
        private set(value) { settings.rememberedWrongBookScopeKey = value }
    var rememberedWrongBookFilter: String
        get() = settings.rememberedWrongBookFilter
        private set(value) { settings.rememberedWrongBookFilter = value }
    var rememberedWrongBookSort: String
        get() = settings.rememberedWrongBookSort
        private set(value) { settings.rememberedWrongBookSort = value }
    private var rememberedWrongBookTypeNames: String
        get() = settings.rememberedWrongBookTypeNames
        set(value) { settings.rememberedWrongBookTypeNames = value }
    var rememberedWrongBookReviewCountMode: String
        get() = settings.rememberedWrongBookReviewCountMode
        private set(value) { settings.rememberedWrongBookReviewCountMode = value }
    var rememberedWrongBookCustomCount: Int
        get() = settings.rememberedWrongBookCustomCount
        private set(value) { settings.rememberedWrongBookCustomCount = value }
    var preferredPracticeQuestionCountMode: String
        get() = settings.preferredPracticeQuestionCountMode
        private set(value) { settings.preferredPracticeQuestionCountMode = value }
    var preferredPracticeCustomQuestionCount: Int
        get() = settings.preferredPracticeCustomQuestionCount
        private set(value) { settings.preferredPracticeCustomQuestionCount = value }
    var preferredPracticeOrderMode: String
        get() = settings.preferredPracticeOrderMode
        private set(value) { settings.preferredPracticeOrderMode = value }
    private var preferredPracticeTypeNames: String
        get() = settings.preferredPracticeTypeNames
        set(value) { settings.preferredPracticeTypeNames = value }
    var preferredPracticeMode: String
        get() = settings.preferredPracticeMode
        private set(value) { settings.preferredPracticeMode = value }
    var preferredPracticeBatchSizeMode: String
        get() = settings.preferredPracticeBatchSizeMode
        private set(value) { settings.preferredPracticeBatchSizeMode = value }
    var preferredPracticeBatchCustomSize: Int
        get() = settings.preferredPracticeBatchCustomSize
        private set(value) { settings.preferredPracticeBatchCustomSize = value }
    var rememberExamSettingsEnabled: Boolean
        get() = settings.rememberExamSettingsEnabled
        private set(value) { settings.rememberExamSettingsEnabled = value }
    var preferredExamQuestionCountMode: String
        get() = settings.preferredExamQuestionCountMode
        private set(value) { settings.preferredExamQuestionCountMode = value }
    var preferredExamCustomQuestionCount: Int
        get() = settings.preferredExamCustomQuestionCount
        private set(value) { settings.preferredExamCustomQuestionCount = value }
    var preferredExamDurationMinutes: Int
        get() = settings.preferredExamDurationMinutes
        private set(value) { settings.preferredExamDurationMinutes = value }
    var preferredExamGroupMode: String
        get() = settings.preferredExamGroupMode
        private set(value) { settings.preferredExamGroupMode = value }
    private var preferredExamTypeCountsText: String
        get() = settings.preferredExamTypeCountsText
        set(value) { settings.preferredExamTypeCountsText = value }
    private var preferredExamTypeScoresText: String
        get() = settings.preferredExamTypeScoresText
        set(value) { settings.preferredExamTypeScoresText = value }
    var startupSplashEnabled: Boolean
        get() = settings.startupSplashEnabled
        private set(value) { settings.startupSplashEnabled = value }
    var darkThemeEnabled: Boolean
        get() = settings.darkThemeEnabled
        private set(value) { settings.darkThemeEnabled = value }
    var cardAnimationEnabled: Boolean
        get() = settings.cardAnimationEnabled
        private set(value) { settings.cardAnimationEnabled = value }
    var shitiModeEnabled: Boolean
        get() = settings.shitiModeEnabled
        private set(value) { settings.shitiModeEnabled = value }
    var tabletSideNavigationEnabled: Boolean
        get() = settings.tabletSideNavigationEnabled
        private set(value) { settings.tabletSideNavigationEnabled = value }
    var phoneInkAnnotationsEnabled: Boolean
        get() = settings.phoneInkAnnotationsEnabled
        private set(value) { settings.phoneInkAnnotationsEnabled = value }
    var questionFontSizeMode: String
        get() = settings.questionFontSizeMode
        private set(value) { settings.questionFontSizeMode = value }
    var optionFontSizeMode: String
        get() = settings.optionFontSizeMode
        private set(value) { settings.optionFontSizeMode = value }
    var compactOptionsEnabled: Boolean
        get() = settings.compactOptionsEnabled
        private set(value) { settings.compactOptionsEnabled = value }
    var aiProvider: String
        get() = settings.aiProvider
        private set(value) { settings.aiProvider = value }
    var aiApiBaseUrl: String
        get() = settings.aiApiBaseUrl
        private set(value) { settings.aiApiBaseUrl = value }
    var aiApiKey: String
        get() = settings.aiApiKey
        private set(value) { settings.aiApiKey = value }
    var aiCredentialWarning: String?
        get() = settings.aiCredentialWarning
        private set(value) { settings.aiCredentialWarning = value }
    var aiModelName: String
        get() = settings.aiModelName
        private set(value) { settings.aiModelName = value }
    var aiRefactorEnabled: Boolean
        get() = settings.aiRefactorEnabled
        private set(value) { settings.aiRefactorEnabled = value }
    var aiReviewEnabled: Boolean
        get() = settings.aiReviewEnabled
        private set(value) { settings.aiReviewEnabled = value }
    var aiAnalysisEnabled: Boolean
        get() = settings.aiAnalysisEnabled
        private set(value) { settings.aiAnalysisEnabled = value }
    var aiAnswerEnabled: Boolean
        get() = settings.aiAnswerEnabled
        private set(value) { settings.aiAnswerEnabled = value }
    var aiSingleQuestionAnalysisEnabled: Boolean
        get() = settings.aiSingleQuestionAnalysisEnabled
        private set(value) { settings.aiSingleQuestionAnalysisEnabled = value }
    var aiMissingAnswerReferenceEnabled: Boolean
        get() = settings.aiMissingAnswerReferenceEnabled
        private set(value) { settings.aiMissingAnswerReferenceEnabled = value }
    var aiOnlyAnomaly: Boolean
        get() = settings.aiOnlyAnomaly
        private set(value) { settings.aiOnlyAnomaly = value }
    var aiRequireConfirm: Boolean
        get() = settings.aiRequireConfirm
        private set(value) { settings.aiRequireConfirm = value }
    var aiMaxQuestions: Int
        get() = settings.aiMaxQuestions
        private set(value) { settings.aiMaxQuestions = value }
    var aiTimeoutSeconds: Int
        get() = settings.aiTimeoutSeconds
        private set(value) { settings.aiTimeoutSeconds = value }
    var aiRefactorMaxChars: Int
        get() = settings.aiRefactorMaxChars
        private set(value) { settings.aiRefactorMaxChars = value }
    val practiceSessionResults: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Boolean>
        get() = sessions.practiceSessionResults
    val practiceAnswerResults: androidx.compose.runtime.snapshots.SnapshotStateMap<String, StudyQuestionResult>
        get() = sessions.practiceAnswerResults
    val practiceSequentialProgress = mutableStateMapOf<String, Int>()
    private val practiceReciteSequentialProgress = mutableStateMapOf<String, Int>()
    var practiceOptionShuffleSeed: Long
        get() = sessions.practiceOptionShuffleSeed
        private set(value) { sessions.practiceOptionShuffleSeed = value }
    private val learning by lazy {
        QuizLearningController(object : QuizLearningHost {
            override var appContext: Context?
                get() = QuizRepository.appContext
                set(value) { QuizRepository.appContext = value }
            override val banks: List<QuizBank>
                get() = QuizRepository.banks
            override val wrongBook: MutableList<WrongQuestionEntry>
                get() = QuizRepository.wrongBook
            override val slashedQuestions: MutableList<SlashedQuestionEntry>
                get() = QuizRepository.slashedQuestions
            override val favoriteQuestions: MutableList<FavoriteQuestionEntry>
                get() = QuizRepository.favoriteQuestions
            override val studyRecords: MutableList<StudyRecord>
                get() = QuizRepository.studyRecords
            override val practiceSequentialProgress: MutableMap<String, Int>
                get() = QuizRepository.practiceSequentialProgress
            override val practiceReciteSequentialProgress: MutableMap<String, Int>
                get() = QuizRepository.practiceReciteSequentialProgress
            override fun persist() = QuizRepository.persistLearning()
        }, sessions, settings)
    }

    private val catalog by lazy {
        QuizCatalogController(object : QuizCatalogHost {
            override var appContext: Context?
                get() = QuizRepository.appContext
                set(value) { QuizRepository.appContext = value }
            override var activeBankId: String?
                get() = QuizRepository.activeBankId
                set(value) { QuizRepository.activeBankId = value }
            override var practiceScopeType: String
                get() = QuizRepository.practiceScopeType
                set(value) { QuizRepository.practiceScopeType = value }
            override var practiceScopeValue: String
                get() = QuizRepository.practiceScopeValue
                set(value) { QuizRepository.practiceScopeValue = value }
            override val banks: MutableList<QuizBank>
                get() = QuizRepository.banks
            override val wrongBook: MutableList<WrongQuestionEntry>
                get() = QuizRepository.wrongBook
            override val slashedQuestions: MutableList<SlashedQuestionEntry>
                get() = QuizRepository.slashedQuestions
            override val favoriteQuestions: MutableList<FavoriteQuestionEntry>
                get() = QuizRepository.favoriteQuestions
            override val studyRecords: MutableList<StudyRecord>
                get() = QuizRepository.studyRecords
            override val practiceSequentialProgress: MutableMap<String, Int>
                get() = QuizRepository.practiceSequentialProgress
            override val practiceReciteSequentialProgress: MutableMap<String, Int>
                get() = QuizRepository.practiceReciteSequentialProgress
            override fun persist() = QuizRepository.persist()
            override fun persistCatalogNow(): Boolean = QuizRepository.persistCatalogNow()
        }, sessions, settings, backups, contentCodec)
    }

    private val contentCodec by lazy {
        QuizContentCodec(QuizContentSanitizer::sanitizeQuestion, QuizContentSanitizer::normalizeBankGroupName)
    }
    private val backups by lazy {
        QuizBackupManager(object : QuizBackupHost {
            override var appContext: Context?
                get() = QuizRepository.appContext
                set(value) { QuizRepository.appContext = value }
            override val banks: MutableList<QuizBank>
                get() = QuizRepository.banks
            override val wrongBook: MutableList<WrongQuestionEntry>
                get() = QuizRepository.wrongBook
            override val slashedQuestions: MutableList<SlashedQuestionEntry>
                get() = QuizRepository.slashedQuestions
            override val favoriteQuestions: MutableList<FavoriteQuestionEntry>
                get() = QuizRepository.favoriteQuestions
            override val studyRecords: MutableList<StudyRecord>
                get() = QuizRepository.studyRecords
            override val practiceSequentialProgress: MutableMap<String, Int>
                get() = QuizRepository.practiceSequentialProgress
            override val practiceReciteSequentialProgress: MutableMap<String, Int>
                get() = QuizRepository.practiceReciteSequentialProgress
            override var activeBankId: String?
                get() = QuizRepository.activeBankId
                set(value) { QuizRepository.activeBankId = value }
            override fun captureTransientSessionState(): () -> Unit = sessions.captureTransientState()
            override fun resetPracticeState() = sessions.resetPracticeState()
            override fun clearExamState() = sessions.clearExamState()
            override fun resetExam() = sessions.resetExam()
            override fun saveSequentialProgressForPracticeExit(): Boolean = sessions.saveSequentialProgressForPracticeExit()
            override fun finishPracticeSessionIfNeeded(): Boolean = sessions.finishPracticeSessionIfNeeded()
            override fun resetRememberedWrongBookState() = settings.resetRememberedWrongBookState()
            override fun backupSettings(): Map<String, String> = settings.backupSettings()
            override fun applyBackupSettings(values: Map<String, String>) = settings.applyBackupSettings(values)
            override fun persist() = QuizRepository.persist()
        }, contentCodec)
    }

    private val sessions by lazy {
        StudySessionController(object : StudySessionHost {
            override val banks: List<QuizBank>
                get() = QuizRepository.banks
            override val wrongBook: MutableList<WrongQuestionEntry>
                get() = QuizRepository.wrongBook
            override val favoriteQuestions: List<FavoriteQuestionEntry>
                get() = QuizRepository.favoriteQuestions
            override val studyRecords: MutableList<StudyRecord>
                get() = QuizRepository.studyRecords
            override var activeBankId: String?
                get() = QuizRepository.activeBankId
                set(value) { QuizRepository.activeBankId = value }
            override val practiceScopeType: String
                get() = QuizRepository.practiceScopeType
            override val practiceReciteModeEnabled: Boolean
                get() = QuizRepository.practiceReciteModeEnabled
            override val practiceSlashEnabled: Boolean
                get() = QuizRepository.practiceSlashEnabled
            override val rememberPracticeSettingsEnabled: Boolean
                get() = QuizRepository.rememberPracticeSettingsEnabled
            override val preferredPracticeMode: String
                get() = QuizRepository.preferredPracticeMode
            override fun preferredPracticeTypes(): Set<QuestionType> = QuizRepository.preferredPracticeTypes()
            override val practicePreferUnseenEnabled: Boolean
                get() = QuizRepository.practicePreferUnseenEnabled
            override val examOptionShuffleEnabled: Boolean
                get() = QuizRepository.examOptionShuffleEnabled
            override val aiMissingAnswerReferenceEnabled: Boolean
                get() = QuizRepository.aiMissingAnswerReferenceEnabled
            override val preferredPracticeBatchSizeMode: String
                get() = QuizRepository.preferredPracticeBatchSizeMode
            override val preferredPracticeBatchCustomSize: Int
                get() = QuizRepository.preferredPracticeBatchCustomSize
            override val practiceSequentialProgress: MutableMap<String, Int>
                get() = QuizRepository.practiceSequentialProgress
            override val practiceReciteSequentialProgress: MutableMap<String, Int>
                get() = QuizRepository.practiceReciteSequentialProgress
            override fun bindContext(context: Context) { appContext = context.applicationContext }
            override fun activeBank(): QuizBank? = QuizRepository.activeBank()
            override fun currentPracticeScopeKey(): String = QuizRepository.currentPracticeScopeKey()
            override fun currentPracticeScopeLabel(): String = QuizRepository.currentPracticeScopeLabel()
            override fun activePracticePoolSources(bank: QuizBank?): List<PracticeQuestionSource> = QuizRepository.activePracticePoolSources(bank)
            override fun reviewDueWrongEntries(): List<WrongQuestionEntry> = QuizRepository.reviewDueWrongEntries()
            override fun todayWrongBookSmartReviewEntries(): List<WrongQuestionEntry> = QuizRepository.todayWrongBookSmartReviewEntries()
            override fun isQuestionSlashed(bankId: String, question: Question): Boolean = QuizRepository.isQuestionSlashed(bankId, question)
            override fun settleExam(record: StudyRecord, draftKey: String?): StudySessionSettlement = settleExamThroughUseCase(record, draftKey)
            override fun saveExamDraft(raw: String?): Boolean = appContext?.let {
                AndroidQuizStorage.open(it).commit(mapOf(KEY_EXAM_DRAFT to raw))
            } ?: true
            override fun persist() = QuizRepository.persist()
            override fun persistPracticeNow(): Boolean = QuizRepository.persistPracticeNow()
            override fun reportPersistenceFailure(message: String) = QuizRepository.reportPersistenceFailure(message)
            override fun persistSequentialProgressNow() = QuizRepository.persistSequentialProgressNow()
            override fun flushPendingInk(): Boolean = PendingQuestionInkSaves.flushAll()
        })
    }

    private var initialized by mutableStateOf(false)
    private var appContext: Context? = null

    var examQuestions: List<Question>
        get() = sessions.examQuestions
        private set(value) { sessions.examQuestions = value }
    var examIndex: Int
        get() = sessions.examIndex
        private set(value) { sessions.examIndex = value }
    var examDurationSeconds: Int
        get() = sessions.examDurationSeconds
        private set(value) { sessions.examDurationSeconds = value }
    var examRemainingSeconds: Int
        get() = sessions.examRemainingSeconds
        private set(value) { sessions.examRemainingSeconds = value }
    var examFinished: Boolean
        get() = sessions.examFinished
        private set(value) { sessions.examFinished = value }
    var examSubmissionFailed: Boolean
        get() = sessions.examSubmissionFailed
        private set(value) { sessions.examSubmissionFailed = value }
    var examStartPersistenceFailed: Boolean
        get() = sessions.examStartPersistenceFailed
        private set(value) { sessions.examStartPersistenceFailed = value }
    var completedExamRecordId: String?
        get() = sessions.completedExamRecordId
        private set(value) { sessions.completedExamRecordId = value }
    var examAutoSubmitted: Boolean
        get() = sessions.examAutoSubmitted
        private set(value) { sessions.examAutoSubmitted = value }
    var examOptionShuffleSeed: Long
        get() = sessions.examOptionShuffleSeed
        private set(value) { sessions.examOptionShuffleSeed = value }
    var examOptionShuffleSessionEnabled: Boolean
        get() = sessions.examOptionShuffleSessionEnabled
        private set(value) { sessions.examOptionShuffleSessionEnabled = value }
    val examAnswers: androidx.compose.runtime.snapshots.SnapshotStateMap<String, List<String>>
        get() = sessions.examAnswers
    internal var examElapsedRealtime: () -> Long
        get() = sessions.examElapsedRealtime
        set(value) { sessions.examElapsedRealtime = value }
    internal var examWallClock: () -> Long
        get() = sessions.examWallClock
        set(value) { sessions.examWallClock = value }
    var examTypeScores: Map<QuestionType, Double>
        get() = sessions.examTypeScores
        private set(value) { sessions.examTypeScores = value }
    fun init(context: Context) {
        if (initialized) return
        backups.recoverPendingCloudRestore(context)
        appContext = context.applicationContext

        val storage = AndroidQuizStorage.open(context)
        storage.onFailure = ::reportPersistenceFailure
        val prefs = storage.values()
        if (!storage.isPrimary()) validateLegacyStateForMigration(prefs)
        val needsQuestionIdIntegrityMigration =
            prefs.getInt(KEY_QUESTION_ID_INTEGRITY_MIGRATION_VERSION, 0) < QUESTION_ID_INTEGRITY_MIGRATION_VERSION
        // 各内容分区独立容错：单个分区损坏时保留其余可读数据，且不阻塞启动。
        val banksJson = if (prefs.banks == null) prefs.getString(KEY_BANKS, null) else null
        val restoredBanks = runCatching {
            prefs.banks?.map { QuizBank(it.id, it.name, it.questions, it.groupName) }
                ?: contentCodec.parseBanksJson(banksJson)
        }.getOrDefault(emptyList())
        val restoredWrongBook = runCatching {
            contentCodec.parseWrongBookJson(prefs.getString(KEY_WRONG_BOOK, null))
        }.getOrDefault(emptyList())
        val restoredSlashedQuestions = runCatching {
            contentCodec.parseSlashedQuestionsJson(prefs.getString(KEY_SLASHED_QUESTIONS, null))
        }.getOrDefault(emptyList())
        val restoredFavoriteQuestions = runCatching {
            contentCodec.parseFavoriteQuestionsJson(prefs.getString(KEY_FAVORITE_QUESTIONS, null))
        }.getOrDefault(emptyList())
        val restoredStudyRecords = runCatching {
            contentCodec.parseStudyRecordsJson(prefs.getString(KEY_STUDY_RECORDS, null))
        }.getOrDefault(emptyList())
        val restoredSequentialProgress = runCatching {
            contentCodec.parseSequentialProgressJson(prefs.getString(KEY_PRACTICE_SEQUENTIAL_PROGRESS, null))
        }.getOrDefault(emptyMap())
        val restoredReciteSequentialProgress = runCatching {
            contentCodec.parseSequentialProgressJson(prefs.getString(KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS, null))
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
                .map(QuizContentSanitizer::sanitizeBankWithQuestionIdRepair)
        } else {
            emptyList()
        }
        val sanitizedRestoredBanks = if (needsQuestionIdIntegrityMigration) {
            restoredBankRepairs.map { it.bank }
        } else {
            restoredBanks
                .map(QuizContentSanitizer::sanitizeBankWithoutQuestionIdRepair)
        }
        val restoredRepairByBankId = restoredBankRepairs
            .filter { it.idChanged }
            .associateBy { it.bank.id }
        val hasQuestionIdRepairs = restoredRepairByBankId.isNotEmpty()
        val migratedWrongBook = if (hasQuestionIdRepairs) {
            QuizContentSanitizer.migrateWrongEntriesForQuestionIdRepair(restoredWrongBook, restoredRepairByBankId)
        } else {
            restoredWrongBook
        }
        val migratedSlashedQuestions = if (hasQuestionIdRepairs) {
            QuizContentSanitizer.migrateSlashedEntriesForQuestionIdRepair(restoredSlashedQuestions, restoredRepairByBankId)
        } else {
            restoredSlashedQuestions
        }
        val migratedFavoriteQuestions = if (hasQuestionIdRepairs) {
            QuizContentSanitizer.migrateFavoriteEntriesForQuestionIdRepair(restoredFavoriteQuestions, restoredRepairByBankId)
        } else {
            restoredFavoriteQuestions
        }
        val migratedStudyRecords = if (hasQuestionIdRepairs) {
            QuizContentSanitizer.migrateStudyRecordsForQuestionIdRepair(restoredStudyRecords, restoredRepairByBankId)
        } else {
            restoredStudyRecords
        }
        banks.addAll(sanitizedRestoredBanks)
        activeBankId = prefs.getString(KEY_ACTIVE_BANK_ID, sanitizedRestoredBanks.firstOrNull()?.id)
            ?.takeIf { id -> sanitizedRestoredBanks.any { it.id == id } }
            ?: sanitizedRestoredBanks.firstOrNull()?.id
        practiceScopeType = sessions.normalizePracticeScopeType(prefs.getString(KEY_PRACTICE_SCOPE_TYPE, PRACTICE_SCOPE_BANK))
        practiceScopeValue = prefs.getString(KEY_PRACTICE_SCOPE_VALUE, activeBankId.orEmpty()).orEmpty()
        catalog.ensureValidPracticeScope()
        settings.load(context, prefs, sanitizedRestoredBanks)

        wrongBook.addAll(migratedWrongBook.map(QuizContentSanitizer::sanitizeWrongEntry))
        slashedQuestions.addAll(QuizContentSanitizer.sanitizeSlashedEntries(migratedSlashedQuestions, sanitizedRestoredBanks))
        favoriteQuestions.addAll(QuizContentSanitizer.sanitizeFavoriteEntries(migratedFavoriteQuestions))
        practiceSequentialProgress.putAll(QuizContentSanitizer.sanitizeSequentialProgress(restoredSequentialProgress, sanitizedRestoredBanks))
        practiceReciteSequentialProgress.putAll(QuizContentSanitizer.sanitizeSequentialProgress(restoredReciteSequentialProgress, sanitizedRestoredBanks))
        val repairedStudyRecords = QuizContentSanitizer.ensureUniqueStudyRecordIds(migratedStudyRecords)
        studyRecords.addAll(repairedStudyRecords)
        val questionIdIntegrityChanged = needsQuestionIdIntegrityMigration && (
            restoredBankRepairs.any { it.idChanged } ||
                migratedWrongBook != restoredWrongBook ||
                migratedSlashedQuestions != restoredSlashedQuestions ||
                migratedFavoriteQuestions != restoredFavoriteQuestions ||
                migratedStudyRecords != restoredStudyRecords
            )
        if (!storage.isPrimary()) {
            val migratedValues = (prefs.asMap() - KEY_BANKS) + persistentContentValues() +
                AndroidSettingsStore.encode(settingsValues()) +
                (KEY_QUESTION_ID_INTEGRITY_MIGRATION_VERSION to QUESTION_ID_INTEGRITY_MIGRATION_VERSION.toString())
            check(storage.migrate(persistentBanks(), migratedValues)) { "本地数据库迁移未完成，旧题库已保留，请重试。" }
            AndroidLegacyPreferencesMigration.stopForPrimaryStorage()
        } else {
            if (sanitizedRestoredBanks != restoredBanks || questionIdIntegrityChanged || repairedStudyRecords != migratedStudyRecords) persist()
            if (needsQuestionIdIntegrityMigration) check(storage.commit(mapOf(
                KEY_QUESTION_ID_INTEGRITY_MIGRATION_VERSION to QUESTION_ID_INTEGRITY_MIGRATION_VERSION.toString()
            ))) { "无法保存题库完整性检查状态。" }
        }
        restoreExamDraft(prefs)
        initialized = true
    }

    fun importBank(
        context: Context,
        name: String,
        questions: List<Question>,
        groupName: String = DEFAULT_BANK_GROUP_NAME
    ) = catalog.importBank(context, name, questions, groupName)

    fun appendQuestionsToBank(context: Context, bankId: String, newQuestions: List<Question>): Boolean = catalog.appendQuestionsToBank(context, bankId, newQuestions)

    fun setActiveBank(context: Context, bankId: String) = catalog.setActiveBank(context, bankId)

    fun setPracticeGroupScope(context: Context, groupName: String): Boolean = catalog.setPracticeGroupScope(context, groupName)

    fun setPracticeBankScope(context: Context, bankId: String): Boolean = catalog.setPracticeBankScope(context, bankId)

    fun prepareBankStudy(context: Context, bankId: String): Boolean = catalog.prepareBankStudy(context, bankId)

    fun deleteBank(context: Context, bankId: String) = catalog.deleteBank(context, bankId)

    fun renameBank(context: Context, bankId: String, newName: String): Boolean = catalog.renameBank(context, bankId, newName)

    fun updateBankInfo(context: Context, bankId: String, newGroupName: String, newName: String): Boolean = catalog.updateBankInfo(context, bankId, newGroupName, newName)

    fun updateQuestionIfUnchanged(context: Context, bankId: String, expected: Question, replacement: Question): Boolean = catalog.updateQuestionIfUnchanged(context, bankId, expected, replacement)

    fun saveAiVariantBank(context: Context, sourceBankId: String, questions: List<Question>): Boolean = catalog.saveAiVariantBank(context, sourceBankId, questions)

    fun updateQuestion(context: Context, bankId: String, updatedQuestion: Question): Boolean = catalog.updateQuestion(context, bankId, updatedQuestion)

    fun replaceBankQuestions(context: Context, bankId: String, questions: List<Question>): Boolean = catalog.replaceBankQuestions(context, bankId, questions)

    fun deleteQuestion(context: Context, bankId: String, questionId: String): Boolean = catalog.deleteQuestion(context, bankId, questionId)

    fun activeBank(): QuizBank? = catalog.activeBank()

    fun isGroupPracticeScope(): Boolean = catalog.isGroupPracticeScope()

    fun currentPracticeScopeKey(): String = catalog.currentPracticeScopeKey()

    fun currentPracticeScopeLabel(): String = catalog.currentPracticeScopeLabel()

    fun currentPracticeScopeSummary(): String = catalog.currentPracticeScopeSummary()

    fun currentPracticeScopeBanks(): List<QuizBank> = catalog.currentPracticeScopeBanks()

    fun activePracticePoolSources(bank: QuizBank? = null): List<PracticeQuestionSource> = catalog.activePracticePoolSources(bank)

    fun currentPracticeQuestion(): Question? = sessions.currentPracticeQuestion()

    fun currentPracticeSessionKey(): String? = sessions.currentPracticeSessionKey()

    fun practiceSessionKeyAt(index: Int): String? = sessions.practiceSessionKeyAt(index)

    fun currentPracticeSourceBank(): QuizBank? = sessions.currentPracticeSourceBank()

    fun currentPracticeInkBankId(): String? = sessions.currentPracticeInkBankId()

    fun canSlashCurrentPracticeQuestion(): Boolean = sessions.canSlashCurrentPracticeQuestion()

    fun activePracticeQuestions(): List<Question> = sessions.activePracticeQuestions()

    fun activePracticePoolQuestions(bank: QuizBank? = null): List<Question> = sessions.activePracticePoolQuestions(bank)

    fun practiceAvailableQuestionCount(bank: QuizBank? = null): Int = sessions.practiceAvailableQuestionCount(bank)

    fun sequentialPracticeProgressValue(progressKey: String, reciteMode: Boolean = practiceReciteModeEnabled): Int = sessions.sequentialPracticeProgressValue(progressKey, reciteMode)

    fun sequentialPracticeProgressIndex(
        bank: QuizBank? = null,
        allowedTypes: Set<QuestionType> = QuestionType.values().toSet(),
        reciteMode: Boolean = practiceReciteModeEnabled
    ): Int = sessions.sequentialPracticeProgressIndex(bank, allowedTypes, reciteMode)

    fun sequentialPracticeRangePreview(
        questionCount: Int,
        allowedTypes: Set<QuestionType>,
        startMode: String = SEQUENTIAL_START_LAST,
        customStartNumber: Int = 1,
        bank: QuizBank? = null,
        reciteMode: Boolean = practiceReciteModeEnabled
    ): Pair<Int, Int>? = sessions.sequentialPracticeRangePreview(questionCount, allowedTypes, startMode, customStartNumber, bank, reciteMode)

    fun startSequentialPracticeSession(
        questionCount: Int,
        allowedTypes: Set<QuestionType>,
        startMode: String = SEQUENTIAL_START_LAST,
        customStartNumber: Int = 1,
        practiceMode: String = PRACTICE_MODE_INSTANT,
        batchGroupSize: Int = preferredPracticeBatchGroupSize()
    ): Boolean = sessions.startSequentialPracticeSession(questionCount, allowedTypes, startMode, customStartNumber, practiceMode, batchGroupSize)

    fun resetSequentialPracticeProgress(
        context: Context,
        bankId: String = "",
        reciteMode: Boolean = practiceReciteModeEnabled
    ) = sessions.resetSequentialPracticeProgress(context, bankId, reciteMode)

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
    ): Boolean = sessions.startPracticeSession(questionCount, allowedTypes, sourceQuestions, sourceLabel, randomize, practiceMode, batchGroupSize, sourceBankIds, sourceItems, sessionScopeType, sessionScopeName)

    fun startUnlimitedRandomPractice(): Boolean = sessions.startUnlimitedRandomPractice()

    fun isUnlimitedRandomPractice(): Boolean = sessions.isUnlimitedRandomPractice()

    private fun homePracticeTypes(): Set<QuestionType> =
        (if (rememberPracticeSettingsEnabled) preferredPracticeTypes() else emptySet())
            .ifEmpty { objectiveQuestionTypes() }

    internal fun homeStudyEntry(): HomeStudyEntry = when {
        examQuestions.isNotEmpty() && !examFinished -> HomeStudyEntry.RETURN_EXAM
        practiceQuestions.isNotEmpty() -> HomeStudyEntry.CONTINUE_PRACTICE
        sessions.homePracticeContinuation(homePracticeTypes()) != null -> HomeStudyEntry.CONTINUE_SAVED
        banks.isEmpty() || banks.all { it.questions.isEmpty() } -> HomeStudyEntry.IMPORT
        activePracticePoolQuestions().none { it.type in homePracticeTypes() } -> HomeStudyEntry.ADJUST_SCOPE
        else -> HomeStudyEntry.DIRECT_START
    }

    internal fun resumeHomePractice(): Boolean {
        if (examQuestions.isNotEmpty() && !examFinished) return false
        if (practiceQuestions.isNotEmpty()) return true
        val continuation = sessions.homePracticeContinuation(homePracticeTypes()) ?: return false
        val mode = if (rememberPracticeSettingsEnabled) preferredPracticeMode else PRACTICE_MODE_INSTANT
        return sessions.resumeHomePractice(continuation, mode)
    }

    fun startWrongBookPractice(
        entries: List<WrongQuestionEntry> = reviewDueWrongEntries(),
        includeMastered: Boolean = false,
        sourceLabel: String = "错题本"
    ): Boolean = sessions.startWrongBookPractice(entries, includeMastered, sourceLabel)

    fun startTodayWrongBookReview(): Boolean = sessions.startTodayWrongBookReview()
    fun saveQuestionInkAnnotations(question: Question, strokes: List<InkStroke>, fromExam: Boolean): Boolean = catalog.saveQuestionInkAnnotations(question, strokes, fromExam)

    fun saveQuestionInkAnnotations(bankId: String, question: Question, strokes: List<InkStroke>): Boolean = catalog.saveQuestionInkAnnotations(bankId, question, strokes)

    fun currentPracticeQuestionForEditing(): Question? = catalog.currentPracticeQuestionForEditing()

    fun updateCurrentPracticeQuestion(updated: Question): Boolean = catalog.updateCurrentPracticeQuestion(updated)

    fun updateCurrentPracticeQuestionAnalysis(analysis: String): Boolean = catalog.updateCurrentPracticeQuestionAnalysis(analysis)

    fun completePracticeSession(): Boolean = sessions.completePracticeSession()

    fun endPracticeSession(): Boolean = sessions.endPracticeSession()

    fun canSaveSequentialProgressOnPracticeExit(): Boolean = sessions.canSaveSequentialProgressOnPracticeExit()

    fun endPracticeSessionSavingSequentialProgress(): Boolean = sessions.endPracticeSessionSavingSequentialProgress()

    fun nextQuestion() = sessions.nextQuestion()

    fun previousQuestion() = sessions.previousQuestion()

    fun openWrongQuestion(entry: WrongQuestionEntry) = sessions.openWrongQuestion(entry)

    fun removeWrongQuestion(entry: WrongQuestionEntry) = learning.removeWrongQuestion(entry)

    fun markWrongQuestionMastered(
        entry: WrongQuestionEntry,
        mastered: Boolean = true,
        now: Long = System.currentTimeMillis()
    ) = learning.markWrongQuestionMastered(entry, mastered, now)

    fun wrongBookEntriesForCurrentScope(): List<WrongQuestionEntry> = learning.wrongBookEntriesForCurrentScope()

    fun currentWrongBookScopeLabel(): String = learning.currentWrongBookScopeLabel()

    fun reviewDueWrongEntries(): List<WrongQuestionEntry> = learning.reviewDueWrongEntries()

    fun todayWrongBookSmartReviewEntries(
        now: Long = System.currentTimeMillis(),
        entries: List<WrongQuestionEntry> = wrongBookEntriesForCurrentScope()
    ): List<WrongQuestionEntry> = learning.todayWrongBookSmartReviewEntries(now, entries)

    fun todayWrongBookSmartReviewSummary(now: Long = System.currentTimeMillis()): WrongBookSmartReviewSummary = learning.todayWrongBookSmartReviewSummary(now)

    fun todayWrongBookSmartReviewCount(): Int = learning.todayWrongBookSmartReviewCount()

    fun wrongBookActiveCount(): Int = learning.wrongBookActiveCount()

    fun clearWrongBook() = learning.clearWrongBook()

    fun clearWrongBookForCurrentScope() = learning.clearWrongBookForCurrentScope()

    fun slashedQuestionCount(bankId: String): Int = learning.slashedQuestionCount(bankId)

    fun slashedQuestionsForBank(bankId: String): List<Question> = learning.slashedQuestionsForBank(bankId)

    fun isQuestionSlashed(bankId: String, question: Question): Boolean = learning.isQuestionSlashed(bankId, question)

    fun slashCurrentPracticeQuestion(context: Context): Boolean = learning.slashCurrentPracticeQuestion(context)

    fun restoreSlashedQuestion(context: Context, bankId: String, question: Question): Boolean = learning.restoreSlashedQuestion(context, bankId, question)

    fun isQuestionFavorited(bankId: String, question: Question): Boolean = learning.isQuestionFavorited(bankId, question)

    fun isCurrentPracticeQuestionFavorited(): Boolean = learning.isCurrentPracticeQuestionFavorited()

    fun toggleCurrentPracticeFavorite(context: Context): Boolean = learning.toggleCurrentPracticeFavorite(context)

    fun removeFavoriteQuestion(entry: FavoriteQuestionEntry) = learning.removeFavoriteQuestion(entry)

    fun startFavoritePractice(entries: List<FavoriteQuestionEntry> = favoriteQuestions): Boolean = sessions.startFavoritePractice(entries)

    fun toggleAnswer(key: String, multiple: Boolean) = sessions.toggleAnswer(key, multiple)

    fun togglePracticeOrderingAnswer(key: String) = sessions.togglePracticeOrderingAnswer(key)

    fun updatePracticeWordBankAnswer(index: Int, key: String) = sessions.updatePracticeWordBankAnswer(index, key)

    fun updatePracticeMatchingAnswer(index: Int, key: String) = sessions.updatePracticeMatchingAnswer(index, key)

    fun updatePracticeReadingSubAnswer(subIndex: Int, tokens: List<String>) = sessions.updatePracticeReadingSubAnswer(subIndex, tokens)

    fun updatePracticeTextAnswer(text: String) = sessions.updatePracticeTextAnswer(text)

    fun updatePracticeClozeAnswer(index: Int, key: String) = sessions.updatePracticeClozeAnswer(index, key)

    fun updatePracticeBlankAnswer(index: Int, text: String) = sessions.updatePracticeBlankAnswer(index, text)

    fun setPracticeNextRequiresResult(context: Context, enabled: Boolean) = settings.setPracticeNextRequiresResult(context, enabled)

    fun setRememberPracticeSettingsEnabled(context: Context, enabled: Boolean) = settings.setRememberPracticeSettingsEnabled(context, enabled)

    fun setRememberExamSettingsEnabled(context: Context, enabled: Boolean) = settings.setRememberExamSettingsEnabled(context, enabled)

    fun setSwipeNavigationEnabled(context: Context, enabled: Boolean) = settings.setSwipeNavigationEnabled(context, enabled)

    fun setPracticeAutoSubmitEnabled(context: Context, enabled: Boolean) = settings.setPracticeAutoSubmitEnabled(context, enabled)

    fun setPracticeAutoNextEnabled(context: Context, enabled: Boolean) = settings.setPracticeAutoNextEnabled(context, enabled)

    fun setPracticeBatchAutoNextEnabled(context: Context, enabled: Boolean) = settings.setPracticeBatchAutoNextEnabled(context, enabled)

    fun setPracticeInlineAnswerSettingsEnabled(context: Context, enabled: Boolean) = settings.setPracticeInlineAnswerSettingsEnabled(context, enabled)

    fun setPracticeReciteModeEnabled(context: Context, enabled: Boolean) = settings.setPracticeReciteModeEnabled(context, enabled)

    fun setPracticeSlashEnabled(context: Context, enabled: Boolean) = settings.setPracticeSlashEnabled(context, enabled)

    fun setPracticeQuickEditEnabled(context: Context, enabled: Boolean) = settings.setPracticeQuickEditEnabled(context, enabled)

    fun setPracticeOptionShuffleEnabled(context: Context, enabled: Boolean) = settings.setPracticeOptionShuffleEnabled(context, enabled)

    fun setPracticePreferUnseenEnabled(context: Context, enabled: Boolean) = settings.setPracticePreferUnseenEnabled(context, enabled)

    fun setScreenReaderAssistEnabled(context: Context, enabled: Boolean) = settings.setScreenReaderAssistEnabled(context, enabled)

    fun setExamAutoNextEnabled(context: Context, enabled: Boolean) = settings.setExamAutoNextEnabled(context, enabled)

    fun setExamOptionShuffleEnabled(context: Context, enabled: Boolean) = settings.setExamOptionShuffleEnabled(context, enabled)

    fun setWrongBookSmartReviewEnabled(context: Context, enabled: Boolean) = settings.setWrongBookSmartReviewEnabled(context, enabled)

    fun setWrongBookScopeMode(context: Context, mode: String) = settings.setWrongBookScopeMode(context, mode)

    fun setWrongBookAdvancedReviewSettingsEnabled(context: Context, enabled: Boolean) = settings.setWrongBookAdvancedReviewSettingsEnabled(context, enabled)

    fun setRememberWrongBookStateEnabled(context: Context, enabled: Boolean) = settings.setRememberWrongBookStateEnabled(context, enabled)

    fun rememberedWrongBookTypes(): Set<QuestionType> = settings.rememberedWrongBookTypes()

    fun rememberWrongBookState(
        context: Context,
        scopeKey: String,
        filter: String,
        sort: String,
        types: Set<QuestionType>,
        reviewCountMode: String,
        customCount: Int
    ) = settings.rememberWrongBookState(context, scopeKey, filter, sort, types, reviewCountMode, customCount)

    fun setPreferredPracticeMode(context: Context, mode: String) = settings.setPreferredPracticeMode(context, mode)

    fun setPreferredPracticeBatchSize(context: Context, mode: String, customSize: Int? = null) = settings.setPreferredPracticeBatchSize(context, mode, customSize)

    fun preferredPracticeTypes(): Set<QuestionType> = settings.preferredPracticeTypes()

    fun rememberPracticeSettings(
        context: Context,
        questionCountMode: String? = null,
        customQuestionCount: Int? = null,
        orderMode: String? = null,
        types: Set<QuestionType>? = null,
        practiceMode: String? = null,
        batchSizeMode: String? = null,
        customBatchSize: Int? = null
    ) = settings.rememberPracticeSettings(context, questionCountMode, customQuestionCount, orderMode, types, practiceMode, batchSizeMode, customBatchSize)

    fun preferredExamTypeCountTexts(typeAvailableCounts: Map<QuestionType, Int>): Map<QuestionType, String> = settings.preferredExamTypeCountTexts(typeAvailableCounts)

    fun preferredExamTypeScoreTexts(): Map<QuestionType, String> = settings.preferredExamTypeScoreTexts()

    fun rememberExamSettings(
        context: Context,
        questionCountMode: String? = null,
        customQuestionCount: Int? = null,
        durationMinutes: Int? = null,
        groupMode: String? = null,
        typeCountTexts: Map<QuestionType, String>? = null,
        typeScoreTexts: Map<QuestionType, String>? = null
    ) = settings.rememberExamSettings(context, questionCountMode, customQuestionCount, durationMinutes, groupMode, typeCountTexts, typeScoreTexts)

    fun setStartupSplashEnabled(context: Context, enabled: Boolean) = settings.setStartupSplashEnabled(context, enabled)

    fun setDarkThemeEnabled(context: Context, enabled: Boolean) = settings.setDarkThemeEnabled(context, enabled)

    fun setCardAnimationEnabled(context: Context, enabled: Boolean) = settings.setCardAnimationEnabled(context, enabled)

    fun setShitiModeEnabled(context: Context, enabled: Boolean) = settings.setShitiModeEnabled(context, enabled)

    fun setTabletSideNavigationEnabled(context: Context, enabled: Boolean) = settings.setTabletSideNavigationEnabled(context, enabled)

    fun setPhoneInkAnnotationsEnabled(context: Context, enabled: Boolean) = settings.setPhoneInkAnnotationsEnabled(context, enabled)

    fun setQuestionFontSizeMode(context: Context, mode: String) = settings.setQuestionFontSizeMode(context, mode)

    fun setOptionFontSizeMode(context: Context, mode: String) = settings.setOptionFontSizeMode(context, mode)

    fun setCompactOptionsEnabled(context: Context, enabled: Boolean) = settings.setCompactOptionsEnabled(context, enabled)

    fun questionFontSizeSp(): Int = settings.questionFontSizeSp()

    fun questionLineHeightSp(): Int = settings.questionLineHeightSp()

    fun optionFontSizeSp(): Int = settings.optionFontSizeSp()

    fun optionLineHeightSp(): Int = settings.optionLineHeightSp()

    fun setAiInterfaceConfig(
        context: Context,
        provider: String,
        apiBaseUrl: String,
        apiKey: String,
        modelName: String
    ): Boolean = settings.setAiInterfaceConfig(context, provider, apiBaseUrl, apiKey, modelName)

    fun setAiRefactorEnabled(context: Context, enabled: Boolean) = settings.setAiRefactorEnabled(context, enabled)

    fun setAiReviewEnabled(context: Context, enabled: Boolean) = settings.setAiReviewEnabled(context, enabled)

    fun setAiAnalysisEnabled(context: Context, enabled: Boolean) = settings.setAiAnalysisEnabled(context, enabled)

    fun setAiAnswerEnabled(context: Context, enabled: Boolean) = settings.setAiAnswerEnabled(context, enabled)

    fun setAiSingleQuestionAnalysisEnabled(context: Context, enabled: Boolean) = settings.setAiSingleQuestionAnalysisEnabled(context, enabled)

    fun setAiMissingAnswerReferenceEnabled(context: Context, enabled: Boolean) = settings.setAiMissingAnswerReferenceEnabled(context, enabled)

    fun setAiOnlyAnomaly(context: Context, enabled: Boolean) = settings.setAiOnlyAnomaly(context, enabled)

    fun setAiRequireConfirm(context: Context, enabled: Boolean) = settings.setAiRequireConfirm(context, enabled)

    fun setAiProcessingLimits(context: Context, maxQuestions: Int, timeoutSeconds: Int) = settings.setAiProcessingLimits(context, maxQuestions, timeoutSeconds)

    fun setAiRefactorMaxChars(context: Context, maxChars: Int) = settings.setAiRefactorMaxChars(context, maxChars)

    fun clearAiConfig(context: Context): Boolean = settings.clearAiConfig(context)

    fun isAiConfigured(): Boolean = settings.isAiConfigured()

    fun submitPracticeQuestion(
        temporaryReferenceAnswer: List<String>? = null,
        temporaryReferenceAnswerText: String? = null
    ): QuestionCheckResult? = sessions.submitPracticeQuestion(temporaryReferenceAnswer, temporaryReferenceAnswerText)

    fun submitPracticeBatch(
        temporaryReferenceAnswers: Map<String, List<String>> = emptyMap(),
        temporaryReferenceAnswerTexts: Map<String, String> = emptyMap()
    ): Boolean = sessions.submitPracticeBatch(temporaryReferenceAnswers, temporaryReferenceAnswerTexts)

    fun isPracticeDraftAnswered(index: Int): Boolean = sessions.isPracticeDraftAnswered(index)

    fun practiceResultCorrectAt(index: Int): Boolean? = sessions.practiceResultCorrectAt(index)

    fun practiceDraftAnsweredCount(): Int = sessions.practiceDraftAnsweredCount()

    fun practiceCurrentBatchSubmittedCount(): Int = sessions.practiceCurrentBatchSubmittedCount()

    fun practiceCurrentBatchAutoScoredSubmittedCount(): Int = sessions.practiceCurrentBatchAutoScoredSubmittedCount()

    fun practiceCurrentBatchCorrectCount(): Int = sessions.practiceCurrentBatchCorrectCount()

    fun practiceWrongQuestionIndexes(): List<Int> = sessions.practiceWrongQuestionIndexes()

    fun practiceUnsubmittedQuestionIndexes(): List<Int> = sessions.practiceUnsubmittedQuestionIndexes()

    fun submitUnansweredPracticeQuestionsAsBlank(): Int = sessions.submitUnansweredPracticeQuestionsAsBlank()

    fun goToPracticeQuestion(index: Int) = sessions.goToPracticeQuestion(index)

    fun preferredPracticeBatchGroupSize(): Int = sessions.preferredPracticeBatchGroupSize()

    fun resolvePracticeBatchGroupSize(mode: String, customSize: Int): Int = sessions.resolvePracticeBatchGroupSize(mode, customSize)

    fun practiceCurrentBatchStartIndex(): Int = sessions.practiceCurrentBatchStartIndex()

    fun practiceCurrentBatchEndIndex(): Int = sessions.practiceCurrentBatchEndIndex()

    fun practiceCurrentBatchIndexes(): List<Int> = sessions.practiceCurrentBatchIndexes()

    fun practiceCurrentBatchQuestions(): List<Question> = sessions.practiceCurrentBatchQuestions()

    fun practiceCurrentBatchTotal(): Int = sessions.practiceCurrentBatchTotal()

    fun practiceBatchGroupNumber(): Int = sessions.practiceBatchGroupNumber()

    fun practiceBatchGroupCount(): Int = sessions.practiceBatchGroupCount()

    fun canStartNextPracticeBatchGroup(): Boolean = sessions.canStartNextPracticeBatchGroup()

    fun startNextPracticeBatchGroup(): Boolean = sessions.startNextPracticeBatchGroup()

    fun isAllPracticeBatchGroupsSubmitted(): Boolean = sessions.isAllPracticeBatchGroupsSubmitted()


    fun startExam(questionCount: Int, durationMinutes: Int): Boolean = sessions.startExam(questionCount, durationMinutes)

    fun startExam(
        questionCount: Int,
        durationMinutes: Int,
        allowedTypes: Set<QuestionType>,
        typeScores: Map<QuestionType, Double>,
        randomize: Boolean = false
    ): Boolean = sessions.startExam(questionCount, durationMinutes, allowedTypes, typeScores, randomize)

    fun startExamByTypeCounts(
        typeCounts: Map<QuestionType, Int>,
        durationMinutes: Int,
        typeScores: Map<QuestionType, Double>
    ): Boolean = sessions.startExamByTypeCounts(typeCounts, durationMinutes, typeScores)

    fun isQuestionScorableForExam(question: Question): Boolean = sessions.isQuestionScorableForExam(question)

    fun resetExam(): Boolean = sessions.resetExam()

    private fun clearExamState() = sessions.clearExamState()

    private fun persistExamDraft(): Boolean = sessions.persistExamDraft()

    private fun restoreExamDraft(prefs: StoredStateValues) = sessions.restoreExamDraft(prefs.getString(KEY_EXAM_DRAFT, null))


    fun currentExamSourceBank(): QuizBank? = sessions.currentExamSourceBank()

    fun currentExamQuestion(): Question? = sessions.currentExamQuestion()

    fun nextExamQuestion() = sessions.nextExamQuestion()

    fun previousExamQuestion() = sessions.previousExamQuestion()

    fun jumpToExamQuestion(index: Int) = sessions.jumpToExamQuestion(index)

    fun examAnswerAt(index: Int): List<String> = sessions.examAnswerAt(index)

    fun toggleExamAnswer(key: String, multiple: Boolean) = sessions.toggleExamAnswer(key, multiple)

    fun toggleExamOrderingAnswer(key: String) = sessions.toggleExamOrderingAnswer(key)

    fun updateExamWordBankAnswer(index: Int, key: String) = sessions.updateExamWordBankAnswer(index, key)

    fun updateExamMatchingAnswer(index: Int, key: String) = sessions.updateExamMatchingAnswer(index, key)

    fun updateExamReadingSubAnswer(subIndex: Int, tokens: List<String>) = sessions.updateExamReadingSubAnswer(subIndex, tokens)

    fun updateExamTextAnswer(text: String) = sessions.updateExamTextAnswer(text)

    fun updateExamClozeAnswer(index: Int, key: String) = sessions.updateExamClozeAnswer(index, key)

    fun updateExamBlankAnswer(index: Int, text: String) = sessions.updateExamBlankAnswer(index, text)

    fun submitExam(autoSubmitted: Boolean = false) = sessions.submitExam(autoSubmitted)

    fun tickExam() = sessions.tickExam()

    fun isExamQuestionAnswered(index: Int): Boolean = sessions.isExamQuestionAnswered(index)

    fun examAnsweredCount(): Int = sessions.examAnsweredCount()

    fun examCorrectCount(): Int = sessions.examCorrectCount()

    fun examSummary(): ExamSummary = sessions.examSummary()

    fun examTotalScore(): Double = sessions.examTotalScore()

    fun examEarnedScore(): Double = sessions.examEarnedScore()



    internal const val BACKUP_JSON_LIMIT = QuizBackupManager.BACKUP_JSON_LIMIT
    internal const val BACKUP_TOTAL_LIMIT = QuizBackupManager.BACKUP_TOTAL_LIMIT

    fun exportBanksBackupJson(bankIds: Set<String>): String = backups.exportBanksBackupJson(bankIds)
    fun exportFullBackupJson(): String = backups.exportFullBackupJson()
    fun exportBanksBackupZip(bankIds: Set<String>): ByteArray = backups.exportBanksBackupZip(bankIds)
    fun exportFullBackupZip(): ByteArray = backups.exportFullBackupZip()
    internal fun snapshotBanksBackupExport(bankIds: Set<String>): BackupExportSnapshot = backups.snapshotBanksBackupExport(bankIds)
    internal fun snapshotFullBackupExport(): BackupExportSnapshot = backups.snapshotFullBackupExport()
    internal fun encodeBackupExport(snapshot: BackupExportSnapshot): ByteArray = backups.encodeBackupExport(snapshot)
    fun previewBackupBytes(bytes: ByteArray): BackupContentPreview = backups.previewBackupBytes(bytes)
    fun replaceContentFromBackupBytes(bytes: ByteArray): String = backups.replaceContentFromBackupBytes(bytes)
    fun importBackupJson(context: Context, rawText: String): String = backups.importBackupJson(context, rawText)
    fun importBackupBytes(context: Context, fileName: String, bytes: ByteArray, restoreSettings: Boolean = false): String =
        backups.importBackupBytes(context, fileName, bytes, restoreSettings)
    suspend fun importBackupBytesInBackground(context: Context, fileName: String, bytes: ByteArray, restoreSettings: Boolean = false): String =
        backups.importBackupBytesInBackground(context, fileName, bytes, restoreSettings)
    internal fun prepareBackupImport(context: Context, fileName: String, bytes: ByteArray, restoreSettings: Boolean = false): QuizBackupManager.PreparedBackupImport =
        backups.prepareBackupImport(context, fileName, bytes, restoreSettings)
    internal fun applyPreparedBackupImport(context: Context, prepared: QuizBackupManager.PreparedBackupImport): String =
        backups.applyPreparedBackupImport(context, prepared)
    internal fun isZipBackup(fileName: String, bytes: ByteArray): Boolean = backups.isZipBackup(fileName, bytes)
    fun parseImportJsonBank(rawText: String): QuizBank? = backups.parseImportJsonBank(rawText)
    fun parseImportJsonPreview(rawText: String): JsonImportPreview? = backups.parseImportJsonPreview(rawText)
    fun clearAllLocalData(context: Context): String = backups.clearAllLocalData(context)


    fun deleteStudyRecord(recordId: String): Boolean = learning.deleteStudyRecord(recordId)

    internal fun resetForTesting() {
        AndroidQuizStorage.resetForTesting()
        savedContentSnapshot = null
        savedContentStorageKey = null
        savedContentRevision = -1L
        persistenceError = null
        if (appContext != null) AndroidLegacyPreferencesMigration.resetForTesting()
        PendingQuestionInkSaves.clearForTesting()
        banks.clear()
        wrongBook.clear()
        slashedQuestions.clear()
        favoriteQuestions.clear()
        practiceSequentialProgress.clear()
        practiceReciteSequentialProgress.clear()
        studyRecords.clear()
        settings.resetRememberedWrongBookState()
        activeBankId = null
        resetPracticeState()
        initialized = false
        appContext = null
        clearExamState()
        examElapsedRealtime = { SystemClock.elapsedRealtime() }
        examWallClock = { System.currentTimeMillis() }
    }


    private fun saveSequentialProgressForPracticeExit(): Boolean = sessions.saveSequentialProgressForPracticeExit()

    private fun finishPracticeSessionIfNeeded(advanceSequentialProgress: Boolean = false) = sessions.finishPracticeSessionIfNeeded(advanceSequentialProgress)

    private fun resetPracticeState() = sessions.resetPracticeState()

    fun objectiveQuestionTypes(): Set<QuestionType> = sessions.objectiveQuestionTypes()

    fun questionTypeCounts(questions: List<Question> = activePracticePoolQuestions()): Map<QuestionType, Int> {
        return QuestionType.values().associateWith { type -> questions.count { it.type == type } }
    }

    fun practiceAnsweredCount(): Int = sessions.practiceAnsweredCount()

    fun practiceAutoScoredAnsweredCount(): Int = sessions.practiceAutoScoredAnsweredCount()

    fun practiceCorrectCount(): Int = sessions.practiceCorrectCount()

    internal fun evaluateQuestion(
        question: Question,
        userAnswer: List<String>,
        temporaryReferenceAnswer: List<String>? = null,
        temporaryReferenceAnswerText: String? = null,
        skipAutoScoreWhenReferenceMissing: Boolean = false
    ): QuestionCheckResult = sessions.evaluateQuestion(question, userAnswer, temporaryReferenceAnswer, temporaryReferenceAnswerText, skipAutoScoreWhenReferenceMissing)

    private fun normalizeBankGroupName(rawName: String?): String = sessions.normalizeBankGroupName(rawName)

    private val settlementStateKeys = setOf(KEY_STUDY_RECORDS, KEY_WRONG_BOOK, KEY_EXAM_DRAFT)

    private fun settleExamThroughUseCase(record: StudyRecord, draftKey: String?): StudySessionSettlement {
        val context = appContext
        if (context == null) {
            // Pure-memory callers retain the same idempotency and detached publication boundary.
            val existing = studyRecords.firstOrNull { it.id == record.id }
            if (existing != null) {
                return StudySessionSettlement(ExamSettlementResult.AlreadySaved(existing.toApplicationRecord()), wrongBook.toList())
            }
            val nextWrongBook = wrongBook.toMutableList()
            record.questionResults.forEach { result ->
                if (!result.autoScored) return@forEach
                val sourceBank = banks.firstOrNull { it.id == (result.sourceBankId ?: record.bankId) } ?: return@forEach
                if (result.correct) {
                    sessions.markWrongQuestionRight(sourceBank, result.question, nextWrongBook, record.timestamp)
                } else {
                    sessions.addWrongQuestion(sourceBank, result.question, result.userAnswer, record.source, nextWrongBook, record.timestamp)
                }
            }
            return StudySessionSettlement(ExamSettlementResult.Saved(record.toApplicationRecord()), nextWrongBook)
        }
        val storage = AndroidQuizStorage.open(context)
        var committedWrongBook: List<WrongQuestionEntry>? = null
        val useCase = SubmitExam(SqlStudyRepository(storage.databaseForTesting) { body ->
            val outcome = storage.transact(settlementStateKeys) { database ->
                body()
                com.shiti.quiz.data.StudyStore(database).wrongEntries()
            } ?: error("待写数据未能排空，本次交卷未落盘。")
            committedWrongBook = outcome.getOrThrow()
        })
        val result = useCase(record.toApplicationRecord(), draftKey)
        return if (result == ExamSettlementResult.StorageFailure) {
            StudySessionSettlement(result)
        } else {
            StudySessionSettlement(result, checkNotNull(committedWrongBook) { "交卷未返回已提交的错题本快照。" })
        }
    }

    /** 应用层只认共享模型；UI 侧记录类型在边界一次性转换，字段一一对应。 */
    private fun StudyRecord.toApplicationRecord(): CoreStudyRecord = CoreStudyRecord(
        id = id,
        bankId = bankId,
        bankName = bankName,
        source = source,
        title = title,
        total = total,
        correct = correct,
        timestamp = timestamp,
        durationSeconds = durationSeconds,
        autoSubmitted = autoSubmitted,
        startedAt = startedAt,
        earnedScore = earnedScore,
        totalScore = totalScore,
        questionResults = questionResults.map { result ->
            CoreStudyAnswerResult(
                question = result.question,
                userAnswer = result.userAnswer,
                userBlankAnswers = result.userBlankAnswers,
                correct = result.correct,
                answerText = result.answerText,
                earnedScore = result.earnedScore,
                maxScore = result.maxScore,
                autoScored = result.autoScored,
                sourceBankId = result.sourceBankId,
                sourceBankName = result.sourceBankName
            )
        },
        scopeType = scopeType,
        scopeName = scopeName
    )

    private fun settingsValues(): Map<String, Any> = settings.settingsValues()
    private fun persistSettings() = settings.persistSettings()

    private fun persistentBanks(): List<BankImportData> = banks.map {
        BankImportData(it.id, it.name, it.groupName, it.questions)
    }

    private fun persistentContentValues(): Map<String, String> = mapOf(
        KEY_ACTIVE_BANK_ID to activeBankId.orEmpty(),
        KEY_PRACTICE_SCOPE_TYPE to practiceScopeType,
        KEY_PRACTICE_SCOPE_VALUE to practiceScopeValue,
        KEY_WRONG_BOOK to contentCodec.wrongBookToJson(wrongBook),
        KEY_SLASHED_QUESTIONS to contentCodec.slashedQuestionsToJson(slashedQuestions),
        KEY_FAVORITE_QUESTIONS to contentCodec.favoriteQuestionsToJson(favoriteQuestions),
        KEY_STUDY_RECORDS to contentCodec.studyRecordsToJson(studyRecords),
        KEY_PRACTICE_SEQUENTIAL_PROGRESS to contentCodec.sequentialProgressToJson(practiceSequentialProgress),
        KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS to contentCodec.sequentialProgressToJson(practiceReciteSequentialProgress)
    )

    /** Captured on the owning thread; encoding and comparison run only on the writer. */
    private data class ContentWriteSnapshot(
        val banks: List<BankImportData>,
        val activeBankId: String,
        val scopeType: String,
        val scopeValue: String,
        val wrong: List<WrongQuestionEntry>,
        val slashed: List<SlashedQuestionEntry>,
        val favorites: List<FavoriteQuestionEntry>,
        val records: List<StudyRecord>,
        val progress: Map<String, Int>,
        val reciteProgress: Map<String, Int>,
        val settings: Map<String, Any>
    )

    // Writer-confined; cleared only after resetForTesting has drained and closed the writer.
    private var savedContentSnapshot: ContentWriteSnapshot? = null
    private var savedContentStorageKey: Any? = null
    private var savedContentRevision = -1L

    private fun captureContentWrite(includeSettings: Boolean = true): ContentWriteSnapshot = ContentWriteSnapshot(
        banks = persistentBanks(), activeBankId = activeBankId.orEmpty(),
        scopeType = practiceScopeType, scopeValue = practiceScopeValue,
        wrong = wrongBook.toList(), slashed = slashedQuestions.toList(),
        favorites = favoriteQuestions.toList(), records = studyRecords.toList(),
        progress = practiceSequentialProgress.toMap(), reciteProgress = practiceReciteSequentialProgress.toMap(),
        settings = if (includeSettings) settingsValues().toMap() else emptyMap()
    )

    private fun prepareContentWrite(
        storage: AndroidQuizStorage,
        snapshot: ContentWriteSnapshot,
        revision: Long,
        includeSettings: Boolean = true
    ): AndroidQuizStorage.PreparedContentWrite {
        val previous = savedContentSnapshot.takeIf { savedContentStorageKey === storage.contentCacheKey && savedContentRevision == revision }
        val values = buildMap<String, String?> {
            if (previous?.activeBankId != snapshot.activeBankId) put(KEY_ACTIVE_BANK_ID, snapshot.activeBankId)
            if (previous?.scopeType != snapshot.scopeType) put(KEY_PRACTICE_SCOPE_TYPE, snapshot.scopeType)
            if (previous?.scopeValue != snapshot.scopeValue) put(KEY_PRACTICE_SCOPE_VALUE, snapshot.scopeValue)
            if (previous?.wrong != snapshot.wrong) put(KEY_WRONG_BOOK, contentCodec.wrongBookToJson(snapshot.wrong))
            if (previous?.slashed != snapshot.slashed) put(KEY_SLASHED_QUESTIONS, contentCodec.slashedQuestionsToJson(snapshot.slashed))
            if (previous?.favorites != snapshot.favorites) put(KEY_FAVORITE_QUESTIONS, contentCodec.favoriteQuestionsToJson(snapshot.favorites))
            if (previous?.records != snapshot.records) put(KEY_STUDY_RECORDS, contentCodec.studyRecordsToJson(snapshot.records))
            if (previous?.progress != snapshot.progress) put(KEY_PRACTICE_SEQUENTIAL_PROGRESS, contentCodec.sequentialProgressToJson(snapshot.progress))
            if (previous?.reciteProgress != snapshot.reciteProgress) put(KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS, contentCodec.sequentialProgressToJson(snapshot.reciteProgress))
            if (includeSettings && previous?.settings != snapshot.settings) putAll(AndroidSettingsStore.encode(snapshot.settings))
        }
        return AndroidQuizStorage.PreparedContentWrite(values,
            snapshot.banks.takeUnless { it == previous?.banks }) { committedRevision ->
            savedContentSnapshot = snapshot
            savedContentStorageKey = storage.contentCacheKey
            savedContentRevision = committedRevision
        }
    }

    /** Ordinary learning collection changes may coalesce until a durability barrier. */
    private fun persistLearning() {
        val context = appContext ?: return
        val storage = AndroidQuizStorage.open(context)
        val capturedEpoch = storage.contentWriteEpoch()
        val snapshot = captureContentWrite(includeSettings = false)
        storage.saveContent(capturedEpoch) { revision -> prepareContentWrite(storage, snapshot, revision, includeSettings = false) }
    }

    private fun persistPracticeNow(): Boolean {
        val context = appContext
        if (context == null) {
            persistenceError = "练习记录尚未保存，请初始化本地仓库后重试。"
            return false
        }
        val storage = AndroidQuizStorage.open(context)
        val capturedEpoch = storage.contentWriteEpoch()
        val snapshot = captureContentWrite()
        val saved = storage.commitContent(capturedEpoch) { revision -> prepareContentWrite(storage, snapshot, revision) }
        persistenceError = if (saved) null else "练习记录和进度尚未保存，请重试保存。"
        return saved
    }

    /** Catalog edits, exam transitions and restore operations retain synchronous success semantics. */
    private fun persist() {
        persistCatalogNow()
    }

    private fun persistCatalogNow(): Boolean {
        val context = appContext
        if (context == null) {
            persistenceError = "本地保存失败，请初始化本地仓库后重试。"
            return false
        }
        val storage = AndroidQuizStorage.open(context)
        val capturedEpoch = storage.contentWriteEpoch()
        val snapshot = captureContentWrite()
        val saved = storage.commitContent(capturedEpoch) { revision -> prepareContentWrite(storage, snapshot, revision) }
        persistenceError = if (saved) null else "本地保存失败，当前修改尚未落盘，请重试保存。"
        return saved
    }

    var persistenceError by mutableStateOf<String?>(null)
        private set

    fun retryPersistence(): Boolean {
        persist()
        val draftSaved = persistExamDraft()
        return persistenceError == null && draftSaved
    }

    fun flushPersistence(): Boolean {
        val saved = appContext?.let { AndroidQuizStorage.open(it).flush() } ?: true
        if (!saved) reportPersistenceFailure("数据尚未保存，请重试保存。")
        return saved
    }

    private fun reportPersistenceFailure(message: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) persistenceError = message
        else Handler(Looper.getMainLooper()).post { persistenceError = message }
    }

    private fun persistSequentialProgressNow() {
        val context = appContext ?: return
        val saved = AndroidQuizStorage.open(context).commit(mapOf(
            KEY_PRACTICE_SEQUENTIAL_PROGRESS to contentCodec.sequentialProgressToJson(practiceSequentialProgress),
            KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS to contentCodec.sequentialProgressToJson(practiceReciteSequentialProgress)
        ))
        if (!saved) persistenceError = "练习进度尚未保存，请重试保存。"
    }

    private fun validateLegacyStateForMigration(values: StoredStateValues) {
        com.shiti.quiz.data.AndroidLegacyStateValidator.validate(values.asMap())
    }

}
