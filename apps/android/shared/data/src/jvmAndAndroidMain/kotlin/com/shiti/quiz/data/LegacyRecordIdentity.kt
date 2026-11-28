package com.shiti.quiz.data

/** Stable ASCII identity for records whose historical payload has no usable ID. */
internal fun missingStudyRecordId(sourceKey: String, reserved: Set<String>, claimed: MutableSet<String>): String {
    val bytes = sourceKey.toByteArray(Charsets.UTF_8)
    val digits = "0123456789ABCDEF"
    val encoded = buildString(bytes.size * 2) {
        bytes.forEach { byte ->
            val unsigned = byte.toInt() and 0xff
            append(digits[unsigned ushr 4])
            append(digits[unsigned and 0x0f])
        }
    }
    val base = "legacy-record:missing:${bytes.size}:$encoded"
    var candidate = base
    var collision = 1L
    while (candidate in reserved || !claimed.add(candidate)) candidate = "$base#collision-${collision++}"
    return candidate
}

/** Caller owns the migration transaction; raw payload, position and source key stay intact. */
internal fun QuizDatabase.repairMissingStudyRecordIds() {
    val migrationId = "normalized_missing_record_ids_v1"
    if (quizDatabaseQueries.countMigration(migrationId).executeAsOne() > 0L) return
    val rows = learningStateQueries.selectLearningEntries(StudyStateCodec.RECORDS).executeAsList()
    val reserved = rows.mapNotNullTo(hashSetOf()) { it.entry_id?.takeIf(String::isNotBlank) }
    val claimed = hashSetOf<String>()
    rows.filter { it.entry_id.isNullOrBlank() }.forEach { row ->
        val id = missingStudyRecordId(row.entry_key, reserved, claimed)
        learningStateQueries.insertLearningEntry(row.state_key, row.entry_key, row.position, row.bank_id,
            row.question_id, id, row.timestamp, row.title, row.source, row.total, row.correct, row.payload)
    }
    quizDatabaseQueries.insertMigration(migrationId, System.currentTimeMillis())
}
