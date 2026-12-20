package com.shiti.quiz.data

import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.QuestionTypeSupport
import com.shiti.quiz.importer.model.SubQuestion
import org.json.JSONArray
import org.json.JSONObject

public const val ANDROID_SNAPSHOT_GENERATION_STATE_KEY = "__android_snapshot_generation"

/** SQLDelight-backed catalog repository; keeps the full canonical question payload lossless. */
public class QuestionBankStore(private val database: QuizDatabase) {
    private val queries = database.quizDatabaseQueries

    public fun banks(): List<QuizBankRecord> = queries.selectBanks().executeAsList().map {
        QuizBankRecord(it.id, it.name, it.group_name)
    }

    /** 仅统计仍存在的题库，空题库保留为零，不解析题目正文。 */
    public fun questionCounts(): Map<String, Long> = queries.selectQuestionCounts().executeAsList().associate {
        it.id to it.question_count
    }

    /** Counts resumable candidates from ID/type columns only; question payloads stay unloaded. */
    public fun availableQuestionCountsByType(
        slashed: Set<Pair<String, String>>
    ): Map<String, Map<QuestionType, Int>> {
        val counts = mutableMapOf<String, MutableMap<QuestionType, Int>>()
        queries.selectQuestionTypeIndex().executeAsList().forEach { row ->
            if ((row.bank_id to row.id) in slashed) return@forEach
            val type = QuestionType.entries.firstOrNull { it.name == row.type } ?: return@forEach
            val byType = counts.getOrPut(row.bank_id) { mutableMapOf() }
            byType[type] = byType.getOrDefault(type, 0) + 1
        }
        return counts.mapValues { it.value.toMap() }
    }

    public fun bankQuestions(bankId: String): List<Question> =
        queries.selectQuestionsForBank(bankId).executeAsList().map { row ->
            QuestionPayloadCodec.decode(row.question_json, row.id, row.number, row.type, row.question_text, row.answer_json)
        }

    /** 按当前题目读取，分批绑定参数以兼容 SQLite 的参数数量限制。 */
    public fun questionsById(bankId: String, questionIds: Collection<String>): Map<String, Question> {
        if (questionIds.isEmpty()) return emptyMap()
        return buildMap {
            questionIds.toSet().chunked(500).forEach { ids ->
                queries.selectQuestionsByIds(bankId, ids).executeAsList().forEach { row ->
                    put(row.id, QuestionPayloadCodec.decode(row.question_json, row.id, row.number, row.type, row.question_text, row.answer_json))
                }
            }
        }
    }

    public fun legacyState(key: String): String? = if (key in NormalizedStudyState.keys) {
        NormalizedStudyState(database).values()[key]
    } else queries.selectLegacyStateValue(key).executeAsOneOrNull()

    public fun hasMigration(migrationId: String): Boolean = queries.countMigration(migrationId).executeAsOne() > 0L

    public fun replaceSnapshot(
        banks: List<BankImportData>,
        state: Map<String, String>,
        appliedAtEpochMillis: Long
    ): Boolean {
        val incomingGeneration = state[ANDROID_SNAPSHOT_GENERATION_STATE_KEY]?.toLongOrNull()
        require(state[ANDROID_SNAPSHOT_GENERATION_STATE_KEY] == null || incomingGeneration != null) {
            "Android snapshot generation must be a valid integer"
        }
        var applied = false
        database.transaction {
            if (hasMigration(ANDROID_PRIMARY_STORAGE_MIGRATION_ID)) return@transaction
            val learning = NormalizedStudyState(database)
            val learningValues = learning.values()
            val oldState = queries.selectAllLegacyState().executeAsList().associate { it.state_key to it.state_value } + learningValues
            val currentGeneration = oldState[ANDROID_SNAPSHOT_GENERATION_STATE_KEY]?.toLongOrNull()
            if (incomingGeneration != null && currentGeneration != null && incomingGeneration <= currentGeneration) {
                return@transaction
            }
            if (oldState["banks"] != state["banks"]) {
                queries.selectBanks().executeAsList().forEach { existing ->
                    queries.deleteQuestionsForBank(existing.id)
                    queries.deleteBank(existing.id)
                }
                banks.forEach { bank ->
                    queries.insertBank(bank.id, bank.name, bank.groupName.ifBlank { "未分组" })
                    bank.questions.forEachIndexed { index, question ->
                        queries.insertQuestionFull(
                            question.id,
                            bank.id,
                            question.number,
                            index.toLong(),
                            question.type.name,
                            question.question,
                            JSONArray(question.answer).toString(),
                            QuestionPayloadCodec.encode(question)
                        )
                    }
                }
            }
            state.forEach { (key, value) ->
                if (oldState[key] != value) writeStateValue(key, value)
            }
            (oldState.keys - state.keys).forEach { writeStateValue(it, null) }
            if (!hasMigration("android_preferences_to_sqlite_v1")) {
                queries.insertMigration("android_preferences_to_sqlite_v1", appliedAtEpochMillis)
            }
            applied = true
        }
        return applied
    }

    public fun replaceBank(bankId: String, name: String, groupName: String, questions: List<Question>) {
        require(bankId.isNotBlank()) { "题库 ID 不能为空" }
        require(name.isNotBlank()) { "题库名称不能为空" }
        database.transaction {
            queries.deleteQuestionsForBank(bankId)
            queries.deleteBank(bankId)
            queries.insertBank(bankId, name, groupName)
            questions.forEachIndexed { index, question ->
                val payload = QuestionPayloadCodec.encode(question)
                queries.insertQuestionFull(
                    question.id,
                    bankId,
                    question.number,
                    index.toLong(),
                    question.type.name,
                    question.question,
                    JSONArray(question.answer).toString(),
                    payload
                )
            }
            StudyStore(database).synchronizeQuestions(bankId, questions)
        }
    }

    public fun updateBankInfo(bankId: String, name: String, groupName: String): Boolean {
        if (name.isBlank()) return false
        var applied = false
        database.transaction {
            if (queries.countBanksWithId(bankId).executeAsOne() == 0L) return@transaction
            queries.updateBankMetadata(name.trim(), groupName.trim().ifBlank { "未分组" }, bankId)
            StudyStore(database).renameBank(bankId, name.trim())
            applied = true
        }
        return applied
    }

    public fun updateQuestion(bankId: String, question: Question): Boolean {
        var applied = false
        database.transaction {
            if (queries.countBanksWithId(bankId).executeAsOne() == 0L) return@transaction
            val row = queries.selectQuestionForUpdate(bankId, question.id).executeAsOneOrNull()
                ?: return@transaction
            val current = QuestionPayloadCodec.decode(
                row.question_json, row.id, row.number, row.type, row.question_text, row.answer_json
            )
            if (current.version == Int.MAX_VALUE) return@transaction
            applied = updateQuestionRow(bankId, current, question, row.question_json)
        }
        return applied
    }

    public fun deleteQuestion(bankId: String, questionId: String): Boolean {
        var applied = false
        database.transaction {
            if (queries.countBanksWithId(bankId).executeAsOne() == 0L) return@transaction
            queries.deleteQuestionById(bankId, questionId)
            applied = queries.changedQuestionCount().executeAsOne() == 1L
            if (applied) synchronizeQuestion(bankId, questionId, null)
        }
        return applied
    }

    /** 只有生成时的题目仍完全一致，才采纳建议；保持题序及同库其他题不变。 */
    public fun updateQuestionIfUnchanged(bankId: String, expected: Question, replacement: Question): Boolean {
        require(expected.id == replacement.id) { "AI 建议不能改变题目 ID。" }
        var applied = false
        database.transaction {
            if (queries.countBanksWithId(bankId).executeAsOne() == 0L) return@transaction
            val row = queries.selectQuestionForUpdate(bankId, expected.id).executeAsOneOrNull()
                ?: return@transaction
            val current = QuestionPayloadCodec.decode(
                row.question_json, row.id, row.number, row.type, row.question_text, row.answer_json
            )
            if (current != expected || current.version == Int.MAX_VALUE) return@transaction
            applied = updateQuestionRow(bankId, current, replacement, row.question_json)
        }
        return applied
    }

    private fun updateQuestionRow(bankId: String, current: Question, replacement: Question, expectedPayload: String): Boolean {
        val updated = replacement.copy(version = current.version + 1)
        val payload = QuestionPayloadCodec.encode(updated)
        queries.updateQuestionIfPayloadMatches(
            updated.number, updated.type.name, updated.question, JSONArray(updated.answer).toString(),
            payload, bankId, current.id, expectedPayload
        )
        val applied = queries.changedQuestionCount().executeAsOne() == 1L
        if (applied) synchronizeQuestion(bankId, current.id, updated)
        return applied
    }

    /** A local edit only changes this question's live references; historical record snapshots stay intact. */
    private fun synchronizeQuestion(bankId: String, questionId: String, replacement: Question?) {
        val study = StudyStore(database)
        val learning = NormalizedStudyState(database)
        val wrong = study.wrongEntries()
        val updatedWrong = wrong.mapNotNull { entry ->
            if (entry.bankId != bankId || entry.question.id != questionId) entry
            else replacement?.let { entry.copy(question = it) }
        }
        if (wrong != updatedWrong) learning.saveArray(StudyStateCodec.WRONG, StudyStateCodec.wrongToJson(updatedWrong))
        val favorites = study.favorites()
        val updatedFavorites = favorites.mapNotNull { entry ->
            if (entry.bankId != bankId || entry.question.id != questionId) entry
            else replacement?.let { entry.copy(question = it) }
        }
        if (favorites != updatedFavorites) learning.saveArray(StudyStateCodec.FAVORITES, StudyStateCodec.favoritesToJson(updatedFavorites))
        if (replacement == null) {
            val slashed = study.slashed()
            val updatedSlashed = slashed.filterNot { it.bankId == bankId && it.questionKey == questionId }
            if (slashed != updatedSlashed) learning.saveArray(StudyStateCodec.SLASHED, StudyStateCodec.slashedToJson(updatedSlashed))
        }
    }

    /** Imports all legacy Android content atomically; callers must retain the source preferences. */
    public fun migrateLegacySnapshotIfNeeded(
        migrationId: String,
        banks: List<BankImportData>,
        state: Map<String, String>,
        appliedAtEpochMillis: Long
    ): Boolean {
        require(migrationId.isNotBlank())
        if (queries.countMigration(migrationId).executeAsOne() > 0L) return false
        var applied = false
        database.transaction {
            if (hasMigration(ANDROID_PRIMARY_STORAGE_MIGRATION_ID)) return@transaction
            if (queries.countMigration(migrationId).executeAsOne() > 0L) return@transaction
            queries.selectBanks().executeAsList().forEach { existing ->
                queries.deleteQuestionsForBank(existing.id)
                queries.deleteBank(existing.id)
            }
            banks.forEach { bank ->
                require(bank.id.isNotBlank() && bank.name.isNotBlank())
                queries.insertBank(bank.id, bank.name, bank.groupName.ifBlank { "未分组" })
                bank.questions.forEachIndexed { index, question ->
                    val payload = QuestionPayloadCodec.encode(question)
                    queries.insertQuestionFull(
                        question.id,
                        bank.id,
                        question.number,
                        index.toLong(),
                        question.type.name,
                        question.question,
                        JSONArray(question.answer).toString(),
                        payload
                    )
                }
            }
            state.forEach { (key, value) -> writeStateValue(key, value) }
            queries.insertMigration(migrationId, appliedAtEpochMillis)
            applied = true
        }
        return applied
    }

    public fun deleteBank(bankId: String) {
        database.transaction {
            queries.deleteQuestionsForBank(bankId)
            queries.deleteBank(bankId)
            StudyStore(database).removeBank(bankId)
        }
    }

    private fun writeStateValue(key: String, value: String?) {
        if (key in NormalizedStudyState.keys) {
            NormalizedStudyState(database).saveValue(key, value)
            queries.deleteLegacyState(key)
        } else if (value == null) queries.deleteLegacyState(key)
        else queries.insertLegacyState(key, value)
    }
}

public data class BankImportData(
    val id: String,
    val name: String,
    val groupName: String,
    val questions: List<Question>
)

public data class QuizBankRecord(
    val id: String,
    val name: String,
    val groupName: String
)

public object QuestionPayloadCodec {
    public fun encodeBackup(question: Question): JSONObject = JSONObject(encode(question)).apply {
        put("inkStrokes", JSONArray().apply { question.inkStrokes.forEach { stroke ->
            put(JSONObject().put("tool", stroke.tool).put("argb", stroke.argb).put("widthDp", stroke.widthDp.toDouble())
                .put("anchor", stroke.anchor).put("referenceHeightDp", stroke.referenceHeightDp.toDouble())
                .put("points", JSONArray().apply { stroke.points.forEach { point -> put(JSONArray().put(point.x.toDouble()).put(point.yDp.toDouble())) } }))
        } })
    }

    public fun decodeJson(json: JSONObject): Question = decode(json.toString(), json.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
        json.optString("number"), json.optString("type", "SINGLE"), json.optString("question"), json.optJSONArray("answer")?.toString() ?: "[]")

    public fun encode(question: Question): String = JSONObject().apply {
        put("id", question.id)
        put("number", question.number)
        put("type", question.type.name)
        put("question", question.question)
        put("options", JSONArray().apply {
            question.options.forEach { option -> put(JSONObject().put("key", option.key).put("text", option.text)) }
        })
        put("answer", JSONArray(question.answer))
        put("blankAnswers", JSONArray().apply {
            question.blankAnswers.forEach { group -> put(JSONArray(group)) }
        })
        if (question.clozeItems.isNotEmpty()) put("clozeItems", JSONArray().apply {
            question.clozeItems.forEach { item ->
                put(JSONObject().put("number", item.number).put("answer", item.answer).put("analysis", item.analysis)
                    .put("options", JSONArray().apply {
                        item.options.forEach { option -> put(JSONObject().put("key", option.key).put("text", option.text)) }
                    }))
            }
        })
        if (question.subQuestions.isNotEmpty()) {
            put("subQuestions", JSONArray().apply {
                question.subQuestions.forEach { sub ->
                    put(JSONObject()
                        .put("id", sub.id)
                        .put("number", sub.number)
                        .put("type", sub.type.name)
                        .put("question", sub.question)
                        .put("options", JSONArray().apply {
                            sub.options.forEach { option -> put(JSONObject().put("key", option.key).put("text", option.text)) }
                        })
                        .put("answer", JSONArray(sub.answer))
                        .put("blankAnswers", JSONArray().apply {
                            sub.blankAnswers.forEach { group -> put(JSONArray(group)) }
                        })
                        .put("analysis", sub.analysis))
                }
            })
        }
        put("analysis", question.analysis)
        put("category", question.category)
        put("images", JSONArray().apply {
            question.images.forEach { image ->
                put(JSONObject().put("id", image.id).put("localPath", image.localPath)
                    .put("sourceName", image.sourceName).put("order", image.order)
                    .put("width", image.width).put("height", image.height).put("sizeBytes", image.sizeBytes))
            }
        })
        put("subject", question.subject)
        put("grade", question.grade)
        put("difficulty", question.difficulty)
        put("knowledgePoints", JSONArray(question.knowledgePoints))
        put("tags", JSONArray(question.tags))
        put("source", question.source)
        put("sourceFileId", question.sourceFileId)
        put("version", question.version)
        put("reviewStatus", question.reviewStatus)
        question.score?.let { put("score", it) }
        question.aiConfidence?.let { put("aiConfidence", it) }
        put("warnings", JSONArray(question.warnings))
        put("inkStrokes", JSONArray().apply {
            question.inkStrokes.forEach { stroke ->
                put(JSONObject().put("tool", stroke.tool).put("argb", stroke.argb)
                    .put("widthDp", stroke.widthDp).put("anchor", stroke.anchor)
                    .put("referenceHeightDp", stroke.referenceHeightDp)
                    .put("points", JSONArray().apply {
                        stroke.points.forEach { point -> put(JSONObject().put("x", point.x).put("yDp", point.yDp)) }
                    }))
            }
        })
    }.toString()

    public fun decode(raw: String, id: String, number: String, type: String, questionText: String, answerJson: String): Question {
        val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
        val options = json.optJSONArray("options")?.let { values ->
            List(values.length()) { index ->
                val item = values.optJSONObject(index) ?: JSONObject()
                Option(item.optString("key"), item.optString("text"))
            }
        }.orEmpty()
        val blankGroups = json.optJSONArray("blankAnswers")?.let { values ->
            List(values.length()) { index -> values.optJSONArray(index).toStrings() }
        }.orEmpty()
        val clozeItems = json.optJSONArray("clozeItems")?.let { values ->
            List(values.length()) { index ->
                val item = values.optJSONObject(index) ?: JSONObject()
                val itemOptions = item.optJSONArray("options")?.let { options ->
                    List(options.length()) { optionIndex ->
                        val option = options.optJSONObject(optionIndex) ?: JSONObject()
                        Option(option.optString("key"), option.optString("text"))
                    }
                }.orEmpty()
                ClozeItem(
                    number = item.optInt("number"),
                    options = itemOptions,
                    answer = item.optString("answer"),
                    analysis = item.optString("analysis")
                )
            }
        }.orEmpty()
        val subQuestions = json.optJSONArray("subQuestions")?.let { values ->
            List(values.length()) { index ->
                val sub = values.optJSONObject(index) ?: JSONObject()
                val subOptions = sub.optJSONArray("options")?.let { opts ->
                    List(opts.length()) { optionIndex ->
                        val option = opts.optJSONObject(optionIndex) ?: JSONObject()
                        Option(option.optString("key"), option.optString("text"))
                    }
                }.orEmpty()
                val subBlankGroups = sub.optJSONArray("blankAnswers")?.let { groups ->
                    List(groups.length()) { gIndex -> groups.optJSONArray(gIndex).toStrings() }
                }.orEmpty()
                val subTypeRaw = sub.optString("type", QuestionType.SINGLE.name)
                SubQuestion(
                    id = sub.optString("id").ifBlank { "${id}_sub_${index + 1}" },
                    number = sub.optString("number", (index + 1).toString()),
                    type = QuestionTypeSupport.parseExternalType(subTypeRaw)
                        ?: runCatching { QuestionType.valueOf(subTypeRaw) }.getOrDefault(QuestionType.SINGLE),
                    question = sub.optString("question"),
                    options = subOptions,
                    answer = sub.optJSONArray("answer").toStrings(),
                    blankAnswers = subBlankGroups,
                    analysis = sub.optString("analysis")
                )
            }
        }.orEmpty()
        val images = json.optJSONArray("images")?.let { values ->
            List(values.length()) { index ->
                val image = values.optJSONObject(index) ?: JSONObject()
                QuestionImage(
                    id = image.optString("id").ifBlank { "image-$index" },
                    localPath = image.optString("localPath"),
                    sourceName = image.optString("sourceName"),
                    order = image.optInt("order", index),
                    width = image.optInt("width").takeIf { image.has("width") },
                    height = image.optInt("height").takeIf { image.has("height") },
                    sizeBytes = image.optLong("sizeBytes")
                )
            }
        }.orEmpty()
        val inkStrokes = json.optJSONArray("inkStrokes")?.let { values ->
            List(values.length()) { index ->
                val stroke = values.optJSONObject(index) ?: JSONObject()
                val points = stroke.optJSONArray("points")?.let { pointValues ->
                    List(pointValues.length()) { pointIndex ->
                        val point = pointValues.optJSONObject(pointIndex)
                        val pair = pointValues.optJSONArray(pointIndex)
                        InkPoint((point?.optDouble("x") ?: pair?.optDouble(0) ?: 0.0).toFloat(),
                            (point?.optDouble("yDp") ?: pair?.optDouble(1) ?: 0.0).toFloat())
                    }
                }.orEmpty()
                InkStroke(
                    tool = stroke.optString("tool", "pen"),
                    argb = stroke.optLong("argb", 0xFF2855B1L),
                    widthDp = stroke.optDouble("widthDp", 2.6).toFloat(),
                    points = points,
                    anchor = stroke.optString("anchor"),
                    referenceHeightDp = stroke.optDouble("referenceHeightDp").toFloat()
                )
            }
        }.orEmpty()
        val answers = json.optJSONArray("answer").toStrings().ifEmpty {
            runCatching { JSONArray(answerJson).toStrings() }.getOrDefault(emptyList())
        }
        return Question(
            id = json.optString("id", id).ifBlank { id },
            number = json.optString("number", number),
            type = json.optString("type", type).let { rawType ->
                QuestionTypeSupport.parseExternalType(rawType)
                    ?: runCatching { QuestionType.valueOf(rawType) }.getOrDefault(QuestionType.SINGLE)
            },
            question = json.optString("question", questionText),
            options = options,
            answer = answers,
            blankAnswers = blankGroups,
            clozeItems = clozeItems,
            subQuestions = subQuestions,
            analysis = json.optString("analysis"),
            category = json.optString("category"),
            images = images,
            inkStrokes = inkStrokes,
            subject = json.optString("subject"),
            grade = json.optString("grade"),
            difficulty = json.optString("difficulty"),
            knowledgePoints = json.optJSONArray("knowledgePoints").toStrings(),
            tags = json.optJSONArray("tags").toStrings(),
            source = json.optString("source"),
            sourceFileId = json.optString("sourceFileId"),
            version = json.optInt("version", 1),
            reviewStatus = json.optString("reviewStatus", "approved"),
            score = json.optDouble("score").takeIf { json.has("score") && it.isFinite() },
            aiConfidence = json.optDouble("aiConfidence").takeIf { json.has("aiConfidence") && it.isFinite() },
            warnings = json.optJSONArray("warnings").toStrings()
        )
    }

    private fun JSONArray?.toStrings(): List<String> {
        if (this == null) return emptyList()
        return List(length()) { index -> optString(index) }
    }
}
