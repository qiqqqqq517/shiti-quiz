package com.shiti.quiz.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.cash.sqldelight.db.SqlDriver

public class AndroidDatabaseDriverFactory(
    private val context: Context,
    private val databaseName: String = DATABASE_NAME
) {
    public fun createDriver(): SqlDriver = AndroidSqliteDriver(
        schema = QuizDatabase.Schema,
        context = context,
        name = databaseName
    )

    private companion object {
        const val DATABASE_NAME = "shiti-quiz.db"
    }
}
