package com.shiti.quiz.compose.study

import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.DesktopDatabaseDriverFactory
import com.shiti.quiz.data.QuestionBankStore
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.compose.home.loadHomeSnapshot
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PracticeContinuationTest {
    @Test fun metadataRoundTripPreservesScopeTypesModeAndPosition() {
        val original = PracticeContinuation("GROUP:英语", setOf(QuestionType.SINGLE, QuestionType.JUDGE),
            StudyMode.BATCH, 3, 10, false, 5)
        assertEquals(original, PracticeContinuation.decode(original.encode()))
        assertNull(PracticeContinuation.decode("{\"version\":99}"))
        assertNull(PracticeContinuation.decode("invalid"))
    }

    @Test fun homeContinuationRestoresTheExactFilteredGroupInsteadOfOpeningSetup() {
        val root = Files.createTempDirectory("shiti-continue-").toFile()
        val driver = DesktopDatabaseDriverFactory(File(root, "quiz.sqlite")).createDriver()
        try {
            val db = DatabaseFactory.create(driver)
            val catalog = QuestionBankStore(db)
            fun question(id: String, type: QuestionType = QuestionType.SINGLE) = Question(
                id = id, type = type, question = id, answer = listOf("A"))
            catalog.replaceBank("a", "甲", "组", listOf(question("same"), question("skip", QuestionType.SHORT)))
            catalog.replaceBank("b", "乙", "组", listOf(question("same"), question("last")))
            val store = StudyStore(db)
            store.saveProgress("FILTER:SINGLE:BANK:b", 1, recite = true)
            val legacy = assertNotNull(loadHomeSnapshot(db).resumableProgress)
            assertEquals("BANK:b", legacy.scope)
            assertEquals(setOf(QuestionType.SINGLE), legacy.types)
            assertEquals(StudyMode.RECITE, legacy.mode)
            assertEquals(mapOf("FILTER:SINGLE:BANK:b" to 1), store.progressSnapshot(recite = true))
            val original = PracticeContinuation("GROUP:组", setOf(QuestionType.SINGLE), StudyMode.RECITE, 1, 2, false, 10)
            store.setSetting(PRACTICE_CONTINUATION_KEY, original.encode())
            val metadata = assertNotNull(loadHomeSnapshot(db).resumableProgress)
            fun continuationBanks(): List<ContinuationBank> =
                catalog.banks().map { ContinuationBank(it.id, it.name, it.groupName, catalog.bankQuestions(it.id)) }
            fun slashed(): Set<Pair<String, String>> = store.slashed().map { it.bankId to it.questionKey }.toSet()
            val session = assertNotNull(metadata.createSession(continuationBanks(), slashed()))
            assertEquals(StudyMode.RECITE, session.mode)
            assertEquals(listOf("b" to "last", "a" to "same"), session.refs.map { it.bankId to it.question.id })
            assertEquals("GROUP", session.scopeType)
            assertEquals(0, session.index)
            catalog.deleteBank("b")
            assertNull(metadata.createSession(continuationBanks(), slashed()))
        } finally { driver.close(); root.deleteRecursively() }
    }
}
