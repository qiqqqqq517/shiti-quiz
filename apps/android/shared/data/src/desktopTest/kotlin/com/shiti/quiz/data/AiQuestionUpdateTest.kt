package com.shiti.quiz.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionImage
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiQuestionUpdateTest {
    @Test
    fun changesOnlyTheSelectedQuestionAndPreservesItsOtherFieldsAndPosition() = withStore { store ->
        val original = sample().copy(
            images = listOf(QuestionImage(id = "image", localPath = "assets/diagram.png", sourceName = "图表")),
            subject = "数学", tags = listOf("人工标签"), knowledgePoints = listOf("概率"), version = 7
        )
        val neighbor = sample("neighbor").copy(question = "另一道题\n保留换行", analysis = "原解析")
        store.replaceBank("bank", "题库", "测试", listOf(original, neighbor))

        assertTrue(store.updateQuestionIfUnchanged("bank", original, original.copy(analysis = "新解析")))

        assertEquals(listOf(original.copy(analysis = "新解析", version = 8), neighbor), store.bankQuestions("bank"))
    }

    @Test
    fun refusesAnOldSuggestionAfterTheQuestionWasEdited() = withStore { store ->
        val original = sample()
        store.replaceBank("bank", "题库", "测试", listOf(original))
        assertTrue(store.updateQuestionIfUnchanged("bank", original, original.copy(question = "人工修改的题干")))
        val edited = store.bankQuestions("bank").single()

        assertFalse(store.updateQuestionIfUnchanged("bank", original, original.copy(analysis = "迟到结果")))

        assertEquals(edited, store.bankQuestions("bank").single())
    }

    @Test
    fun aRepeatedIdInAnotherBankIsNeverUpdated() = withStore { store ->
        val original = sample()
        store.replaceBank("a", "甲库", "测试", listOf(original))
        store.replaceBank("b", "乙库", "测试", listOf(original))

        assertTrue(store.updateQuestionIfUnchanged("a", original, original.copy(tags = listOf("AI建议"))))

        assertEquals(original, store.bankQuestions("b").single())
        assertEquals(listOf("AI建议"), store.bankQuestions("a").single().tags)
    }

    @Test
    fun deletedQuestionIsNotRecreatedByAnOldResult() = withStore { store ->
        val original = sample()
        store.replaceBank("bank", "题库", "测试", listOf(original))
        store.deleteBank("bank")

        assertFalse(store.updateQuestionIfUnchanged("bank", original, original.copy(analysis = "旧结果")))
        assertTrue(store.banks().isEmpty())
    }

    @Test
    fun invalidReplacementDoesNotModifyTheStoredQuestion() = withStore { store ->
        val original = sample()
        store.replaceBank("bank", "题库", "测试", listOf(original))

        assertFails { store.updateQuestionIfUnchanged("bank", original, original.copy(id = "different")) }
        assertFails { store.updateQuestionIfUnchanged("bank", original, original.copy(score = Double.NaN)) }

        assertEquals(original, store.bankQuestions("bank").single())
    }

    @Test
    fun comparesContentEvenWhenAnEditorDidNotBumpTheVersion() = withStore { store ->
        val original = sample()
        val edited = original.copy(analysis = "人工补充", knowledgePoints = listOf("人工知识点"))
        store.replaceBank("bank", "题库", "测试", listOf(edited))

        assertFalse(store.updateQuestionIfUnchanged("bank", original, original.copy(analysis = "AI旧结果")))
        assertEquals(edited, store.bankQuestions("bank").single())
    }

    private fun sample(id: String = "q") = Question(
        id = id, number = "1", type = QuestionType.SINGLE, question = "题干",
        options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A")
    )

    private fun withStore(block: (QuestionBankStore) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            QuizDatabase.Schema.create(driver)
            block(QuestionBankStore(QuizDatabase(driver)))
        } finally {
            driver.close()
        }
    }
}
