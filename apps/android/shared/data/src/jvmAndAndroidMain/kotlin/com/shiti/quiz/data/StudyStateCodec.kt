package com.shiti.quiz.data

import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.importer.model.Question
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** 与手机端备份及偏好字段一致，避免两端学习记录需要二次转换。 */
internal object StudyStateCodec {
    const val WRONG = "wrong_book"
    const val FAVORITES = "favorite_questions"
    const val SLASHED = "slashed_questions"
    const val RECORDS = "study_records"
    const val PROGRESS = "practice_sequential_progress"
    const val RECITE_PROGRESS = "practice_recite_sequential_progress"
    const val PRACTICE_CONTINUATION_KEY = "desktop.practice.continuation.v1"
    val contentKeys = setOf(WRONG, FAVORITES, SLASHED, RECORDS, PROGRESS, RECITE_PROGRESS, "banks", "active_bank_id", "exam_session_draft")
    val credentialKey = Regex("(?i)(api.?key|password|token|secret|credential)")

    fun isContinuationMetadataKey(key: String): Boolean =
        key == PRACTICE_CONTINUATION_KEY || key.startsWith("$PRACTICE_CONTINUATION_KEY.")

    /** 手机使用 FILTER:题型:范围；兼容早期桌面的 FILTER:范围|题型。 */
    fun progressScope(key: String): String? {
        if (!key.startsWith("FILTER:")) return key
        val value = key.removePrefix("FILTER:")
        val types = value.substringBefore(':').split(',')
        if (types.all { name -> com.shiti.quiz.importer.model.QuestionType.values().any { it.name == name } }) {
            return value.substringAfter(':', "").takeIf { it == "ALL" || it.startsWith("BANK:") || it.startsWith("GROUP:") }
        }
        return if ('|' in value) value.substringBefore('|').takeIf(String::isNotBlank) else null
    }

    fun continuationMetadataMatchesProgress(
        key: String,
        value: String,
        progress: Map<String, Int>,
        reciteProgress: Map<String, Int>
    ): Boolean {
        if (!isContinuationMetadataKey(key)) return true
        val parsed = try {
            val tokener = JSONTokener(value)
            val obj = tokener.nextValue() as? JSONObject ?: return false
            if (tokener.nextClean() != 0.toChar()) return false
            obj
        } catch (_: Exception) {
            return false
        }
        val version = when (val raw = parsed.opt("version")) {
            is Int -> raw.toLong()
            is Long -> raw
            else -> return false
        }
        if (version != 1L) return false
        val scope = parsed.opt("scope") as? String ?: return false
        if (scope.isBlank()) return false
        val nextIndexLong = when (val raw = parsed.opt("nextIndex")) {
            is Int -> raw.toLong()
            is Long -> raw
            else -> return false
        }
        if (nextIndexLong !in 0L..Int.MAX_VALUE.toLong()) return false
        val nextIndex = nextIndexLong.toInt()
        val recite = when (parsed.opt("mode") as? String) {
            "RECITE" -> true
            "INSTANT", "BATCH" -> false
            else -> return false
        }
        val target = if (recite) reciteProgress else progress
        return when {
            key == PRACTICE_CONTINUATION_KEY ->
                target.any { (k, v) -> progressScope(k) == scope && v == nextIndex }
            key.startsWith("$PRACTICE_CONTINUATION_KEY.practice:") -> {
                if (recite) return false
                val progressKey = key.removePrefix("$PRACTICE_CONTINUATION_KEY.practice:")
                target[progressKey] == nextIndex && progressScope(progressKey) == scope
            }
            key.startsWith("$PRACTICE_CONTINUATION_KEY.recite:") -> {
                if (!recite) return false
                val progressKey = key.removePrefix("$PRACTICE_CONTINUATION_KEY.recite:")
                target[progressKey] == nextIndex && progressScope(progressKey) == scope
            }
            else -> false
        }
    }

    fun wrongToJson(entries: List<WrongEntry>, questionJson: (Question) -> JSONObject = QuestionPayloadCodec::encodeBackup): JSONArray =
        JSONArray().apply { entries.forEach { entry -> put(JSONObject().apply {
            put("bankId", entry.bankId); put("bankName", entry.bankName); put("question", questionJson(entry.question))
            put("lastAnswer", JSONArray(entry.lastAnswer)); put("source", entry.source); put("timestamp", entry.timestamp)
            put("wrongCount", entry.wrongCount); put("rightCount", entry.rightCount)
            put("reviewRightCount", entry.reviewRightCount); put("streakCorrectCount", entry.streakCorrectCount)
            put("lastWrongAt", entry.lastWrongAt); put("lastCorrectAt", entry.lastCorrectAt)
            put("status", entry.status); put("lastReviewedAt", entry.lastReviewedAt)
            put("nextReviewAt", entry.nextReviewAt); put("reviewLevel", entry.reviewLevel)
        }) } }

    fun wrongFromJson(array: JSONArray): List<WrongEntry> = array.objects().map { value ->
        WrongEntry(value.getString("bankId"), value.optString("bankName"), QuestionPayloadCodec.decodeJson(value.getJSONObject("question")),
            value.optJSONArray("lastAnswer").strings(), value.optString("source", "练习"), value.optLong("timestamp"),
            value.optInt("wrongCount", 1), value.optInt("rightCount"), value.optInt("reviewRightCount"),
            value.optInt("streakCorrectCount"), value.optLong("lastWrongAt", value.optLong("timestamp")),
            value.nullableLong("lastCorrectAt"), value.optString("status", "未掌握"), value.nullableLong("lastReviewedAt"),
            value.nullableLong("nextReviewAt"), value.optInt("reviewLevel"))
    }

    fun favoritesToJson(entries: List<FavoriteEntry>, questionJson: (Question) -> JSONObject = QuestionPayloadCodec::encodeBackup): JSONArray =
        JSONArray().apply { entries.forEach { entry -> put(JSONObject().put("bankId", entry.bankId)
            .put("bankName", entry.bankName).put("question", questionJson(entry.question)).put("favoritedAt", entry.favoritedAt)) } }

    fun favoritesFromJson(array: JSONArray): List<FavoriteEntry> = array.objects().map { value ->
        FavoriteEntry(value.getString("bankId"), value.optString("bankName"), QuestionPayloadCodec.decodeJson(value.getJSONObject("question")), value.optLong("favoritedAt"))
    }

    fun slashedToJson(entries: List<SlashedEntry>): JSONArray = JSONArray().apply { entries.forEach { entry ->
        put(JSONObject().put("bankId", entry.bankId).put("questionKey", entry.questionKey).put("slashedAt", entry.slashedAt))
    } }

    fun slashedFromJson(array: JSONArray): List<SlashedEntry> = array.objects().map { value ->
        SlashedEntry(value.getString("bankId"), value.getString("questionKey"), value.optLong("slashedAt"))
    }

    fun recordsToJson(entries: List<StudyRecord>, questionJson: (Question) -> JSONObject = QuestionPayloadCodec::encodeBackup): JSONArray =
        JSONArray().apply { entries.forEach { record -> put(JSONObject().apply {
            put("id", record.id); put("bankId", record.bankId); put("bankName", record.bankName); put("source", record.source)
            put("title", record.title); put("total", record.total); put("correct", record.correct); put("timestamp", record.timestamp)
            put("durationSeconds", record.durationSeconds); put("autoSubmitted", record.autoSubmitted); put("startedAt", record.startedAt)
            put("earnedScore", record.earnedScore); put("totalScore", record.totalScore)
            put("scopeType", record.scopeType); put("scopeName", record.scopeName)
            put("questionResults", JSONArray().apply { record.questionResults.forEach { result -> put(JSONObject().apply {
                put("question", questionJson(result.question)); put("userAnswer", JSONArray(result.userAnswer))
                put("userBlankAnswers", JSONArray(result.userBlankAnswers)); put("correct", result.correct)
                put("answerText", result.answerText); put("earnedScore", result.earnedScore); put("maxScore", result.maxScore)
                put("autoScored", result.autoScored); put("sourceBankId", result.sourceBankId); put("sourceBankName", result.sourceBankName)
            }) } })
        }) } }

    fun recordsFromJson(array: JSONArray): List<StudyRecord> = array.objects().map { recordFromJson(it) }

    /** Rebuilds one stored payload for whole-partition export; the normalized entry ID wins over the legacy copy. */
    fun recordPayload(stateKey: String, payload: String, entryId: String?): Any {
        val value = JSONTokener(payload).nextValue()
        if (stateKey == RECORDS && entryId != null && value is JSONObject) value.put("id", entryId)
        return value
    }

    /** Decodes one persisted record; [storedId] is the normalized index value when available. */
    fun recordFromJson(value: JSONObject, storedId: String? = null): StudyRecord = StudyRecord(
        id = storedId ?: value.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
        bankId = value.nullableString("bankId"), bankName = value.optString("bankName", "全部题库"), source = value.optString("source", "练习"),
        title = value.optString("title", "学习记录"), total = value.optInt("total"), correct = value.optInt("correct"), timestamp = value.optLong("timestamp"),
        durationSeconds = value.nullableInt("durationSeconds"), autoSubmitted = value.optBoolean("autoSubmitted"), startedAt = value.nullableLong("startedAt"),
        earnedScore = value.nullableDouble("earnedScore"), totalScore = value.nullableDouble("totalScore"),
        scopeType = value.nullableString("scopeType"), scopeName = value.nullableString("scopeName"),
        questionResults = value.optJSONArray("questionResults").objects().map { result -> StudyAnswerResult(
            question = QuestionPayloadCodec.decodeJson(result.getJSONObject("question")), userAnswer = result.optJSONArray("userAnswer").strings(),
            userBlankAnswers = result.optJSONArray("userBlankAnswers").strings(), correct = result.optBoolean("correct"),
            answerText = result.optString("answerText"), earnedScore = result.nullableDouble("earnedScore"), maxScore = result.nullableDouble("maxScore"),
            autoScored = result.optBoolean("autoScored", true), sourceBankId = result.nullableString("sourceBankId"), sourceBankName = result.nullableString("sourceBankName")) }
    )

    fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { getJSONObject(it) }
    fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { getString(it) }
    fun JSONObject.nullableString(key: String): String? = if (!has(key) || isNull(key)) null else getString(key)
    private fun JSONObject.nullableLong(key: String): Long? = if (!has(key) || isNull(key)) null else getLong(key)
    private fun JSONObject.nullableInt(key: String): Int? = if (!has(key) || isNull(key)) null else getInt(key)
    private fun JSONObject.nullableDouble(key: String): Double? = if (!has(key) || isNull(key)) null else getDouble(key).takeIf(Double::isFinite)
}
