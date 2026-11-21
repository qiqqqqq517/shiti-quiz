package com.shiti.quiz.compose.catalog

import com.shiti.quiz.compose.testutil.RecordingSqlDriver
import com.shiti.quiz.data.DesktopDatabaseDriverFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CatalogSnapshotTest {
    @Test
    fun bankOverviewUsesCountsWithoutReadingQuestionPayloads() = withCatalog { database, catalog, driver ->
        catalog.replaceBank("first", "甲库", "基础", listOf(question("one"), question("two")))
        catalog.replaceBank("second", "乙库", "提高", listOf(question("one")))
        catalog.replaceBank("empty", "空库", "基础", emptyList())
        driver.queries.clear()

        val snapshot = loadCatalogSnapshot(database, CatalogScope())

        assertEquals(mapOf("first" to 2L, "second" to 1L, "empty" to 0L), snapshot.questionCounts)
        assertTrue(snapshot.refs.isEmpty(), "只显示题库卡片时不应持有全部题目")
        assertTrue(payloadQueries(driver).isEmpty(), "计数不应读取完整题目")
    }

    @Test
    fun openingOneBankLoadsOnlyItsQuestionsInStoredOrder() = withCatalog { database, catalog, driver ->
        val questions = listOf(question("second"), question("first"))
        catalog.replaceBank("first", "甲库", "基础", questions)
        catalog.replaceBank("second", "乙库", "提高", listOf(question("first").copy(question = "其他题库")))
        driver.queries.clear()

        val snapshot = loadCatalogSnapshot(database, CatalogScope(bankId = "first", showQuestions = true))

        assertEquals(questions, snapshot.refs.map { it.question })
        assertTrue(snapshot.refs.all { it.bankId == "first" })
        assertEquals(1, payloadQueries(driver).size, "打开单库不应读取其他库")
    }

    @Test
    fun groupSearchAndAiToolsReadOnlyTheNeededBankOnce() = withCatalog { database, catalog, driver ->
        val question = question("shared")
        catalog.replaceBank("first", "甲库", "基础", listOf(question))
        catalog.replaceBank("second", "乙库", "提高", listOf(question.copy(question = "乙题")))
        driver.queries.clear()

        val grouped = loadCatalogSnapshot(database, CatalogScope(group = "基础", showQuestions = true, aiBankId = "first"))

        assertEquals(listOf("first"), grouped.refs.map { it.bankId })
        assertEquals(listOf(question), grouped.aiQuestions)
        assertEquals(1, payloadQueries(driver).size, "同一库的搜索和 AI 工具共用一次读取")
        driver.queries.clear()
        val aiOnly = loadCatalogSnapshot(database, CatalogScope(aiBankId = "second"))
        assertTrue(aiOnly.refs.isEmpty())
        assertEquals("乙题", aiOnly.aiQuestions.single().question)
        assertEquals(1, payloadQueries(driver).size)
    }

    @Test
    fun refreshingSnapshotsUsesCurrentCountsNamesQuestionsAndFavoriteKeys() = withCatalog { database, catalog, _ ->
        val question = question("same")
        catalog.replaceBank("first", "甲库", "基础", listOf(question))
        catalog.replaceBank("second", "乙库", "提高", listOf(question))
        val study = StudyStore(database)
        study.toggleFavorite(StudyQuestionRef("second", "乙库", question = question))
        val scope = CatalogScope(showQuestions = true)
        val before = loadCatalogSnapshot(database, scope)
        assertEquals(setOf("second" to "same"), before.favoriteKeys)

        catalog.updateBankInfo("first", "新名称", "新分组")
        catalog.updateQuestion("first", question.copy(question = "已编辑题干"))
        study.toggleFavorite(StudyQuestionRef("first", "新名称", question = question))
        val after = loadCatalogSnapshot(database, scope)
        val current = after.refs.single { it.bankId == "first" }
        assertEquals("新名称", current.bankName)
        assertEquals("新分组", current.groupName)
        assertEquals("已编辑题干", current.question.question)
        assertEquals(setOf("first" to "same", "second" to "same"), after.favoriteKeys)
        assertEquals("题干", before.refs.single { it.bankId == "first" }.question.question)
        catalog.deleteBank("first")
        val deleted = loadCatalogSnapshot(database, scope)
        assertEquals(mapOf("second" to 1L), deleted.questionCounts)
        assertEquals(listOf("second"), deleted.refs.map { it.bankId })
    }

    @Test
    fun searchPreservesEveryExistingFieldAndCaseInsensitiveTrimmedMatching() {
        val ref = StudyQuestionRef("bank", "BankName", "GroupName", question("q").copy(
            number = "Number-12", question = "StemText", analysis = "AnalysisText", category = "CategoryText",
            tags = listOf("TagOne", "TagTwo"), answer = listOf("AnswerOne", "AnswerTwo"),
            options = listOf(Option("A", "OptionOne"), Option("B", "OptionTwo")),
            source = "not-searchable-source"
        ))
        val index = CatalogQuestionIndex(listOf(ref))

        listOf("bankname", "groupname", "stemtext", "number-12", "analysistext", "categorytext",
            "tagone tagtwo", "answerone answertwo", "optionone optiontwo").forEach { term ->
            assertEquals(listOf(ref), index.filter(null, "  $term  "), "未保留搜索字段：$term")
        }
        assertEquals(listOf(ref), index.filter(null, " \n\t "))
        assertTrue(index.filter(null, "not-searchable-source").isEmpty())
        assertTrue(index.filter(null, "BankName GroupName").isEmpty(), "不同搜索字段不能拼接产生额外命中")
        assertTrue(index.filter(QuestionType.BLANK, "stemtext").isEmpty())
        assertEquals(listOf(ref), index.filter(QuestionType.SINGLE, "stemtext"))
    }

    @Test
    fun searchRetainsBankIdentityAndDoesNotQueryAgainWhenOnlyFiltersChange() = withCatalog { database, catalog, driver ->
        catalog.replaceBank("first", "甲库", "基础", listOf(question("same"), question("blank").copy(type = QuestionType.BLANK)))
        catalog.replaceBank("second", "乙库", "基础", listOf(question("same")))
        val snapshot = loadCatalogSnapshot(database, CatalogScope(showQuestions = true))
        val index = CatalogQuestionIndex(snapshot.refs)
        driver.queries.clear()

        assertEquals(setOf("first" to "same", "second" to "same"), index.filter(QuestionType.SINGLE, "题干")
            .map { it.bankId to it.question.id }.toSet())
        assertEquals(listOf("blank"), index.filter(QuestionType.BLANK, "").map { it.question.id })
        assertTrue(index.filter(null, "不存在").isEmpty())
        assertTrue(driver.queries.isEmpty(), "更改搜索词和题型不应重新查询数据库")
    }

    private fun question(id: String) = Question(id = id, number = id, type = QuestionType.SINGLE,
        question = "题干", options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"))

    private fun payloadQueries(driver: RecordingSqlDriver) = driver.queries.filter { it.contains("question_json") }

    private fun withCatalog(block: (QuizDatabase, QuestionBankStore, RecordingSqlDriver) -> Unit) {
        val directory = Files.createTempDirectory("shiti-catalog-snapshot-").toFile()
        val driver = RecordingSqlDriver(DesktopDatabaseDriverFactory(File(directory, "quiz.sqlite")).createDriver())
        try {
            val database = QuizDatabase(driver)
            block(database, QuestionBankStore(database), driver)
        } finally { driver.close(); directory.deleteRecursively() }
    }
}
