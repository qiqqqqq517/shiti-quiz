package com.shiti.quiz.data

import app.cash.sqldelight.Query
import app.cash.sqldelight.TransacterImpl
import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.jdbc.ConnectionManager
import app.cash.sqldelight.driver.jdbc.JdbcDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File
import java.sql.Connection

public class DesktopDatabaseDriverFactory(private val databaseFile: File) {
    public fun createDriver(): SqlDriver {
        databaseFile.absoluteFile.parentFile?.mkdirs()
        return RecoverableDesktopJdbcDriver(JdbcSqliteDriver(
            url = "jdbc:sqlite:${databaseFile.absolutePath}",
            schema = TransactionalSqlSchema(QuizDatabase.Schema)
        ))
    }
}

/** Keeps SQLDelight's connection, transaction, and listener behavior, including nested transactions. */
private class RecoverableDesktopJdbcDriver(private val delegate: JdbcSqliteDriver) : JdbcDriver() {
    private val recoveryFailure = ThreadLocal<Throwable>()

    override var transaction: ConnectionManager.Transaction?
        get() = delegate.transaction
        set(value) { delegate.transaction = value }

    override fun getConnection(): Connection {
        recoveryFailure.get()?.let { throw IllegalStateException("数据库事务恢复失败，请重新打开数据库。", it) }
        return delegate.getConnection()
    }

    override fun closeConnection(connection: Connection) = delegate.closeConnection(connection)
    override fun close() = delegate.close()

    override fun Connection.beginTransaction() {
        delegate.run { this@beginTransaction.beginTransaction() }
    }

    override fun Connection.endTransaction() {
        val connection = this
        try {
            delegate.run { connection.endTransaction() }
        } catch (error: Throwable) {
            // 2.0.2 clears its transaction only after END succeeds. SQLite still has a native
            // transaction after a deferred-FK COMMIT failure; clear BOTH layers before retry.
            try {
                delegate.run { connection.rollbackTransaction() }
            } catch (rollback: Throwable) {
                error.addSuppressed(rollback)
                recoveryFailure.set(error)
            } finally {
                discardFailedConnection(connection, error)
            }
            throw error
        }
    }

    override fun Connection.rollbackTransaction() {
        val connection = this
        try {
            delegate.run { connection.rollbackTransaction() }
        } catch (error: Throwable) {
            recoveryFailure.set(error)
            discardFailedConnection(connection, error)
            throw error
        }
    }

    private fun discardFailedConnection(connection: Connection, error: Throwable) {
        // The original manager closes and removes its thread-local connection only when
        // transaction is null. Do not replace its normal connection lifecycle or listeners.
        transaction = null
        try {
            delegate.closeConnection(connection)
        } catch (close: Throwable) {
            error.addSuppressed(close)
            recoveryFailure.set(error)
        }
    }

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) =
        delegate.addListener(*queryKeys, listener = listener)
    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) =
        delegate.removeListener(*queryKeys, listener = listener)
    override fun notifyListeners(vararg queryKeys: String) = delegate.notifyListeners(*queryKeys)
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
