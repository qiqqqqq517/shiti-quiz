package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 学习记录 ID 的写入幂等由 insertRecord 的 hasRecord 拦截；schema 层再加唯一索引兜底（方案任务 A3）。 */
class RecordIdUniquenessTest {
    @Test
    fun duplicateRecordIdAcrossOrdinalsIsRejectedByInsertRecord() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        try {
            val database = DatabaseFactory.create(driver)
            val learning = NormalizedStudyState(database)
            assertTrue(learning.insertRecord(StudyRecord(id = "dup", title = "第一次")))
            assertFalse(learning.insertRecord(StudyRecord(id = "dup", title = "第二次")))
            assertEquals(1, StudyStore(database).records().size)
            assertEquals("第一次", StudyStore(database).records().single().title)
        } finally {
            driver.close()
        }
    }
}
