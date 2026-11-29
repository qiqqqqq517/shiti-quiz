package com.shiti.quiz.compose.records

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.shiti.quiz.application.GetStudyRecord
import com.shiti.quiz.core.study.StudyRecord
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.data.testing.withDatabase
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertNotSame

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
            waitForText("逐题详情")
            ui.onNodeWithText("逐题详情").performClick()
            waitForText("读取记录失败：临时查询故障")
            ui.onNodeWithText("读取记录失败：临时查询故障").assertExists()
            ui.onNodeWithText("重新读取").performClick()
            waitForText("仅看错题")
            ui.onNodeWithText("可重试的记录").assertExists()
            ui.runOnIdle { assertEquals(2, attempts.get()) }
        } finally {
            ui.waitForIdle()
        }
    }

    @Test
    fun sameScopeRefreshKeepsDetailControlsWhileTheReadRunsOffUi() = withDatabase { ctx ->
        val expected = StudyRecord(id = "detail-refresh", title = "刷新前的详情", timestamp = 1_000)
        ctx.study.saveRecord(expected)
        val attempts = AtomicInteger()
        val uiThread = AtomicReference<Thread>()
        val refreshStarted = CountDownLatch(1)
        val releaseRefresh = CountDownLatch(1)
        var revision by mutableIntStateOf(0)
        val reader = GetStudyRecord {
            assertNotSame(uiThread.get(), Thread.currentThread(), "单条记录查询不得阻塞 Compose UI 线程")
            if (attempts.incrementAndGet() == 1) expected else {
                refreshStarted.countDown()
                check(releaseRefresh.await(5, TimeUnit.SECONDS)) { "刷新未获释放" }
                expected.copy(title = "刷新后的详情")
            }
        }
        try {
            ui.setContent {
                MaterialTheme {
                    RecordsWorkspace(ctx.study, ctx.catalog, revision, {}, {}, reader)
                }
            }
            waitForText("逐题详情")
            ui.runOnIdle { uiThread.set(Thread.currentThread()) }
            ui.onNodeWithText("逐题详情").performClick()
            waitForText("仅看错题")
            ui.onNodeWithText("仅看错题").performClick()
            waitForText("没有答错的题目")

            ui.runOnIdle { revision += 1 }
            ui.waitUntil(5_000) { refreshStarted.count == 0L }
            ui.onNodeWithText("刷新前的详情").assertExists()
            ui.onNodeWithText("仅看错题").assertIsSelected()
            ui.onNodeWithText("没有答错的题目").assertExists()

            releaseRefresh.countDown()
            waitForText("刷新后的详情")
            ui.onNodeWithText("仅看错题").assertIsSelected()
            ui.runOnIdle { assertEquals(2, attempts.get()) }
        } finally {
            releaseRefresh.countDown()
            ui.waitForIdle()
        }
    }

    @Test
    fun returningToListIgnoresALateDetailRead() = withDatabase { ctx ->
        val expected = StudyRecord(id = "late-detail", title = "可离开的慢查询", timestamp = 1_000)
        ctx.study.saveRecord(expected)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val returned = CountDownLatch(1)
        val reader = GetStudyRecord {
            started.countDown()
            try {
                check(release.await(5, TimeUnit.SECONDS)) { "详情未获释放" }
                expected
            } finally {
                returned.countDown()
            }
        }
        try {
            ui.setContent {
                MaterialTheme { RecordsWorkspace(ctx.study, ctx.catalog, 0, {}, {}, reader) }
            }
            waitForText("逐题详情")
            ui.onNodeWithText("逐题详情").performClick()
            ui.waitUntil(5_000) { started.count == 0L }
            ui.onNodeWithText("返回列表").performClick()
            waitForText("学习记录")
            release.countDown()
            ui.waitUntil(5_000) { returned.count == 0L }
            ui.waitForIdle()

            ui.onNodeWithText("逐题详情").assertExists()
            ui.onNodeWithText("记录详情").assertDoesNotExist()
            ui.onNodeWithText("没有找到这条学习记录").assertDoesNotExist()
            ui.onAllNodesWithText("读取记录失败", substring = true).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        } finally {
            release.countDown()
            ui.waitForIdle()
        }
    }

    private fun waitForText(text: String) {
        ui.waitUntil(5_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
}
