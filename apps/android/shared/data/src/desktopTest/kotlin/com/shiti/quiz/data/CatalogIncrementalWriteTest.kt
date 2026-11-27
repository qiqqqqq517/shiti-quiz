package com.shiti.quiz.data

import com.shiti.quiz.core.study.StudyAnswerResult
import com.shiti.quiz.core.study.StudyRecord

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CatalogIncrementalWriteTest {
    @Test
    fun renamingABankKeepsQuestionRowsWithoutLoadingTheirPayloads() = withStore { database, catalog, trace ->
        val questions = List(120) { question("q-$it") }
        catalog.replaceBank("a", "原库", "原组", questions)
        catalog.replaceBank("b", "另一库", "原组", listOf(questions.first()))
        val study = StudyStore(database)
        val ref = StudyQuestionRef("a", "原库", question = questions.first())
        study.recordSubmission(ref, listOf("B"))
        study.toggleFavorite(ref)
        study.saveRecord(StudyRecord(id = "record", bankId = "a", bankName = "原库", questionResults = listOf(
            StudyAnswerResult(questions.first(), listOf("B"), correct = false, answerText = "A", sourceBankId = "a")
        )))
        val before = database.quizDatabaseQueries.selectQuestionsForBank("a").executeAsList()
        trace.clear()

        assertTrue(catalog.updateBankInfo("a", " 新库 ", " 新组 "))

        assertTrue(trace.reads.none { fromQuestion.containsMatchIn(it) }, trace.reads.toString())
        assertTrue(trace.writes.none { writesQuestion.containsMatchIn(it) }, trace.writes.toString())
        assertTrue(trace.writes.any { it.startsWith("UPDATE question_bank") })
        assertEquals(before, database.quizDatabaseQueries.selectQuestionsForBank("a").executeAsList())
        assertEquals(QuizBankRecord("a", "新库", "新组"), catalog.banks().single { it.id == "a" })
        assertEquals("另一库", catalog.banks().single { it.id == "b" }.name)
        assertEquals("新库", study.wrongEntries().single().bankName)
        assertEquals("新库", study.favorites().single().bankName)
        assertEquals("新库", study.records().single().bankName)
        assertEquals("新库", study.records().single().questionResults.single().sourceBankName)
    }

    @Test
    fun editingOneQuestionUpdatesOneRowAndItsLiveReferences() = withStore { database, catalog, trace ->
        val original = question("same").copy(version = 7)
        val neighbor = question("neighbor").copy(analysis = "保留解析与字段", version = 11)
        catalog.replaceBank("a", "甲库", "组", listOf(original, neighbor))
        catalog.replaceBank("b", "乙库", "组", listOf(original.copy(question = "另一库的同 ID")))
        seedLearning(database, original, neighbor)
        val rows = database.quizDatabaseQueries.selectQuestionsForBank("a").executeAsList()
        val historical = StudyStore(database).records().single()
        trace.clear()

        assertTrue(catalog.updateQuestion("a", original.copy(question = "新题干", analysis = "新解析", version = 500)))

        assertOneQuestionReadAndUpdate(trace)
        val updated = original.copy(question = "新题干", analysis = "新解析", version = 8)
        assertEquals(listOf(updated, neighbor), catalog.bankQuestions("a"))
        assertEquals("另一库的同 ID", catalog.bankQuestions("b").single().question)
        assertEquals(rows.last(), database.quizDatabaseQueries.selectQuestionsForBank("a").executeAsList().last())
        assertEquals(updated, StudyStore(database).wrongEntries().single { it.bankId == "a" && it.question.id == "same" }.question)
        assertEquals(updated, StudyStore(database).favorites().single { it.bankId == "a" && it.question.id == "same" }.question)
        assertEquals(historical, StudyStore(database).records().single())
        assertEquals(original, StudyStore(database).favorites().single { it.bankId == "b" }.question)
    }

    @Test
    fun conditionalAiUpdatesAlsoAvoidReadingOtherQuestionPayloads() = withStore { _, catalog, trace ->
        val original = question("target").copy(version = 2)
        val neighbor = question("neighbor")
        catalog.replaceBank("a", "甲库", "组", listOf(original, neighbor))
        trace.clear()

        assertTrue(catalog.updateQuestionIfUnchanged("a", original, original.copy(analysis = "新增解析")))

        assertOneQuestionReadAndUpdate(trace)
        assertEquals(listOf(original.copy(analysis = "新增解析", version = 3), neighbor), catalog.bankQuestions("a"))
        assertFalse(catalog.updateQuestionIfUnchanged("a", original, original.copy(analysis = "迟到解析")))
    }

    @Test
    fun deletingOneQuestionDoesNotRewriteNeighborsOrAnotherBanksMatchingId() = withStore { database, catalog, trace ->
        val original = question("same")
        val neighbor = question("neighbor")
        catalog.replaceBank("a", "甲库", "组", listOf(original, neighbor))
        catalog.replaceBank("b", "乙库", "组", listOf(original))
        seedLearning(database, original, neighbor)
        val neighborRow = database.quizDatabaseQueries.selectQuestionsForBank("a").executeAsList().last()
        val historical = StudyStore(database).records().single()
        trace.clear()

        assertTrue(catalog.deleteQuestion("a", "same"))

        assertTrue(trace.reads.none { fromQuestion.containsMatchIn(it) }, trace.reads.toString())
        assertEquals(1, trace.writes.count { it.startsWith("DELETE FROM question WHERE bank_id = ? AND id = ?") })
        assertTrue(trace.writes.none { it.startsWith("INSERT INTO question(") || updatesQuestion.containsMatchIn(it) })
        assertEquals(listOf(neighborRow), database.quizDatabaseQueries.selectQuestionsForBank("a").executeAsList())
        assertEquals(listOf(original), catalog.bankQuestions("b"))
        val study = StudyStore(database)
        assertEquals(setOf("a" to "neighbor", "b" to "same"), study.wrongEntries().map { it.bankId to it.question.id }.toSet())
        assertEquals(setOf("a" to "neighbor", "b" to "same"), study.favorites().map { it.bankId to it.question.id }.toSet())
        assertEquals(setOf("a" to "neighbor", "b" to "same"), study.slashed().map { it.bankId to it.questionKey }.toSet())
        assertEquals(historical, study.records().single())
        assertFalse(catalog.deleteQuestion("a", "same"))
    }

    @Test
    fun missingTargetsAndExhaustedVersionsDoNotChangeExistingRows() = withStore { database, catalog, trace ->
        val original = question("same").copy(version = Int.MAX_VALUE)
        catalog.replaceBank("a", "原库", "组", listOf(original))
        val rows = database.quizDatabaseQueries.selectQuestionsForBank("a").executeAsList()
        trace.clear()

        assertFalse(catalog.updateBankInfo("missing", "新名", "组"))
        assertFalse(catalog.updateBankInfo("a", " ", "组"))
        assertFalse(catalog.updateQuestion("a", original.copy(question = "不能覆盖")))
        assertFalse(catalog.updateQuestion("a", question("missing")))
        assertFalse(catalog.updateQuestion("missing", original))
        assertFalse(catalog.deleteQuestion("missing", "same"))

        assertTrue(trace.writes.isEmpty(), trace.writes.toString())
        assertEquals(rows, database.quizDatabaseQueries.selectQuestionsForBank("a").executeAsList())
        assertEquals("原库", catalog.banks().single().name)
    }

    @Test
    fun aLearningStateFailureRollsBackMetadataEditsQuestionUpdatesAndDeletion() = withStore { database, catalog, _ ->
        val original = question("same")
        catalog.replaceBank("a", "原库", "组", listOf(original))
        // Corrupt the authoritative learning partition, rather than an obsolete JSON mirror.
        database.learningStateQueries.insertLearningCollection(StudyStateCodec.WRONG, "invalid-json")

        assertFails { catalog.updateBankInfo("a", "不能保留的名称", "组") }
        assertEquals("原库", catalog.banks().single().name)
        assertFails { catalog.updateQuestion("a", original.copy(question = "不能保留的题干")) }
        assertEquals(listOf(original), catalog.bankQuestions("a"))
        assertFails { catalog.deleteQuestion("a", original.id) }
        assertEquals(listOf(original), catalog.bankQuestions("a"))
    }

    @Test
    fun legacyMirrorsCannotOverwriteAStorageThatHasAlreadyBecomePrimary() = withStore { database, catalog, trace ->
        val original = question("same").copy(question = "数据库中的新题干", version = 9)
        catalog.replaceBank("a", "数据库中的新库名", "新组", listOf(original))
        val state = mapOf("banks" to "current-bank-payload", "dark_theme_enabled" to "true",
            "wrong_book" to "[]", ANDROID_SNAPSHOT_GENERATION_STATE_KEY to "5")
        state.forEach { (key, value) -> database.quizDatabaseQueries.insertLegacyState(key, value) }
        database.quizDatabaseQueries.insertMigration(ANDROID_PRIMARY_STORAGE_MIGRATION_ID, 100L)
        val before = database.quizDatabaseQueries.selectAllLegacyState().executeAsList()
        val staleBank = BankImportData("a", "旧库名", "旧组", listOf(original.copy(question = "过期题干")))
        trace.clear()

        assertFalse(catalog.replaceSnapshot(listOf(staleBank),
            mapOf("banks" to "old-bank-payload", "dark_theme_enabled" to "false", ANDROID_SNAPSHOT_GENERATION_STATE_KEY to "10"), 200L))
        assertFalse(catalog.migrateLegacySnapshotIfNeeded("stale-legacy-import", listOf(staleBank),
            mapOf("dark_theme_enabled" to "false"), 200L))

        assertTrue(trace.writes.isEmpty(), trace.writes.toString())
        assertEquals(listOf(original), catalog.bankQuestions("a"))
        assertEquals("数据库中的新库名", catalog.banks().single().name)
        assertEquals(before, database.quizDatabaseQueries.selectAllLegacyState().executeAsList())
        assertFalse(catalog.hasMigration("stale-legacy-import"))
    }

    private fun assertOneQuestionReadAndUpdate(trace: RecordingDriver) {
        val questionReads = trace.reads.filter { fromQuestion.containsMatchIn(it) }
        assertEquals(1, questionReads.size, questionReads.toString())
        assertTrue(questionReads.single().contains("WHERE bank_id = ? AND id = ?"))
        assertEquals(1, trace.writes.count { updatesQuestion.containsMatchIn(it) })
        assertTrue(trace.writes.none { it.startsWith("DELETE FROM question ") || it.startsWith("INSERT INTO question(") })
    }

    private fun seedLearning(database: QuizDatabase, original: Question, neighbor: Question) {
        val study = StudyStore(database)
        listOf(StudyQuestionRef("a", "甲库", question = original), StudyQuestionRef("a", "甲库", question = neighbor),
            StudyQuestionRef("b", "乙库", question = original)).forEach { ref ->
            study.recordSubmission(ref, listOf("B"))
            study.toggleFavorite(ref)
            study.setSlashed(ref.bankId, ref.question.id, true)
        }
        study.saveRecord(StudyRecord(id = "historical", bankId = "a", bankName = "甲库", questionResults = listOf(
            StudyAnswerResult(original, listOf("B"), correct = false, answerText = "A", sourceBankId = "a")
        )))
    }

    private fun question(id: String) = Question(
        id = id, number = id, type = QuestionType.SINGLE, question = "题干 $id",
        options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A")
    )

    private fun withStore(block: (QuizDatabase, QuestionBankStore, RecordingDriver) -> Unit) {
        val native = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val driver = RecordingDriver(native)
        try {
            QuizDatabase.Schema.create(driver)
            val database = QuizDatabase(driver)
            block(database, QuestionBankStore(database), driver)
        } finally { native.close() }
    }

    private class RecordingDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
        val reads = mutableListOf<String>()
        val writes = mutableListOf<String>()

        fun clear() { reads.clear(); writes.clear() }

        override fun <R> executeQuery(identifier: Int?, sql: String, mapper: (SqlCursor) -> QueryResult<R>,
            parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?): QueryResult<R> {
            reads += sql
            return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
        }

        override fun execute(identifier: Int?, sql: String, parameters: Int,
            binders: (SqlPreparedStatement.() -> Unit)?): QueryResult<Long> {
            writes += sql
            return delegate.execute(identifier, sql, parameters, binders)
        }
    }

    companion object {
        private val fromQuestion = Regex("\\bFROM\\s+question\\b", RegexOption.IGNORE_CASE)
        private val updatesQuestion = Regex("^UPDATE\\s+question\\b", RegexOption.IGNORE_CASE)
        private val writesQuestion = Regex("^(?:INSERT\\s+INTO|UPDATE|DELETE\\s+FROM)\\s+question\\b", RegexOption.IGNORE_CASE)
    }
}
