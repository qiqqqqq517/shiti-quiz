package com.shiti.quiz.state

import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PracticeExitAndIdentityRegressionTest {
    private val repository = QuizRepository
    private lateinit var context: PracticeProbeContext
    private var activeFault: DeferredCommitFailureFixture? = null

    @Before fun setUp() {
        repository.resetForTesting()
        context = PracticeProbeContext(RuntimeEnvironment.getApplication())
        repository.init(context)
    }

    @After fun tearDown() {
        activeFault?.storage?.afterWriteForTesting = null
        repository.resetForTesting()
        if (::context.isInitialized) context.dispose()
    }

    @Test fun ordinaryRepeatedQuestionsKeepSuccessfulExitAndDurableRecord() {
        val bank = QuizBank("ordinary", "Ordinary", listOf(single("q"), single("r")))
        seed(bank)
        repository.rememberPracticeSettings(
            context,
            types = setOf(QuestionType.SINGLE),
            practiceMode = QuizRepository.PRACTICE_MODE_BATCH,
            batchSizeMode = "custom",
            customBatchSize = 4
        )
        assertTrue(repository.startUnlimitedRandomPractice())
        assertEquals(4, repository.practiceQuestions.size)

        val answers = listOf("A", "B", "C", "D")
        answers.forEachIndexed { index, answer ->
            repository.toggleAnswer(answer, multiple = false)
            if (index < answers.lastIndex) repository.nextQuestion()
        }
        val keys = sessionKeys()
        assertEquals("ordinary repeated IDs still get one identity per session occurrence", 4, keys.distinct().size)
        assertTrue(repository.submitPracticeBatch())
        assertTrue(repository.endPracticeSessionSavingSequentialProgress())

        val record = repository.studyRecords.single()
        assertEquals(4, record.total)
        assertEquals(listOf(2, 2), record.questionResults.groupingBy { it.question.id }.eachCount().values.sorted())
        reopen()
        val durable = repository.studyRecords.single()
        assertEquals(record.id, durable.id)
        assertEquals(4, durable.total)
        assertEquals(listOf(2, 2), durable.questionResults.groupingBy { it.question.id }.eachCount().values.sorted())
    }

    @Test fun suffixLookingIdsInInitialUnlimitedBatchKeepFourAnswersAndDurableAttribution() {
        seed(QuizBank("suffix-batch", "Suffix batch", listOf(single("q"), single("q#1"))))
        repository.setRememberPracticeSettingsEnabled(context, true)
        repository.rememberPracticeSettings(
            context,
            types = setOf(QuestionType.SINGLE),
            practiceMode = QuizRepository.PRACTICE_MODE_BATCH,
            batchSizeMode = "custom",
            customBatchSize = 4
        )
        assertTrue(repository.startUnlimitedRandomPractice())
        assertEquals(4, repository.practiceCurrentBatchTotal())
        val answers = listOf("A", "B", "C", "D")
        val dispatchedIds = mutableListOf<String>()
        answers.forEachIndexed { index, answer ->
            dispatchedIds += repository.currentPracticeQuestion()!!.id
            repository.toggleAnswer(answer, multiple = false)
            if (index < answers.lastIndex) repository.nextQuestion()
        }

        assertEquals(4, sessionKeys().distinct().size)
        assertTrue(repository.submitPracticeBatch())
        assertEquals(4, repository.practiceAnsweredCount())
        assertTrue(repository.endPracticeSession())
        val record = repository.studyRecords.single()
        assertEquals(4, record.total)
        assertEquals(dispatchedIds, record.questionResults.map { it.question.id })
        assertEquals(answers, record.questionResults.map { it.userAnswer.single() })
        assertEquals(listOf(2, 2), record.questionResults.groupingBy { it.question.id }.eachCount().values.sorted())
        reopen()
        val durable = repository.studyRecords.single()
        assertEquals(record.id, durable.id)
        assertEquals(4, durable.total)
        assertEquals(dispatchedIds, durable.questionResults.map { it.question.id })
        assertEquals(answers, durable.questionResults.map { it.userAnswer.single() })
        assertEquals(listOf(2, 2), durable.questionResults.groupingBy { it.question.id }.eachCount().values.sorted())
    }

    @Test fun failedExitKeepsSessionAndRetryPersistsExactlyOneStableRecord() {
        seed(QuizBank("exit", "Exit", listOf(single("q"))))
        assertTrue(repository.startUnlimitedRandomPractice())
        assertTrue(repository.isUnlimitedRandomPractice())
        val key = repository.currentPracticeSessionKey()
        val fault = installDeferredCommitFailure(context).also { activeFault = it }

        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        val expectedRecordId = repository.studyRecords.single().id
        assertNull(fault.storage.getStudyRecord(expectedRecordId))
        assertFalse(repository.endPracticeSessionSavingSequentialProgress())
        assertTrue("failed exit must keep the unlimited queue for retry", repository.isUnlimitedRandomPractice())

        assertTrue("a failed exit must leave the original question available", repository.practiceQuestions.single().id == "q")
        assertEquals(key, repository.currentPracticeSessionKey())
        assertEquals(1, repository.practiceAnsweredCount())
        assertEquals(expectedRecordId, repository.studyRecords.single().id)
        assertTrue("both the submission and exit must reach a real failed COMMIT", fault.failedCommits >= 2)
        assertEquals(fault.failedCommits, fault.deferredInserts)
        assertNull(fault.storage.getStudyRecord(expectedRecordId))

        fault.enabled = false
        assertTrue(repository.endPracticeSessionSavingSequentialProgress())
        assertTrue(repository.practiceQuestions.isEmpty())
        assertEquals(1, repository.studyRecords.count { it.id == expectedRecordId })
        reopen()
        assertEquals(1, repository.studyRecords.size)
        assertEquals(expectedRecordId, repository.studyRecords.single().id)
        assertEquals(1, repository.studyRecords.single().total)
        assertEquals(listOf("A"), repository.studyRecords.single().questionResults.single().userAnswer)
    }

    @Test fun failedCompletionRetainsSubmittedSessionUntilSameRecordCanBeRetried() {
        assertFailedCompletionCanBeRetried(sourceSize = 2, expectedNextIndex = 0)
    }

    @Test fun failedPartialRangeCompletionRetriesToTheNextUnseenQuestion() {
        assertFailedCompletionCanBeRetried(sourceSize = 3, expectedNextIndex = 2)
    }

    @Test fun completionFaultRejectsProgressOnlyTransaction() {
        seed(QuizBank("complete", "Complete", listOf(single("q1"))))
        val fault = installCompletionFailure()
        val oldProgress = fault.storage.values().getString(KEY_PRACTICE_SEQUENTIAL_PROGRESS)
        assertFalse("the failure fixture must match a progress-only commit",
            fault.storage.commit(mapOf(KEY_PRACTICE_SEQUENTIAL_PROGRESS to "{\"BANK:complete\":2}")))
        assertEquals(1, fault.failedCommits)
        assertEquals(fault.failedCommits, fault.deferredInserts)
        assertEquals(oldProgress, fault.storage.values().getString(KEY_PRACTICE_SEQUENTIAL_PROGRESS))
    }

    private fun installCompletionFailure() = installDeferredCommitFailure(
        context,
        setOf(
            "study_records",
            KEY_PRACTICE_SEQUENTIAL_PROGRESS,
            KEY_PRACTICE_RECITE_SEQUENTIAL_PROGRESS
        )
    ).also { activeFault = it }

    private fun assertFailedCompletionCanBeRetried(sourceSize: Int, expectedNextIndex: Int) {
        seed(QuizBank("complete", "Complete", (1..sourceSize).map { single("q$it") }))
        assertTrue(repository.startSequentialPracticeSession(
            2, setOf(QuestionType.SINGLE), QuizRepository.SEQUENTIAL_START_FIRST
        ))
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        val expectedRecordId = repository.studyRecords.single().id
        val originalKeys = sessionKeys()
        assertEquals(1, repository.sequentialPracticeProgressValue("BANK:complete"))
        val fault = installCompletionFailure()

        assertFalse(repository.completePracticeSession())
        assertEquals("q1", repository.currentPracticeQuestion()?.id)
        assertEquals(originalKeys, sessionKeys())
        assertEquals(1, repository.practiceAnsweredCount())
        assertEquals(expectedRecordId, repository.studyRecords.single().id)
        assertEquals("failed completion must restore the pre-settlement cursor", 1,
            repository.sequentialPracticeProgressValue("BANK:complete"))
        assertTrue(fault.failedCommits >= 1)
        assertEquals(fault.failedCommits, fault.deferredInserts)

        fault.enabled = false
        assertTrue(repository.completePracticeSession())
        assertTrue(repository.practiceQuestions.isEmpty())
        assertEquals(1, repository.studyRecords.count { it.id == expectedRecordId })
        reopen()
        assertEquals(1, repository.studyRecords.size)
        assertEquals(expectedRecordId, repository.studyRecords.single().id)
        assertEquals(1, repository.studyRecords.single().total)
        assertEquals(expectedNextIndex, repository.sequentialPracticeProgressValue("BANK:complete"))
    }

    @Test fun failedSessionReplacementPreservesOldSessionAndRetrySettlesItOnce() {
        val bank = QuizBank("replace", "Replace", listOf(single("q1"), single("q2"), single("new")))
        seed(bank)
        assertTrue(repository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        repository.nextQuestion()

        val fault = installDeferredCommitFailure(context).also { activeFault = it }
        repository.toggleAnswer("B", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        val expectedRecordId = repository.studyRecords.single().id
        val originalKeys = sessionKeys()

        assertFalse(
            "the caller must not replace an answered session when its record COMMIT fails",
            repository.startPracticeSession(
                questionCount = 1,
                allowedTypes = setOf(QuestionType.SINGLE),
                sourceQuestions = listOf(single("new")),
                randomize = false
            )
        )
        assertEquals(listOf("q1", "q2"), repository.practiceQuestions.map { it.id })
        assertEquals(originalKeys, sessionKeys())
        assertEquals(2, repository.practiceAnsweredCount())
        assertEquals(expectedRecordId, repository.studyRecords.single().id)
        assertEquals(2, repository.studyRecords.single().total)
        assertTrue(fault.failedCommits >= 2)
        assertEquals(fault.failedCommits, fault.deferredInserts)

        fault.enabled = false
        assertTrue(repository.startPracticeSession(
            questionCount = 1,
            allowedTypes = setOf(QuestionType.SINGLE),
            sourceQuestions = listOf(single("new")),
            randomize = false
        ))
        assertEquals("new", repository.currentPracticeQuestion()?.id)
        assertEquals(1, repository.studyRecords.count { it.id == expectedRecordId })
        reopen()
        assertEquals(1, repository.studyRecords.size)
        assertEquals(expectedRecordId, repository.studyRecords.single().id)
        assertEquals(2, repository.studyRecords.single().total)
        assertEquals(listOf("A", "B"), repository.studyRecords.single().questionResults.map { it.userAnswer.single() })
    }

    @Test fun initialKeysDoNotCollideForSuffixLikeIdsOrBankIdsContainingSeparators() {
        val suffixBank = QuizBank("bank#part", "Suffix IDs", listOf(single("q"), single("q#1")), "group")
        val separatorBank = QuizBank("bank", "Separator IDs", listOf(single("part#q")), "group")
        seed(suffixBank, separatorBank)
        val items = listOf(
            PracticeQuestionSource(suffixBank.id, suffixBank.name, suffixBank.groupName, suffixBank.questions[0]),
            PracticeQuestionSource(suffixBank.id, suffixBank.name, suffixBank.groupName, suffixBank.questions[0]),
            PracticeQuestionSource(suffixBank.id, suffixBank.name, suffixBank.groupName, suffixBank.questions[1]),
            PracticeQuestionSource(suffixBank.id, suffixBank.name, suffixBank.groupName, suffixBank.questions[1]),
            PracticeQuestionSource(separatorBank.id, separatorBank.name, separatorBank.groupName, separatorBank.questions[0]),
            PracticeQuestionSource(separatorBank.id, separatorBank.name, separatorBank.groupName, separatorBank.questions[0])
        )
        assertTrue(repository.startPracticeSession(
            questionCount = items.size,
            allowedTypes = setOf(QuestionType.SINGLE),
            sourceLabel = "separator identity test",
            randomize = false,
            sourceItems = items
        ))

        val keys = sessionKeys()
        assertEquals("every initial occurrence needs an independent session identity", items.size, keys.distinct().size)
        val expectedAnswers = listOf("A", "B", "C", "D", "A", "B")
        items.indices.forEach { index ->
            repository.toggleAnswer(expectedAnswers[index], multiple = false)
            assertNotNull(repository.submitPracticeQuestion())
            if (index < items.lastIndex) repository.nextQuestion()
        }
        assertTrue(repository.endPracticeSession())

        val record = repository.studyRecords.single()
        assertEquals(items.size, record.total)
        assertEquals(items.map { it.bankId to it.question.id }, record.questionResults.map { it.sourceBankId!! to it.question.id })
        assertEquals(expectedAnswers, record.questionResults.map { it.userAnswer.single() })
        reopen()
        val durable = repository.studyRecords.single()
        assertEquals(record.id, durable.id)
        assertEquals(items.map { it.bankId to it.question.id }, durable.questionResults.map { it.sourceBankId!! to it.question.id })
        assertEquals(expectedAnswers, durable.questionResults.map { it.userAnswer.single() })
    }

    @Test fun randomAppendKeepsSuffixLikeQuestionAnswersDistinctThroughDurableReadback() {
        seed(QuizBank("append#bank", "Append", listOf(single("q"), single("q#1"))))
        repository.setRememberPracticeSettingsEnabled(context, true)
        repository.rememberPracticeSettings(
            context,
            types = setOf(QuestionType.SINGLE),
            practiceMode = QuizRepository.PRACTICE_MODE_INSTANT,
            batchSizeMode = "custom",
            customBatchSize = 1
        )
        assertTrue(repository.startUnlimitedRandomPractice())
        val dispatched = mutableListOf<Pair<String, String>>()
        val answers = listOf("A", "B", "C", "D")

        answers.forEachIndexed { index, answer ->
            val question = repository.currentPracticeQuestion()!!
            dispatched += question.id to answer
            repository.toggleAnswer(answer, multiple = false)
            assertNotNull(repository.submitPracticeQuestion())
            if (index < answers.lastIndex) repository.nextQuestion()
        }

        assertEquals(4, repository.practiceQuestions.size)
        assertEquals(4, sessionKeys().distinct().size)
        assertTrue(repository.endPracticeSession())
        val record = repository.studyRecords.single()
        assertEquals(dispatched.map { it.first }, record.questionResults.map { it.question.id })
        assertEquals(answers, record.questionResults.map { it.userAnswer.single() })
        assertEquals(listOf(2, 2), record.questionResults.groupingBy { it.question.id }.eachCount().values.sorted())
        reopen()
        val durable = repository.studyRecords.single()
        assertEquals(record.id, durable.id)
        assertEquals(dispatched.map { it.first }, durable.questionResults.map { it.question.id })
        assertEquals(answers, durable.questionResults.map { it.userAnswer.single() })
        assertEquals(listOf(2, 2), durable.questionResults.groupingBy { it.question.id }.eachCount().values.sorted())
    }

    @Test fun appendingAfterRemovingAnOccurrenceDoesNotReuseOrMisattributeItsAnswerKey() {
        val bank = QuizBank("delete#append", "Delete append", listOf(single("q")))
        seed(bank)
        repository.setPracticeSlashEnabled(context, true)
        repository.setRememberPracticeSettingsEnabled(context, true)
        repository.rememberPracticeSettings(
            context,
            types = setOf(QuestionType.SINGLE),
            practiceMode = QuizRepository.PRACTICE_MODE_INSTANT
        )
        assertTrue(repository.startUnlimitedRandomPractice())

        val first = repository.currentPracticeQuestion()!!
        repository.toggleAnswer("A", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        repository.nextQuestion()
        val removed = repository.currentPracticeQuestion()!!
        val removedKey = repository.currentPracticeSessionKey()
        repository.toggleAnswer("B", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        assertTrue(repository.slashCurrentPracticeQuestion(context))
        assertEquals(1, repository.practiceQuestions.size)
        assertTrue(repository.restoreSlashedQuestion(context, bank.id, removed))

        repository.nextQuestion()
        assertEquals("the restored source must create a new occurrence", 2, repository.practiceQuestions.size)
        val appended = repository.currentPracticeQuestion()!!
        val appendedKey = repository.currentPracticeSessionKey()
        assertEquals(first.id, appended.id)
        assertFalse("a removed occurrence identity cannot be recycled within the same session", removedKey == appendedKey)
        repository.toggleAnswer("C", multiple = false)
        assertNotNull(repository.submitPracticeQuestion())
        assertEquals(repository.practiceQuestions.size, sessionKeys().distinct().size)
        assertTrue(repository.endPracticeSession())

        val expectedIds = listOf(first.id, appended.id)
        val expectedAnswers = listOf("A", "C")
        val record = repository.studyRecords.single()
        assertEquals(expectedIds, record.questionResults.map { it.question.id })
        assertEquals(expectedAnswers, record.questionResults.map { it.userAnswer.single() })
        reopen()
        val durable = repository.studyRecords.single()
        assertEquals(record.id, durable.id)
        assertEquals(expectedIds, durable.questionResults.map { it.question.id })
        assertEquals(expectedAnswers, durable.questionResults.map { it.userAnswer.single() })
    }

    private fun sessionKeys(): List<String> = repository.practiceQuestions.indices.map { index ->
        repository.practiceSessionKeyAt(index) ?: error("each active question must have a session identity")
    }

    private fun seed(vararg banks: QuizBank) {
        repository.banks.addAll(banks)
        repository.activeBankId = banks.first().id
        assertTrue(repository.setPracticeBankScope(context, banks.first().id))
        assertTrue(repository.flushPersistence())
    }

    private fun reopen() {
        activeFault?.storage?.afterWriteForTesting = null
        activeFault = null
        repository.resetForTesting()
        repository.init(context)
    }

    private fun single(id: String) = Question(
        id = id,
        type = QuestionType.SINGLE,
        question = "Question $id",
        options = listOf(Option("A", "alpha"), Option("B", "beta"), Option("C", "gamma"), Option("D", "delta")),
        answer = listOf("A")
    )

}
