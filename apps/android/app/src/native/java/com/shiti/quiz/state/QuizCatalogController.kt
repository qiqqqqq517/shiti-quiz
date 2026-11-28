package com.shiti.quiz.state

import android.content.Context
import androidx.compose.runtime.snapshots.Snapshot
import com.shiti.quiz.importer.model.*
import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.data.BankImportData
import java.io.File
import java.util.UUID
import com.shiti.quiz.state.QuizRepository.PRACTICE_SCOPE_BANK
import com.shiti.quiz.state.QuizRepository.PRACTICE_SCOPE_GROUP

/** Owns catalog edits and scope rules, updating live session snapshots through their owner. */
internal class QuizCatalogController(
    private val host: QuizCatalogHost,
    private val sessions: StudySessionController,
    private val settings: QuizSettingsController,
    private val backups: QuizBackupManager,
    private val contentCodec: QuizContentCodec
) : QuizCatalogHost by host {
    fun importBank(
        context: Context,
        name: String,
        questions: List<Question>,
        groupName: String = DEFAULT_BANK_GROUP_NAME
    ) {
        appContext = context.applicationContext
        if (!sessions.finishPracticeSessionIfNeeded()) return
        val cleanGroupName = QuizContentSanitizer.normalizeBankGroupName(groupName)
        val cleanName = uniqueBankNameInGroup(name.trim().ifBlank { "导入题库" }, cleanGroupName)
        val importedAssetDir = File(context.filesDir, "question_assets/import_json_${System.currentTimeMillis()}").apply { mkdirs() }
        val bank = QuizContentSanitizer.sanitizeBank(
            QuizBank(
                id = "bank_${System.currentTimeMillis()}",
                name = cleanName,
                questions = questions.map { question ->
                    backups.normalizeImportedQuestionAssets(question, emptyMap(), importedAssetDir)
                },
                groupName = cleanGroupName
            )
        )
        banks += bank
        activeBankId = bank.id
        practiceScopeType = PRACTICE_SCOPE_BANK
        practiceScopeValue = bank.id
        sessions.resetPracticeState()
        sessions.resetExam()
        persist()
    }

    fun appendQuestionsToBank(context: Context, bankId: String, newQuestions: List<Question>): Boolean {
        appContext = context.applicationContext
        val bankIndex = banks.indexOfFirst { it.id == bankId }
        if (bankIndex < 0) return false
        if (activeBankId == bankId && !sessions.finishPracticeSessionIfNeeded()) return false
        val bank = banks[bankIndex]
        val importedAssetDir = File(context.filesDir, "question_assets/import_json_${System.currentTimeMillis()}").apply { mkdirs() }
        val appendedQuestions = QuizContentSanitizer.sanitizeBank(
            bank.copy(
                questions = bank.questions + newQuestions.map { question ->
                    backups.normalizeImportedQuestionAssets(question, emptyMap(), importedAssetDir)
                }
            )
        ).questions
        banks[bankIndex] = bank.copy(questions = appendedQuestions)
        if (activeBankId == bankId) {
            sessions.resetPracticeState()
            sessions.resetExam()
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
        val cleanGroupName = QuizContentSanitizer.normalizeBankGroupName(groupName)
        if (banks.none { QuizContentSanitizer.normalizeBankGroupName(it.groupName) == cleanGroupName }) return false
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
        if (!sessions.endPracticeSessionSavingSequentialProgress()) return false
        if (sessions.examQuestions.isNotEmpty() && !sessions.examFinished) {
            sessions.submitExam()
            if (!sessions.examFinished) return false
        }
        if (!sessions.resetExam()) return false
        return setPracticeBankScope(context, bankId)
    }

    fun deleteBank(context: Context, bankId: String) {
        appContext = context.applicationContext
        val removingBank = banks.firstOrNull { it.id == bankId } ?: return
        if (!sessions.finishPracticeSessionIfNeeded()) return
        val removedGroupName = QuizContentSanitizer.normalizeBankGroupName(removingBank.groupName)
        val removingActive = activeBankId == bankId
        PendingQuestionInkSaves.discard(bankId)
        banks.removeAll { it.id == bankId }
        wrongBook.removeAll { it.bankId == bankId }
        slashedQuestions.removeAll { it.bankId == bankId }
        favoriteQuestions.removeAll { it.bankId == bankId }
        for (progress in listOf(practiceSequentialProgress, practiceReciteSequentialProgress)) {
            progress.keys.filter { key ->
                val scope = QuizContentSanitizer.decodeSequentialProgressKey(key)?.first
                scope == bankId || scope == "BANK:$bankId"
            }.forEach { progress.remove(it) }
        }
        studyRecords.removeAll { it.bankId == bankId }
        if (settings.rememberedWrongBookScopeKey == "bank:$bankId") {
            settings.rememberedWrongBookScopeKey = "all"
        }

        if (removingActive || banks.none { it.id == activeBankId }) {
            activeBankId = banks.firstOrNull()?.id
        }
        clampGroupSequentialProgress(removedGroupName)
        ensureValidPracticeScope()
        sessions.resetPracticeState()
        sessions.resetExam()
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
        val cleanGroupName = QuizContentSanitizer.normalizeBankGroupName(newGroupName)
        val cleanName = uniqueBankNameForRename(
            rawName = newName.trim().ifBlank { "未命名题库" },
            groupName = cleanGroupName,
            bankId = bankId
        )
        val current = banks[index]
        val oldGroupName = QuizContentSanitizer.normalizeBankGroupName(current.groupName)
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
        if (practiceScopeType == PRACTICE_SCOPE_GROUP && practiceScopeValue == oldGroupName && banks.none { QuizContentSanitizer.normalizeBankGroupName(it.groupName) == oldGroupName }) {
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
            val affectsPractice = sessions.practiceQuestions.indices.any { index ->
                sessions.practiceQuestions[index].id == expected.id && sessions.bankForPracticeIndex(index)?.id == bankId
            }
            val affectsExam = sessions.examQuestions.indices.any { index ->
                sessions.examQuestions[index].id == expected.id && sessions.bankForExamQuestion(index)?.id == bankId
            }
            if (affectsPractice && activeBankId != bankId && !sessions.finishPracticeSessionIfNeeded()) return false
            if (!updateQuestion(context, bankId, updated)) return false
            // 跨题库/同组会话的来源库可以与 activeBankId 不同。
            if (affectsPractice && sessions.practiceQuestions.isNotEmpty()) {
                sessions.resetPracticeState()
            }
            if (affectsExam && sessions.examQuestions.isNotEmpty()) sessions.resetExam()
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
        sessions.practiceQuestions = sessions.practiceQuestions.mapIndexed { index, question ->
            if (question.id == expected.id && sessions.bankForPracticeIndex(index)?.id == bankId) updated else question
        }
        sessions.practiceAnswerResults.keys.toList().forEach { sessionKey ->
            val entry = sessions.practiceAnswerResults[sessionKey]
            if (entry?.question?.id == expected.id && sessions.practiceQuestionBankIds[sessionKey] == bankId) {
                sessions.practiceAnswerResults[sessionKey] = entry.copy(question = updated)
            }
        }
        if (sessions.currentPracticeSourceBank()?.id == bankId) {
            sessions.practiceLastResult = sessions.practiceLastResult?.let { entry ->
                if (entry.question.id == expected.id) entry.copy(question = updated) else entry
            }
        }
        sessions.examQuestions = sessions.examQuestions.mapIndexed { index, question ->
            if (question.id == expected.id && sessions.bankForExamQuestion(index)?.id == bankId) updated else question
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
        val groupName = QuizContentSanitizer.normalizeBankGroupName(sourceBank.groupName)
        val bank = QuizBank(
            id = "ai_variants_${UUID.randomUUID()}",
            name = uniqueBankNameInGroup("AI 变式 · ${sourceBank.name}", groupName),
            questions = questions.map(QuizContentSanitizer::sanitizeQuestion),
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
        if (activeBankId == bankId && !sessions.finishPracticeSessionIfNeeded()) return false

        val cleanQuestion = QuizContentSanitizer.sanitizeQuestion(updatedQuestion)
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
            sessions.resetPracticeState()
            sessions.resetExam()
        }
        persist()
        return true
    }

    fun replaceBankQuestions(context: Context, bankId: String, questions: List<Question>): Boolean {
        appContext = context.applicationContext
        val bankIndex = banks.indexOfFirst { it.id == bankId }
        if (bankIndex < 0) return false

        val bank = banks[bankIndex]
        // Group practice can contain questions from banks other than activeBankId.
        val affectsPractice = sessions.practiceQuestions.indices.any { index ->
            sessions.bankForPracticeIndex(index)?.id == bankId
        }
        val practiceSessionAffected = activeBankId == bankId || affectsPractice
        if (practiceSessionAffected && !sessions.finishPracticeSessionIfNeeded()) return false
        val cleanQuestions = QuizContentSanitizer.sanitizeBank(bank.copy(questions = questions)).questions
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
        val validQuestionKeys = cleanQuestions.map(QuizContentSanitizer::questionKey).toSet()
        slashedQuestions.removeAll { it.bankId == bankId && it.questionKey !in validQuestionKeys }
        for (progress in listOf(practiceSequentialProgress, practiceReciteSequentialProgress)) {
            val legacy = progress.remove(bankId)
            if (legacy != null && "BANK:$bankId" !in progress) progress["BANK:$bankId"] = legacy
        }
        clampSequentialProgressInScope("BANK:$bankId", sessions.activePracticePoolQuestions(banks[bankIndex]))
        clampGroupSequentialProgress(bank.groupName)

        if (practiceSessionAffected) sessions.resetPracticeState()
        if (activeBankId == bankId) sessions.resetExam()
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
            "GROUP:${QuizContentSanitizer.normalizeBankGroupName(practiceScopeValue)}"
        } else {
            "BANK:${currentPracticeScopeBank()?.id.orEmpty()}"
        }
    }

    fun currentPracticeScopeLabel(): String {
        ensureValidPracticeScope()
        return if (practiceScopeType == PRACTICE_SCOPE_GROUP) {
            QuizContentSanitizer.normalizeBankGroupName(practiceScopeValue)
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
            val cleanGroup = QuizContentSanitizer.normalizeBankGroupName(practiceScopeValue)
            banks.filter { QuizContentSanitizer.normalizeBankGroupName(it.groupName) == cleanGroup }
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
                        groupName = QuizContentSanitizer.normalizeBankGroupName(sourceBank.groupName),
                        question = question
                    )
                }
        }
    }


    private fun clampGroupSequentialProgress(groupName: String) {
        val cleanGroup = QuizContentSanitizer.normalizeBankGroupName(groupName)
        val questions = banks
            .filter { QuizContentSanitizer.normalizeBankGroupName(it.groupName) == cleanGroup }
            .flatMap { bank -> bank.questions.filterNot { isQuestionSlashed(bank.id, it) } }
        clampSequentialProgressInScope("GROUP:$cleanGroup", questions)
    }

    private fun clampSequentialProgressInScope(scope: String, questions: List<Question>) {
        for (progress in listOf(practiceSequentialProgress, practiceReciteSequentialProgress)) {
            for ((key, index) in progress.toMap()) {
                val (keyScope, types) = QuizContentSanitizer.decodeSequentialProgressKey(key) ?: continue
                if (keyScope != scope) continue
                val count = questions.count { types == null || it.type in types }
                if (count == 0) progress.remove(key)
                else progress[key] = index.coerceIn(0, count - 1)
            }
        }
    }

    private fun normalizePracticeScopeType(value: String?): String = sessions.normalizePracticeScopeType(value)

    fun ensureValidPracticeScope() {
        if (practiceScopeType == PRACTICE_SCOPE_GROUP) {
            val cleanGroup = QuizContentSanitizer.normalizeBankGroupName(practiceScopeValue)
            if (banks.any { QuizContentSanitizer.normalizeBankGroupName(it.groupName) == cleanGroup }) {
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


    private fun uniqueBankNameForRename(rawName: String, groupName: String, bankId: String): String {
        val cleanGroupName = QuizContentSanitizer.normalizeBankGroupName(groupName)
        val baseName = rawName.ifBlank { "未命名题库" }
        val existingNames = banks
            .filterNot { it.id == bankId }
            .filter { QuizContentSanitizer.normalizeBankGroupName(it.groupName) == cleanGroupName }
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
        val cleanGroupName = QuizContentSanitizer.normalizeBankGroupName(groupName)
        val baseName = rawName.ifBlank { "导入题库" }
        val existingNames = banks
            .filter { QuizContentSanitizer.normalizeBankGroupName(it.groupName) == cleanGroupName }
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


    private fun isQuestionSlashed(bankId: String, question: Question): Boolean {
        val key = QuizContentSanitizer.questionKey(question)
        return slashedQuestions.any { it.bankId == bankId && it.questionKey == key }
    }

    fun saveQuestionInkAnnotations(question: Question, strokes: List<InkStroke>, fromExam: Boolean): Boolean {
        val examQuestionIndex = if (fromExam) sessions.examQuestions.indexOfFirst { it === question }.takeIf { it >= 0 }
            ?: sessions.examQuestions.indexOfFirst { it == question } else -1
        if (fromExam && examQuestionIndex < 0) return false
        val bank = if (fromExam) {
            sessions.bankForExamQuestion(examQuestionIndex)
        } else if (sessions.practiceQuestions.getOrNull(sessions.practiceIndex) === question) {
            sessions.bankForPracticeIndex(sessions.practiceIndex)
        } else {
            val index = sessions.practiceQuestions.indexOfFirst { it === question }.takeIf { it >= 0 }
                ?: sessions.practiceQuestions.indexOfFirst { it == question }.takeIf { it >= 0 }
            index?.let(sessions::bankForPracticeIndex)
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
        sessions.practiceQuestions = sessions.practiceQuestions.mapIndexed { index, existing ->
            val sourceId = sessions.practiceSessionKeyAt(index)?.let { sessions.practiceQuestionBankIds[it] }
            if (existing.id == question.id && sourceId == bankId) updated else existing
        }
        sessions.practiceAnswerResults.keys.toList().forEach { sessionKey ->
            val result = sessions.practiceAnswerResults[sessionKey]
            if (sessions.practiceQuestionBankIds[sessionKey] == bankId && result?.question?.id == question.id) {
                sessions.practiceAnswerResults[sessionKey] = result.copy(question = updated)
            }
        }
        sessions.examQuestions = sessions.examQuestions.mapIndexed { index, existing ->
            val sourceId = sessions.examAnswerKeyAt(index)?.let(sessions.examQuestionBankIds::get)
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
        // The controller debounces ink edits; report success only after the transaction commits.
        return runCatching {
            val context = appContext ?: return false
            AndroidQuizStorage.open(context).commit(mapOf(
                KEY_WRONG_BOOK to contentCodec.wrongBookToJson(wrongBook),
                KEY_FAVORITE_QUESTIONS to contentCodec.favoriteQuestionsToJson(favoriteQuestions)
            ), banks.map { BankImportData(it.id, it.name, it.groupName, it.questions) })
        }.getOrDefault(false)
    }

    fun currentPracticeQuestionForEditing(): Question? {
        if (sessions.practiceQuestions.isEmpty()) return null
        val current = sessions.currentPracticeQuestion() ?: return null
        return sessions.currentPracticeSourceBank()?.questions?.firstOrNull { it.id == current.id }
    }

    fun updateCurrentPracticeQuestion(updated: Question): Boolean {
        if (sessions.practiceQuestions.isEmpty()) return false
        val current = sessions.currentPracticeQuestion() ?: return false
        val targetBank = sessions.currentPracticeSourceBank() ?: return false
        val bankIndex = banks.indexOfFirst { it.id == targetBank.id }
        if (bankIndex < 0) return false
        val questionIndex = banks[bankIndex].questions.indexOfFirst { it.id == current.id }
        if (questionIndex < 0) return false

        val sanitizedUpdated = QuizContentSanitizer.sanitizeQuestion(
            updated.copy(
                id = current.id,
                number = current.number,
                type = current.type,
                category = current.category,
                images = current.images,
                score = current.score
            )
        )

        return commitPracticeQuestionEdit {
            val updatedQuestions = banks[bankIndex].questions.toMutableList()
            updatedQuestions[questionIndex] = sanitizedUpdated
            banks[bankIndex] = banks[bankIndex].copy(questions = updatedQuestions)

            val currentIndex = sessions.practiceIndex.coerceIn(0, sessions.practiceQuestions.lastIndex)
            val currentSessionKey = sessions.practiceSessionKeyAt(currentIndex).orEmpty()
            val submitted = sessions.practiceAnswerResults[currentSessionKey]
            val changesQuestion = sanitizedUpdated.copy(analysis = current.analysis) != current
            if (!changesQuestion || submitted == null) {
                sessions.practiceQuestions = sessions.practiceQuestions.toMutableList().also { it[currentIndex] = sanitizedUpdated }
            }
            val mappedBankId = sessions.practiceQuestionBankIds[currentSessionKey] ?: targetBank.id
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
                if (submitted != null) sessions.practiceAnswerResults[currentSessionKey] = submitted.copy(question = sanitizedUpdated)
                if (sessions.practiceLastResult?.question?.id == current.id) {
                    sessions.practiceLastResult = sessions.practiceLastResult?.copy(question = sanitizedUpdated)
                }
            } else if (submitted == null) {
                sessions.practiceDraftAnswers.remove(currentSessionKey)
                sessions.selectedAnswer = emptyList()
            }
            // A submitted question keeps its answer-time snapshot; substantive edits apply next practice.
        }
    }

    fun updateCurrentPracticeQuestionAnalysis(analysis: String): Boolean {
        val normalizedAnalysis = contentCodec.normalizeJsonMultilineText(analysis).trim()
        if (normalizedAnalysis.isBlank()) return false
        val current = sessions.currentPracticeQuestion() ?: return false
        val targetBank = sessions.bankForPracticeQuestion(current) ?: return false
        val bankIndex = banks.indexOfFirst { it.id == targetBank.id }
        if (bankIndex < 0) return false
        val questionIndex = banks[bankIndex].questions.indexOfFirst { it.id == current.id }
        if (questionIndex < 0) return false

        val sourceQuestion = banks[bankIndex].questions[questionIndex]
        val updatedQuestion = QuizContentSanitizer.sanitizeQuestion(sourceQuestion.copy(analysis = normalizedAnalysis))
        return commitPracticeQuestionEdit {
            val updatedQuestions = banks[bankIndex].questions.toMutableList()
            updatedQuestions[questionIndex] = updatedQuestion
            banks[bankIndex] = banks[bankIndex].copy(questions = updatedQuestions)

            sessions.practiceQuestions = sessions.practiceQuestions.mapIndexed { index, practiceQuestion ->
                val sessionKey = sessions.practiceSessionKeyAt(index).orEmpty()
                val sourceBankId = sessions.practiceQuestionBankIds[sessionKey] ?: targetBank.id
                if (sourceBankId == targetBank.id && practiceQuestion.id == current.id) {
                    updatedQuestion
                } else {
                    practiceQuestion
                }
            }

            sessions.practiceQuestionSessionKeys.forEach { sessionKey ->
                val sourceBankId = sessions.practiceQuestionBankIds[sessionKey] ?: targetBank.id
                val existing = sessions.practiceAnswerResults[sessionKey]
                if (sourceBankId == targetBank.id && existing?.question?.id == current.id) {
                    sessions.practiceAnswerResults[sessionKey] = existing.copy(question = updatedQuestion)
                }
            }
            sessions.practiceLastResult = sessions.practiceLastResult?.let { existing ->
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
        }
    }

    /** Keep all live copies at the last committed version if the synchronous content write fails. */
    private fun commitPracticeQuestionEdit(change: () -> Unit): Boolean {
        val previousBanks = banks.toList()
        val previousWrongBook = wrongBook.toList()
        val previousFavorites = favoriteQuestions.toList()
        val previousQuestions = sessions.practiceQuestions
        val previousResults = sessions.practiceAnswerResults.toMap()
        val previousDrafts = sessions.practiceDraftAnswers.toMap()
        val previousSelectedAnswer = sessions.selectedAnswer
        val previousLastResult = sessions.practiceLastResult
        val saved = runCatching {
            change()
            host.persistCatalogNow()
        }.getOrDefault(false)
        if (!saved) {
            Snapshot.withMutableSnapshot {
                banks.clear()
                banks.addAll(previousBanks)
                wrongBook.clear()
                wrongBook.addAll(previousWrongBook)
                favoriteQuestions.clear()
                favoriteQuestions.addAll(previousFavorites)
                sessions.practiceQuestions = previousQuestions
                sessions.practiceAnswerResults.clear()
                sessions.practiceAnswerResults.putAll(previousResults)
                sessions.practiceDraftAnswers.clear()
                sessions.practiceDraftAnswers.putAll(previousDrafts)
                sessions.selectedAnswer = previousSelectedAnswer
                sessions.practiceLastResult = previousLastResult
            }
        }
        return saved
    }

}
