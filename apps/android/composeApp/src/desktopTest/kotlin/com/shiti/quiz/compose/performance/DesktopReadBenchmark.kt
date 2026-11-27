package com.shiti.quiz.compose.performance

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.compose.catalog.CatalogScope
import com.shiti.quiz.compose.catalog.loadCatalogSnapshot
import com.shiti.quiz.compose.collections.selectSmartReviewEntries
import com.shiti.quiz.compose.home.HomeSnapshot
import com.shiti.quiz.compose.home.loadHomeSnapshot
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuestionPayloadCodec
import com.shiti.quiz.data.QuizBankRecord
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.core.study.StudyRecordSummary
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import kotlin.system.measureNanoTime

/** 仅测量固定内存数据库的读取与解码，不代表发行包启动或界面流畅度。 */
object DesktopReadBenchmark {
    private const val BANK_COUNT = 20
    private const val QUESTIONS_PER_BANK = 250
    private const val WARMUP_ROUNDS = 3
    private const val MEASURED_ROUNDS = 5
    private val now = Instant.parse("2026-11-22T04:00:00Z").toEpochMilli()
    private var lastResult: Any? = null

    @JvmStatic
    fun main(args: Array<String>) {
        val native = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val driver = CountingSqlDriver(native)
        try {
            QuizDatabase.Schema.create(driver)
            val database = QuizDatabase(driver)
            seed(database)
            val study = StudyStore(database)
            val overview = CatalogScope()
            val selectedBank = CatalogScope(bankId = bankId(0), showQuestions = true)
            val scenarios = listOf(
                Scenario("catalog_overview", {},
                    { legacyCatalog(database, overview) }, { currentCatalog(database, overview) }),
                Scenario("catalog_single_bank", {},
                    { legacyCatalog(database, selectedBank) }, { currentCatalog(database, selectedBank) }),
                Scenario("home_smart_review_off", { study.setSetting("wrong_book_smart_review_enabled", "false") },
                    { legacyHome(database) }, { loadHomeSnapshot(database, now) }),
                Scenario("home_smart_review_on", { study.setSetting("wrong_book_smart_review_enabled", "true") },
                    { legacyHome(database) }, { loadHomeSnapshot(database, now) })
            )
            val measurements = JSONArray()
            for (scenario in scenarios) {
                scenario.prepare()
                val expected = scenario.before()
                check(expected == scenario.after()) { "${scenario.name} 的新旧可见数据不一致" }
                repeat(WARMUP_ROUNDS) { lastResult = scenario.before(); lastResult = scenario.after() }
                val beforeTimes = mutableListOf<Double>()
                val afterTimes = mutableListOf<Double>()
                repeat(MEASURED_ROUNDS) { round ->
                    if (round % 2 == 0) {
                        beforeTimes += timed(scenario.before, expected)
                        afterTimes += timed(scenario.after, expected)
                    } else {
                        afterTimes += timed(scenario.after, expected)
                        beforeTimes += timed(scenario.before, expected)
                    }
                }
                val beforeReads = driver.countReads { check(scenario.before() == expected) }
                val afterReads = driver.countReads { check(scenario.after() == expected) }
                val beforeMedian = beforeTimes.sorted()[MEASURED_ROUNDS / 2]
                val afterMedian = afterTimes.sorted()[MEASURED_ROUNDS / 2]
                val result = JSONObject().put("scenario", scenario.name)
                    .put("before_median_ms", beforeMedian).put("after_median_ms", afterMedian)
                    .put("before_samples_ms", JSONArray(beforeTimes)).put("after_samples_ms", JSONArray(afterTimes))
                    .put("before_sql", beforeReads.json()).put("after_sql", afterReads.json())
                    .put("semantic_check", "equal")
                measurements.put(result)
                println(String.format(Locale.ROOT,
                    "%s: %.3f ms -> %.3f ms; question_json rows %d -> %d; semantic_check=equal",
                    scenario.name, beforeMedian, afterMedian, beforeReads.payloadRows, afterReads.payloadRows))
            }
            println("DESKTOP_READ_BENCHMARK_JSON=" + JSONObject()
                .put("database", "in-memory SQLite").put("bank_count", BANK_COUNT)
                .put("question_count", BANK_COUNT * QUESTIONS_PER_BANK).put("record_count", 60)
                .put("historical_question_result_count", 1500).put("warmup_rounds", WARMUP_ROUNDS)
                .put("measured_rounds", MEASURED_ROUNDS).put("java_version", System.getProperty("java.version"))
                .put("sql_counting", "独立计数轮；仅计 question 表完整 question_json 返回行，不含 legacy_state 中的历史快照")
                .put("limitation", "固定数据的进程内读取测量，不代表发行包启动、磁盘 I/O 或界面端到端体验")
                .put("measurements", measurements).toString())
        } finally { native.close() }
    }

    private fun timed(action: () -> Any, expected: Any): Double {
        lateinit var result: Any
        val elapsed = measureNanoTime { result = action() }
        check(result == expected) { "计时轮结果与基准数据不一致" }
        lastResult = result
        return elapsed / 1_000_000.0
    }

    private data class Scenario(val name: String, val prepare: () -> Unit, val before: () -> Any, val after: () -> Any)

    private data class CatalogView(
        val banks: List<QuizBankRecord>, val questionCounts: Map<String, Long>,
        val refs: List<StudyQuestionRef>, val favoriteKeys: Set<Pair<String, String>>, val aiQuestions: List<Question>
    )

    private fun legacyCatalog(database: QuizDatabase, scope: CatalogScope): CatalogView {
        val catalog = QuestionBankStore(database)
        val banks = catalog.banks()
        val allRefs = banks.flatMap { bank -> catalog.bankQuestions(bank.id).map {
            StudyQuestionRef(bank.id, bank.name, bank.groupName, it)
        } }
        return CatalogView(
            banks, banks.associate { bank -> bank.id to allRefs.count { it.bankId == bank.id }.toLong() },
            if (scope.showQuestions) allRefs.filter {
                (scope.bankId == null || it.bankId == scope.bankId) && (scope.group == null || it.groupName == scope.group)
            } else emptyList(),
            if (scope.showQuestions) StudyStore(database).favorites().map { it.bankId to it.question.id }.toSet() else emptySet(),
            allRefs.filter { it.bankId == scope.aiBankId }.map { it.question }
        )
    }

    private fun currentCatalog(database: QuizDatabase, scope: CatalogScope): CatalogView {
        val snapshot = loadCatalogSnapshot(database, scope)
        return CatalogView(snapshot.banks, snapshot.questionCounts, snapshot.refs, snapshot.favoriteKeys, snapshot.aiQuestions)
    }

    private fun legacyHome(database: QuizDatabase): HomeSnapshot {
        val catalog = QuestionBankStore(database)
        val study = StudyStore(database)
        val banks = catalog.banks()
        val refs = banks.flatMap { bank -> catalog.bankQuestions(bank.id).map {
            StudyQuestionRef(bank.id, bank.name, bank.groupName, it)
        } }
        val records = study.records()
        val wrong = study.wrongEntries()
        val favorites = study.favorites()
        val current = refs.associateBy { it.bankId to it.question.id }
        val slashed = study.slashed().map { it.bankId to it.questionKey }.toSet()
        val smartReview = study.setting("wrong_book_smart_review_enabled", "false") == "true"
        val dueRefs = if (smartReview) selectSmartReviewEntries(wrong, slashed, now)
            .mapNotNull { current[it.bankId to it.question.id] } else emptyList()
        val date = SimpleDateFormat("yyyy-MM-dd")
        val today = date.format(Date(now))
        return HomeSnapshot(
            banks = banks, questionCounts = banks.associate { bank -> bank.id to refs.count { it.bankId == bank.id }.toLong() },
            records = records.map { StudyRecordSummary(it.id, it.bankId, it.title, it.source, it.total, it.correct, it.timestamp) },
            wrongCount = wrong.count { it.status != "已掌握" }, favoriteCount = favorites.size,
            todayLearnedCount = records.filter { it.source in setOf("练习", "错题练习", "今日复习", "收藏练习") &&
                date.format(Date(it.timestamp)) == today }.sumOf { it.total },
            smartReview = smartReview, dueRefs = dueRefs
        )
    }

    private fun seed(database: QuizDatabase) {
        val catalog = QuestionBankStore(database)
        val samples = mutableListOf<Pair<String, List<Question>>>()
        database.transaction {
            repeat(BANK_COUNT) { bank ->
                val questions = List(QUESTIONS_PER_BANK) { index -> Question(
                    id = "q-$index", number = "${index + 1}", type = QuestionType.SINGLE,
                    question = "第 $bank 库第 $index 题：" + "请结合题干条件判断正确选项。".repeat(8),
                    options = listOf("A", "B", "C", "D").map { Option(it, "选项 $it：" + "示例内容。".repeat(6)) },
                    answer = listOf("A"), analysis = "解析：" + "根据题意逐项分析并排除不符合条件的选项。".repeat(12),
                    tags = listOf("标签${index % 10}"), category = "章节${index % 5}",
                    inkStrokes = if (index % 10 == 0) listOf(InkStroke(points = List(12) {
                        InkPoint(it / 12f, it * 3f)
                    })) else emptyList()
                ) }
                val id = bankId(bank)
                catalog.replaceBank(id, "题库 ${bank.toString().padStart(2, '0')}", "分组${bank % 4}", questions)
                samples += id to questions.take(25)
            }
            val favorites = JSONArray()
            val wrong = JSONArray()
            val slashed = JSONArray()
            samples.forEachIndexed { bank, (id, questions) ->
                questions.take(4).forEach { favorites.put(JSONObject().put("bankId", id).put("bankName", "题库 $bank")
                    .put("question", QuestionPayloadCodec.encodeBackup(it))) }
                questions.take(3).forEachIndexed { index, question -> wrong.put(JSONObject()
                    .put("bankId", id).put("bankName", "历史库名").put("question", QuestionPayloadCodec.encodeBackup(question))
                    .put("timestamp", now - 10_000).put("wrongCount", index + 1).put("status", "未掌握")
                    .put("nextReviewAt", if (index % 2 == 0) now - 1000 else now + 100_000)) }
                if (bank % 5 == 0) slashed.put(JSONObject().put("bankId", id).put("questionKey", "q-0"))
            }
            favorites.put(favorites.getJSONObject(0))
            database.quizDatabaseQueries.insertLegacyState("favorite_questions", favorites.toString())
            database.quizDatabaseQueries.insertLegacyState("wrong_book", wrong.toString())
            database.quizDatabaseQueries.insertLegacyState("slashed_questions", slashed.toString())
            val records = JSONArray()
            repeat(60) { index ->
                val (id, questions) = samples[index % samples.size]
                val results = JSONArray()
                questions.forEach { question -> results.put(JSONObject().put("question", QuestionPayloadCodec.encodeBackup(question))
                    .put("userAnswer", JSONArray().put("A")).put("correct", true).put("answerText", "A")) }
                records.put(JSONObject().put("id", "record-$index").put("bankId", id).put("title", "学习记录 $index")
                    .put("source", if (index % 4 == 0) "考试" else "练习").put("total", 25).put("correct", 25)
                    .put("timestamp", now - index * 3_600_000L).put("questionResults", results))
            }
            database.quizDatabaseQueries.insertLegacyState("study_records", records.toString())
        }
    }

    private fun bankId(index: Int) = "bank-${index.toString().padStart(2, '0')}"

    private data class SqlReads(val queryCount: Int, val payloadQueries: Int, val payloadRows: Int) {
        fun json(): JSONObject = JSONObject().put("query_count", queryCount)
            .put("question_json_queries", payloadQueries).put("question_json_rows", payloadRows)
    }

    private class CountingSqlDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
        private var counting = false
        private var queryCount = 0
        private var payloadQueries = 0
        private var payloadRows = 0

        fun countReads(action: () -> Unit): SqlReads {
            queryCount = 0; payloadQueries = 0; payloadRows = 0; counting = true
            try { action() } finally { counting = false }
            return SqlReads(queryCount, payloadQueries, payloadRows)
        }

        override fun <R> executeQuery(
            identifier: Int?, sql: String, mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?
        ): QueryResult<R> {
            if (!counting) return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
            queryCount += 1
            if (!sql.contains("question_json", ignoreCase = true)) {
                return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
            }
            payloadQueries += 1
            return delegate.executeQuery(identifier, sql, { cursor -> mapper(object : SqlCursor by cursor {
                override fun next(): QueryResult<Boolean> = cursor.next().also { if (it.value) payloadRows += 1 }
            }) }, parameters, binders)
        }
    }
}
