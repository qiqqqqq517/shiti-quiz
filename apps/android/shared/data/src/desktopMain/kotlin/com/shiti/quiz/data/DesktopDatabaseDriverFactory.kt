package com.shiti.quiz.data

import app.cash.sqldelight.TransacterImpl
import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File

public class DesktopDatabaseDriverFactory(private val databaseFile: File) {
    public fun createDriver(): SqlDriver {
        databaseFile.absoluteFile.parentFile?.mkdirs()
        return JdbcSqliteDriver(
            url = "jdbc:sqlite:${databaseFile.absolutePath}",
            schema = TransactionalSqlSchema(QuizDatabase.Schema)
        )
    }
}

private class TransactionalSqlSchema(
    private val delegate: SqlSchema<QueryResult.Value<Unit>>
) : SqlSchema<QueryResult.Value<Unit>> {
    override val version: Long
        get() = delegate.version

    override fun create(driver: SqlDriver): QueryResult.Value<Unit> = delegate.create(driver)

    override fun migrate(
        driver: SqlDriver,
        oldVersion: Long,
        newVersion: Long,
        vararg callbacks: AfterVersion
    ): QueryResult.Value<Unit> = MigrationTransacter(driver).runInTransaction {
        val result = delegate.migrate(driver, oldVersion, newVersion, *callbacks)
        driver.execute(null, "PRAGMA user_version = $newVersion", 0).value
        result
    }
}

private class MigrationTransacter(driver: SqlDriver) : TransacterImpl(driver) {
    fun <T> runInTransaction(block: () -> T): T = transactionWithResult(false) { block() }
}
