package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CatalogReadProjectionTest {
    @Test
    fun countsIncludeEmptyBanksAndExcludeOrphanQuestions() = withStore { database, store ->
        store.replaceBank("first", "甲库", "组", listOf(question("same"), question("other")))
        store.replaceBank("second", "乙库", "组", listOf(question("same")))
        store.replaceBank("empty", "空库", "组", emptyList())
        database.quizDatabaseQueries.insertQuestion("orphan", "missing-bank", "1", "SINGLE", "历史孤儿题", "[]")

        assertEquals(mapOf("first" to 2L, "second" to 1L, "empty" to 0L), store.questionCounts())
    }

    @Test
    fun countsReflectReplacementDeletionAndNewStoreInstances() = withStore { database, store ->
        store.replaceBank("bank", "题库", "组", listOf(question("first"), question("second")))
        assertEquals(mapOf("bank" to 2L), store.questionCounts())

        store.replaceBank("bank", "重命名", "新组", listOf(question("replacement")))
        assertEquals(mapOf("bank" to 1L), store.questionCounts())
        assertEquals(store.questionCounts(), QuestionBankStore(database).questionCounts())

        store.deleteQuestion("bank", "replacement")
        assertEquals(mapOf("bank" to 0L), store.questionCounts())

        store.deleteBank("bank")
        assertTrue(store.questionCounts().isEmpty())
    }

    @Test
    fun selectedQuestionsPreserveFullPayloadAndStayIsolatedByBank() = withStore { _, store ->
        val original = question("shared").copy(
            number = "12", analysis = "保留解析\n与换行", tags = listOf("标签"), version = 4,
            images = listOf(QuestionImage("image", "assets/diagram.png", "图表", 1, 120, 80, 123)),
            inkStrokes = listOf(InkStroke(points = listOf(InkPoint(0.25f, 12f))))
        )
        store.replaceBank("first", "甲库", "组", listOf(original, question("not-requested")))
        store.replaceBank("second", "乙库", "组", listOf(original.copy(question = "乙库题目")))

        assertEquals(mapOf("shared" to original), store.questionsById("first", listOf("shared", "missing", "shared")))
        assertEquals("乙库题目", store.questionsById("second", listOf("shared")).getValue("shared").question)
        assertTrue(store.questionsById("missing-bank", listOf("shared")).isEmpty())

        assertTrue(store.updateQuestionIfUnchanged("first", original, original.copy(question = "甲库最新题目")))
        val latest = store.questionsById("first", listOf("shared")).getValue("shared")
        assertEquals("甲库最新题目", latest.question)
        assertEquals(5, latest.version)
        store.deleteQuestion("first", "shared")
        assertTrue(store.questionsById("first", listOf("shared")).isEmpty())
        assertEquals("乙库题目", store.questionsById("second", listOf("shared")).getValue("shared").question)
    }

    @Test
    fun selectedQuestionReadsAcceptMoreThanOneThousandIdsAndDeduplicateInput() = withStore { _, store ->
        val questions = List(1105) { index -> question("q-$index").copy(number = "$index", question = "题干 $index") }
        store.replaceBank("large", "大题库", "组", questions)
        val requested = questions.map { it.id } + questions.take(20).map { it.id } + "missing"

        assertEquals(questions.associateBy { it.id }, store.questionsById("large", requested))
    }

    @Test
    fun anEmptySelectionDoesNotRequireAnOpenDatabase() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        val store = QuestionBankStore(QuizDatabase(driver))
        driver.close()

        assertTrue(store.questionsById("bank", emptyList()).isEmpty())
    }

    private fun question(id: String) = Question(
        id = id, type = QuestionType.SINGLE, question = "题干",
        options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A")
    )

    private fun withStore(block: (QuizDatabase, QuestionBankStore) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            QuizDatabase.Schema.create(driver)
            val database = QuizDatabase(driver)
            block(database, QuestionBankStore(database))
        } finally { driver.close() }
    }
}
