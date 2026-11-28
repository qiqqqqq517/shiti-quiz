package com.shiti.quiz.state

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import app.cash.sqldelight.db.SqlDriver
import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** RED coverage for native quick-edit commit failures and supported analysis updates. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PracticeQuickEditPersistenceFailureTest {
    private val repository = QuizRepository
    private lateinit var context: IsolatedContext
    private var deferredInsertReached = false

    @Before
    fun setUp() {
        repository.resetForTesting()
        context = IsolatedContext(RuntimeEnvironment.getApplication())
        repository.init(context)
    }

    @After
    fun tearDown() {
        repository.resetForTesting()
        context.dispose()
    }

    @Test
    fun ordinaryQuickEditCommitFailureReturnsFalseAndKeepsOldStateThenRetrySucceeds() {
        val old = prepareUnsubmittedSessionWithWrongAndFavorite()
        val replacement = old.copy(question = "新题干", answer = listOf("B"))
        val sessionKey = repository.currentPracticeSessionKey()!!
        val storage = installOneDeferredCommitFailure()

        val saved = repository.updateCurrentPracticeQuestion(replacement)
        assertTrue("the deferred-FK failure hook must run inside this edit COMMIT", deferredInsertReached)
        assertFalse("quick edit must not report success when the real content COMMIT fails", saved)
        assertEquals("failed edit must retain the same occurrence", sessionKey, repository.currentPracticeSessionKey())
        assertOldStateInMemory(old)

        storage.afterWriteForTesting = null
        val persistedBanks = storage.values().getString("banks", "").orEmpty()
        assertTrue("failed COMMIT must leave the durable bank at the old value", persistedBanks.contains("旧题干"))
        assertFalse("failed COMMIT must not publish the replacement", persistedBanks.contains("新题干"))
        assertOldStateInMemory(old)

        assertTrue("the same edit must be retryable in the retained session", repository.updateCurrentPracticeQuestion(replacement))
        assertEquals(sessionKey, repository.currentPracticeSessionKey())
        assertTrue("successful substantive edit must clear the old answer draft", repository.selectedAnswer.isEmpty())
        assertFalse(repository.practiceDraftAnswers.containsKey(sessionKey))
        assertEquals(old.id, repository.currentPracticeQuestionForEditing()?.id)
        assertEquals(replacement.question, repository.banks.single().questions.single().question)

        repository.resetForTesting()
        repository.init(context)
        assertEquals(old.id, repository.banks.single().questions.single().id)
        assertEquals(replacement.question, repository.banks.single().questions.single().question)
    }

    @Test
    fun completeAnalysisQuickEditCommitFailureReturnsFalseAndKeepsOldState() {
        val old = prepareUnsubmittedSessionWithWrongAndFavorite()
        val storage = installOneDeferredCommitFailure()

        val saved = repository.updateCurrentPracticeQuestionAnalysis("新解析")
        assertTrue("the deferred-FK failure hook must run inside this analysis COMMIT", deferredInsertReached)
        assertFalse("analysis-only quick edit must surface a failed content COMMIT", saved)
        assertOldStateInMemory(old)

        storage.afterWriteForTesting = null
        val persistedBanks = storage.values().getString("banks", "").orEmpty()
        assertTrue("failed analysis COMMIT must leave the durable bank at the old value", persistedBanks.contains("旧解析"))
        assertFalse("failed analysis COMMIT must not publish the replacement", persistedBanks.contains("新解析"))
        repository.resetForTesting()
        repository.init(context)
        assertOldStateAfterRestart(old)
    }

    @Test
    fun submittedQuestionAnalysisFailureRestoresResultsAndRetryKeepsTheOriginalGrade() {
        seedBank()
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("B", multiple = false)
        assertFalse(repository.submitPracticeQuestion()!!.correct)
        assertTrue(repository.toggleCurrentPracticeFavorite(context))
        val old = repository.currentPracticeQuestion()!!
        val sessionKey = repository.currentPracticeSessionKey()!!
        val oldResult = repository.practiceAnswerResults[sessionKey]!!
        val oldLastResult = repository.practiceLastResult!!
        val storage = installOneDeferredCommitFailure()

        assertFalse(repository.updateCurrentPracticeQuestionAnalysis("已交题的新解析"))
        assertTrue("the submitted-analysis failure must reach the real COMMIT hook", deferredInsertReached)
        assertEquals(old, repository.currentPracticeQuestion())
        assertEquals(old, repository.banks.single().questions.single())
        assertEquals(old, repository.wrongBook.single().question)
        assertEquals(old, repository.favoriteQuestions.single().question)
        assertEquals(oldResult, repository.practiceAnswerResults[sessionKey])
        assertEquals(oldLastResult, repository.practiceLastResult)
        assertEquals(listOf("B"), repository.selectedAnswer)

        storage.afterWriteForTesting = null
        assertTrue("analysis-only saving must remain available for submitted questions", repository.updateCurrentPracticeQuestionAnalysis("已交题的新解析"))
        assertEquals(sessionKey, repository.currentPracticeSessionKey())
        assertEquals(oldResult.userAnswer, repository.practiceAnswerResults[sessionKey]?.userAnswer)
        assertEquals(oldResult.correct, repository.practiceAnswerResults[sessionKey]?.correct)
        assertEquals("已交题的新解析", repository.practiceLastResult?.question?.analysis)
        assertTrue(repository.endPracticeSession())
        repository.resetForTesting()
        repository.init(context)
        val stored = repository.studyRecords.single().questionResults.single()
        assertEquals(listOf("B"), stored.userAnswer)
        assertFalse(stored.correct)
        assertEquals("已交题的新解析", stored.question.analysis)
    }

    private fun prepareUnsubmittedSessionWithWrongAndFavorite(): Question {
        seedBank()
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("B", multiple = false)
        assertFalse(repository.submitPracticeQuestion()!!.correct)
        assertTrue(repository.endPracticeSession())

        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        assertTrue(repository.toggleCurrentPracticeFavorite(context))
        repository.toggleAnswer("B", multiple = false)
        return repository.currentPracticeQuestionForEditing()!!
    }

    private fun seedBank() {
        repository.importBank(context, "快速编辑失败库", listOf(
            Question(
                id = "quick-edit-question",
                type = QuestionType.SINGLE,
                question = "旧题干",
                answer = listOf("A"),
                options = listOf(Option("A", "甲"), Option("B", "乙")),
                analysis = "旧解析"
            )
        ))
        repository.setPracticeQuickEditEnabled(context, true)
    }

    private fun assertOldStateInMemory(old: Question) {
        assertEquals(old, repository.currentPracticeQuestion())
        assertEquals(old, repository.currentPracticeQuestionForEditing())
        assertEquals(old, repository.banks.single().questions.single())
        assertEquals(old, repository.wrongBook.single().question)
        assertEquals(old, repository.favoriteQuestions.single().question)
        assertEquals(listOf("B"), repository.selectedAnswer)
        assertEquals(listOf("B"), repository.practiceDraftAnswers[repository.currentPracticeSessionKey()!!])
    }

    private fun assertOldStateAfterRestart(old: Question) {
        assertEquals(old, repository.banks.single().questions.single())
        assertEquals(old, repository.wrongBook.single().question)
        assertEquals(old, repository.favoriteQuestions.single().question)
    }

    private fun installOneDeferredCommitFailure(): AndroidQuizStorage {
        val storage = AndroidQuizStorage.open(context)
        check(storage.flush()) { "pre-existing content writes must be drained before installing the failure hook" }
        deferredInsertReached = false
        val driver = AndroidQuizStorage::class.java.getDeclaredField("driver").run {
            isAccessible = true
            get(storage) as SqlDriver
        }
        val suffix = UUID.randomUUID().toString().replace("-", "")
        val parent = "quick_edit_parent_$suffix"
        val child = "quick_edit_child_$suffix"
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        driver.execute(null, "CREATE TABLE $parent (id INTEGER PRIMARY KEY)", 0)
        driver.execute(null, "CREATE TABLE $child (parent_id INTEGER REFERENCES $parent(id) DEFERRABLE INITIALLY DEFERRED)", 0)
        var failNext = true
        storage.afterWriteForTesting = { _ ->
            if (failNext) {
                failNext = false
                driver.execute(null, "INSERT INTO $child VALUES (404)", 0)
                deferredInsertReached = true
            }
        }
        return storage
    }

    private class IsolatedContext(base: Context) : ContextWrapper(base) {
        private val namespace = "quick_edit_failure_" + UUID.randomUUID().toString()
        private val preferences = base.getSharedPreferences(namespace, MODE_PRIVATE)
        private val root = Files.createTempDirectory("shiti-quick-edit-").toFile()

        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            if (name == "shiti_quiz_native") preferences
            else super.getSharedPreferences("$namespace-$name", mode)

        fun dispose() {
            root.canonicalFile.deleteRecursively()
        }
    }
}
