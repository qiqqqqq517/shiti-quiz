package com.shiti.quiz.compose.study

import com.shiti.quiz.core.study.PracticeBatchLimits
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject

internal const val PRACTICE_CONTINUATION_KEY = "desktop.practice.continuation.v1"

internal data class ContinuationBank(
    val id: String,
    val name: String,
    val groupName: String,
    val questions: List<Question>
)

/** Versioned sequential-session metadata; answers and random queues are never restored here. */
public data class PracticeContinuation(
    val scope: String,
    val types: Set<QuestionType>,
    val mode: StudyMode,
    val nextIndex: Int,
    val count: Int,
    val allQuestions: Boolean,
    val batchSize: Int,
    val savedAt: Long? = null
) {
    val displayLabel: String get() = if (savedAt == null) "继续已存进度" else "继续上次"

    fun encode(): String = JSONObject().put("version", 1).put("scope", scope)
        .put("types", JSONArray(types.map { it.name }.sorted())).put("mode", mode.name)
        .put("nextIndex", nextIndex).put("count", count).put("allQuestions", allQuestions)
        .put("batchSize", PracticeBatchLimits.normalize(batchSize)).put("savedAt", savedAt).toString()

    internal fun sources(banks: List<ContinuationBank>, slashed: Set<Pair<String, String>>): List<StudyQuestionRef> {
        return banks.flatMap { bank ->
            if (scope.startsWith("BANK:") && bank.id != scope.removePrefix("BANK:") ||
                scope.startsWith("GROUP:") && bank.groupName != scope.removePrefix("GROUP:")) emptyList()
            else bank.questions.filter { it.type in types && (bank.id to it.id) !in slashed }
                .map { StudyQuestionRef(bank.id, bank.name, bank.groupName, it) }
        }
    }

    internal fun createSession(banks: List<ContinuationBank>, slashed: Set<Pair<String, String>>): StudySession? {
        val pool = sources(banks, slashed)
        if (nextIndex !in pool.indices) return null
        val selected = pool.drop(nextIndex).let { if (allQuestions) it else it.take(count) }
        if (selected.isEmpty()) return null
        val label = when {
            scope.startsWith("BANK:") -> selected.first().bankName
            scope.startsWith("GROUP:") -> scope.removePrefix("GROUP:")
            else -> "全部题库"
        }
        return StudySession.create(selected, mode, label, batchSize = batchSize,
            scopeType = if (scope.startsWith("BANK:")) "BANK" else "GROUP")
    }

    companion object {
        internal fun fromLegacyProgress(
            progressByMode: List<Pair<Boolean, Map<String, Int>>>,
            bankIds: Set<String>,
            groups: Set<String>
        ): PracticeContinuation? = fromLegacyProgressCandidates(progressByMode, bankIds, groups).firstOrNull()

        internal fun fromLegacyProgressCandidates(
            progressByMode: List<Pair<Boolean, Map<String, Int>>>,
            bankIds: Set<String>,
            groups: Set<String>
        ): List<PracticeContinuation> {
            return progressByMode.flatMap { (recite, progress) ->
                progress.mapNotNull { (key, index) ->
                    if (index <= 0) return@mapNotNull null
                    val scope = if (key.startsWith("FILTER:")) key.substringAfter(':').substringAfter(':') else key
                    val exists = when {
                        scope == "ALL" -> bankIds.isNotEmpty()
                        scope.startsWith("BANK:") -> scope.removePrefix("BANK:") in bankIds
                        scope.startsWith("GROUP:") -> scope.removePrefix("GROUP:") in groups
                        else -> false
                    }
                    if (!exists) return@mapNotNull null
                    val types = if (key.startsWith("FILTER:")) key.substringAfter(':').substringBefore(':').split(',')
                        .mapNotNull { name -> QuestionType.values().find { it.name == name } }.toSet()
                        else QuestionType.values().toSet()
                    if (types.isEmpty()) return@mapNotNull null
                    PracticeContinuation(scope, types, if (recite) StudyMode.RECITE else StudyMode.INSTANT,
                        index, Int.MAX_VALUE, true, 10)
                }
            }.sortedWith(compareBy<PracticeContinuation> { it.scope }.thenBy { it.mode.name }
                .thenBy { it.types.map(QuestionType::name).sorted().joinToString(",") })
        }

        fun decode(text: String): PracticeContinuation? = runCatching {
            val json = JSONObject(text)
            require(json.getInt("version") == 1)
            val scope = json.getString("scope")
            require(scope == "ALL" || scope.startsWith("BANK:") && scope.length > 5 ||
                scope.startsWith("GROUP:") && scope.length > 6)
            val names = json.getJSONArray("types")
            val types = (0 until names.length()).map { QuestionType.valueOf(names.getString(it)) }.toSet()
            val mode = StudyMode.valueOf(json.getString("mode"))
            val next = json.getInt("nextIndex")
            val count = json.getInt("count")
            val batch = json.getInt("batchSize")
            require(types.isNotEmpty() && mode != StudyMode.EXAM && next >= 0 && count > 0 && batch > 0)
            val savedAt = if (json.has("savedAt") && !json.isNull("savedAt")) json.getLong("savedAt").also { require(it > 0) } else null
            PracticeContinuation(scope, types, mode, next, count, json.getBoolean("allQuestions"), PracticeBatchLimits.normalize(batch), savedAt)
        }.getOrNull()
    }
}
