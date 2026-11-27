package com.shiti.quiz.state

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.shiti.quiz.data.AndroidQuizStorage
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import java.io.File
import java.lang.reflect.Proxy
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class QuizRepositorySettingsPersistenceTest {
    private val repository = QuizRepository
    private lateinit var context: RecordingPreferencesContext
    private val contentKeys = setOf(
        "banks", "wrong_book", "favorite_questions", "slashed_questions", "study_records",
        "practice_sequential_progress", "practice_recite_sequential_progress", "exam_session_draft"
    )

    @Before
    fun initialize() {
        repository.resetForTesting()
        context = RecordingPreferencesContext(RuntimeEnvironment.getApplication())
        repository.init(context)
        seedContent()
        context.clearWrites()
    }

    @After
    fun reset() {
        repository.resetForTesting()
        if (::context.isInitialized) context.dispose()
    }

    @Test
    fun lightweightSettingsNeverTraverseQuestionsRewriteContentOrCommitLegacyPreferences() {
        val bank = repository.banks.single()
        val questions = ReadCountingList(bank.questions)
        repository.banks[0] = bank.copy(questions = questions)
        questions.reads = 0

        settingChanges().forEach { setting ->
            context.clearWrites()
            setting.change()
            context.primary.values() // Flush the settings queue before inspecting persisted writes.

            assertEquals("${setting.name} must not read every question", 0, questions.reads)
            assertTrue("${setting.name} wrote content keys: ${context.writtenKeys}",
                context.writtenKeys.intersect(contentKeys).isEmpty())
            assertFalse("${setting.name} must not clear preferences", context.cleared)
            assertEquals("${setting.name} must not synchronously commit app preferences", 0, context.commits)
            assertTrue("${setting.name} should be saved in SQLite", context.databaseCommits > 0)
            assertEquals(setting.name, setting.expected, setting.read())
        }
    }

    @Test
    fun appearancePracticeExamReviewAndAiSettingsReloadWithTheirOriginalValues() {
        val changes = settingChanges()
        changes.forEach { it.change() }

        repository.resetForTesting()
        repository.init(context)

        changes.forEach { assertEquals("${it.name} after reload", it.expected, it.read()) }
        assertEquals("custom", repository.aiProvider)
        assertEquals("http://127.0.0.1:11434/v1", repository.aiApiBaseUrl)
        assertEquals("local-test-model", repository.aiModelName)
        assertEquals("", repository.aiApiKey)
        assertTrue(repository.isAiConfigured())
        assertEquals(setOf(QuestionType.SINGLE, QuestionType.BLANK), repository.preferredPracticeTypes())
        assertEquals("3", repository.preferredExamTypeCountTexts(mapOf(QuestionType.SINGLE to 10))[QuestionType.SINGLE])
        assertEquals("2.5", repository.preferredExamTypeScoreTexts()[QuestionType.SINGLE])
        assertEquals("ALL", repository.rememberedWrongBookFilter)
        assertEquals("WRONG_COUNT", repository.rememberedWrongBookSort)
        assertEquals(setOf(QuestionType.SINGLE, QuestionType.BLANK), repository.rememberedWrongBookTypes())
    }

    @Test
    fun changingSettingsLeavesNormalizedLearningRowsUntouchedAndRestoresLearningData() {
        // The canonical write normalizes whitespace once; settings must preserve the resulting row payloads verbatim.
        val original = contentKeys.filterNot { it == "exam_session_draft" || it == "banks" }.associateWith { key ->
            " \n${context.primary.values().getString(key, if (key.endsWith("progress")) "{}" else "[]")}\n "
        }
        assertTrue(context.primary.commit(original))
        val bankBefore = context.primary.values().getString("banks")
        val queries = context.primary.databaseForTesting.learningStateQueries
        val collectionBefore = queries.selectLearningCollections().executeAsList()
        val entriesBefore = original.keys.associateWith { queries.selectLearningEntries(it).executeAsList() }
        val progressBefore = original.keys.associateWith { queries.selectLearningProgress(it).executeAsList() }
        val canonicalBefore = original.keys.associateWith { context.primary.values().getString(it, null) }
        context.clearWrites()
        settingChanges().forEach { it.change() }
        context.primary.values() // A durability barrier for all queued settings.

        canonicalBefore.forEach { (key, value) -> assertEquals("saved $key must remain untouched", value, context.primary.values().getString(key, null)) }
        assertEquals(collectionBefore, queries.selectLearningCollections().executeAsList())
        entriesBefore.forEach { (key, rows) -> assertEquals("entry payloads/positions for $key", rows, queries.selectLearningEntries(key).executeAsList()) }
        progressBefore.forEach { (key, rows) -> assertEquals("progress rows for $key", rows, queries.selectLearningProgress(key).executeAsList()) }
        assertTrue("settings writes must not include learning content", context.writtenKeys.intersect(contentKeys).isEmpty())
        assertEquals(bankBefore, context.primary.values().getString("banks"))
        repository.resetForTesting()
        repository.init(context)

        val bank = repository.banks.single()
        assertEquals(3, bank.questions.size)
        assertEquals("q-1", repository.wrongBook.single().question.id)
        assertEquals("q-1", repository.favoriteQuestions.single().question.id)
        assertEquals("q-3", repository.slashedQuestions.single().questionKey)
        assertEquals("saved-record", repository.studyRecords.single().id)
        assertEquals(1, repository.practiceSequentialProgress["BANK:${bank.id}"])
        assertEquals(2, repository.sequentialPracticeProgressValue("BANK:${bank.id}", reciteMode = true))
    }

    @Test
    fun contentEditsAndLaterSettingsBothSurviveReload() {
        val bank = repository.banks.single()
        repository.setDarkThemeEnabled(context, true)
        repository.setQuestionFontSizeMode(context, "small")
        val changed = bank.questions.first().copy(question = "修改后的题干", analysis = "保留的新解析")

        context.clearWrites()
        assertTrue(repository.updateQuestion(context, bank.id, changed))
        assertTrue("content edits must commit to SQLite", context.databaseCommits > 0)
        assertEquals("content edits must update normalized question rows", "修改后的题干",
            context.primary.values().banks!!.single().questions.first().question)
        assertEquals("content edits must not commit legacy preferences", 0, context.commits)
        repository.setDarkThemeEnabled(context, false)
        repository.setQuestionFontSizeMode(context, "large")
        repository.setPracticeAutoNextEnabled(context, true)

        repository.resetForTesting()
        repository.init(context)

        assertFalse(repository.darkThemeEnabled)
        assertEquals("large", repository.questionFontSizeMode)
        assertTrue(repository.practiceAutoNextEnabled)
        assertEquals("修改后的题干", repository.banks.single().questions.first().question)
        assertEquals("保留的新解析", repository.banks.single().questions.first().analysis)
        assertEquals("saved-record", repository.studyRecords.single().id)
    }

    private fun seedContent() {
        val questions = (1..3).map { index -> Question(
            id = "q-$index", type = QuestionType.SINGLE, question = "题目 $index",
            options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A")
        ) }
        repository.importBank(context, "设置保存回归题库", questions)
        val bank = repository.banks.single()
        repository.wrongBook += WrongQuestionEntry(bank.id, bank.name, questions.first(), lastAnswer = listOf("B"), timestamp = 1_000L)
        repository.favoriteQuestions += FavoriteQuestionEntry(bank.id, bank.name, questions.first(), 1_000L)
        repository.slashedQuestions += SlashedQuestionEntry(bank.id, "q-3", 1_000L)
        repository.studyRecords += StudyRecord(
            id = "saved-record", bankId = bank.id, bankName = bank.name, source = "练习", title = "已有学习记录",
            total = 1, correct = 0, timestamp = 1_000L,
            questionResults = listOf(StudyQuestionResult(questions.first(), listOf("B"), correct = false, answerText = "A"))
        )
        repository.practiceSequentialProgress["BANK:${bank.id}"] = 1
        assertTrue(repository.renameBank(context, bank.id, "保留题库"))
        assertTrue(context.primary.commit(mapOf("practice_recite_sequential_progress" to "{\"BANK:${bank.id}\":2}")))
        repository.resetForTesting()
        repository.init(context)
    }

    private data class SettingChange(val name: String, val expected: Any, val read: () -> Any, val change: () -> Unit)

    private fun settingChanges(): List<SettingChange> = listOf(
        SettingChange("theme", true, { repository.darkThemeEnabled }) { repository.setDarkThemeEnabled(context, true) },
        SettingChange("splash", false, { repository.startupSplashEnabled }) { repository.setStartupSplashEnabled(context, false) },
        SettingChange("animation", false, { repository.cardAnimationEnabled }) { repository.setCardAnimationEnabled(context, false) },
        SettingChange("mascot", true, { repository.shitiModeEnabled }) { repository.setShitiModeEnabled(context, true) },
        SettingChange("tablet navigation", true, { repository.tabletSideNavigationEnabled }) { repository.setTabletSideNavigationEnabled(context, true) },
        SettingChange("phone ink", true, { repository.phoneInkAnnotationsEnabled }) { repository.setPhoneInkAnnotationsEnabled(context, true) },
        SettingChange("question font", "large", { repository.questionFontSizeMode }) { repository.setQuestionFontSizeMode(context, "large") },
        SettingChange("option font", "small", { repository.optionFontSizeMode }) { repository.setOptionFontSizeMode(context, "small") },
        SettingChange("compact options", true, { repository.compactOptionsEnabled }) { repository.setCompactOptionsEnabled(context, true) },
        SettingChange("require submission", true, { repository.practiceNextRequiresResult }) { repository.setPracticeNextRequiresResult(context, true) },
        SettingChange("swipe navigation", false, { repository.swipeNavigationEnabled }) { repository.setSwipeNavigationEnabled(context, false) },
        SettingChange("automatic submission", false, { repository.practiceAutoSubmitEnabled }) { repository.setPracticeAutoSubmitEnabled(context, false) },
        SettingChange("automatic next", true, { repository.practiceAutoNextEnabled }) { repository.setPracticeAutoNextEnabled(context, true) },
        SettingChange("batch automatic next", true, { repository.practiceBatchAutoNextEnabled }) { repository.setPracticeBatchAutoNextEnabled(context, true) },
        SettingChange("inline settings", true, { repository.practiceInlineAnswerSettingsEnabled }) { repository.setPracticeInlineAnswerSettingsEnabled(context, true) },
        SettingChange("recite", true, { repository.practiceReciteModeEnabled }) { repository.setPracticeReciteModeEnabled(context, true) },
        SettingChange("slash", true, { repository.practiceSlashEnabled }) { repository.setPracticeSlashEnabled(context, true) },
        SettingChange("quick edit", true, { repository.practiceQuickEditEnabled }) { repository.setPracticeQuickEditEnabled(context, true) },
        SettingChange("shuffle options", true, { repository.practiceOptionShuffleEnabled }) { repository.setPracticeOptionShuffleEnabled(context, true) },
        SettingChange("prefer unseen", true, { repository.practicePreferUnseenEnabled }) { repository.setPracticePreferUnseenEnabled(context, true) },
        SettingChange("screen reader", true, { repository.screenReaderAssistEnabled }) { repository.setScreenReaderAssistEnabled(context, true) },
        SettingChange("exam automatic next", true, { repository.examAutoNextEnabled }) { repository.setExamAutoNextEnabled(context, true) },
        SettingChange("exam shuffle", true, { repository.examOptionShuffleEnabled }) { repository.setExamOptionShuffleEnabled(context, true) },
        SettingChange("smart review", true, { repository.wrongBookSmartReviewEnabled }) { repository.setWrongBookSmartReviewEnabled(context, true) },
        SettingChange("review scope", QuizRepository.WRONG_BOOK_SCOPE_CURRENT_BANK, { repository.wrongBookScopeMode }) { repository.setWrongBookScopeMode(context, QuizRepository.WRONG_BOOK_SCOPE_CURRENT_BANK) },
        SettingChange("advanced review", false, { repository.wrongBookAdvancedReviewSettingsEnabled }) { repository.setWrongBookAdvancedReviewSettingsEnabled(context, false) },
        SettingChange("batch mode", QuizRepository.PRACTICE_MODE_BATCH, { repository.preferredPracticeMode }) { repository.setPreferredPracticeMode(context, QuizRepository.PRACTICE_MODE_BATCH) },
        SettingChange("custom batch size", 7, { repository.preferredPracticeBatchCustomSize }) { repository.setPreferredPracticeBatchSize(context, "custom", 7) },
        SettingChange("practice defaults", 17, { repository.preferredPracticeCustomQuestionCount }) {
            repository.rememberPracticeSettings(context, "custom", 17, "ordered", setOf(QuestionType.SINGLE, QuestionType.BLANK))
        },
        SettingChange("exam defaults", 45, { repository.preferredExamDurationMinutes }) {
            repository.rememberExamSettings(context, "custom", 12, 45, "custom", mapOf(QuestionType.SINGLE to "3"), mapOf(QuestionType.SINGLE to "2.5"))
        },
        SettingChange("remember practice", false, { repository.rememberPracticeSettingsEnabled }) { repository.setRememberPracticeSettingsEnabled(context, false) },
        SettingChange("remember exam", false, { repository.rememberExamSettingsEnabled }) { repository.setRememberExamSettingsEnabled(context, false) },
        SettingChange("remember review", true, { repository.rememberWrongBookStateEnabled }) { repository.setRememberWrongBookStateEnabled(context, true) },
        SettingChange("review defaults", 7, { repository.rememberedWrongBookCustomCount }) {
            repository.rememberWrongBookState(context, "all", "ALL", "WRONG_COUNT", setOf(QuestionType.SINGLE, QuestionType.BLANK), "CUSTOM", 7)
        },
        SettingChange("AI interface", "local-test-model", { repository.aiModelName }) {
            assertTrue(repository.setAiInterfaceConfig(context, "custom", "http://127.0.0.1:11434/v1", "", "local-test-model"))
        },
        SettingChange("AI refactor", true, { repository.aiRefactorEnabled }) { repository.setAiRefactorEnabled(context, true) },
        SettingChange("AI review", true, { repository.aiReviewEnabled }) { repository.setAiReviewEnabled(context, true) },
        SettingChange("AI analysis", true, { repository.aiAnalysisEnabled }) { repository.setAiAnalysisEnabled(context, true) },
        SettingChange("AI answer", true, { repository.aiAnswerEnabled }) { repository.setAiAnswerEnabled(context, true) },
        SettingChange("AI single analysis", true, { repository.aiSingleQuestionAnalysisEnabled }) { repository.setAiSingleQuestionAnalysisEnabled(context, true) },
        SettingChange("AI missing answer reference", true, { repository.aiMissingAnswerReferenceEnabled }) { repository.setAiMissingAnswerReferenceEnabled(context, true) },
        SettingChange("AI anomaly filter", false, { repository.aiOnlyAnomaly }) { repository.setAiOnlyAnomaly(context, false) },
        SettingChange("AI confirmation", false, { repository.aiRequireConfirm }) { repository.setAiRequireConfirm(context, false) },
        SettingChange("AI limits", 90, { repository.aiTimeoutSeconds }) { repository.setAiProcessingLimits(context, 8, 90) },
        SettingChange("AI input limit", 12_000, { repository.aiRefactorMaxChars }) { repository.setAiRefactorMaxChars(context, 12_000) }
    )

    private class ReadCountingList<T>(private val values: List<T>) : AbstractList<T>() {
        var reads = 0
        override val size: Int get() { reads++; return values.size }
        override fun get(index: Int): T { reads++; return values[index] }
    }

    private class RecordingPreferencesContext(base: Context) : ContextWrapper(base) {
        private val namespace = "settings_persistence_${UUID.randomUUID()}"
        val storage: SharedPreferences = base.getSharedPreferences(namespace, MODE_PRIVATE)
        // Keep the SQLite path below Windows sqlite4java's path limit.
        private val filesRoot = Files.createTempDirectory("shiti-").toFile()
        val primary get() = AndroidQuizStorage.open(this)
        val writtenKeys = linkedSetOf<String>()
        var databaseCommits = 0
        var commits = 0
        var applies = 0
        var cleared = false

        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = File(filesRoot, "files").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(filesRoot, "no_backup").apply { mkdirs() }
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            if (name != "shiti_quiz_native") return super.getSharedPreferences("${namespace}_$name", mode)
            return object : SharedPreferences by storage {
                override fun edit(): SharedPreferences.Editor {
                    val editor = storage.edit()
                    val type = SharedPreferences.Editor::class.java
                    return Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
                        when {
                            method.name.startsWith("put") || method.name == "remove" -> writtenKeys += args!![0] as String
                            method.name == "clear" -> cleared = true
                            method.name == "commit" -> commits++
                            method.name == "apply" -> applies++
                        }
                        val result = method.invoke(editor, *(args ?: emptyArray<Any>()))
                        if (result === editor) proxy else result
                    } as SharedPreferences.Editor
                }
            }
        }

        fun clearWrites() {
            primary.values()
            primary.beforeCommitForTesting = { values ->
                writtenKeys += values.keys
                databaseCommits++
            }
            databaseCommits = 0
            writtenKeys.clear()
            commits = 0
            applies = 0
            cleared = false
        }

        fun dispose() {
            val resolved = filesRoot.canonicalFile
            check(resolved.parentFile == File(System.getProperty("java.io.tmpdir")).canonicalFile &&
                resolved.name.startsWith("shiti-"))
            resolved.deleteRecursively()
        }
    }
}
