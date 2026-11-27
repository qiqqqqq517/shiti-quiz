package com.shiti.quiz.data

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/** Keeps existing database/query objects usable after an Android COMMIT failure. */
internal class RecoverableAndroidSqlDriver(private val createDriver: () -> SqlDriver) : SqlDriver {
    @Volatile private var delegate = createDriver()
    @Volatile private var recoveryFailure: Throwable? = null
    @Volatile private var closed = false
    private val listenerLock = Any()
    private val listeners = linkedMapOf<String, MutableSet<Query.Listener>>()

    private fun activeDriver(): SqlDriver {
        check(!closed) { "本地数据库连接已关闭。" }
        recoveryFailure?.let { throw IllegalStateException("本地数据库连接恢复失败，请重新打开应用后重试。", it) }
        return delegate
    }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?
    ): QueryResult<R> = activeDriver().executeQuery(identifier, sql, mapper, parameters, binders)

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?
    ): QueryResult<Long> = activeDriver().execute(identifier, sql, parameters, binders)

    override fun newTransaction(): QueryResult<Transacter.Transaction> = activeDriver().newTransaction()

    override fun currentTransaction(): Transacter.Transaction? = activeDriver().currentTransaction()

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) {
        synchronized(listenerLock) {
            activeDriver().addListener(*queryKeys, listener = listener)
            queryKeys.forEach { key -> listeners.getOrPut(key) { linkedSetOf() }.add(listener) }
        }
    }

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) {
        synchronized(listenerLock) {
            queryKeys.forEach { key ->
                listeners[key]?.let { registered ->
                    registered.remove(listener)
                    if (registered.isEmpty()) listeners.remove(key)
                }
            }
            if (!closed && recoveryFailure == null) delegate.removeListener(*queryKeys, listener = listener)
        }
    }

    override fun notifyListeners(vararg queryKeys: String) = activeDriver().notifyListeners(*queryKeys)

    private fun readForeignKeysPolicy(driver: SqlDriver): Boolean = driver.executeQuery(
        null, "PRAGMA foreign_keys", { cursor ->
            check(cursor.next().value) { "无法读取本地数据库外键配置。" }
            val enabled = checkNotNull(cursor.getLong(0)) { "本地数据库外键配置为空。" }
            check(enabled == 0L || enabled == 1L) { "本地数据库外键配置无效。" }
            QueryResult.Value(enabled == 1L)
        }, 0
    ).value

    /** Only the serialized storage writer may call this, after the failed transaction unwinds. */
    fun recoverAfterTransactionFailure(originalError: Throwable) {
        synchronized(listenerLock) {
            if (closed || recoveryFailure != null) return
            try {
                // Normal body/hook failures already rolled back and cleared the driver transaction.
                if (delegate.currentTransaction() == null) return
                // Android has popped its transaction stack, but SQLDelight 2.0.2 has not cleared
                // its ThreadLocal. Close the native connection to roll back, then replace both.
                recoveryFailure = originalError
                val foreignKeysEnabled = readForeignKeysPolicy(delegate)
                delegate.close()
                delegate = createDriver()
                // AndroidSqliteDriver opens lazily; verify the replacement before allowing reuse.
                delegate.executeQuery(null, "SELECT 1", { cursor ->
                    check(cursor.next().value) { "无法重新打开本地数据库连接。" }
                    QueryResult.Value(Unit)
                }, 0).value
                // Preserve the connection policy, without carrying over transaction-scoped flags.
                val foreignKeyPragma = if (foreignKeysEnabled) "PRAGMA foreign_keys = ON" else "PRAGMA foreign_keys = OFF"
                delegate.execute(null, foreignKeyPragma, 0).value
                check(readForeignKeysPolicy(delegate) == foreignKeysEnabled) { "无法恢复本地数据库外键配置。" }
                listeners.forEach { (key, registered) ->
                    registered.forEach { listener -> delegate.addListener(key, listener = listener) }
                }
                recoveryFailure = null
            } catch (recoveryError: Throwable) {
                // Keep the failed connection inaccessible even if close, inspect or reopen failed.
                recoveryFailure = originalError
                if (recoveryError !== originalError) originalError.addSuppressed(recoveryError)
            }
        }
    }

    override fun close() {
        synchronized(listenerLock) {
            if (closed) return
            closed = true
            try {
                delegate.close()
            } finally {
                listeners.clear()
            }
        }
    }
}
