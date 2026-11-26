package com.shiti.quiz.data

import org.json.JSONArray
import org.json.JSONObject

/** Refuse the primary marker when permissive legacy readers would silently drop content. */
internal object AndroidLegacyStateValidator {
    fun validate(values: Map<String, String>) {
        fun array(key: String): JSONArray? = values[key]?.takeIf { it.isNotBlank() }?.let(::JSONArray)
        array("banks")?.objects("banks")?.forEach { bank ->
            bank.requiredArray("questions").objects("banks.questions").forEach(::question)
        }
        for (key in listOf("wrong_book", "favorite_questions")) {
            array(key)?.objects(key)?.forEach { item ->
                question(item.requiredObject("question"))
                if (key == "favorite_questions") require(item.optString("bankId").isNotBlank()) { damaged(key) }
            }
        }
        array("slashed_questions")?.objects("slashed_questions")?.forEach { item ->
            require(item.optString("bankId").isNotBlank() && item.optString("questionKey").isNotBlank()) {
                damaged("slashed_questions")
            }
        }
        array("study_records")?.objects("study_records")?.forEach { record ->
            record.optionalArray("questionResults")?.objects("study_records.questionResults")?.forEach { result ->
                question(result.requiredObject("question"))
            }
        }
        for (key in listOf("practice_sequential_progress", "practice_recite_sequential_progress")) {
            values[key]?.takeIf { it.isNotBlank() }?.let(::JSONObject)
        }
    }

    private fun question(value: JSONObject) {
        value.optionalArray("clozeItems")?.objects("clozeItems")?.forEach { part ->
            part.optionalArray("options") // Older data can use strings for individual options.
        }
        value.optionalArray("subQuestions")?.objects("subQuestions")?.forEach { part ->
            part.optionalArray("options")
            part.optionalArray("blankAnswers")
        }
        value.optionalArray("options")
        value.optionalArray("blankAnswers")
    }

    private fun JSONObject.requiredArray(key: String): JSONArray =
        optJSONArray(key) ?: error(damaged(key))

    private fun JSONObject.optionalArray(key: String): JSONArray? {
        if (!has(key) || isNull(key)) return null
        return requiredArray(key)
    }

    private fun JSONObject.requiredObject(key: String): JSONObject =
        optJSONObject(key) ?: error(damaged(key))

    private fun JSONArray.objects(path: String): List<JSONObject> = List(length()) {
        optJSONObject(it) ?: error(damaged(path))
    }

    private fun damaged(path: String) = "旧数据 $path 包含损坏条目，原数据已保留。"
}
