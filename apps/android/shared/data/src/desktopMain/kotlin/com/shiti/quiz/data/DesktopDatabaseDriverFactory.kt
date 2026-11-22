package com.shiti.quiz.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File

public class DesktopDatabaseDriverFactory(private val databaseFile: File) {
    public fun createDriver(): SqlDriver {
        databaseFile.absoluteFile.parentFile?.mkdirs()
        return JdbcSqliteDriver(
            url = "jdbc:sqlite:${databaseFile.absolutePath}",
            schema = QuizDatabase.Schema
        )
    }
}
