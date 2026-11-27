package com.shiti.quiz.data

import com.shiti.quiz.application.GetStudyRecord
import org.json.JSONArray
import org.json.JSONObject

/** [GetStudyRecord] 的 SQL 实现：按 record ID 取单行并解码成共享记录模型。 */
public class SqlStudyQueries(database: QuizDatabase) {
    public val getStudyRecord: GetStudyRecord = GetStudyRecord { id ->
        if (id.isBlank()) return@GetStudyRecord null
        val row = database.learningStateQueries
            .selectLearningEntryByRecordId(StudyStateCodec.RECORDS, id)
            .executeAsOneOrNull() ?: return@GetStudyRecord null
        StudyStateCodec.recordsFromJson(JSONArray().put(JSONObject(row.payload))).singleOrNull()
    }
}
