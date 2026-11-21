package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupCancellationTest {
    @Test fun cancellationDuringAssetPreparationKeepsLocalDataAndRemovesOnlyStagedFiles() = fixture { database, codec, assets, bytes ->
        val existing = File(assets, "keep.txt").apply { writeText("keep") }
        var enteredCommit = false
        assertFailsWith<CancellationException> {
            codec.restore(bytes, true, checkCancelled = {
                if (assets.walkTopDown().any { it.isFile && it != existing }) throw CancellationException("测试取消")
            }, beforeCommit = { enteredCommit = true })
        }
        assertFalse(enteredCommit)
        assertEquals(listOf("local"), QuestionBankStore(database).banks().map { it.id })
        assertEquals(listOf(existing), assets.listFiles()!!.toList())
        assertEquals("keep", existing.readText())
    }

    @Test fun commitBoundaryIsCalledOnceAndNoCancellationCheckRunsAfterIt() = fixture { database, codec, _, bytes ->
        var enteredCommit = false
        var commitCount = 0
        codec.restore(bytes, true, checkCancelled = {
            assertFalse(enteredCommit, "提交开始后应由事务完整提交或回滚")
        }, beforeCommit = { enteredCommit = true; commitCount++ })
        assertEquals(1, commitCount)
        assertEquals(listOf("incoming"), QuestionBankStore(database).banks().map { it.id })
        assertTrue(File(QuestionBankStore(database).bankQuestions("incoming").first().images.single().localPath).isFile)
    }

    private fun fixture(action: (QuizDatabase, BackupCodec, File, ByteArray) -> Unit) {
        val root = Files.createTempDirectory("shiti-restore-cancel-").toFile()
        val sourceDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val targetDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            QuizDatabase.Schema.create(sourceDriver)
            QuizDatabase.Schema.create(targetDriver)
            val sourceDatabase = DatabaseFactory.create(sourceDriver)
            val targetDatabase = DatabaseFactory.create(targetDriver)
            val image = File(root, "source.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val first = Question(id = "first", type = QuestionType.SHORT, question = "一", images = listOf(QuestionImage(id = "image", localPath = image.absolutePath)))
            val second = Question(id = "second", type = QuestionType.SHORT, question = "二")
            QuestionBankStore(sourceDatabase).replaceBank("incoming", "导入", "分组", listOf(first, second))
            QuestionBankStore(targetDatabase).replaceBank("local", "保留", "分组", emptyList())
            val bytes = BackupCodec(sourceDatabase, root).exportZip()
            val assets = File(root, "target-assets").apply { mkdirs() }
            action(targetDatabase, BackupCodec(targetDatabase, assets), assets, bytes)
        } finally {
            sourceDriver.close()
            targetDriver.close()
            root.deleteRecursively()
        }
    }
}
