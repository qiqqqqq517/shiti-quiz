package com.shiti.quiz.compose.records

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.data.testing.withDatabase
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals

class RecordsReadFailureUiTest {
    @get:Rule val ui = createComposeRule()

    @Test
    fun selectedRecordReadFailureIsVisibleAndRetryLoadsTheRecord() = withDatabase { ctx ->
        val database = ctx.database
        val expected = StudyRecord(id = "detail-retry", title = "可重试的记录", timestamp = 1_000)
        StudyStore(database).saveRecord(expected)
        val attempts = AtomicInteger()
        val reader = GetStudyRecord { id ->
            assertEquals(expected.id, id)
            if (attempts.incrementAndGet() == 1) error("临时查询故障")
            expected
        }
        try {
            ui.setContent {
                MaterialTheme {
                    RecordsWorkspace(store = ctx.study, catalog = ctx.catalog, revision = 0, onStudy = {}, onChanged = {}, queries = reader)
                }
            }
            ui.onNodeWithText("逐题详情").performClick()
            ui.onNodeWithText("读取记录失败：临时查询故障").assertExists()
            ui.onNodeWithText("重新读取").performClick()
            ui.onNodeWithText("可重试的记录").assertExists()
            ui.runOnIdle { assertEquals(2, attempts.get()) }
        } finally {
            ui.waitForIdle()
        }
    }
}
