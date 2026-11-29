package com.shiti.quiz.compose.study

import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class StudyWorkspaceSnapshotTest {
    @Test fun aSingleBankReadFeedsSourcesAndContinuationWithoutRereadingTheCatalog() {
        var reads = 0
        val question = Question(id = "q", type = QuestionType.SINGLE, question = "stem")
        val banks = listOf(ContinuationBank("bank", "name", "group", listOf(question)))
        val progressReads = mutableListOf<Boolean>()
        val snapshot = loadStudyWorkspace(
            readBanks = { reads++; banks },
            readSlashed = { setOf("bank" to "q") },
            readPracticed = { setOf("bank#q") },
            readProgress = { recite -> progressReads += recite; mapOf("ALL" to if (recite) 3 else 2) },
            readSetup = { scope, available, prefer ->
                assertEquals("BANK:bank", scope)
                assertEquals(setOf("ALL", "BANK:bank", "GROUP:group"), available)
                assertEquals(true, prefer)
                StudySetup(scope)
            },
            initialBankId = "bank", launch = null,
            readFavorites = { setOf("bank" to "q") },
            readSetting = { key, fallback -> if (key == "compact_options_enabled") "true" else fallback }
        )
        assertEquals(1, reads)
        assertSame(banks, snapshot.banks)
        assertSame(question, snapshot.sources.single().question)
        assertEquals(listOf(false, true), progressReads)
        assertEquals(mapOf("ALL" to 2), snapshot.practiceProgress)
        assertEquals(mapOf("ALL" to 3), snapshot.reciteProgress)
        assertEquals(setOf("bank#q"), snapshot.slashedKeys)
        assertEquals(setOf("bank#q"), snapshot.practiced)
        assertEquals(setOf("bank" to "q"), snapshot.favorites)
        assertEquals(true, snapshot.preferences.compactOptions)
        assertEquals(false, snapshot.preferences.allowQuickEdit)
        assertEquals(true, snapshot.preferences.aiAnalysis)
    }

    @Test fun emptyBanksDoNotBecomeSelectableScopesAndExplicitLaunchKeepsItsOwnTypes() {
        val question = Question(id = "short", type = QuestionType.SHORT, question = "explain")
        val refs = listOf(StudyQuestionRef("launch-bank", "launch", "group", question))
        val snapshot = loadStudyWorkspace(
            readBanks = { listOf(ContinuationBank("empty", "empty", "unused", emptyList())) },
            readSlashed = { emptySet() }, readPracticed = { emptySet() }, readProgress = { emptyMap() },
            readSetup = { scope, available, prefer ->
                assertEquals("ALL", scope)
                assertEquals(setOf("ALL"), available)
                assertEquals(false, prefer)
                StudySetup(scope, random = true, preferUnseen = true)
            },
            initialBankId = "empty", launch = StudyLaunch(refs, "explicit")
        )
        assertEquals(setOf(QuestionType.SHORT), snapshot.setup.types)
        assertEquals("first", snapshot.setup.start)
        assertEquals(false, snapshot.setup.random)
        assertEquals(false, snapshot.setup.preferUnseen)
        assertEquals(true, snapshot.setup.allQuestions)
    }
}
