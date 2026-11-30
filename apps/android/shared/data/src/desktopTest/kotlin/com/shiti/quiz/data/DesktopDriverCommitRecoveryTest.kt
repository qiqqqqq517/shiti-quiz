package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.JdbcDriver
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Exercises the factory's actual driver; no fixture code repairs its transaction state. */
class DesktopDriverCommitRecoveryTest {
    @Test
    fun failedDeferredCommitCanRetryProgressThroughTheProductionDriver() {
        val directory = Files.createTempDirectory("shiti-production-commit-recovery-").toFile()
        val file = File(directory, "quiz.sqlite")
        val driver = DesktopDatabaseDriverFactory(file).createDriver()
        var fixtureConnection: Connection? = null
        var observer: app.cash.sqldelight.db.SqlDriver? = null
        try {
            val database = DatabaseFactory.create(driver)
            val study = StudyStore(database)
            study.saveProgressWithMetadata(SCOPE, 0, false, METADATA_KEY, BEFORE)

            // A separate factory-created driver witnesses committed file contents, never the
            // original connection's pending writes. Typed queries here have no migration writes.
            val observerDriver = DesktopDatabaseDriverFactory(file).createDriver()
            observer = observerDriver
            val observerDatabase = DatabaseFactory.create(observerDriver)
            assertEquals(0, progress(observerDatabase))
            assertEquals(BEFORE, metadata(observerDatabase))

            // File-backed JdbcSqliteDriver closes idle connections. Keep the REAL next
            // connection only long enough to enable FK checks before BEGIN; no driver override.
            val connection = assertIs<JdbcDriver>(driver).getConnection()
            fixtureConnection = connection
            connection.createStatement().use { statement ->
                statement.execute("PRAGMA foreign_keys = ON")
                statement.executeQuery("PRAGMA foreign_keys").use { rows ->
                    assertTrue(rows.next())
                    assertEquals(1, rows.getInt(1), "FIXTURE: FK checks must be enabled before BEGIN")
                }
                statement.execute("CREATE TABLE commit_recovery_parent (id INTEGER PRIMARY KEY)")
                statement.execute("""
                    CREATE TABLE commit_recovery_child (
                        parent_id INTEGER REFERENCES commit_recovery_parent(id)
                        DEFERRABLE INITIALLY DEFERRED
                    )
                """.trimIndent())
                statement.execute("""
                    CREATE TRIGGER fail_production_progress_commit
                    AFTER INSERT ON learning_progress
                    WHEN NEW.state_key = 'practice_sequential_progress'
                         AND NEW.scope_key = 'BANK:production-driver-recovery'
                    BEGIN INSERT INTO commit_recovery_child VALUES (404); END
                """.trimIndent())
            }

            var bodyCompleted = false
            var deferredRowsBeforeCommit = -1L
            val failure = assertFailsWith<SQLException> {
                database.transaction {
                    study.saveProgressWithMetadata(SCOPE, 1, false, METADATA_KEY, AFTER)
                    connection.createStatement().use { statement ->
                        statement.executeQuery("SELECT COUNT(*) FROM commit_recovery_child").use { rows ->
                            assertTrue(rows.next())
                            deferredRowsBeforeCommit = rows.getLong(1)
                        }
                    }
                    // Reaching this point proves INSERTs and the product write API succeeded;
                    // SQLite must reject the outer transaction at its real END/COMMIT.
                    bodyCompleted = true
                }
            }
            assertTrue(bodyCompleted, "FIXTURE: failure must happen at COMMIT, not in the write body")
            assertEquals(1L, deferredRowsBeforeCommit, "FIXTURE: deferred trigger INSERT must succeed")
            assertTrue(failure.message.orEmpty().contains("FOREIGN KEY constraint failed", true),
                "FIXTURE: expected a real deferred-FK COMMIT failure, got $failure")
            assertEquals(0, progress(observerDatabase), "Failed COMMIT must not publish progress to another connection")
            assertEquals(BEFORE, metadata(observerDatabase), "Failed COMMIT must not publish metadata")
            val staleTransactionAfterFailure = driver.currentTransaction() != null
            val writerProgressAfterFailure = progress(database)
            val pendingRowsAfterFailure = if (connection.isClosed) null else connection.createStatement().use { statement ->
                statement.executeQuery("SELECT COUNT(*) FROM commit_recovery_child").use { rows ->
                    assertTrue(rows.next())
                    rows.getLong(1)
                }
            }
            println("production failed COMMIT: bodyCompleted=$bodyCompleted, " +
                "deferredRowsBeforeCommit=$deferredRowsBeforeCommit, pendingRowsAfterFailure=$pendingRowsAfterFailure, " +
                "writerProgress=$writerProgressAfterFailure, committedProgress=0, " +
                "staleTransaction=$staleTransactionAfterFailure")

            // Remove only the injected fault by supplying its missing parent. This does NOT
            // ROLLBACK/COMMIT, clear SQLDelight state, set autoCommit, or reopen the writer.
            // A recovered driver can commit this statement; an unrecovered driver keeps it
            // inside the dangling transaction, which must NOT make the retry look durable.
            driver.execute(null, "INSERT OR IGNORE INTO commit_recovery_parent VALUES (404)", 0).value
            val retry = runCatching {
                study.saveProgressWithMetadata(SCOPE, 1, false, METADATA_KEY, AFTER)
            }
            assertTrue(retry.isSuccess,
                "RED[production-driver-retry]: the same product API must recover after COMMIT failure; " +
                    "staleAfterFailure=$staleTransactionAfterFailure, retryFailure=${retry.exceptionOrNull()}")

            val committedProgress = progress(observerDatabase)
            val committedMetadata = metadata(observerDatabase)
            val staleTransactionAfterRetry = driver.currentTransaction() != null
            println("production COMMIT recovery: bodyCompleted=$bodyCompleted, deferredRows=$deferredRowsBeforeCommit, " +
                "staleAfterFailure=$staleTransactionAfterFailure, retryReturned=true, " +
                "committedProgress=$committedProgress, staleAfterRetry=$staleTransactionAfterRetry")
            assertEquals(1, committedProgress,
                "RED[production-driver-retry]: saveProgressWithMetadata returned but an independent " +
                    "production connection still sees the old cursor; staleAfterFailure=" +
                    "$staleTransactionAfterFailure, staleAfterRetry=$staleTransactionAfterRetry")
            assertEquals(AFTER, committedMetadata, "The successful retry must commit progress and metadata together")
            assertNull(driver.currentTransaction(), "The successful retry must leave no SQLDelight transaction")
        } finally {
            // Cleanup is deliberately after every recovery/persistence assertion. Closing a
            // leaked raw connection here discards test data; it cannot make the retry pass.
            try {
                fixtureConnection?.let { if (!it.isClosed) it.close() }
            } finally {
                try { observer?.close() } finally {
                    driver.close()
                    directory.deleteRecursively()
                }
            }
        }
    }

    private fun progress(database: QuizDatabase): Int = database.learningStateQueries
        .selectLearningProgress("practice_sequential_progress").executeAsList()
        .single { it.scope_key == SCOPE }.value_json.toInt()

    private fun metadata(database: QuizDatabase): String? = database.quizDatabaseQueries
        .selectLegacyStateValue(METADATA_KEY).executeAsOneOrNull()

    private companion object {
        const val SCOPE = "BANK:production-driver-recovery"
        const val METADATA_KEY = "desktop_commit_recovery_metadata"
        const val BEFORE = "before-failed-commit"
        const val AFTER = "after-retried-commit"
    }
}
