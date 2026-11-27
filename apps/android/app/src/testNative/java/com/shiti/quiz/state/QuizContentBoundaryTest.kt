package com.shiti.quiz.state

import android.content.Context
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.InkPoint
import com.shiti.quiz.importer.model.InkStroke
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The extracted rules/codecs can be exercised without initializing the repository singleton. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class QuizContentBoundaryTest {
    private fun question(stem: String, id: String = "duplicate") = Question(
        id = id,
        type = QuestionType.SINGLE,
        question = stem,
        options = listOf(Option("A", "alpha"), Option("B", "beta")),
        answer = listOf("A")
    )

    @Test
    fun duplicateIdRepairPreservesTheIdentityOfEachLinkedSnapshot() {
        val first = question("first")
        val second = question("second")
        val repair = QuizContentSanitizer.sanitizeBankWithQuestionIdRepair(
            QuizBank("bank", "name", listOf(first, second))
        )
        val ids = repair.bank.questions.map { it.id }
        assertEquals(2, ids.distinct().size)
        assertNotEquals(ids.first(), ids.last())
        val favorites = QuizContentSanitizer.migrateFavoriteEntriesForQuestionIdRepair(
            listOf(FavoriteQuestionEntry("bank", "old name", second, 123L)),
            mapOf("bank" to repair)
        )
        assertEquals(ids.last(), favorites.single().question.id)
        assertEquals("second", favorites.single().question.question)
        assertEquals("name", favorites.single().bankName)
        // Repairing the catalog again is stable and never changes healthy IDs.
        assertEquals(repair.bank, QuizContentSanitizer.sanitizeBank(repair.bank))
    }

    @Test
    fun progressRepairRespectsTypeFiltersAndDropsMissingScopes() {
        val single = question("single", "single")
        val multiple = question("multiple", "multiple").copy(type = QuestionType.MULTIPLE)
        val banks = listOf(QuizBank("bank", "name", listOf(single, multiple), "group"))
        val filtered = QuizContentSanitizer.encodeSequentialProgressKey("GROUP:group", setOf(QuestionType.SINGLE))
        assertEquals(
            mapOf("BANK:bank" to 1, filtered to 0),
            QuizContentSanitizer.sanitizeSequentialProgress(
                mapOf("bank" to 100, filtered to 100, "BANK:missing" to 1, "FILTER:INVALID:BANK:bank" to 1),
                banks
            )
        )
    }

    @Test
    fun contentCodecRoundTripKeepsOrderedAnswersAndMetadata() {
        val codec = QuizContentCodec(QuizContentSanitizer::sanitizeQuestion, QuizContentSanitizer::normalizeBankGroupName)
        val ordering = question("ordering", "ordered").copy(
            type = QuestionType.ORDERING,
            answer = listOf("B", "A"),
            tags = listOf("tag"),
            knowledgePoints = listOf("point"),
            version = 4
        )
        val bank = QuizBank("bank", "name", listOf(ordering), "group")
        assertEquals(listOf(bank), codec.parseBanksJson(codec.banksToJson(listOf(bank))))
    }

    @Test
    fun wholeCardInkPreservesAnchorAndReferenceHeightInJson() {
        val codec = QuizContentCodec(QuizContentSanitizer::sanitizeQuestion, QuizContentSanitizer::normalizeBankGroupName)
        val cardInk = InkStroke(
            points = listOf(InkPoint(0.5f, 36f)),
            anchor = "",
            referenceHeightDp = 420f
        )

        val encoded = codec.questionToJson(question("whole card ink").copy(inkStrokes = listOf(cardInk)))
            .getJSONArray("inkStrokes").getJSONObject(0)

        assertTrue(encoded.has("anchor"))
        assertEquals("", encoded.getString("anchor"))
        assertEquals(420.0, encoded.getDouble("referenceHeightDp"), 0.001)
    }

    @Test
    fun independentSettingsOwnersDoNotShareStateOrSerializeCredentials() {
        fun newSettings() = QuizSettingsController(object : QuizSettingsHost {
            override var appContext: Context? = null
            override val banks: List<QuizBank> = emptyList()
            override fun reportPersistenceFailure(message: String) = error(message)
        })
        val first = newSettings()
        val second = newSettings()
        first.darkThemeEnabled = true
        first.aiApiKey = "test-only-placeholder"
        assertTrue(first.darkThemeEnabled)
        assertFalse(second.darkThemeEnabled)
        assertTrue(second.aiApiKey.isEmpty())
        assertFalse(first.settingsValues().values.contains(first.aiApiKey))
        assertFalse(first.settingsValues().keys.any { it.contains("api_key") })
    }
}
