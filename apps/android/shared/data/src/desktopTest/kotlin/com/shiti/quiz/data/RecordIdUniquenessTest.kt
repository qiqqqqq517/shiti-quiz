package com.shiti.quiz.data

import com.shiti.quiz.data.testing.withDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 学习记录 ID 的写入幂等由 insertRecord 的 hasRecord 拦截；schema 层再加唯一索引兜底（方案任务 A3）。 */
class RecordIdUniquenessTest {
    @Test
    fun duplicateRecordIdAcrossOrdinalsIsRejectedByInsertRecord() = withDatabase { ctx ->
        val learning = NormalizedStudyState(ctx.database)
        assertTrue(learning.insertRecord(StudyRecord(id = "dup", title = "第一次")))
        assertFalse(learning.insertRecord(StudyRecord(id = "dup", title = "第二次")))
        assertEquals(1, ctx.study.records().size)
        assertEquals("第一次", ctx.study.records().single().title)
    }

    /** A3 停止点回归：历史库/归档里同一 ID 写成多行时，saveArray 必须改名保留全部行，不得静默覆盖。 */
    @Test
    fun saveArrayRepairsDuplicateRecordIdsInsteadOfSilentlyOverwriting() = withDatabase { ctx ->
        val duplicate = """
            [{"id":"dup","title":"第一次","total":3,"correct":2,"timestamp":100},
             {"id":"dup","title":"第二次","total":2,"correct":1,"timestamp":200}]
        """.trimIndent()
        NormalizedStudyState(ctx.database).saveArray(StudyStateCodec.RECORDS, org.json.JSONArray(duplicate))

        val records = ctx.study.records()
        assertEquals(2, records.size)
        assertEquals(2, records.map { it.id }.distinct().size, "两次解析得到的记录 ID 必须唯一（唯一索引兜底）")
        assertEquals(listOf("第一次", "第二次"), records.sortedBy { it.timestamp }.map { it.title })
    }
}
