package com.shiti.quiz.data

/** 双端共用的设置访问；批量替换只影响明确指定的设置范围。 */
public class SettingsStore(private val database: QuizDatabase) {
    private val queries = database.quizDatabaseQueries

    public fun value(key: String, default: String = ""): String =
        (if (key in NormalizedStudyState.keys) NormalizedStudyState(database).values()[key]
        else queries.selectLegacyStateValue(key).executeAsOneOrNull()) ?: default

    public fun set(key: String, value: String) {
        requireSettingKey(key)
        queries.insertLegacyState(key, value)
    }

    /** 缺失值表示删除该范围内的设置；验证失败不会应用任何变更。 */
    public fun replace(keys: Set<String>, values: Map<String, String>) {
        val scope = keys.toSet()
        val snapshot = values.toMap()
        scope.forEach(::requireSettingKey)
        snapshot.keys.forEach(::requireSettingKey)
        require(scope.containsAll(snapshot.keys)) { "设置值必须属于指定的替换范围。" }

        database.transaction {
            scope.forEach { key ->
                val previous = queries.selectLegacyStateValue(key).executeAsOneOrNull()
                val next = snapshot[key]
                when {
                    next == null && previous != null -> queries.deleteLegacyState(key)
                    next != null && previous != next -> queries.insertLegacyState(key, next)
                }
            }
        }
    }

    public fun all(): Map<String, String> = queries.selectAllLegacyState().executeAsList()
        .filter { it.state_key !in StudyStateCodec.contentKeys && !it.state_key.startsWith("__") && !StudyStateCodec.credentialKey.containsMatchIn(it.state_key) }
        .associate { it.state_key to it.state_value }

    private fun requireSettingKey(key: String) {
        require(key.isNotBlank() && key !in StudyStateCodec.contentKeys && !key.startsWith("__") && !StudyStateCodec.credentialKey.containsMatchIn(key)) {
            "该字段不能作为普通设置保存。"
        }
    }
}
