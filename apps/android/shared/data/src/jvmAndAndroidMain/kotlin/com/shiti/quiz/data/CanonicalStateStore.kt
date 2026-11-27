package com.shiti.quiz.data

import com.shiti.quiz.importer.model.Question
import org.json.JSONArray

public const val ANDROID_PRIMARY_STORAGE_MIGRATION_ID = "android_sqlite_primary_v2"

public data class CanonicalStateSnapshot(
    val banks: List<BankImportData>,
    val values: Map<String, String>
)

/** Shared durable state boundary; normalized catalog rows are always the source of question content. */
public class CanonicalStateStore(private val database: QuizDatabase) {
    private val queries = database.quizDatabaseQueries
    private val learning = NormalizedStudyState(database)

    public fun isPrimary(): Boolean =
        queries.countMigration(ANDROID_PRIMARY_STORAGE_MIGRATION_ID).executeAsOne() > 0L

    /** Read settings and learning state without loading or decoding any catalog questions. */
    public fun readValues(): Map<String, String> = database.transactionWithResult {
        learning.migrateLegacy()
        queries.selectAllLegacyState().executeAsList()
            .filter { isPublicValueKey(it.state_key) && it.state_key !in NormalizedStudyState.keys }
            .associate { it.state_key to it.state_value } + learning.values()
    }

    /** Catalog and learning values belong to one SQLite snapshot; obsolete mirror JSON is never read. */
    public fun read(): CanonicalStateSnapshot = database.transactionWithResult {
        learning.migrateLegacy()
        val values = queries.selectAllLegacyState().executeAsList()
            .filter { it.state_key !in NormalizedStudyState.keys }
            .associate { it.state_key to it.state_value } + learning.values()
        val banks = queries.selectBanks().executeAsList().map { bank ->
            BankImportData(bank.id, bank.name, bank.group_name,
                queries.selectQuestionsForBank(bank.id).executeAsList().map { row ->
                    QuestionPayloadCodec.decode(row.question_json, row.id, row.number, row.type,
                        row.question_text, row.answer_json)
                })
        }
        val order = values[BANK_ORDER_KEY]?.let { raw ->
            runCatching {
                val array = JSONArray(raw)
                List(array.length()) { array.getString(it) }.withIndex().associate { it.value to it.index }
            }.getOrNull()
        }.orEmpty()
        CanonicalStateSnapshot(banks.sortedBy { order[it.id] ?: Int.MAX_VALUE },
            values.filterKeys(::isPublicValueKey))
    }

    /** The primary marker and all validated legacy content commit together, exactly once. */
    public fun migrate(banks: List<BankImportData>, values: Map<String, String>, at: Long): Boolean =
        database.transactionWithResult {
            if (isPrimary()) return@transactionWithResult false
            val prepared = prepareBanks(banks)
            val retained = values.filterKeys { it != LEGACY_BANKS_KEY && it != ANDROID_SNAPSHOT_GENERATION_STATE_KEY }
            retained.keys.forEach(::requireValueKey)

            queries.deleteAllQuestions()
            queries.selectBanks().executeAsList().forEach { queries.deleteBank(it.id) }
            queries.deleteAllLegacyState()
            learning.clear()
            saveBanks(prepared)
            retained.forEach { (key, value) ->
                if (key in NormalizedStudyState.keys) learning.saveValue(key, value)
                else queries.insertLegacyState(key, value)
            }
            learning.markMigrated()
            queries.insertMigration(ANDROID_PRIMARY_STORAGE_MIGRATION_ID, at)
            true
        }

    /** Null banks preserves the catalog; each provided value changes only its own key. */
    public fun save(banks: List<BankImportData>?, values: Map<String, String?>) {
        val prepared = banks?.let(::prepareBanks)
        val updates = values.toMap()
        updates.keys.forEach(::requireValueKey)
        database.transaction {
            learning.migrateLegacy()
            if (prepared != null) saveBanks(prepared)
            updates.forEach { (key, next) ->
                if (key in NormalizedStudyState.keys) {
                    learning.saveValue(key, next)
                    return@forEach
                }
                val previous = queries.selectLegacyStateValue(key).executeAsOneOrNull()
                when {
                    next == null && previous != null -> queries.deleteLegacyState(key)
                    next != null && previous != next -> queries.insertLegacyState(key, next)
                }
            }
            // Only the normalized tables describe the catalog after migration.
            if (queries.selectLegacyStateValue(LEGACY_BANKS_KEY).executeAsOneOrNull() != null) {
                queries.deleteLegacyState(LEGACY_BANKS_KEY)
            }
        }
    }

    private fun saveBanks(banks: List<PreparedBank>) {
        val existingBanks = queries.selectBanks().executeAsList().associateBy { it.id }
        val incomingIds = banks.mapTo(hashSetOf()) { it.id }
        (existingBanks.keys - incomingIds).forEach { bankId ->
            queries.deleteQuestionsForBank(bankId)
            queries.deleteBank(bankId)
        }
        banks.forEach { bank ->
            val previous = existingBanks[bank.id]
            if (previous == null) queries.insertBank(bank.id, bank.name, bank.groupName)
            else if (previous.name != bank.name || previous.group_name != bank.groupName) {
                queries.updateBankMetadata(bank.name, bank.groupName, bank.id)
            }
            val existing = queries.selectQuestionsForBank(bank.id).executeAsList().associateBy { it.id }
            val nextIds = bank.questions.mapTo(hashSetOf()) { it.id }
            (existing.keys - nextIds).forEach { queries.deleteQuestionById(bank.id, it) }
            bank.questions.forEachIndexed { position, question ->
                val old = existing[question.id]
                if (old == null) {
                    queries.insertQuestionFull(question.id, bank.id, question.number, position.toLong(),
                        question.type, question.text, question.answer, question.payload)
                } else if (old.position != position.toLong() || old.number != question.number ||
                    old.type != question.type || old.question_text != question.text ||
                    old.answer_json != question.answer || old.question_json != question.payload) {
                    queries.updateQuestionStorage(question.number, position.toLong(), question.type,
                        question.text, question.answer, question.payload, bank.id, question.id)
                }
            }
        }
        val order = JSONArray(banks.map { it.id }).toString()
        if (queries.selectLegacyStateValue(BANK_ORDER_KEY).executeAsOneOrNull() != order) {
            queries.insertLegacyState(BANK_ORDER_KEY, order)
        }
    }

    private fun prepareBanks(banks: List<BankImportData>): List<PreparedBank> {
        val bankIds = hashSetOf<String>()
        return banks.map { bank ->
            require(bank.id.isNotBlank() && bank.name.isNotBlank() && bankIds.add(bank.id)) {
                "题库 ID 和名称不能为空，同一集合不能包含重复题库 ID。"
            }
            val questionIds = hashSetOf<String>()
            PreparedBank(bank.id, bank.name, bank.groupName.ifBlank { "未分组" }, bank.questions.map { question ->
                require(question.id.isNotBlank() && questionIds.add(question.id)) {
                    "题目 ID 不能为空，同一题库不能包含重复题目 ID。"
                }
                prepareQuestion(question)
            })
        }
    }

    private fun prepareQuestion(question: Question) = PreparedQuestion(question.id, question.number,
        question.type.name, question.question, JSONArray(question.answer).toString(), QuestionPayloadCodec.encode(question))

    private fun isPublicValueKey(key: String): Boolean = key.isNotBlank() && key != LEGACY_BANKS_KEY &&
        !key.startsWith("__") && !StudyStateCodec.credentialKey.containsMatchIn(key)

    private fun requireValueKey(key: String) {
        require(isPublicValueKey(key)) { "状态字段不能为空、题库镜像、内部版本或凭据字段。" }
    }

    private data class PreparedBank(val id: String, val name: String, val groupName: String,
        val questions: List<PreparedQuestion>)
    private data class PreparedQuestion(val id: String, val number: String, val type: String,
        val text: String, val answer: String, val payload: String)

    private companion object {
        const val LEGACY_BANKS_KEY = "banks"
        const val BANK_ORDER_KEY = "__android_bank_order"
    }
}
