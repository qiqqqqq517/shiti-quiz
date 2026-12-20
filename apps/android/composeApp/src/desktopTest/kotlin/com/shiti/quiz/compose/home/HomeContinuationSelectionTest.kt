package com.shiti.quiz.compose.home

import com.shiti.quiz.compose.study.PRACTICE_CONTINUATION_KEY
import com.shiti.quiz.compose.study.PracticeContinuation
import com.shiti.quiz.compose.study.StudyMode
import com.shiti.quiz.data.BackupCodec
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.DesktopDatabaseDriverFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeContinuationSelectionTest {
    @Test fun newestValidMetadataWinsEvenWhenAnotherScopeWasWrittenLast() = withDatabase { database, store ->
        val first = PracticeContinuation("BANK:a", setOf(QuestionType.SINGLE), StudyMode.RECITE,
            1, 2, false, 2, savedAt = 2000)
        val second = first.copy(scope = "BANK:b", mode = StudyMode.BATCH, savedAt = 1000)
        store.saveProgressWithMetadata("BANK:a", 1, true, PRACTICE_CONTINUATION_KEY, first.encode())
        store.saveProgressWithMetadata("BANK:b", 1, false, PRACTICE_CONTINUATION_KEY, second.encode())

        assertEquals(first, loadHomeSnapshot(database).resumableProgress)
        store.setSlashed("a", "q1", true)
        store.setSlashed("a", "q2", true)
        assertEquals(second, loadHomeSnapshot(database).resumableProgress)
    }

    @Test fun explicitCurrentScopeNeverRestoresAnotherBankOrGroup() = withDatabase { database, store ->
        val first = PracticeContinuation("BANK:a", setOf(QuestionType.SINGLE), StudyMode.INSTANT,
            1, 2, false, 2, savedAt = 2000)
        val second = first.copy(scope = "BANK:b", savedAt = 1000)
        store.saveProgressWithMetadata("BANK:b", 1, false, PRACTICE_CONTINUATION_KEY, second.encode())
        store.saveProgressWithMetadata("BANK:a", 1, false, PRACTICE_CONTINUATION_KEY, first.encode())
        store.setSetting("desktop.practice.scope", "BANK:b")
        assertEquals(second, loadHomeSnapshot(database).resumableProgress)
        store.setSetting("desktop.practice.scope", "GROUP:missing:group")
        assertNull(loadHomeSnapshot(database).resumableProgress)
    }

    @Test fun legacyProgressOutsideExplicitCurrentScopeIsNotPresentedAsCurrent() = withDatabase { database, store ->
        store.saveProgress("FILTER:SINGLE:BANK:a", 1, recite = true)
        store.setSetting("desktop.practice.scope", "BANK:b")
        assertNull(loadHomeSnapshot(database).resumableProgress)
    }

    @Test fun legacySelectionSkipsInvalidOrOutsideScopeCandidatesBeforeChoosing() = withDatabase { database, store ->
        store.saveProgress("FILTER:SINGLE:BANK:a", 99, recite = true)
        store.saveProgress("FILTER:SINGLE:BANK:b", 1, recite = true)
        assertEquals("BANK:b", loadHomeSnapshot(database).resumableProgress?.scope)
        store.saveProgress("FILTER:SINGLE:BANK:a", 1, recite = true)
        store.setSetting("desktop.practice.scope", "BANK:b")
        assertEquals("BANK:b", loadHomeSnapshot(database).resumableProgress?.scope)
    }

    @Test fun staleMetadataThatDisagreesWithCanonicalProgressIsNotResumed() = withDatabase { database, store ->
        val stale = PracticeContinuation("BANK:a", setOf(QuestionType.SINGLE), StudyMode.INSTANT,
            2, 3, false, 3, savedAt = 2000)
        store.setSetting(PRACTICE_CONTINUATION_KEY, stale.encode())
        store.saveProgress("BANK:a", 1, recite = false)
        assertEquals(1, loadHomeSnapshot(database).resumableProgress?.nextIndex)

        store.saveProgress("BANK:a", 0, recite = false)
        assertNull(loadHomeSnapshot(database).resumableProgress)
    }

    @Test fun clearingLearningDataDoesNotResurrectStaleContinuationMetadata() = withDatabase { database, store ->
        val saved = PracticeContinuation("BANK:a", setOf(QuestionType.SINGLE), StudyMode.INSTANT,
            1, 2, false, 2, savedAt = 2000)
        store.saveProgressWithMetadata("BANK:a", 1, false, PRACTICE_CONTINUATION_KEY, saved.encode())
        assertEquals(saved, loadHomeSnapshot(database).resumableProgress)

        store.clearLearningData()
        assertNull(loadHomeSnapshot(database).resumableProgress)
    }

    @Test fun partialBackupWithoutSettingsClearsStaleContinuationMetadataBeforeHomeSnapshot() = withDatabase { database, store ->
        val stale = PracticeContinuation("BANK:a", setOf(QuestionType.SINGLE), StudyMode.INSTANT,
            2, 3, false, 3, savedAt = 5000)
        store.saveProgressWithMetadata("BANK:a", 2, false, PRACTICE_CONTINUATION_KEY, stale.encode())

        val assetRoot = Files.createTempDirectory("shiti-home-c4-backup-").toFile()
        try {
            val backupJson = """
                {"banks":[
                  {"id":"a","name":"同名库","groupName":"组:A:B","questions":[
                    {"id":"q1","type":"SINGLE","question":"题1","answer":["A"]},
                    {"id":"q2","type":"SINGLE","question":"题2","answer":["A"]},
                    {"id":"q3","type":"SINGLE","question":"题3","answer":["A"]}
                  ]},
                  {"id":"b","name":"同名库","groupName":"组:A:B","questions":[
                    {"id":"q1","type":"SINGLE","question":"题1","answer":["A"]},
                    {"id":"q2","type":"SINGLE","question":"题2","answer":["A"]},
                    {"id":"q3","type":"SINGLE","question":"题3","answer":["A"]}
                  ]}
                ],"practiceSequentialProgress":{"BANK:b":2}}
            """.trimIndent().toByteArray()
            BackupCodec(database, assetRoot).restore(backupJson, replace = true)

            val resumed = loadHomeSnapshot(database).resumableProgress
            assertEquals("BANK:b", resumed?.scope)
            assertEquals(2, resumed?.nextIndex)
            assertNull(resumed?.savedAt)
        } finally { assetRoot.deleteRecursively() }
    }

    @Test fun clearingLearningDataThenRebuildingBanksDoesNotResurrectStaleContinuationMetadata() = withDatabase { database, store ->
        val stale = PracticeContinuation("BANK:a", setOf(QuestionType.SINGLE), StudyMode.INSTANT,
            2, 3, false, 3, savedAt = 5000)
        store.saveProgressWithMetadata("BANK:a", 2, false, PRACTICE_CONTINUATION_KEY, stale.encode())

        store.clearLearningData()
        val catalog = QuestionBankStore(database)
        val questions = (1..3).map { Question(id = "q$it", type = QuestionType.SINGLE, question = "题$it", answer = listOf("A")) }
        catalog.replaceBank("a", "同名库", "组:A:B", questions)
        catalog.replaceBank("b", "同名库", "组:A:B", questions)
        store.saveProgress("BANK:b", 1, recite = false)

        val resumed = loadHomeSnapshot(database).resumableProgress
        assertEquals("BANK:b", resumed?.scope)
        assertEquals(1, resumed?.nextIndex)
    }

    private fun withDatabase(block: (QuizDatabase, StudyStore) -> Unit) {
        val directory = Files.createTempDirectory("shiti-continuation-select-").toFile()
        val driver = DesktopDatabaseDriverFactory(File(directory, "quiz.sqlite")).createDriver()
        try {
            val database = DatabaseFactory.create(driver)
            val catalog = QuestionBankStore(database)
            val questions = (1..3).map { Question(id = "q$it", type = QuestionType.SINGLE, question = "题$it", answer = listOf("A")) }
            catalog.replaceBank("a", "同名库", "组:A:B", questions)
            catalog.replaceBank("b", "同名库", "组:A:B", questions)
            block(database, StudyStore(database))
        } finally { driver.close(); directory.deleteRecursively() }
    }
}
