package com.shiti.quiz.compose.home

import com.shiti.quiz.compose.testutil.RecordingSqlDriver
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.CanonicalStateStore
import com.shiti.quiz.data.DesktopDatabaseDriverFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuestionPayloadCodec
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.core.study.StudyRecordSummary
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.util.Calendar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeSnapshotTest {
    private fun question(id: String, text: String = id) = Question(
        id = id, type = QuestionType.SINGLE, question = text, answer = listOf("A"))

    private fun withDatabase(block: (QuizDatabase, MutableList<String>) -> Unit) {
        val directory = Files.createTempDirectory("shiti-home-snapshot-").toFile()
        val native = DesktopDatabaseDriverFactory(File(directory, "quiz.sqlite")).createDriver()
        val driver = RecordingSqlDriver(native)
        try { block(DatabaseFactory.create(driver), driver.queries) }
        finally { native.close(); directory.deleteRecursively() }
    }

    @Test
    fun todayCountChangesAcrossMidnightWithoutReloadingRecordSummaries() {
        val beforeMidnight = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 22, 23, 59, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val afterMidnight = beforeMidnight + 120_000
        val first = StudyRecordSummary("first", null, "记录", "练习", 3, 2, beforeMidnight)
        val records = listOf(first, first.copy(id = "second", total = 4, timestamp = afterMidnight),
            first.copy(id = "exam", total = 50, source = "考试", timestamp = afterMidnight))

        assertEquals(3, todayLearnedCount(records, beforeMidnight))
        assertEquals(4, todayLearnedCount(records, afterMidnight))
    }

    @Test
    fun disabledSmartReviewCountsBanksAndTodayWithoutReadingQuestionPayloads() = withDatabase { database, statements ->
        val catalog = QuestionBankStore(database)
        val study = StudyStore(database)
        catalog.replaceBank("first", "甲", "分组", listOf(question("one"), question("two")))
        catalog.replaceBank("second", "乙", "分组", listOf(question("one")))
        catalog.replaceBank("empty", "空题库", "分组", emptyList())
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 22, 12, 0, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val yesterday = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        study.saveRecord(StudyRecord(id = "old", timestamp = yesterday, total = 90))
        study.saveRecord(StudyRecord(id = "exam", timestamp = now, source = "考试", total = 100))
        study.saveRecord(StudyRecord(id = "today", timestamp = now + 1, source = "收藏练习", total = 4))
        study.saveRecord(StudyRecord(id = "practice", timestamp = now + 2, total = 3))
        study.toggleFavorite(StudyQuestionRef("first", "甲", question = question("one")))
        study.recordSubmission(StudyQuestionRef("first", "甲", question = question("one")), listOf("B"))
        statements.clear()

        val snapshot = loadHomeSnapshot(database, now)

        assertEquals(mapOf("first" to 2L, "second" to 1L, "empty" to 0L), snapshot.questionCounts)
        assertEquals(3L, snapshot.totalQuestionCount)
        assertEquals(7, snapshot.todayLearnedCount)
        assertEquals(1, snapshot.wrongCount)
        assertEquals(1, snapshot.favoriteCount)
        assertEquals(listOf("practice", "today", "exam", "old"), snapshot.records.map { it.id })
        assertTrue(snapshot.dueRefs.isEmpty())
        assertTrue(statements.none { it.contains("question_json", ignoreCase = true) },
            "仅显示首页统计时不应查询题目正文")
    }

    @Test
    fun smartReviewLoadsCurrentCandidatesInReviewOrderAndKeepsBankIdentity() = withDatabase { database, statements ->
        val catalog = QuestionBankStore(database)
        val study = StudyStore(database)
        catalog.replaceBank("first", "新甲库", "新甲组", listOf(question("same", "甲库当前题"), question("slashed")))
        catalog.replaceBank("second", "乙库", "乙组", listOf(question("same", "乙库当前题"), question("future")))
        study.setSetting("wrong_book_smart_review_enabled", "true")
        fun wrong(bank: String, id: String, due: Long) = JSONObject()
            .put("bankId", bank).put("bankName", "历史库名")
            .put("question", QuestionPayloadCodec.encodeBackup(question(id, "历史题干")))
            .put("nextReviewAt", due).put("status", "未掌握")
        // These fixtures describe current learning state, not a legacy migration. Write
        // through the same canonical boundary as restore so normalized rows stay authoritative.
        CanonicalStateStore(database).save(null, mapOf("wrong_book" to JSONArray()
            .put(wrong("first", "same", 20)).put(wrong("second", "same", 10))
            .put(wrong("first", "deleted", 1)).put(wrong("missing-bank", "same", 1))
            .put(wrong("first", "slashed", 1)).put(wrong("second", "future", 200)).toString()))
        study.setSlashed("first", "slashed", true)
        statements.clear()

        val snapshot = loadHomeSnapshot(database, now = 100)

        assertEquals(listOf("second" to "same", "first" to "same"), snapshot.dueRefs.map { it.bankId to it.question.id })
        assertEquals(listOf("乙库当前题", "甲库当前题"), snapshot.dueRefs.map { it.question.question })
        assertEquals("新甲库", snapshot.dueRefs.last().bankName)
        assertEquals("新甲组", snapshot.dueRefs.last().groupName)
        val payloadQueries = statements.filter { it.contains("question_json", ignoreCase = true) }
        assertEquals(2, payloadQueries.size)
        assertTrue(payloadQueries.all { it.contains(" IN ", ignoreCase = true) },
            "今日复习应只读取候选 ID，不能回退为全库读取")
    }

    @Test
    fun reloadingAfterQuestionAndBankEditsUpdatesCountsAndReviewReferences() = withDatabase { database, _ ->
        val catalog = QuestionBankStore(database)
        val study = StudyStore(database)
        val original = question("one", "旧题干")
        catalog.replaceBank("bank", "旧库名", "旧组", listOf(original, question("two")))
        study.setSetting("wrong_book_smart_review_enabled", "true")
        CanonicalStateStore(database).save(null, mapOf("wrong_book" to JSONArray().put(JSONObject()
            .put("bankId", "bank").put("bankName", "旧库名")
            .put("question", QuestionPayloadCodec.encodeBackup(original))).toString()))
        assertEquals(2L, loadHomeSnapshot(database).totalQuestionCount)

        catalog.replaceBank("bank", "新库名", "新组", listOf(original.copy(question = "新题干")))
        val changed = loadHomeSnapshot(database)
        assertEquals(1L, changed.totalQuestionCount)
        assertEquals("新题干", changed.dueRefs.single().question.question)
        assertEquals("新库名", changed.dueRefs.single().bankName)
        catalog.deleteBank("bank")
        val deleted = loadHomeSnapshot(database)
        assertTrue(deleted.banks.isEmpty())
        assertEquals(0L, deleted.totalQuestionCount)
        assertTrue(deleted.dueRefs.isEmpty())
    }
}
