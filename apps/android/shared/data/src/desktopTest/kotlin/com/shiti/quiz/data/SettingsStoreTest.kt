package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SettingsStoreTest {
    private fun withDatabase(block: (QuizDatabase, SettingsStore) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        try {
            val database = DatabaseFactory.create(driver)
            block(database, SettingsStore(database))
        } finally {
            driver.close()
        }
    }

    @Test
    fun replacingSettingsPreservesOtherSettingsQuestionsAndLearningContent() = withDatabase { database, settings ->
        val catalog = QuestionBankStore(database)
        val question = Question(id = "question", type = QuestionType.SHORT, question = "原题", answer = listOf("答案"))
        catalog.replaceBank("bank", "原题库", "分组", listOf(question))
        val retained = mapOf(
            "wrong_book" to "[{\"retained\":true}]",
            "favorite_questions" to "[]",
            "study_records" to "[{\"id\":\"record\"}]",
            "practice_sequential_progress" to "{\"BANK:bank\":3}",
            ANDROID_SNAPSHOT_GENERATION_STATE_KEY to "42",
            "ai_api_key" to "existing-credential"
        )
        retained.forEach { (key, value) -> database.quizDatabaseQueries.insertLegacyState(key, value) }
        settings.set("desktop_theme_mode", "dark")
        settings.set("dark_theme_enabled", "false")

        settings.replace(
            setOf("dark_theme_enabled", "question_font_size_mode"),
            mapOf("dark_theme_enabled" to "true", "question_font_size_mode" to "large")
        )

        assertEquals("true", settings.value("dark_theme_enabled"))
        assertEquals("large", settings.value("question_font_size_mode"))
        assertEquals("dark", settings.value("desktop_theme_mode"))
        assertEquals(listOf(question), catalog.bankQuestions("bank"))
        assertEquals("原题库", catalog.banks().single().name)
        retained.forEach { (key, value) -> assertEquals(value, settings.value(key), key) }
    }

    @Test
    fun missingValuesRemoveOnlyKeysWithinTheSpecifiedScope() = withDatabase { database, settings ->
        settings.set("dark_theme_enabled", "true")
        settings.set("question_font_size_mode", "large")
        settings.set("desktop_theme_mode", "light")

        settings.replace(setOf("dark_theme_enabled", "question_font_size_mode"), mapOf("dark_theme_enabled" to "false"))

        assertEquals("false", settings.value("dark_theme_enabled"))
        assertNull(database.quizDatabaseQueries.selectLegacyStateValue("question_font_size_mode").executeAsOneOrNull())
        assertEquals("default", settings.value("question_font_size_mode", "default"))
        assertEquals("light", settings.value("desktop_theme_mode"))
        settings.replace(emptySet(), emptyMap())
        assertEquals("light", settings.value("desktop_theme_mode"))
    }

    @Test
    fun invalidBatchKeysAreRejectedBeforeAnySettingChanges() = withDatabase { database, settings ->
        val disallowed = StudyStateCodec.contentKeys + listOf(
            "ai_api_key", "webdav_password", "access_token", "client_secret", "credential", "__internal", "", " "
        )
        disallowed.forEach { invalid ->
            settings.set("dark_theme_enabled", "old")
            database.quizDatabaseQueries.insertLegacyState("question_font_size_mode", "large")
            val before = database.quizDatabaseQueries.selectAllLegacyState().executeAsList()

            assertFailsWith<IllegalArgumentException>(invalid) {
                settings.replace(
                    linkedSetOf("dark_theme_enabled", "question_font_size_mode", invalid),
                    linkedMapOf("dark_theme_enabled" to "new", invalid to "not-allowed")
                )
            }

            assertEquals(before, database.quizDatabaseQueries.selectAllLegacyState().executeAsList(), invalid)
        }
    }

    @Test
    fun valuesOutsideTheReplacementScopeCannotPartiallyApply() = withDatabase { _, settings ->
        settings.set("dark_theme_enabled", "old")

        assertFailsWith<IllegalArgumentException> {
            settings.replace(setOf("dark_theme_enabled"), linkedMapOf("dark_theme_enabled" to "new", "desktop_theme_mode" to "dark"))
        }
        assertFailsWith<IllegalArgumentException> {
            settings.replace(setOf("dark_theme_enabled"), linkedMapOf("dark_theme_enabled" to "new", "api_key" to "secret"))
        }

        assertEquals(mapOf("dark_theme_enabled" to "old"), settings.all())
    }

    @Test
    fun singleSettingWritesKeepTheExistingProtectionRules() = withDatabase { _, settings ->
        listOf("banks", "wrong_book", "api_key", "__android_snapshot_generation", " ").forEach { invalid ->
            assertFailsWith<IllegalArgumentException> { settings.set(invalid, "blocked") }
        }
        assertEquals(emptyMap(), settings.all())
    }

    @Test
    fun studyStoreAndSettingsStoreShareValuesAndSafeExportRules() = withDatabase { database, settings ->
        val study = StudyStore(database)
        study.setSetting("desktop_theme_mode", "dark")
        assertEquals("dark", settings.value("desktop_theme_mode"))
        settings.replace(setOf("dark_theme_enabled"), mapOf("dark_theme_enabled" to "true"))
        assertEquals("true", StudyStore(database).setting("dark_theme_enabled"))
        assertEquals("fallback", study.setting("missing", "fallback"))
        database.quizDatabaseQueries.insertLegacyState("banks", "[]")
        database.quizDatabaseQueries.insertLegacyState("__android_snapshot_generation", "4")
        database.quizDatabaseQueries.insertLegacyState("api_key", "existing-secret")

        val expected = mapOf("desktop_theme_mode" to "dark", "dark_theme_enabled" to "true")
        assertEquals(expected, settings.all())
        assertEquals(expected, study.safeSettings())
        assertEquals("existing-secret", study.setting("api_key"))
    }
}
