package com.shiti.quiz.data.testing

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.SettingsStore
import com.shiti.quiz.data.StudyStore
import java.io.File
import java.nio.file.Files

/** 每次调用建一个全新的内存库并建好 schema；关闭即丢弃。 */
fun withDatabase(block: (context: TestDatabase) -> Unit) {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    try {
        QuizDatabase.Schema.create(driver)
        block(TestDatabase(DatabaseFactory.create(driver)))
    } finally {
        driver.close()
    }
}

/** 需要落盘文件（备份、图片、迁移）的测试用这个，目录在 block 结束后删除。 */
fun withDatabaseDirectory(block: (context: TestDatabase, directory: File) -> Unit) {
    val directory = Files.createTempDirectory("shiti-test-").toFile()
    val driver = JdbcSqliteDriver("jdbc:sqlite:${File(directory, "quiz.sqlite").absolutePath}")
    try {
        QuizDatabase.Schema.create(driver)
        block(TestDatabase(DatabaseFactory.create(driver)), directory)
    } finally {
        driver.close()
        directory.deleteRecursively()
    }
}

class TestDatabase(val database: QuizDatabase) {
    val catalog: QuestionBankStore get() = QuestionBankStore(database)
    val study: StudyStore get() = StudyStore(database)
    val settings: SettingsStore get() = SettingsStore(database)
}
