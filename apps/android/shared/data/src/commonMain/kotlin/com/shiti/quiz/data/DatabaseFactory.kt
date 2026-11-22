package com.shiti.quiz.data

import app.cash.sqldelight.db.SqlDriver

/** Creates the shared typed database from a platform-specific SQLDelight driver. */
public object DatabaseFactory {
    public fun create(driver: SqlDriver): QuizDatabase = QuizDatabase(driver)
}
