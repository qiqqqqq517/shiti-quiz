package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.lang.reflect.InvocationTargetException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class StudyProgressContinuationTest {
    private val metadataKey = "desktop.practice.continuation.v1"

    @Test fun continuationAndProgressAreSavedTogetherWithoutChangingOtherModes() = withStorage { _, database, store ->
        store.saveProgress("BANK:a", 2)
        store.saveProgress("BANK:a", 7, recite = true)
        store.setSetting(metadataKey, "previous")
        val save = assertNotNull(saveMethod(store), "进度和续练元数据需要同一事务入口")

        save.invoke(store, "BANK:a", 3, false, metadataKey, "current")

        val reopened = StudyStore(database)
        assertEquals(3, reopened.progress("BANK:a"))
        assertEquals(7, reopened.progress("BANK:a", recite = true))
        assertEquals("current", reopened.setting(metadataKey))
    }

    @Test fun metadataWriteFailureRollsBackTheProgressWrite() = withStorage { driver, database, store ->
        store.saveProgress("FILTER:SINGLE:GROUP:a:b", 2)
        store.setSetting(metadataKey, "previous")
        driver.execute(null, """
            CREATE TRIGGER fail_continuation_save BEFORE INSERT ON legacy_state
            WHEN NEW.state_key = 'desktop.practice.continuation.v1'
            BEGIN SELECT RAISE(ABORT, 'injected continuation write failure'); END
        """.trimIndent(), 0)
        val save = assertNotNull(saveMethod(store), "进度和续练元数据需要同一事务入口")

        assertFailsWith<InvocationTargetException> {
            save.invoke(store, "FILTER:SINGLE:GROUP:a:b", 3, false, metadataKey, "current")
        }

        val reopened = StudyStore(database)
        assertEquals(2, reopened.progress("FILTER:SINGLE:GROUP:a:b"))
        assertEquals("previous", reopened.setting(metadataKey))
    }

    private fun saveMethod(store: StudyStore) = store.javaClass.methods.singleOrNull {
        it.name == "saveProgressWithMetadata" && it.parameterCount == 5
    }

    private fun withStorage(block: (JdbcSqliteDriver, QuizDatabase, StudyStore) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            QuizDatabase.Schema.create(driver)
            val database = DatabaseFactory.create(driver)
            block(driver, database, StudyStore(database))
        } finally { driver.close() }
    }
}
