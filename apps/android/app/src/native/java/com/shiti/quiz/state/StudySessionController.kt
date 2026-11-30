package com.shiti.quiz.state

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.core.study.PracticeBatchLimits
import com.shiti.quiz.core.study.WrongBookReview
import com.shiti.quiz.importer.model.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Owns practice and exam transitions; durable catalog and learning data enter through a host port. */
internal class StudySessionController(private val host: StudySessionHost) : StudySessionHost by host {
    private data class SequentialProgressRollback(
        val progress: MutableMap<String, Int>,
        val key: String,
        val hadValue: Boolean,
        val value: Int?
    )

    private var practiceSessionIdentity: String? = null
    private var nextPracticeOccurrence = 0L

    var practiceQuestions by mutableStateOf<List<Question>>(emptyList())

    private var randomPracticeQueue: NativeRandomPracticeQueue? = null

    var practiceSourceLabel by mutableStateOf("当前题库")

    var practiceIndex by mutableStateOf(0)

    var selectedAnswer by mutableStateOf<List<String>>(emptyList())

    var practiceLastResult by mutableStateOf<QuestionCheckResult?>(null)

    var practiceMode by mutableStateOf(PRACTICE_MODE_INSTANT)

    var practiceBatchSubmitted by mutableStateOf(false)

    var practiceBatchGroupSize by mutableStateOf(10)

    var practiceBatchGroupStartIndex by mutableStateOf(0)

    var practiceBatchSubmittedSize by mutableStateOf(0)

    var practiceBatchGroupOrdinal by mutableStateOf(0)

    val practiceDraftAnswers = mutableStateMapOf<String, List<String>>()

    val practiceSessionResults = mutableStateMapOf<String, Boolean>()

    val practiceAnswerResults = mutableStateMapOf<String, StudyQuestionResult>()

    val practiceQuestionBankIds = mutableStateMapOf<String, String>()

    var practiceQuestionSessionKeys by mutableStateOf<List<String>>(emptyList())

    var practiceStartedAt by mutableStateOf<Long?>(null)

    var practiceRecordId: String? = null

    var practiceSessionScopeType: String? = null

    var practiceSessionScopeName: String? = null

    var practiceSequentialBankId: String? = null

    var practiceSequentialStartIndex: Int? = null

    var practiceSequentialUsesReciteProgress = false

    var practiceOptionShuffleSeed by mutableStateOf(0L)

    var practiceSequentialNextIndexAfterComplete: Int? = null

    var examQuestions by mutableStateOf<List<Question>>(emptyList())

    var examIndex by mutableStateOf(0)

    var examDurationSeconds by mutableStateOf(0)

    var examRemainingSeconds by mutableStateOf(0)

    var examFinished by mutableStateOf(false)

    var examSubmissionFailed by mutableStateOf(false)

    /** True only when a requested exam could not publish its initial durable draft. */
    var examStartPersistenceFailed by mutableStateOf(false)

    var completedExamRecordId by mutableStateOf<String?>(null)

    var pendingExamRecord by mutableStateOf<StudyRecord?>(null)

    var examAutoSubmitted by mutableStateOf(false)

    var examOptionShuffleSeed by mutableStateOf(0L)

    var examOptionShuffleSessionEnabled by mutableStateOf(false)

    val examAnswers = mutableStateMapOf<String, List<String>>()

    val examQuestionBankIds = mutableStateMapOf<String, String>()

    val examQuestionBankNames = mutableStateMapOf<String, String>()

    var examQuestionScores = emptyList<Double>()

    var examSessionScopeType by mutableStateOf<String?>(null)

    var examSessionScopeName by mutableStateOf<String?>(null)

    var examDeadlineElapsedRealtime: Long? = null

    var examElapsedRealtime: () -> Long = { SystemClock.elapsedRealtime() }

    var examWallClock: () -> Long = { System.currentTimeMillis() }

    var examTypeScores by mutableStateOf(defaultExamTypeScores())

    @Synchronized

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
        host.bindContext(context)
        val scope = if (bankId.isNotBlank()) "BANK:$bankId" else currentPracticeScopeKey()
        val progress = if (reciteMode) practiceReciteSequentialProgress else practiceSequentialProgress
        progress.keys.filter { decodeSequentialProgressKey(it)?.first == scope }.forEach { progress.remove(it) }
        persist()
    }

    fun sequentialPracticeSource(bank: QuizBank?, allowedTypes: Set<QuestionType>): List<PracticeQuestionSource> {
        val selectedTypes = allowedTypes.ifEmpty { objectiveQuestionTypes() }
        return activePracticePoolSources(bank).filter { it.question.type in selectedTypes }
    }

    fun sequentialProgressKey(bank: QuizBank?, allowedTypes: Set<QuestionType>): String {
        val scope = bank?.let { "BANK:${it.id}" } ?: currentPracticeScopeKey()
        val availableTypes = activePracticePoolSources(bank).mapTo(mutableSetOf()) { it.question.type }
        val types = availableTypes.intersect(allowedTypes.ifEmpty { objectiveQuestionTypes() })
        // 旧版没有记录筛选条件，将它的进度留给完整题池。
        return encodeSequentialProgressKey(scope, types.takeUnless { it.isEmpty() || it == availableTypes })
    }

    fun encodeSequentialProgressKey(scope: String, types: Set<QuestionType>?): String {
        if (types == null) return scope
        return SEQUENTIAL_FILTER_KEY_PREFIX + types.map { it.name }.sorted().joinToString(",") + ":" + scope
    }

    fun decodeSequentialProgressKey(key: String): Pair<String, Set<QuestionType>?>? {
        if (!key.startsWith(SEQUENTIAL_FILTER_KEY_PREFIX)) return key to null
        val parts = key.removePrefix(SEQUENTIAL_FILTER_KEY_PREFIX).split(':', limit = 2)
        val scope = parts.getOrNull(1) ?: return null
        if (!scope.startsWith("BANK:") && !scope.startsWith("GROUP:")) return null
        val types = parts.first().split(',').map { name ->
            QuestionType.entries.firstOrNull { it.name == name } ?: return null
        }.toSet()
        return scope to types
    }

    fun resolveSequentialPracticeStartIndex(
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
        if (!host.flushPendingInk()) return false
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
        val savedPreviousSession = finishPracticeSessionIfNeeded(advanceSequentialProgress = false)
        if (!savedPreviousSession) return false
        randomPracticeQueue = null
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
        beginPracticeSessionIdentity()
        practiceQuestionSessionKeys = buildPracticeSessionKeys(selectedItems)
        practiceSourceLabel = sourceLabel.ifBlank { currentPracticeScopeLabel() }
        practiceIndex = 0
        selectedAnswer = emptyList()
        practiceLastResult = null
        this.practiceMode = normalizePracticeMode(practiceMode)
        practiceBatchSubmitted = false
        practiceBatchGroupSize = PracticeBatchLimits.normalize(batchGroupSize).coerceAtMost(count)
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

    fun startUnlimitedRandomPractice(): Boolean {
        val types = (if (rememberPracticeSettingsEnabled) preferredPracticeTypes() else emptySet())
            .ifEmpty { objectiveQuestionTypes() }
        val pool = activePracticePoolSources().filter { it.question.type in types && !isQuestionSlashed(it.bankId, it.question) }
            .distinctBy { it.bankId to it.question.id }
        if (pool.isEmpty()) return false
        val mode = if (rememberPracticeSettingsEnabled) preferredPracticeMode else PRACTICE_MODE_INSTANT
        val batchSize = preferredPracticeBatchGroupSize()
        val priority = if (practicePreferUnseenEnabled) {
            val practiced = practicedQuestionKeys()
            pool.filterTo(mutableSetOf()) { practiceHistoryKey(it.bankId, it.question.id) !in practiced }
        } else emptySet()
        val queue = NativeRandomPracticeQueue(pool, types, mode, batchSize, priority)
        val scopeName = currentPracticeScopeLabel()
        val started = startPracticeSession(
            questionCount = queue.initialItems.size,
            allowedTypes = types,
            sourceItems = queue.initialItems,
            sourceLabel = scopeName,
            randomize = false,
            practiceMode = mode,
            batchGroupSize = batchSize,
            sessionScopeType = practiceScopeType,
            sessionScopeName = scopeName
        )
        if (started) randomPracticeQueue = queue
        return started
    }

    fun isUnlimitedRandomPractice(): Boolean = randomPracticeQueue != null

    private fun extendRandomPractice(): Boolean {
        val queue = randomPracticeQueue ?: return false
        val next = queue.next(activePracticePoolSources(), ::isQuestionSlashed) ?: return false
        val sessionKey = allocatePracticeSessionKey()
        practiceQuestions = practiceQuestions + next.question
        practiceQuestionSessionKeys = practiceQuestionSessionKeys + sessionKey
        if (next.bankId.isNotBlank()) practiceQuestionBankIds[sessionKey] = next.bankId
        return true
    }

    private fun beginPracticeSessionIdentity() {
        practiceSessionIdentity = UUID.randomUUID().toString()
        nextPracticeOccurrence = 0L
    }

    private fun allocatePracticeSessionKey(): String {
        if (practiceSessionIdentity == null) beginPracticeSessionIdentity()
        return "practice:${practiceSessionIdentity}:${nextPracticeOccurrence++}"
    }

    fun practiceHistoryKey(bankId: String, questionId: String): String = "$bankId#$questionId"

    fun practicedQuestionKeys(): Set<String> = buildSet {
        studyRecords.forEach { record ->
            record.questionResults.forEach resultLoop@{ result ->
                val sourceBankId = result.sourceBankId?.takeIf { it.isNotBlank() }
                    ?: record.bankId?.takeIf { it.isNotBlank() }
                    ?: return@resultLoop
                add(practiceHistoryKey(sourceBankId, result.question.id))
            }
        }
    }

    fun buildPracticeSessionKeys(items: List<PracticeQuestionSource>): List<String> =
        items.map { allocatePracticeSessionKey() }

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

    fun completePracticeSession(): Boolean {
        if (!host.flushPendingInk()) return false
        if (!finishPracticeSessionIfNeeded(advanceSequentialProgress = true)) return false
        resetPracticeState()
        return true
    }

    fun endPracticeSession(): Boolean = endPracticeSessionSavingSequentialProgress()

    fun canSaveSequentialProgressOnPracticeExit(): Boolean {
        return practiceQuestions.isNotEmpty() &&
            practiceSequentialBankId != null &&
            practiceSequentialStartIndex != null
    }

    fun endPracticeSessionSavingSequentialProgress(): Boolean {
        if (!host.flushPendingInk()) return false
        if (!finishPracticeSessionIfNeeded(advanceSequentialProgress = false)) return false
        resetPracticeState()
        return true
    }

    fun nextQuestion() {
        var questions = activePracticeQuestions()
        if (questions.isEmpty()) return
        if (
            randomPracticeQueue != null &&
            practiceMode != PRACTICE_MODE_BATCH &&
            practiceIndex >= questions.lastIndex
        ) {
            if (!extendRandomPractice()) return
            questions = activePracticeQuestions()
        }
        val maxIndex = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchEndIndex() else questions.lastIndex
        movePracticeToIndex((practiceIndex + 1).coerceAtMost(maxIndex))
    }

    fun previousQuestion() {
        val questions = activePracticeQuestions()
        if (questions.isEmpty()) return
        val minIndex = if (practiceMode == PRACTICE_MODE_BATCH) practiceCurrentBatchStartIndex() else 0
        movePracticeToIndex((practiceIndex - 1).coerceAtLeast(minIndex))
    }

    private fun movePracticeToIndex(index: Int) {
        val target = computeSequentialProgressForActiveSession(sessionIndex = index)
        val rollback = captureSequentialProgressForRollback()
        if (target != null && rollback != null) {
            rollback.progress[rollback.key] = target
            if (!host.persistPracticeNow()) {
                restoreSequentialProgress(rollback)
                reportPersistenceFailure("练习进度尚未保存，请重试切题。")
                return
            }
        }
        // Keep the visible question and its selection until the proposed cursor is durable.
        practiceIndex = index
        restorePracticeSelectionForCurrentQuestion()
    }

    fun openWrongQuestion(entry: WrongQuestionEntry) {
        if (!host.flushPendingInk()) return
        val bank = banks.firstOrNull { it.id == entry.bankId } ?: return
        val index = bank.questions.indexOfFirst { it.id == entry.question.id }
        if (index < 0 || !finishPracticeSessionIfNeeded(advanceSequentialProgress = false)) return
        resetPracticeState()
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
            beginPracticeSessionIdentity()
            practiceQuestionSessionKeys = listOf(allocatePracticeSessionKey())
            practiceQuestionBankIds[practiceQuestionSessionKeys.first()] = entry.bankId
            practiceSessionScopeType = PRACTICE_SCOPE_BANK
            practiceSessionScopeName = bank.name
            practiceStartedAt = System.currentTimeMillis()
            practiceRecordId = "practice_${UUID.randomUUID()}"
        }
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

    fun togglePracticeOrderingAnswer(key: String) {
        val clean = key.trim().uppercase()
        if (clean.isBlank()) return
        val nextAnswer = if (selectedAnswer.any { it.equals(clean, ignoreCase = true) }) {
            selectedAnswer.filterNot { it.equals(clean, ignoreCase = true) }
        } else {
            selectedAnswer + clean
        }
        updateCurrentPracticeAnswer(nextAnswer)
    }

    fun updatePracticeWordBankAnswer(index: Int, key: String) {
        val question = currentPracticeQuestion() ?: return
        val count = WordBankSupport.slotCount(question)
        if (question.type != QuestionType.WORD_BANK || index !in 0 until count) return
        val clean = key.trim().uppercase()
        if (clean.isNotBlank() && clean !in WordBankSupport.validOptionKeys(question)) return
        val next = WordBankSupport.padAnswers(selectedAnswer, count).toMutableList()
        next[index] = clean
        updateCurrentPracticeAnswer(next)
    }

    fun updatePracticeMatchingAnswer(index: Int, key: String) {
        val question = currentPracticeQuestion() ?: return
        val count = MatchingSupport.itemCount(question)
        if (question.type != QuestionType.MATCHING || index !in 0 until count) return
        val clean = key.trim().uppercase()
        if (clean.isNotBlank() && clean !in MatchingSupport.validOptionKeys(question)) return
        val next = MatchingSupport.padAnswers(selectedAnswer, count).toMutableList()
        next[index] = clean
        updateCurrentPracticeAnswer(next)
    }

    fun updatePracticeReadingSubAnswer(subIndex: Int, tokens: List<String>) {
        val question = currentPracticeQuestion() ?: return
        if (question.type != QuestionType.READING || subIndex !in question.subQuestions.indices) return
        val next = ReadingSupport.padAnswers(selectedAnswer, question.subQuestions.size).toMutableList()
        next[subIndex] = ReadingSupport.encodeSubAnswer(tokens)
        updateCurrentPracticeAnswer(next)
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

    fun updateCurrentPracticeAnswer(answer: List<String>) {
        val question = currentPracticeQuestion()
        val normalizedAnswer = when {
            question?.type == QuestionType.CLOZE -> ClozeSupport.padAnswers(answer, question.clozeItems.size)
            question?.type == QuestionType.WORD_BANK -> WordBankSupport.padAnswers(answer, WordBankSupport.slotCount(question))
            question?.type == QuestionType.MATCHING -> MatchingSupport.padAnswers(answer, MatchingSupport.itemCount(question))
            question?.type == QuestionType.READING -> ReadingSupport.padAnswers(answer, question.subQuestions.size)
            question != null && MultiBlankSupport.hasStructuredAnswers(question) ->
                MultiBlankSupport.padUserAnswers(answer, question.blankAnswers.size)
            else -> answer.map { it.trim() }.filter { it.isNotBlank() }
        }
        selectedAnswer = normalizedAnswer
        val sessionKey = currentPracticeSessionKey()
        if (question != null && sessionKey != null && sessionKey !in practiceAnswerResults) {
            if (normalizedAnswer.none { it.isNotBlank() }) practiceDraftAnswers.remove(sessionKey)
            else practiceDraftAnswers[sessionKey] = normalizedAnswer
        }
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
        return when (question.type) {
            QuestionType.CLOZE -> ClozeSupport.allAnswered(question, answer)
            QuestionType.WORD_BANK -> WordBankSupport.allAnswered(question, answer)
            QuestionType.MATCHING -> MatchingSupport.allAnswered(question, answer)
            QuestionType.ORDERING -> OrderingSupport.allAnswered(question, answer)
            QuestionType.READING -> ReadingSupport.allAnswered(question, answer)
            else -> MultiBlankSupport.isUserAnswerComplete(question, answer)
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
        movePracticeToIndex(index.coerceIn(minIndex, maxIndex))
    }

    fun preferredPracticeBatchGroupSize(): Int {
        return resolvePracticeBatchGroupSize(preferredPracticeBatchSizeMode, preferredPracticeBatchCustomSize)
    }

    fun resolvePracticeBatchGroupSize(mode: String, customSize: Int): Int {
        return when (normalizePracticeBatchSizeMode(mode)) {
            "20" -> 20
            "custom" -> PracticeBatchLimits.normalize(customSize)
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
            (practiceCurrentBatchEndIndex() < practiceQuestions.lastIndex ||
                randomPracticeQueue?.canExtend(activePracticePoolSources(), ::isQuestionSlashed) == true)
    }

    fun startNextPracticeBatchGroup(): Boolean {
        if (!canStartNextPracticeBatchGroup()) return false
        val nextStart = practiceCurrentBatchEndIndex() + 1
        if (nextStart > practiceQuestions.lastIndex) {
            repeat(practiceBatchGroupSize) { if (!extendRandomPractice()) return@repeat }
            if (nextStart > practiceQuestions.lastIndex) return false
        }
        practiceBatchGroupStartIndex = nextStart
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
        examStartPersistenceFailed = false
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
        examStartPersistenceFailed = false
        val source = activePracticePoolSources().filter { isQuestionScorableForExam(it.question) }
        val pickedItems = typeCounts.entries.flatMap { (type, count) ->
            if (count <= 0) emptyList() else source.filter { it.question.type == type }.shuffled().take(count)
        }.shuffled()
        if (pickedItems.isEmpty()) return false
        val questionScores = pickedItems.map { questionScoreForType(it.question.type, typeScores) }
        return beginExam(pickedItems, durationMinutes, typeScores, questionScores)
    }

    fun isQuestionScorableForExam(question: Question): Boolean = when (question.type) {
        QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.JUDGE -> AnswerEvaluator.evaluate(
            question, emptyList(), skipAutoScoreWhenReferenceMissing = true
        ).autoScored
        QuestionType.CLOZE -> ClozeSupport.hasCompleteReference(question)
        QuestionType.WORD_BANK -> WordBankSupport.hasCompleteReference(question)
        QuestionType.MATCHING -> MatchingSupport.hasCompleteReference(question)
        QuestionType.ORDERING -> OrderingSupport.hasCompleteReference(question)
        QuestionType.READING -> ReadingSupport.hasCompleteAutoReference(question)
        QuestionType.BLANK -> if (MultiBlankSupport.hasStructuredAnswers(question)) {
            question.blankAnswers.isNotEmpty() && question.blankAnswers.all { answers -> answers.any(String::isNotBlank) }
        } else {
            question.answer.any(String::isNotBlank)
        }
        QuestionType.SHORT -> false
    }

    fun beginExam(
        sourceItems: List<PracticeQuestionSource>,
        durationMinutes: Int,
        typeScores: Map<QuestionType, Double>,
        questionScores: List<Double>
    ): Boolean {
        examStartPersistenceFailed = false
        if (sourceItems.isEmpty()) return false
        if (!host.flushPendingInk()) {
            examStartPersistenceFailed = true
            return false
        }
        // 旧草稿必须先清除；否则新草稿写入失败时，重启会恢复与本次启动结果不一致的考试。
        if (!clearExamDraft()) {
            examStartPersistenceFailed = true
            return false
        }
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
        val draftSaved = persistExamDraft()
        if (draftSaved) return true

        // Do not expose a session whose first durable draft was rejected. The failed transaction
        // keeps the previous storage state; the caller can retry from the setup screen.
        clearExamState()
        examStartPersistenceFailed = true
        return false
    }

    fun resetExam(): Boolean {
        if (!host.flushPendingInk()) return false
        clearExamState()
        // 内存状态先清空；草稿清理失败只影响落盘结果，不能留下引用已删除题目的旧考试。
        return clearExamDraft()
    }

    fun clearExamState() {
        examStartPersistenceFailed = false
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

    fun persistExamDraft(): Boolean {
        if (examQuestions.isEmpty() || examFinished) {
            return clearExamDraft()
        }
        val saved = runCatching {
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
            host.saveExamDraft(draft.toString())
        }.getOrDefault(false)
        if (!saved) reportPersistenceFailure("考试进度尚未保存，请重试保存。")
        return saved
    }

    fun restoreExamDraft(raw: String?) {
        if (raw == null) return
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

    fun clearExamDraft(): Boolean {
        val saved = host.saveExamDraft(null)
        if (!saved) reportPersistenceFailure("考试状态尚未保存，请重试保存。")
        return saved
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

    fun toggleExamOrderingAnswer(key: String) {
        if (!canEditExamAnswer()) return
        val keyAtIndex = examAnswerKeyAt(examIndex) ?: return
        val clean = key.trim().uppercase()
        if (clean.isBlank()) return
        val current = examAnswers[keyAtIndex].orEmpty()
        val updated = if (current.any { it.equals(clean, ignoreCase = true) }) {
            current.filterNot { it.equals(clean, ignoreCase = true) }
        } else {
            current + clean
        }
        if (updated.isEmpty()) examAnswers.remove(keyAtIndex) else examAnswers[keyAtIndex] = updated
        persistExamDraft()
    }

    fun updateExamWordBankAnswer(index: Int, key: String) {
        if (!canEditExamAnswer()) return
        val question = currentExamQuestion() ?: return
        val count = WordBankSupport.slotCount(question)
        if (question.type != QuestionType.WORD_BANK || index !in 0 until count) return
        val clean = key.trim().uppercase()
        if (clean.isNotBlank() && clean !in WordBankSupport.validOptionKeys(question)) return
        val keyAtIndex = examAnswerKeyAt(examIndex) ?: return
        val next = WordBankSupport.padAnswers(examAnswers[keyAtIndex].orEmpty(), count).toMutableList()
        next[index] = clean
        if (next.none { it.isNotBlank() }) examAnswers.remove(keyAtIndex) else examAnswers[keyAtIndex] = next
        persistExamDraft()
    }

    fun updateExamMatchingAnswer(index: Int, key: String) {
        if (!canEditExamAnswer()) return
        val question = currentExamQuestion() ?: return
        val count = MatchingSupport.itemCount(question)
        if (question.type != QuestionType.MATCHING || index !in 0 until count) return
        val clean = key.trim().uppercase()
        if (clean.isNotBlank() && clean !in MatchingSupport.validOptionKeys(question)) return
        val keyAtIndex = examAnswerKeyAt(examIndex) ?: return
        val next = MatchingSupport.padAnswers(examAnswers[keyAtIndex].orEmpty(), count).toMutableList()
        next[index] = clean
        if (next.none { it.isNotBlank() }) examAnswers.remove(keyAtIndex) else examAnswers[keyAtIndex] = next
        persistExamDraft()
    }

    fun updateExamReadingSubAnswer(subIndex: Int, tokens: List<String>) {
        if (!canEditExamAnswer()) return
        val question = currentExamQuestion() ?: return
        if (question.type != QuestionType.READING || subIndex !in question.subQuestions.indices) return
        val keyAtIndex = examAnswerKeyAt(examIndex) ?: return
        val next = ReadingSupport.padAnswers(examAnswers[keyAtIndex].orEmpty(), question.subQuestions.size).toMutableList()
        next[subIndex] = ReadingSupport.encodeSubAnswer(tokens)
        if (next.none { it.isNotBlank() }) examAnswers.remove(keyAtIndex) else examAnswers[keyAtIndex] = next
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

    fun canEditExamAnswer(): Boolean {
        if (examFinished || pendingExamRecord != null) return false
        if (examDeadlineElapsedRealtime?.let { examElapsedRealtime() >= it } == true) {
            submitExam(autoSubmitted = true)
            return false
        }
        return true
    }

    fun submitExam(autoSubmitted: Boolean = false) {
        if (examQuestions.isEmpty() || examFinished) return
        if (!host.flushPendingInk()) {
            examSubmissionFailed = true
            return
        }
        val record = pendingExamRecord ?: run {
            updateExamRemainingTime()
            createExamRecord(autoSubmitted || examRemainingSeconds <= 0).also { pendingExamRecord = it }
        }
        val settlement = settleExam(record, KEY_EXAM_DRAFT)
        val savedRecord = when (val result = settlement.result) {
            is com.shiti.quiz.application.ExamSettlementResult.Saved -> result.record
            is com.shiti.quiz.application.ExamSettlementResult.AlreadySaved -> result.record
            com.shiti.quiz.application.ExamSettlementResult.StorageFailure -> {
                examSubmissionFailed = true
                return
            }
        }.toAndroidStudyRecord()
        Snapshot.withMutableSnapshot {
            studyRecords.removeAll { it.id == savedRecord.id }
            studyRecords.add(0, savedRecord)
            wrongBook.clear()
            wrongBook.addAll(settlement.wrongBook)
            examFinished = true
            examAutoSubmitted = savedRecord.autoSubmitted
            completedExamRecordId = savedRecord.id
            examSubmissionFailed = false
            pendingExamRecord = null
        }
    }

    fun createExamRecord(autoSubmitted: Boolean): StudyRecord {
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
                    else maxScore * result.scoreFraction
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

    fun updateExamRemainingTime() {
        val deadline = examDeadlineElapsedRealtime ?: return
        val remainingMillis = (deadline - examElapsedRealtime()).coerceAtLeast(0L)
        examRemainingSeconds = ((remainingMillis + 999L) / 1_000L)
            .coerceAtMost(examDurationSeconds.toLong()).toInt()
    }

    fun isExamQuestionAnswered(index: Int): Boolean {
        val question = examQuestions.getOrNull(index) ?: return false
        val answer = examAnswerAt(index)
        return when (question.type) {
            QuestionType.CLOZE -> ClozeSupport.allAnswered(question, answer)
            QuestionType.WORD_BANK -> WordBankSupport.allAnswered(question, answer)
            QuestionType.MATCHING -> MatchingSupport.allAnswered(question, answer)
            QuestionType.ORDERING -> OrderingSupport.allAnswered(question, answer)
            QuestionType.READING -> ReadingSupport.allAnswered(question, answer)
            else -> MultiBlankSupport.isUserAnswerComplete(question, answer)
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
        else scoreForExamQuestion(index, question) * result.scoreFraction
    }

    fun captureTransientState(): () -> Unit {
        val recordId = practiceRecordId
        val scopeType = practiceSessionScopeType
        val scopeName = practiceSessionScopeName
        val bankId = practiceSequentialBankId
        val startIndex = practiceSequentialStartIndex
        val recite = practiceSequentialUsesReciteProgress
        val nextIndex = practiceSequentialNextIndexAfterComplete
        val examDeadline = examDeadlineElapsedRealtime
        val examScores = examQuestionScores
        return {
            practiceRecordId = recordId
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

    fun computeSequentialProgressForActiveSession(
        completing: Boolean = false,
        sessionIndex: Int = practiceIndex
    ): Int? {
        val startIndex = practiceSequentialStartIndex ?: return null
        if (practiceSequentialBankId == null || practiceQuestions.isEmpty()) return null

        if (practiceSequentialUsesReciteProgress) {
            if (completing) {
                return (practiceSequentialNextIndexAfterComplete ?: (startIndex + practiceQuestions.size)).coerceAtLeast(0)
            }
            val currentIndex = sessionIndex.coerceIn(0, practiceQuestions.lastIndex)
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
            val currentIndex = sessionIndex.coerceIn(0, practiceQuestions.lastIndex)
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

    fun syncSequentialProgressFromSession(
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

    fun saveSequentialProgressForPracticeExit(): Boolean {
        return syncSequentialProgressFromSession(completing = false, commitToPrefs = false)
    }

    fun upsertPracticeSessionRecord(now: Long = System.currentTimeMillis()) {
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

    private fun captureSequentialProgressForRollback(): SequentialProgressRollback? {
        val key = practiceSequentialBankId ?: return null
        val progress = if (practiceSequentialUsesReciteProgress) practiceReciteSequentialProgress else practiceSequentialProgress
        return SequentialProgressRollback(progress, key, progress.containsKey(key), progress[key])
    }

    private fun restoreSequentialProgress(rollback: SequentialProgressRollback?) {
        rollback ?: return
        if (rollback.hadValue) rollback.progress[rollback.key] = requireNotNull(rollback.value)
        else rollback.progress.remove(rollback.key)
    }

    fun finishPracticeSessionIfNeeded(advanceSequentialProgress: Boolean = false): Boolean {
        val hasAnsweredResults = practiceAnswerResults.isNotEmpty()
        val shouldPersistProgress = practiceSequentialBankId != null && practiceQuestions.isNotEmpty()
        if (!hasAnsweredResults && !shouldPersistProgress) return true

        val progressBeforeSettlement = captureSequentialProgressForRollback()
        if (shouldPersistProgress) syncSequentialProgressFromSession(completing = advanceSequentialProgress)
        if (hasAnsweredResults) upsertPracticeSessionRecord()

        if (host.persistPracticeNow()) return true
        restoreSequentialProgress(progressBeforeSettlement)
        return false
    }

    fun advanceSequentialProgressAfterComplete() {
        val bankId = practiceSequentialBankId ?: return
        val nextIndex = practiceSequentialNextIndexAfterComplete ?: return
        val progress = if (practiceSequentialUsesReciteProgress) practiceReciteSequentialProgress else practiceSequentialProgress
        progress[bankId] = nextIndex.coerceAtLeast(0)
    }

    fun resetPracticeState() {
        randomPracticeQueue = null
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
        practiceSessionIdentity = null
        nextPracticeOccurrence = 0L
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

    fun restorePracticeSelectionForCurrentQuestion() {
        val question = currentPracticeQuestion()
        val sessionKey = currentPracticeSessionKey()
        selectedAnswer = sessionKey?.let { practiceAnswerResults[it]?.userAnswer ?: practiceDraftAnswers[it] }.orEmpty()
        practiceLastResult = if (question != null && practiceMode == PRACTICE_MODE_BATCH && practiceBatchSubmitted) {
            currentPracticeSessionKey()?.let { practiceAnswerResults[it] }?.let { result ->
                val computedFraction = when {
                    result.correct -> 1.0
                    result.autoScored -> evaluateQuestion(question, result.userAnswer).scoreFraction
                    else -> 0.0
                }
                QuestionCheckResult(
                    question = question,
                    userAnswer = result.userAnswer,
                    userBlankAnswers = result.userBlankAnswers,
                    correct = result.correct,
                    answerText = result.answerText,
                    autoScored = result.autoScored,
                    scoreFraction = computedFraction
                )
            }
        } else {
            null
        }
    }

    fun objectiveQuestionTypes(): Set<QuestionType> = QuestionTypeSupport.objectiveFilterTypes

    fun practiceAnsweredCount(): Int = practiceSessionResults.size

    fun practiceAutoScoredAnsweredCount(): Int = practiceAnswerResults.values.count { it.autoScored }

    fun practiceCorrectCount(): Int = practiceAnswerResults.values.count { it.autoScored && it.correct }

    fun questionScoreForType(type: QuestionType, typeScores: Map<QuestionType, Double>): Double {
        return (typeScores[type] ?: defaultExamTypeScores()[type] ?: 1.0).coerceAtLeast(0.0)
    }

    fun scoreForExamQuestion(index: Int, question: Question): Double =
        examQuestionScores.getOrNull(index) ?: questionScoreForType(question.type, examTypeScores)

    fun examAnswerKeyAt(index: Int): String? = examQuestions.getOrNull(index)?.let { "EXAM:$index:${it.id}" }

    fun defaultExamTypeScores(): Map<QuestionType, Double> =
        QuestionType.entries.associateWith(QuestionTypeSupport::defaultExamScore)

    fun evaluateQuestion(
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
            autoScored = evaluation.autoScored,
            scoreFraction = evaluation.scoreFraction
        )
    }

    fun addWrongQuestion(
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

    fun markWrongQuestionRight(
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

    fun normalizePracticeScopeType(value: String?): String {
        return if (value == PRACTICE_SCOPE_GROUP) PRACTICE_SCOPE_GROUP else PRACTICE_SCOPE_BANK
    }

    fun currentPracticeWrongSource(): String {
        return when (practiceSourceLabel) {
            "错题本" -> "错题练习"
            "今日复习" -> "今日复习"
            "收藏夹" -> "收藏练习"
            else -> "练习"
        }
    }

    fun bankForPracticeIndex(index: Int): QuizBank? {
        val sessionKey = practiceSessionKeyAt(index)
        val mappedBankId = sessionKey?.let { practiceQuestionBankIds[it] }
        return mappedBankId?.let { bankId -> banks.firstOrNull { it.id == bankId } } ?: activeBank()
    }

    fun bankForPracticeQuestion(question: Question): QuizBank? {
        val index = practiceQuestions.indices.firstOrNull { practiceQuestions[it] === question }
            ?: practiceQuestions.indexOfFirst { it == question }.takeIf { it >= 0 }
        return index?.let(::bankForPracticeIndex) ?: activeBank()
    }

    fun bankForExamQuestion(index: Int): QuizBank? {
        val mappedBankId = examAnswerKeyAt(index)?.let(examQuestionBankIds::get)
        return mappedBankId?.let { bankId -> banks.firstOrNull { it.id == bankId } } ?: activeBank()
    }

    fun normalizeBankGroupName(rawName: String?): String {
        return rawName?.trim()?.takeIf { it.isNotBlank() } ?: DEFAULT_BANK_GROUP_NAME
    }

    fun normalizePracticeMode(mode: String): String {
        return when (mode) {
            PRACTICE_MODE_BATCH -> PRACTICE_MODE_BATCH
            else -> PRACTICE_MODE_INSTANT
        }
    }

    fun normalizePracticeBatchSizeMode(mode: String): String {
        return when (mode) {
            "20", "custom" -> mode
            else -> "10"
        }
    }

    private companion object {
        private const val PRACTICE_MODE_INSTANT = "instant_feedback"
        private const val PRACTICE_MODE_BATCH = "batch_review"
        private const val SEQUENTIAL_START_LAST = "last"
        private const val SEQUENTIAL_START_FIRST = "first"
        private const val SEQUENTIAL_START_CUSTOM = "custom"
        private const val PRACTICE_SCOPE_BANK = "BANK"
        private const val PRACTICE_SCOPE_GROUP = "GROUP"
        private const val SEQUENTIAL_FILTER_KEY_PREFIX = "FILTER:"
    }
}
