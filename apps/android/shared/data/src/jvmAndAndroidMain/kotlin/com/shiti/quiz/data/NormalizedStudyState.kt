package com.shiti.quiz.data

import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.core.study.StudyRecordSummary
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Row-level learning persistence behind the existing Android/backup canonical value protocol. */
internal class NormalizedStudyState(private val database: QuizDatabase) {
    private val queries = database.learningStateQueries
    private val legacy = database.quizDatabaseQueries

    /** Migrate once after adopting SQLite; legacy snapshot mirrors still follow their source. */
    fun migrateLegacy() {
        database.transaction {
            // Before the primary switch, banks JSON or a snapshot generation identifies a
            // preferences mirror (settings-only mirrors need not contain banks JSON). Its
            // learning partitions can arrive after empty projection reads initialized these
            // tables. Once primary, that same legacy data is always stale.
            val acceptsLegacyMirror = legacy.countMigration(ANDROID_PRIMARY_STORAGE_MIGRATION_ID).executeAsOne() == 0L &&
                (legacy.selectLegacyStateValue("banks").executeAsOneOrNull() != null ||
                    legacy.selectLegacyStateValue(ANDROID_SNAPSHOT_GENERATION_STATE_KEY).executeAsOneOrNull() != null)
            if (!acceptsLegacyMirror && legacy.countMigration(MIGRATION_ID).executeAsOne() > 0L) {
                database.repairMissingStudyRecordIds()
                return@transaction
            }
            keys.forEach { key ->
                val raw = legacy.selectLegacyStateValue(key).executeAsOneOrNull() ?: return@forEach
                val alreadyNormalized = if (key == DRAFT) {
                    queries.selectLearningDraft(key).executeAsOneOrNull() != null
                } else queries.selectLearningCollection(key).executeAsOneOrNull() != null
                if (acceptsLegacyMirror || !alreadyNormalized) saveValue(key, raw)
                legacy.deleteLegacyState(key)
            }
            markMigrated()
            database.repairMissingStudyRecordIds()
        }
    }

    fun markMigrated() {
        if (legacy.countMigration(MIGRATION_ID).executeAsOne() == 0L) {
            legacy.insertMigration(MIGRATION_ID, System.currentTimeMillis())
        }
    }

    fun values(): Map<String, String> {
        migrateLegacy()
        return buildMap {
            queries.selectLearningCollections().executeAsList().forEach { marker ->
                put(marker.state_key, marker.opaque_value ?: if (marker.state_key in arrayKeys) {
                    JSONArray().apply {
                        queries.selectLearningEntries(marker.state_key).executeAsList().forEach { row ->
                            put(StudyStateCodec.recordPayload(marker.state_key, row.payload, row.entry_id))
                        }
                    }.toString()
                } else {
                    JSONObject().apply {
                        queries.selectLearningProgress(marker.state_key).executeAsList().forEach { row ->
                            put(row.scope_key, JSONTokener(row.value_json).nextValue())
                        }
                    }.toString()
                })
            }
            queries.selectLearningDrafts().executeAsList().forEach { put(it.state_key, it.payload) }
        }
    }

    fun array(key: String): JSONArray {
        migrateLegacy()
        val marker = queries.selectLearningCollection(key).executeAsOneOrNull()
        marker?.opaque_value?.let { return JSONArray(it) }
        return JSONArray().apply {
            queries.selectLearningEntries(key).executeAsList().forEach { row ->
                put(StudyStateCodec.recordPayload(key, row.payload, row.entry_id))
            }
        }
    }

    fun progressObject(key: String): JSONObject {
        migrateLegacy()
        val marker = queries.selectLearningCollection(key).executeAsOneOrNull() ?: return JSONObject()
        marker.opaque_value?.let { return JSONObject(it) }
        return JSONObject().apply {
            queries.selectLearningProgress(key).executeAsList().forEach { put(it.scope_key, JSONTokener(it.value_json).nextValue()) }
        }
    }

    fun favoriteKeys(): Set<Pair<String, String>> {
        migrateLegacy()
        // Preserve legacy validation for an opaque partition rather than disguising corruption as empty.
        queries.selectLearningCollection(StudyStateCodec.FAVORITES).executeAsOneOrNull()?.opaque_value?.let { JSONArray(it) }
        return queries.selectLearningEntryKeys(StudyStateCodec.FAVORITES).executeAsList().mapTo(linkedSetOf()) {
            requireNotNull(it.bank_id) { "收藏缺少题库标识。" } to it.question_id.orEmpty().ifBlank { java.util.UUID.randomUUID().toString() }
        }
    }

    fun favoriteCount(): Int {
        migrateLegacy()
        queries.selectLearningCollection(StudyStateCodec.FAVORITES).executeAsOneOrNull()?.opaque_value?.let { return JSONArray(it).length() }
        return queries.countLearningEntries(StudyStateCodec.FAVORITES).executeAsOne().toInt()
    }

    fun recordSummaries(): List<StudyRecordSummary> {
        migrateLegacy()
        queries.selectLearningCollection(StudyStateCodec.RECORDS).executeAsOneOrNull()?.opaque_value?.let { JSONArray(it) }
        return queries.selectLearningRecordSummaries(StudyStateCodec.RECORDS).executeAsList().map {
            StudyRecordSummary(requireNotNull(it.entry_id).also { id -> require(id.isNotBlank()) }, it.bank_id,
                it.title, it.source, it.total.toInt(), it.correct.toInt(), it.timestamp)
        }
    }

    fun recordById(id: String): StudyRecord? {
        migrateLegacy()
        queries.selectLearningCollection(StudyStateCodec.RECORDS).executeAsOneOrNull()?.opaque_value?.let { JSONArray(it) }
        val row = queries.selectLearningEntryByRecordId(StudyStateCodec.RECORDS, id).executeAsOneOrNull()
            ?: return null
        return StudyStateCodec.recordFromJson(JSONObject(row.payload), row.entry_id)
    }

    fun hasRecord(id: String): Boolean {
        migrateLegacy()
        queries.selectLearningCollection(StudyStateCodec.RECORDS).executeAsOneOrNull()?.opaque_value?.let { JSONArray(it) }
        return queries.countLearningRecordsById(StudyStateCodec.RECORDS, id).executeAsOne() > 0L
    }

    fun insertRecord(record: StudyRecord): Boolean {
        if (hasRecord(record.id)) return false
        val first = queries.selectFirstLearningPosition(StudyStateCodec.RECORDS).executeAsOneOrNull()
        if (first != null && first < Long.MIN_VALUE + POSITION_GAP) {
            val values = JSONArray().put(StudyStateCodec.recordsToJson(listOf(record)).getJSONObject(0))
            val old = array(StudyStateCodec.RECORDS)
            for (index in 0 until old.length()) values.put(old.get(index))
            saveArray(StudyStateCodec.RECORDS, values)
        } else {
            ensureMarker(StudyStateCodec.RECORDS, null)
            val payload = StudyStateCodec.recordsToJson(listOf(record)).getJSONObject(0).toString()
            queries.insertLearningEntry(StudyStateCodec.RECORDS, "record:${record.id}#0", (first ?: POSITION_GAP) - POSITION_GAP,
                record.bankId, null, record.id, record.timestamp, record.title, record.source,
                record.total.toLong(), record.correct.toLong(), payload)
        }
        return true
    }

    fun deleteRecord(id: String): Boolean {
        if (!hasRecord(id)) return false
        queries.deleteLearningRecordsById(StudyStateCodec.RECORDS, id)
        return true
    }

    fun saveValue(key: String, raw: String?) {
        require(key in keys)
        when {
            key == DRAFT -> {
                val old = queries.selectLearningDraft(key).executeAsOneOrNull()
                if (raw == null && old != null) queries.deleteLearningDraft(key)
                else if (raw != null && raw != old) queries.insertLearningDraft(key, raw)
            }
            raw == null -> {
                if (queries.selectLearningCollection(key).executeAsOneOrNull() != null) {
                    queries.deleteLearningEntries(key)
                    queries.deleteLearningProgress(key)
                    queries.deleteLearningCollection(key)
                }
            }
            key in arrayKeys -> {
                val array = runCatching { JSONArray(raw) }.getOrNull()
                if (array == null) saveOpaque(key, raw) else saveArray(key, array)
            }
            else -> {
                val value = runCatching { JSONObject(raw) }.getOrNull()
                if (value == null) saveOpaque(key, raw) else saveProgress(key, value)
            }
        }
    }

    fun saveArray(key: String, array: JSONArray) {
        val existing = queries.selectLearningEntries(key).executeAsList()
        val byKey = existing.associateBy { it.entry_key }
        val occurrences = hashMapOf<String, Int>()
        val reservedRecordIds = if (key == StudyStateCodec.RECORDS) buildSet {
            repeat(array.length()) { index ->
                array.optJSONObject(index)?.optString("id")?.takeIf(String::isNotBlank)?.let(::add)
            }
        } else emptySet()
        val claimedRecordIds = hashSetOf<String>()
        val legacySuffixCounters = hashMapOf<String, Long?>()
        fun compareDecimal(left: String, right: String): Int =
            if (left.length != right.length) left.length.compareTo(right.length) else left.compareTo(right)
        fun normalizeDecimal(value: String): String = value.dropWhile { it == '0' }.ifEmpty { "0" }
        fun incrementDecimal(value: String): String {
            val digits = value.toCharArray()
            var index = digits.lastIndex
            while (index >= 0 && digits[index] == '9') {
                digits[index] = '0'
                index--
            }
            if (index < 0) return "1${digits.concatToString()}"
            digits[index] = digits[index] + 1
            return digits.concatToString()
        }
        fun highestLegacySuffix(base: String): String? {
            val prefix = "$base#legacy-"
            return reservedRecordIds.asSequence()
                .filter { it.startsWith(prefix) }
                .map { it.removePrefix(prefix) }
                .filter { suffix -> suffix.isNotEmpty() && suffix.all { it in '0'..'9' } }
                .map(::normalizeDecimal)
                .maxWithOrNull(::compareDecimal)
        }
        fun hexEncodedPart(value: String): String {
            val bytes = value.toByteArray(Charsets.UTF_8)
            val hexDigits = "0123456789ABCDEF"
            val encoded = buildString {
                bytes.forEach { byte ->
                    val unsigned = byte.toInt() and 0xff
                    append(hexDigits[unsigned ushr 4])
                    append(hexDigits[unsigned and 0x0f])
                }
            }
            return "${bytes.size}:$encoded"
        }
        fun fallbackRecordId(base: String, sourceKey: String): String {
            val preferred = if ('\u0000' in base || '\u0000' in sourceKey) {
                "legacy-record:hex:${hexEncodedPart(base)}:${hexEncodedPart(sourceKey)}"
            } else {
                "legacy-record:${base.codePointCount(0, base.length)}:$base:${sourceKey.codePointCount(0, sourceKey.length)}:$sourceKey"
            }
            var candidate = preferred
            var collision = 1L
            while (candidate in reservedRecordIds || !claimedRecordIds.add(candidate)) {
                candidate = "$preferred#collision-${collision++}"
            }
            return candidate
        }
        fun repairedRecordId(base: String, sourceKey: String): String {
            var suffix = if ('\u0000' in base) {
                null
            } else if (legacySuffixCounters.containsKey(base)) {
                legacySuffixCounters[base]
            } else {
                incrementDecimal(highestLegacySuffix(base) ?: "0").toLongOrNull()
            }
            while (suffix != null) {
                val candidate = "$base#legacy-$suffix"
                val nextSuffix = suffix.takeIf { it < Long.MAX_VALUE }?.plus(1)
                if (candidate !in reservedRecordIds && claimedRecordIds.add(candidate)) {
                    legacySuffixCounters[base] = nextSuffix
                    return candidate
                }
                suffix = nextSuffix
            }
            legacySuffixCounters[base] = null
            return fallbackRecordId(base, sourceKey)
        }
        val rawRecordOccurrences = hashMapOf<String, Int>()
        val incoming = List(array.length()) { index ->
            val original = array.get(index)
            val obj = original as? JSONObject
            val questionId = obj?.optJSONObject("question")?.optString("id")
            val bankId = obj?.let { if (!it.has("bankId") || it.isNull("bankId")) null else it.optString("bankId") }
            val rawEntryId = obj?.optString("id")?.takeIf(String::isNotBlank)
            val recordSourceKey = if (key == StudyStateCodec.RECORDS && rawEntryId != null) {
                val ordinal = rawRecordOccurrences.getOrDefault(rawEntryId, 0)
                rawRecordOccurrences[rawEntryId] = ordinal + 1
                "record:$rawEntryId#$ordinal"
            } else null
            var value = original
            var entryId = rawEntryId
            if (key == StudyStateCodec.RECORDS && obj != null && rawEntryId == null) {
                entryId = missingStudyRecordId("anonymous:$index#0", reservedRecordIds, claimedRecordIds)
            }
            if (key == StudyStateCodec.RECORDS && rawEntryId != null) {
                val uniqueId = if (claimedRecordIds.add(rawEntryId)) {
                    rawEntryId
                } else {
                    repairedRecordId(rawEntryId, requireNotNull(recordSourceKey))
                }
                if (uniqueId != rawEntryId) {
                    val repaired = JSONObject(original.toString())
                    repaired.put("id", uniqueId)
                    value = repaired
                }
                entryId = uniqueId
            }
            val identity = when (key) {
                StudyStateCodec.RECORDS -> entryId?.let { "record:$it" }
                StudyStateCodec.SLASHED -> obj?.optString("questionKey")?.let { JSONArray(listOf(bankId, it)).toString() }
                else -> questionId?.takeIf(String::isNotBlank)?.let { JSONArray(listOf(bankId, it)).toString() }
            } ?: "anonymous:$index"
            val ordinal = occurrences.getOrDefault(identity, 0)
            occurrences[identity] = ordinal + 1
            Entry("$identity#$ordinal", jsonValue(value), bankId, questionId, entryId,
                obj?.optLong("timestamp") ?: 0L, obj?.optString("title", "学习记录") ?: "学习记录",
                obj?.optString("source", "练习") ?: "练习", obj?.optLong("total") ?: 0L, obj?.optLong("correct") ?: 0L)
        }
        val nextKeys = incoming.mapTo(hashSetOf()) { it.key }
        val retainedKeys = existing.filter { it.entry_key in nextKeys }.map { it.entry_key }
        val incomingRetained = incoming.filter { it.key in byKey }.map { it.key }
        val positions = if (retainedKeys == incomingRetained) {
            positionsPreservingExisting(incoming.map { it.key }, byKey.mapValues { it.value.position })
        } else null
        ensureMarker(key, null)
        (byKey.keys - nextKeys).forEach { queries.deleteLearningEntry(key, it) }
        incoming.forEachIndexed { index, entry ->
            val position = positions?.get(index) ?: index.toLong() * POSITION_GAP
            val old = byKey[entry.key]
            if (old == null || old.payload != entry.payload || old.position != position) {
                queries.insertLearningEntry(key, entry.key, position, entry.bankId, entry.questionId, entry.id,
                    entry.timestamp, entry.title, entry.source, entry.total, entry.correct, entry.payload)
            }
        }
    }

    private fun saveProgress(key: String, value: JSONObject) {
        val existing = queries.selectLearningProgress(key).executeAsList().associate { it.scope_key to it.value_json }
        val incoming = value.keys().asSequence().associateWith { jsonValue(value.get(it)) }
        ensureMarker(key, null)
        (existing.keys - incoming.keys).forEach { queries.deleteLearningProgressScope(key, it) }
        incoming.forEach { (scope, raw) -> if (existing[scope] != raw) queries.insertLearningProgress(key, scope, raw) }
    }

    private fun saveOpaque(key: String, raw: String) {
        if (queries.selectLearningCollection(key).executeAsOneOrNull()?.opaque_value == raw) return
        queries.deleteLearningEntries(key)
        queries.deleteLearningProgress(key)
        ensureMarker(key, raw)
    }

    private fun ensureMarker(key: String, opaque: String?) {
        val old = queries.selectLearningCollection(key).executeAsOneOrNull()
        if (old == null || old.opaque_value != opaque) queries.insertLearningCollection(key, opaque)
    }

    fun clear() {
        queries.deleteAllLearningEntries()
        queries.deleteAllLearningProgress()
        queries.deleteAllLearningDrafts()
        queries.deleteAllLearningCollections()
    }

    /** Stable gapped positions avoid rewriting all older records when prepending a new one. */
    private fun positionsPreservingExisting(keys: List<String>, previous: Map<String, Long>): List<Long>? {
        val positions = MutableList<Long?>(keys.size) { previous[keys[it]] }
        var start = 0
        while (start < positions.size) {
            if (positions[start] != null) { start++; continue }
            var end = start
            while (end < positions.size && positions[end] == null) end++
            val count = (end - start).toLong()
            val left = positions.getOrNull(start - 1)
            val right = positions.getOrNull(end)
            val step = if (left != null && right != null) {
                val gap = right - left
                if (gap <= count) return null
                gap / (count + 1)
            } else POSITION_GAP
            val first = when {
                left != null && left <= Long.MAX_VALUE - step * count -> left + step
                left != null -> return null
                right != null && right >= Long.MIN_VALUE + step * count -> right - step * count
                right != null -> return null
                else -> 0L
            }
            for (index in start until end) positions[index] = first + (index - start) * step
            start = end
        }
        return positions.map { it!! }
    }

    private fun jsonValue(value: Any?): String = JSONArray().put(value).toString().let { it.substring(1, it.length - 1) }

    private data class Entry(val key: String, val payload: String, val bankId: String?, val questionId: String?,
        val id: String?, val timestamp: Long, val title: String, val source: String, val total: Long, val correct: Long)

    companion object {
        const val DRAFT = "exam_session_draft"
        private const val MIGRATION_ID = "normalized_learning_state_v1"
        private const val POSITION_GAP = 1024L
        val arrayKeys = setOf(StudyStateCodec.WRONG, StudyStateCodec.FAVORITES, StudyStateCodec.SLASHED, StudyStateCodec.RECORDS)
        val keys = arrayKeys + setOf(StudyStateCodec.PROGRESS, StudyStateCodec.RECITE_PROGRESS, DRAFT)
    }
}
