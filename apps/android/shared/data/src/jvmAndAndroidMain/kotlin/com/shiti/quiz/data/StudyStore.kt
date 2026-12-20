package com.shiti.quiz.data

import com.shiti.quiz.application.ExamSettlementResult
import com.shiti.quiz.core.study.AnswerEvaluator
import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.core.study.StudyRecordSummary
import com.shiti.quiz.core.study.WrongBookReview
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject

/** 按条目保存学习状态，canonical JSON 仅作为备份与 Android facade 的兼容边界。 */
public class StudyStore(private val database: QuizDatabase) {
    private val queries = database.quizDatabaseQueries
    private val settings = SettingsStore(database)
    private val learning = NormalizedStudyState(database)

    public fun wrongEntries(): List<WrongEntry> = StudyStateCodec.wrongFromJson(array(StudyStateCodec.WRONG))
    public fun favorites(): List<FavoriteEntry> = StudyStateCodec.favoritesFromJson(array(StudyStateCodec.FAVORITES))
    public fun slashed(): List<SlashedEntry> = StudyStateCodec.slashedFromJson(array(StudyStateCodec.SLASHED))
    public fun records(): List<StudyRecord> = StudyStateCodec.recordsFromJson(array(StudyStateCodec.RECORDS)).sortedByDescending { it.timestamp }
    public fun recordById(id: String): StudyRecord? = id.takeIf(String::isNotBlank)?.let(learning::recordById)

    /** 收藏显示状态只读取复合标识，不重复解码题目、图片和墨迹。 */
    public fun favoriteKeys(): Set<Pair<String, String>> = learning.favoriteKeys()

    /** 保持旧收藏列表的条目数语义，重复条目也计入统计。 */
    public fun favoriteCount(): Int = learning.favoriteCount()

    public fun recordSummaries(): List<StudyRecordSummary> = learning.recordSummaries()

    public fun isFavorited(bankId: String, questionId: String): Boolean = favorites().any { it.bankId == bankId && it.question.id == questionId }
    public fun isSlashed(bankId: String, questionId: String): Boolean = slashed().any { it.bankId == bankId && it.questionKey == questionId }

    public fun toggleFavorite(ref: StudyQuestionRef): Boolean {
        var favorited = false
        database.transaction {
            val current = favorites()
            favorited = current.none { it.bankId == ref.bankId && it.question.id == ref.question.id }
            writeFavorites(if (favorited) listOf(FavoriteEntry(ref.bankId, ref.bankName, ref.question)) + current
                else current.filterNot { it.bankId == ref.bankId && it.question.id == ref.question.id })
        }
        return favorited
    }

    public fun removeFavorite(bankId: String, questionId: String) {
        database.transaction { writeFavorites(favorites().filterNot { it.bankId == bankId && it.question.id == questionId }) }
    }

    public fun setSlashed(bankId: String, questionId: String, slashed: Boolean) {
        database.transaction {
            val current = this@StudyStore.slashed().filterNot { it.bankId == bankId && it.questionKey == questionId }
            writeSlashed(if (slashed) current + SlashedEntry(bankId, questionId) else current)
        }
    }

    public fun removeWrong(bankId: String, questionId: String) {
        database.transaction { writeWrong(wrongEntries().filterNot { it.bankId == bankId && it.question.id == questionId }) }
    }

    public fun markMastered(bankId: String, questionId: String, mastered: Boolean = true) {
        val now = System.currentTimeMillis()
        database.transaction {
            writeWrong(wrongEntries().map { entry ->
                if (entry.bankId == bankId && entry.question.id == questionId) WrongBookReview.markMastered(entry, mastered, now)
                else entry
            })
        }
    }

    /** 清空学习内容时保留外观、功能偏好以及平台单独保存的凭据。 */
    public fun clearLearningData() {
        database.transaction {
            queries.deleteAllQuestions()
            queries.selectBanks().executeAsList().forEach { bank ->
                queries.deleteBank(bank.id)
            }
            queries.selectAllLegacyState().executeAsList().filter {
                it.state_key in StudyStateCodec.contentKeys ||
                    it.state_key.startsWith("wrong_book_remembered_") ||
                    StudyStateCodec.isContinuationMetadataKey(it.state_key)
            }.forEach { queries.deleteLegacyState(it.state_key) }
            queries.deleteLegacyState(ANDROID_SNAPSHOT_GENERATION_STATE_KEY)
            learning.clear()
        }
    }

    public fun recordSubmission(ref: StudyQuestionRef, answers: List<String>, source: String = "练习"): StudyAnswerResult {
        val evaluation = AnswerEvaluator.evaluate(ref.question, answers, skipAutoScoreWhenReferenceMissing = true)
        val result = StudyAnswerResult(ref.question, evaluation.normalizedAnswer,
            userBlankAnswers = if (ref.question.type == QuestionType.BLANK) evaluation.normalizedAnswer else emptyList(),
            correct = evaluation.correct, answerText = evaluation.answerText, autoScored = evaluation.autoScored,
            sourceBankId = ref.bankId, sourceBankName = ref.bankName)
        if (tracksWrongAnswer(result)) database.transaction {
            val now = System.currentTimeMillis()
            val entries = wrongEntries().toMutableList()
            if (applyAnswer(entries, ref, result, source, now)) writeWrong(entries)
        }
        return result
    }

    /** Existing answer, record and progress APIs may be composed inside one durable practice commit. */
    public fun <T> practiceTransaction(block: () -> T): T = database.transactionWithResult { block() }

    /** 保存练习总结；逐题错题状态已由 recordSubmission 写入。 */
    public fun saveRecord(record: StudyRecord): Boolean {
        require(record.id.isNotBlank()) { "学习记录 ID 不能为空。" }
        var saved = false
        database.transaction {
            saved = learning.insertRecord(record)
        }
        return saved
    }

    /** Existing callers keep the original Boolean contract while the shared use case uses a typed result. */
    public fun settleExam(record: StudyRecord): Boolean = when (SqlStudyRepository(database).settleExam(record, draftKey = null)) {
        is ExamSettlementResult.Saved -> true
        is ExamSettlementResult.AlreadySaved, ExamSettlementResult.StorageFailure -> false
    }

    /** 交卷对错题本的增量更新；调用方负责事务边界。 */
    internal fun applyAnswerChanges(record: StudyRecord) {
        val entries by lazy(LazyThreadSafetyMode.NONE) { wrongEntries().toMutableList() }
        var wrongBookChanged = false
        record.questionResults.forEach { result ->
            if (!tracksWrongAnswer(result)) return@forEach
            val bankId = result.sourceBankId ?: record.bankId ?: return@forEach
            val ref = StudyQuestionRef(bankId, result.sourceBankName ?: record.bankName, question = result.question)
            if (applyAnswer(entries, ref, result, record.source, record.timestamp)) wrongBookChanged = true
        }
        if (wrongBookChanged) writeWrong(entries)
    }

    public fun deleteRecord(id: String): Boolean {
        var deleted = false
        database.transaction {
            deleted = learning.deleteRecord(id)
        }
        return deleted
    }

    public fun practicedQuestionKeys(): Set<String> = records().flatMap { record -> record.questionResults.mapNotNull { result ->
        (result.sourceBankId ?: record.bankId)?.let { "$it#${result.question.id}" }
    } }.toSet()

    public fun setting(key: String, default: String = ""): String = settings.value(key, default)
    public fun setSetting(key: String, value: String) = settings.set(key, value)

    public fun progress(key: String, recite: Boolean = false): Int = progressObject(recite).optInt(key).coerceAtLeast(0)
    public fun saveProgress(key: String, index: Int, recite: Boolean = false) {
        require(key.isNotBlank())
        database.transaction { writeProgress(key, index, recite) }
    }

    /** Metadata is opaque to data; mode names remain independent of the Compose enum. */
    public fun saveProgressWithMetadata(key: String, index: Int, recite: Boolean, metadataKey: String, metadata: String) {
        require(metadataKey.isNotBlank() && metadata.isNotBlank())
        database.transaction {
            writeProgress(key, index, recite)
            settings.set(metadataKey, metadata)
            settings.set("$metadataKey.${if (recite) "recite" else "practice"}:$key", metadata)
        }
    }

    /** Detached metadata history; the single legacy latest value remains readable. */
    public fun progressMetadataSnapshot(metadataKey: String): List<String> = settings.all()
        .filterKeys { it == metadataKey || it.startsWith("$metadataKey.") }
        .values.filter { it.isNotBlank() }.distinct().toList()

    internal fun safeSettings(): Map<String, String> = settings.all()

    /** Detached read-only projection for callers restoring legacy sequential progress. */
    public fun progressSnapshot(recite: Boolean = false): Map<String, Int> = progressMap(recite).toMap()

    internal fun progressMap(recite: Boolean = false): Map<String, Int> {
        val value = progressObject(recite)
        return value.keys().asSequence().associateWith { value.getInt(it).coerceAtLeast(0) }
    }

    internal fun replaceContent(wrong: List<WrongEntry>, favorites: List<FavoriteEntry>, slashed: List<SlashedEntry>, records: List<StudyRecord>,
        progress: Map<String, Int>, reciteProgress: Map<String, Int>) {
        writeWrong(wrong); writeFavorites(favorites); writeSlashed(slashed); writeRecords(records)
        put(StudyStateCodec.PROGRESS, JSONObject(progress).toString()); put(StudyStateCodec.RECITE_PROGRESS, JSONObject(reciteProgress).toString())
    }

    internal fun renameBank(bankId: String, name: String) {
        writeWrong(wrongEntries().map { if (it.bankId == bankId) it.copy(bankName = name) else it })
        writeFavorites(favorites().map { if (it.bankId == bankId) it.copy(bankName = name) else it })
        writeRecords(records().map { record -> record.copy(bankName = if (record.bankId == bankId) name else record.bankName,
            questionResults = record.questionResults.map { result -> if ((result.sourceBankId ?: record.bankId) == bankId) result.copy(sourceBankName = name) else result }) })
    }

    internal fun synchronizeQuestions(bankId: String, questions: List<Question>) {
        val byId = questions.associateBy { it.id }
        writeWrong(wrongEntries().mapNotNull { if (it.bankId != bankId) it else byId[it.question.id]?.let { question -> it.copy(question = question) } })
        writeFavorites(favorites().mapNotNull { if (it.bankId != bankId) it else byId[it.question.id]?.let { question -> it.copy(question = question) } })
        writeSlashed(slashed().filter { it.bankId != bankId || it.questionKey in byId })
    }

    internal fun removeBank(bankId: String) {
        writeWrong(wrongEntries().filterNot { it.bankId == bankId }); writeFavorites(favorites().filterNot { it.bankId == bankId })
        writeSlashed(slashed().filterNot { it.bankId == bankId }); writeRecords(records().filterNot { it.bankId == bankId })
        listOf(false, true).forEach { recite ->
            val value = progressObject(recite)
            value.keys().asSequence().toList().filter { key ->
                val scope = StudyStateCodec.progressScope(key)
                scope == bankId || scope == "BANK:$bankId" || key.startsWith("FILTER:$bankId|")
            }
                .forEach { value.remove(it) }
            put(if (recite) StudyStateCodec.RECITE_PROGRESS else StudyStateCodec.PROGRESS, value.toString())
        }
        if (setting("active_bank_id") == bankId) queries.deleteLegacyState("active_bank_id")
    }

    private fun tracksWrongAnswer(result: StudyAnswerResult): Boolean = result.autoScored && result.question.type != QuestionType.SHORT

    private fun writeProgress(key: String, index: Int, recite: Boolean) {
        require(key.isNotBlank())
        put(if (recite) StudyStateCodec.RECITE_PROGRESS else StudyStateCodec.PROGRESS,
            progressObject(recite).put(key, index.coerceAtLeast(0)).toString())
    }

    private fun applyAnswer(
        entries: MutableList<WrongEntry>, ref: StudyQuestionRef, result: StudyAnswerResult, source: String, now: Long
    ): Boolean {
        val index = entries.indexOfFirst { it.bankId == ref.bankId && it.question.id == ref.question.id }
        val old = entries.getOrNull(index)
        val next = if (result.correct) {
            if (old == null) return false
            WrongBookReview.recordCorrect(old, ref.question, now, ref.bankName)
        } else {
            WrongBookReview.recordMistake(old, ref.bankId, ref.bankName, ref.question, result.userAnswer, source, now)
        }
        if (index >= 0) entries[index] = next else entries.add(0, next)
        return true
    }

    private fun array(key: String): JSONArray = learning.array(key)
    private fun progressObject(recite: Boolean): JSONObject = learning.progressObject(if (recite) StudyStateCodec.RECITE_PROGRESS else StudyStateCodec.PROGRESS)
    private fun put(key: String, value: String) { learning.saveValue(key, value) }
    private fun writeWrong(values: List<WrongEntry>) { learning.saveArray(StudyStateCodec.WRONG, StudyStateCodec.wrongToJson(values)) }
    private fun writeFavorites(values: List<FavoriteEntry>) { learning.saveArray(StudyStateCodec.FAVORITES, StudyStateCodec.favoritesToJson(values)) }
    private fun writeSlashed(values: List<SlashedEntry>) { learning.saveArray(StudyStateCodec.SLASHED, StudyStateCodec.slashedToJson(values)) }
    private fun writeRecords(values: List<StudyRecord>) { learning.saveArray(StudyStateCodec.RECORDS, StudyStateCodec.recordsToJson(values)) }
}
