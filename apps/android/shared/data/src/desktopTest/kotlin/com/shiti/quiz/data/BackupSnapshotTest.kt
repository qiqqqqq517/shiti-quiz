package com.shiti.quiz.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackupSnapshotTest {
    @Test fun jsonAndZipKeepOneDatabaseVersionDuringConcurrentEditing() {
        for (zipFormat in listOf(false, true)) {
            val root = Files.createTempDirectory("shiti-snapshot-test-").toFile()
            val file = File(root, "quiz.sqlite")
            val native = DesktopDatabaseDriverFactory(file).createDriver()
            native.execute(null, "PRAGMA journal_mode=WAL", 0)
            val writerDriver = DesktopDatabaseDriverFactory(file).createDriver()
            val bankRead = CountDownLatch(1)
            val continueExport = CountDownLatch(1)
            val armed = AtomicBoolean(false)
            val driver = object : SqlDriver by native {
                override fun <R> executeQuery(
                    identifier: Int?, sql: String, mapper: (SqlCursor) -> QueryResult<R>,
                    parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?
                ): QueryResult<R> {
                    val result = native.executeQuery(identifier, sql, mapper, parameters, binders)
                    if (sql.contains(" FROM question_bank ORDER BY name") && armed.compareAndSet(true, false)) {
                        bankRead.countDown()
                        check(continueExport.await(10, TimeUnit.SECONDS)) { "未能继续备份测试" }
                    }
                    return result
                }
            }
            val exported = AtomicReference<ByteArray>()
            val failure = AtomicReference<Throwable>()
            var worker: Thread? = null
            try {
                val writerDatabase = DatabaseFactory.create(writerDriver)
                val catalog = QuestionBankStore(writerDatabase)
                val study = StudyStore(writerDatabase)
                fun writeVersion(value: String) = writerDatabase.transaction {
                    catalog.replaceBank("b", value, "group", listOf(Question(id = "q", type = QuestionType.SHORT, question = value)))
                    study.setSetting("snapshot_test", value)
                }
                writeVersion("before")
                armed.set(true)
                worker = thread(name = "test-backup-reader") {
                    try {
                        val codec = BackupCodec(DatabaseFactory.create(driver), File(root, "assets"))
                        exported.set(if (zipFormat) codec.exportZip() else codec.exportJson().toByteArray())
                    } catch (error: Throwable) { failure.set(error) }
                }
                assertTrue(bankRead.await(10, TimeUnit.SECONDS), "备份已开始读取题库")
                writeVersion("after")
                continueExport.countDown()
                worker.join(10_000)
                assertTrue(!worker.isAlive, "备份应完成")
                failure.get()?.let { throw it }
                val json = if (zipFormat) ZipInputStream(exported.get().inputStream()).use {
                    check(it.nextEntry.name == "backup.json")
                    JSONObject(it.readBytes().toString(Charsets.UTF_8))
                } else JSONObject(exported.get().toString(Charsets.UTF_8))
                val bank = json.getJSONArray("banks").getJSONObject(0)
                assertEquals("before", bank.getString("name"))
                assertEquals("before", bank.getJSONArray("questions").getJSONObject(0).getString("question"))
                assertEquals("before", json.getJSONObject("settings").getString("snapshot_test"))
                assertEquals("after", catalog.banks().single().name)
            } finally {
                continueExport.countDown()
                worker?.join(10_000)
                writerDriver.close()
                native.close()
                root.deleteRecursively()
            }
        }
    }
}
