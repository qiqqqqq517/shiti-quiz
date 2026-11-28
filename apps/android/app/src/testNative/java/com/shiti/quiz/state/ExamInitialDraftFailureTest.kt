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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** RED coverage for first-launch exam draft durability. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ExamInitialDraftFailureTest {
    private val repository = QuizRepository
    private lateinit var context: IsolatedContext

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
    fun failedInitialDraftWriteDoesNotActivateExamAndRetryStartsWithDurableDraft() {
        seedBank()
        val storage = installOneDeferredDraftCommitFailure()

        assertFalse(
            "a first exam start must fail when its initial draft COMMIT fails",
            repository.startExam(1, 10)
        )
        assertTrue("failed start must identify a persistence failure", repository.examStartPersistenceFailed)
        assertTrue("failed start must not leave an active in-memory exam", repository.examQuestions.isEmpty())
        assertFalse("failed start must not expose a submission-failed state", repository.examSubmissionFailed)
        assertFalse("failed start must not look like a finished exam", repository.examFinished)
        assertTrue("failed initial draft must not leave a partial draft", storage.values().getString("exam_session_draft").isNullOrBlank())

        storage.afterWriteForTesting = null
        assertFalse("empty type counts must remain a configuration error", repository.startExamByTypeCounts(emptyMap(), 10, emptyMap()))
        assertFalse("an empty configuration must not reuse an earlier storage error", repository.examStartPersistenceFailed)
        assertTrue("retry after storage recovery must start the same exam", repository.startExam(1, 10))
        assertFalse("a successful start must clear the earlier storage error", repository.examStartPersistenceFailed)
        assertTrue(repository.examQuestions.isNotEmpty())
        assertNotNull("successful retry must persist the active exam draft", storage.values().getString("exam_session_draft"))
    }

    private fun seedBank() {
        repository.importBank(context, "首次考试草稿失败库", listOf(
            Question(
                id = "initial-draft-question",
                type = QuestionType.SINGLE,
                question = "首次启动考试题",
                answer = listOf("A"),
                options = listOf(Option("A", "甲"), Option("B", "乙"))
            )
        ))
    }

    private fun installOneDeferredDraftCommitFailure(): AndroidQuizStorage {
        val storage = AndroidQuizStorage.open(context)
        val driver = AndroidQuizStorage::class.java.getDeclaredField("driver").run {
            isAccessible = true
            get(storage) as SqlDriver
        }
        val suffix = UUID.randomUUID().toString().replace("-", "")
        val parent = "initial_draft_parent_$suffix"
        val child = "initial_draft_child_$suffix"
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        driver.execute(null, "CREATE TABLE $parent (id INTEGER PRIMARY KEY)", 0)
        driver.execute(null, "CREATE TABLE $child (parent_id INTEGER REFERENCES $parent(id) DEFERRABLE INITIALLY DEFERRED)", 0)
        var failNext = true
        storage.afterWriteForTesting = { values ->
            if (failNext && values["exam_session_draft"] != null) {
                failNext = false
                driver.execute(null, "INSERT INTO $child VALUES (404)", 0)
            }
        }
        return storage
    }

    private class IsolatedContext(base: Context) : ContextWrapper(base) {
        private val namespace = "initial_exam_failure_" + UUID.randomUUID().toString()
        private val preferences = base.getSharedPreferences(namespace, MODE_PRIVATE)
        private val root = Files.createTempDirectory("shiti-initial-exam-").toFile()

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
