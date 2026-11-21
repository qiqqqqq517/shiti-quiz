package com.shiti.quiz.compose.testutil

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

internal class RecordingSqlDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
    val queries = mutableListOf<String>()

    override fun <R> executeQuery(
        identifier: Int?, sql: String, mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?
    ): QueryResult<R> {
        queries += sql
        return delegate.executeQuery(identifier, sql, mapper, parameters, binders)
    }
}
