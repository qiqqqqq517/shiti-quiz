package com.shiti.quiz.state

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.TimeZone
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class QuizRepositoryStudyBoundaryTest {
    private val repository = QuizRepository
    private lateinit var isolatedContext: IsolatedStorageContext
    private val context get() = isolatedContext

    @Before
    fun setUp() {
        repository.resetForTesting()
        isolatedContext = IsolatedStorageContext(RuntimeEnvironment.getApplication())
        repository.init(context)
    }

    @After
    fun tearDown() {
        repository.resetForTesting()
        isolatedContext.dispose()
    }

    @Test
    fun changingTheDefaultBankKeepsTheUnsubmittedExam() {
        seedBank("first", listOf(single("q-first")))
        repository.banks.add(QuizBank("second", "另一题库", listOf(single("q-second"))))
        assertTrue(repository.startExam(1, 10))
        repository.toggleExamAnswer("A", multiple = false)
        assertEquals(1, repository.examAnsweredCount())
        assertFalse(repository.examFinished)

        repository.setActiveBank(context, "second")

        assertEquals("second", repository.activeBankId)
        assertEquals(
            "仅设置另一个默认题库，当前考试应保留原题、答案和计时",
            Triple("q-first", listOf("A"), 600),
            Triple(repository.currentExamQuestion()?.id, repository.examAnswerAt(0), repository.examRemainingSeconds)
        )
        repository.submitExam()
        val record = repository.studyRecords.single()
        assertEquals("first", record.bankId)
        assertEquals("first", record.questionResults.single().sourceBankId)
    }

    @Test
    fun switchingBanksDuringGroupExamDoesNotRetargetTheWrongBook() {
        val first = QuizBank("first", "题库甲", listOf(single("same-id")), "原考试组")
        val second = QuizBank("second", "题库乙", listOf(single("same-id").copy(answer = listOf("B"))), "原考试组")
        val unrelated = QuizBank("outside", "题库丙", listOf(single("same-id")), "其他组")
        repository.banks.addAll(listOf(first, second, unrelated))
        repository.activeBankId = first.id
        assertTrue(repository.setPracticeGroupScope(context, "原考试组"))
        assertTrue(repository.startExam(2, 10))
        repository.toggleExamAnswer("A", multiple = false)
        repository.nextExamQuestion()
        repository.toggleExamAnswer("A", multiple = false)

        repository.setActiveBank(context, unrelated.id)
        repository.submitExam()

        val record = repository.studyRecords.single()
        assertEquals(QuizRepository.PRACTICE_SCOPE_GROUP, record.scopeType)
        assertEquals("原考试组", record.scopeName)
        assertEquals(null, record.bankId)
        assertEquals(listOf(first.id, second.id), record.questionResults.map { it.sourceBankId })
        assertEquals(listOf(true, false), record.questionResults.map { it.correct })
        assertEquals(second.id, repository.wrongBook.single().bankId)
    }

    @Test
    fun removingASubmittedQuestionDoesNotSkipTheFirstUnsubmittedQuestion() {
        seedBank("batch", (1..4).map { single("q$it") })
        repository.setPracticeSlashEnabled(context, true)
        startBatch(4, groupSize = 2)
        repository.toggleAnswer("A", multiple = false)
        repository.nextQuestion()
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeBatch())
        assertEquals("q1", repository.currentPracticeQuestion()?.id)
        assertTrue(repository.canSlashCurrentPracticeQuestion())
        assertTrue(repository.slashCurrentPracticeQuestion(context))
        assertTrue(repository.startNextPracticeBatchGroup())

        assertEquals("下一组应从第一道未提交的题开始", "q3", repository.currentPracticeQuestion()?.id)
    }

    @Test
    fun editingOnlyTheAnalysisAfterSubmittingABatchPreservesTheRecordedAnswer() {
        seedBank("edit", listOf(single("q-edit")))
        repository.setPracticeQuickEditEnabled(context, true)
        startBatch(1, groupSize = 1)
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeBatch())
        assertEquals(1, repository.practiceCurrentBatchCorrectCount())
        val question = repository.currentPracticeQuestion()!!

        assertTrue(repository.updateCurrentPracticeQuestion(question.copy(analysis = "补充解析")))
        assertEquals("补充解析", repository.currentPracticeQuestion()?.analysis)
        assertTrue(repository.practiceBatchSubmitted)
        repository.completePracticeSession()

        assertEquals(
            "仅修改解析后，已提交的正确答案仍应写入学习记录",
            listOf(listOf("A")),
            repository.studyRecords.flatMap { record -> record.questionResults.map { it.userAnswer } }
        )
        assertEquals("补充解析", repository.studyRecords.single().questionResults.single().question.analysis)
    }

    @Test
    fun changingAnAlreadySubmittedAnswerAffectsTheNextPracticeButNotTheOriginalResult() {
        seedBank("edit", listOf(single("q-edit")))
        startBatch(1, groupSize = 1)
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeBatch())

        val question = repository.currentPracticeQuestionForEditing()!!
        assertTrue(repository.updateCurrentPracticeQuestion(question.copy(answer = listOf("B"))))
        assertEquals(listOf("B"), repository.currentPracticeQuestionForEditing()?.answer)
        repository.completePracticeSession()

        val result = repository.studyRecords.single().questionResults.single()
        assertEquals(listOf("A"), result.question.answer)
        assertEquals(listOf("A"), result.userAnswer)
        assertTrue(result.correct)
        assertTrue(repository.wrongBook.isEmpty())
        startBatch(1, groupSize = 1)
        assertEquals(listOf("B"), repository.currentPracticeQuestion()?.answer)
    }

    @Test
    fun reviewingAnotherQuestionDoesNotClearAnUnsubmittedShortAnswer() {
        val questions = (1..2).map { index ->
            Question(id = "short-$index", type = QuestionType.SHORT, question = "简答题 $index", answer = listOf("参考答案"))
        }
        repository.importBank(context, "即时练习草稿测试", questions)
        repository.setPracticeNextRequiresResult(context, false)
        repository.setPracticeReciteModeEnabled(context, false)
        assertTrue(repository.startPracticeSession(
            questionCount = 2,
            allowedTypes = setOf(QuestionType.SHORT),
            randomize = false,
            practiceMode = QuizRepository.PRACTICE_MODE_INSTANT
        ))
        val draft = "第一步：说明理由。\n第二步：补充例子。"
        repository.updatePracticeTextAnswer(draft)
        assertEquals(listOf(draft), repository.selectedAnswer)

        repository.nextQuestion()
        assertEquals("short-2", repository.currentPracticeQuestion()?.id)
        repository.previousQuestion()
        assertEquals("short-1", repository.currentPracticeQuestion()?.id)
        assertEquals("切回上一题时应保留未提交的长文本", listOf(draft), repository.selectedAnswer)
    }

    @Test
    fun filteredProgressSurvivesRestartWithoutConsumingAnotherTypeOrLegacyAllQuestionsProgress() {
        val bankId = "resume"
        repository.setPracticeReciteModeEnabled(context, false)
        seedBank(bankId, listOf(single("s1"), single("s2"), single("j1").copy(type = QuestionType.JUDGE), single("j2").copy(type = QuestionType.JUDGE)))
        val all = setOf(QuestionType.SINGLE, QuestionType.JUDGE)
        val single = setOf(QuestionType.SINGLE)
        val judge = setOf(QuestionType.JUDGE)
        repository.practiceSequentialProgress[bankId] = 2
        assertTrue(repository.startSequentialPracticeSession(1, single, QuizRepository.SEQUENTIAL_START_FIRST))
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        repository.completePracticeSession()

        repository.resetForTesting()
        repository.init(context)

        assertEquals(2, repository.sequentialPracticeProgressIndex(allowedTypes = all))
        assertEquals(1, repository.sequentialPracticeProgressIndex(allowedTypes = single))
        assertEquals(0, repository.sequentialPracticeProgressIndex(allowedTypes = judge))
        assertTrue(repository.startSequentialPracticeSession(1, judge))
        assertEquals("j1", repository.currentPracticeQuestion()?.id)
    }

    @Test
    fun pendingReviewDoesNotReduceTheAccuracyOfCompletedPractice() {
        val short = Question(id = "short", type = QuestionType.SHORT, question = "简答", answer = listOf("参考答案"))
        seedBank("records", listOf(single("objective"), short))
        assertTrue(repository.startPracticeSession(2, setOf(QuestionType.SINGLE, QuestionType.SHORT), randomize = false))
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        repository.nextQuestion()
        repository.updatePracticeTextAnswer("我的答案")
        assertFalse(repository.submitPracticeQuestion()!!.autoScored)
        repository.completePracticeSession()

        val record = repository.studyRecords.single()
        assertEquals(StudyRecordStatistics(1, 0, 1), record.statistics())
        assertEquals(100, record.statistics().accuracy)
        assertTrue(record.questionResults.none { it.isScoredWrong })
        assertEquals(50, record.copy(questionResults = emptyList()).statistics().accuracy)
    }

    @Test
    fun repeatedPracticeSubmissionDoesNotApplyTheSameAnswerTwice() {
        seedBank("repeat-submit", listOf(single("q-repeat")))
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("B", multiple = false)

        assertFalse(repository.submitPracticeQuestion()!!.correct)
        val wrongQuestionCount = repository.wrongBook.size

        assertNull(repository.submitPracticeQuestion())
        assertEquals(wrongQuestionCount, repository.wrongBook.size)
        assertEquals(1, repository.practiceAnswerResults.size)
    }

    @Test
    fun submittedPracticeResultIsDurableBeforeTheSessionIsExited() {
        seedBank("durable-practice", listOf(single("q-durable")))
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("A", multiple = false)

        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        assertEquals("提交答案后应立即生成可恢复的学习记录", 1, repository.studyRecords.size)
        assertEquals(1, repository.studyRecords.single().total)

        repository.resetForTesting()
        repository.init(context)

        assertEquals("即使会话未退出，已提交结果也必须留在本地记录中", 1, repository.studyRecords.size)
        assertEquals("q-durable", repository.studyRecords.single().questionResults.single().question.id)
        assertEquals(1, repository.studyRecords.single().total)
    }

    @Test
    fun livePracticeRecordIsUpdatedInsteadOfDuplicatedOnExit() {
        seedBank("live-record", listOf(single("q1"), single("q2")))
        assertTrue(repository.startPracticeSession(2, setOf(QuestionType.SINGLE), randomize = false))
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()!!.correct)
        val recordId = repository.studyRecords.single().id
        repository.nextQuestion()
        repository.toggleAnswer("B", multiple = false)
        assertFalse(repository.submitPracticeQuestion()!!.correct)
        assertEquals(recordId, repository.studyRecords.single().id)
        assertEquals(2, repository.studyRecords.single().total)
        assertTrue(repository.endPracticeSession())
        assertEquals(recordId, repository.studyRecords.single().id)

        repository.resetForTesting()
        repository.init(context)
        val record = repository.studyRecords.single()
        assertEquals(2, record.total)
        assertEquals(1, record.correct)
        assertEquals(listOf(listOf("A"), listOf("B")), record.questionResults.map { it.userAnswer })
        assertEquals(1, repository.wrongBook.single().wrongCount)
    }

    @Test
    fun batchPracticeResultsSurviveRestartWithoutNormalExit() {
        seedBank("batch-record", listOf(single("q1"), single("q2")))
        assertTrue(repository.startPracticeSession(
            2, setOf(QuestionType.SINGLE), randomize = false,
            practiceMode = QuizRepository.PRACTICE_MODE_BATCH, batchGroupSize = 2
        ))
        repository.toggleAnswer("A", multiple = false)
        repository.nextQuestion()
        repository.toggleAnswer("B", multiple = false)
        assertTrue(repository.submitPracticeBatch())
        assertFalse(repository.submitPracticeBatch())

        repository.resetForTesting()
        repository.init(context)
        val record = repository.studyRecords.single()
        assertEquals(2, record.total)
        assertEquals(1, record.correct)
        assertEquals(listOf(listOf("A"), listOf("B")), record.questionResults.map { it.userAnswer })
    }

    @Test
    fun newPracticeSessionsDoNotOverwriteEarlierLiveRecords() {
        seedBank("separate-records", listOf(single("q1")))
        repeat(2) {
            assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
            repository.toggleAnswer("A", multiple = false)
            assertTrue(repository.submitPracticeQuestion()!!.correct)
            assertTrue(repository.completePracticeSession())
        }
        assertEquals(2, repository.studyRecords.size)
        assertEquals(2, repository.studyRecords.map { it.id }.distinct().size)
    }

    @Test
    fun masterySchedulesReviewAtLocalMidnightAcrossDaylightSavingTime() {
        val previousZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        try {
            // 复习间隔为三个本地日，期间纽约进入夏令时。
            val now = Instant.parse("2026-03-07T17:00:00Z").toEpochMilli()
            val entry = WrongQuestionEntry("bank", "题库", single("q"), listOf("B"), "练习", now)
            repository.wrongBook.add(entry)

            repository.markWrongQuestionMastered(entry, now = now)

            val mastered = repository.wrongBook.single()
            assertEquals(now, mastered.lastReviewedAt)
            assertEquals(Instant.parse("2026-03-10T04:00:00Z").toEpochMilli(), mastered.nextReviewAt)
        } finally {
            TimeZone.setDefault(previousZone)
        }
    }

    @Test
    fun sequentialPracticePersistsEachProgressUpdateAndSurvivesReviewingAndReinit() {
        val bankId = "live-progress"
        repository.setPracticeReciteModeEnabled(context, false)
        seedBank(bankId, (1..5).map { single("q$it") })

        assertTrue(repository.startSequentialPracticeSession(5, setOf(QuestionType.SINGLE), QuizRepository.SEQUENTIAL_START_FIRST))
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)

        repository.resetForTesting()
        repository.init(context)
        assertEquals("提交第 1 题后即使不点下一题或退出也应保存进度", 1, repository.sequentialPracticeProgressIndex())

        assertTrue(repository.startSequentialPracticeSession(4, setOf(QuestionType.SINGLE)))
        assertEquals("q2", repository.currentPracticeQuestion()?.id)
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        repository.nextQuestion()
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        repository.goToPracticeQuestion(0)

        repository.resetForTesting()
        repository.init(context)
        assertEquals("回看前题时顺序进度不能倒退", 3, repository.sequentialPracticeProgressIndex())
    }

    @Test
    fun batchAndReciteUpdatesPersistProgressImmediatelyAndExitPathsPreserveIt() {
        val bankId = "exit-progress"
        seedBank(bankId, (1..6).map { single("q$it") })
        repository.setPracticeReciteModeEnabled(context, false)

        assertTrue(repository.startSequentialPracticeSession(
            questionCount = 6,
            allowedTypes = setOf(QuestionType.SINGLE),
            startMode = QuizRepository.SEQUENTIAL_START_FIRST,
            practiceMode = QuizRepository.PRACTICE_MODE_BATCH,
            batchGroupSize = 2
        ))
        repository.toggleAnswer("A", multiple = false)
        repository.nextQuestion()
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeBatch())

        repository.resetForTesting()
        repository.init(context)
        assertEquals("提交批量分组后应立即持久化下一组起点", 2, repository.sequentialPracticeProgressIndex())

        assertTrue(repository.startSequentialPracticeSession(4, setOf(QuestionType.SINGLE)))
        assertEquals("q3", repository.currentPracticeQuestion()?.id)
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        assertTrue(repository.endPracticeSession())
        assertEquals(3, repository.sequentialPracticeProgressIndex())
        assertEquals(1, repository.studyRecords.first().total)

        repository.banks.add(QuizBank("other", "另一题库", listOf(single("other-1"))))
        assertTrue(repository.startSequentialPracticeSession(3, setOf(QuestionType.SINGLE)))
        assertEquals("q4", repository.currentPracticeQuestion()?.id)
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        assertTrue(repository.prepareBankStudy(context, "other"))
        assertTrue(repository.setPracticeBankScope(context, bankId))
        assertEquals(4, repository.sequentialPracticeProgressIndex())

        repository.setPracticeReciteModeEnabled(context, true)
        assertTrue(repository.startSequentialPracticeSession(4, setOf(QuestionType.SINGLE), QuizRepository.SEQUENTIAL_START_FIRST))
        repository.nextQuestion()
        repository.nextQuestion()
        repository.resetForTesting()
        repository.init(context)
        assertEquals("背题模式切题后应立即保存背题进度", 2, repository.sequentialPracticeProgressIndex(reciteMode = true))
    }

    @Test
    fun unlimitedRandomPracticeKeepsRememberedBatchModeAndGroupSize() {
        seedBank("random-batch-mode", (1..4).map { single("q$it") })
        repository.rememberPracticeSettings(
            context,
            types = setOf(QuestionType.SINGLE),
            practiceMode = QuizRepository.PRACTICE_MODE_BATCH,
            batchSizeMode = "custom",
            customBatchSize = 2
        )

        assertTrue(repository.startUnlimitedRandomPractice())

        assertEquals(QuizRepository.PRACTICE_MODE_BATCH, repository.practiceMode)
        assertEquals(2, repository.practiceBatchGroupSize)
        assertEquals(2, repository.practiceQuestions.size)
        assertEquals(2, repository.practiceCurrentBatchTotal())
    }

    @Test
    fun unlimitedRandomPracticeDoesNotWidenRememberedScopeOrQuestionTypes() {
        val selectedBank = QuizBank("selected", "指定库", listOf(single("selected-single")), "指定组")
        val otherBank = QuizBank(
            "outside", "范围外", listOf(Question(
                id = "outside-short", type = QuestionType.SHORT, question = "范围外简答", answer = listOf("参考答案")
            )), "其他组")
        repository.banks.addAll(listOf(selectedBank, otherBank))
        repository.activeBankId = selectedBank.id
        assertTrue(repository.setPracticeGroupScope(context, "指定组"))
        repository.rememberPracticeSettings(context, types = setOf(QuestionType.SHORT))

        assertFalse(
            "指定范围没有已选题型时不能改练其他题型或扩展到其他题库",
            repository.startUnlimitedRandomPractice()
        )
        assertEquals("GROUP:指定组", repository.currentPracticeScopeKey())
        assertFalse(repository.isUnlimitedRandomPractice())
        assertTrue(repository.practiceQuestions.isEmpty())
    }

    @Test
    fun unlimitedBatchExtendsAcrossRoundsAndCountsOnlySubmittedGroups() {
        seedBank("random-batch-cycle", listOf(single("same")))
        repository.rememberPracticeSettings(context, types = setOf(QuestionType.SINGLE),
            practiceMode = QuizRepository.PRACTICE_MODE_BATCH, batchSizeMode = "custom", customBatchSize = 2)
        assertTrue(repository.startUnlimitedRandomPractice())
        assertEquals(2, repository.practiceCurrentBatchTotal())
        repeat(2) {
            repository.toggleAnswer("A", multiple = false)
            if (it == 0) repository.nextQuestion()
        }
        assertEquals(0, repository.practiceAnsweredCount())
        assertTrue(repository.submitPracticeBatch())
        assertEquals(2, repository.practiceAnsweredCount())

        assertTrue("无限批量模式提交后必须可以开始下一组", repository.canStartNextPracticeBatchGroup())
        assertTrue(repository.startNextPracticeBatchGroup())
        assertFalse("重复事件不能额外消费队列", repository.startNextPracticeBatchGroup())
        assertEquals(4, repository.practiceQuestions.size)
        assertEquals(2, repository.practiceCurrentBatchTotal())
        assertEquals(2, repository.practiceAnsweredCount())
        repeat(2) {
            repository.toggleAnswer("A", multiple = false)
            if (it == 0) repository.nextQuestion()
        }
        assertTrue(repository.submitPracticeBatch())
        assertTrue(repository.endPracticeSession())
        assertEquals(4, repository.studyRecords.single().total)
        assertEquals(4, repository.studyRecords.single().questionResults.size)
    }

    @Test
    fun nativeRandomQueueFindsEligibleQuestionAcrossShuffleBoundary() {
        val sources = (1..3).map { index ->
            PracticeQuestionSource("queue", "队列", "分组", single("q$index"))
        }
        val queue = NativeRandomPracticeQueue(
            pool = sources,
            allowedTypes = setOf(QuestionType.SINGLE),
            mode = QuizRepository.PRACTICE_MODE_INSTANT,
            batchSize = 1,
            firstRoundPriority = emptySet(),
            seed = 1L
        )
        val first = queue.initialItems.single()
        assertEquals("固定种子应从 q3 开始，以复现轮次边界", "q3", first.question.id)
        val eligibleNow = listOf(first)

        assertTrue(queue.canExtend(eligibleNow) { _, _ -> false })
        assertEquals("跨轮扫描必须找到仍有效的 q3", "q3", queue.next(eligibleNow) { _, _ -> false }?.question?.id)
    }

    @Test
    fun unlimitedRandomPracticeContinuesIntoANewRoundWithoutDuplicatesInThePreviousRound() {
        seedBank("random-cycle", (1..3).map { single("q$it") })
        assertTrue(repository.startUnlimitedRandomPractice())

        val firstRoundIds = mutableListOf<String>()
        repeat(3) {
            firstRoundIds += repository.currentPracticeQuestion()!!.id
            repository.toggleAnswer("A", multiple = false)
            assertTrue(repository.submitPracticeQuestion()?.correct == true)
            repository.nextQuestion()
        }

        assertEquals(3, firstRoundIds.distinct().size)
        assertEquals(4, repository.practiceQuestions.size)
        assertEquals(3, repository.practiceIndex)
        assertTrue(repository.currentPracticeQuestion()!!.id in firstRoundIds)
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        assertTrue(repository.endPracticeSession())
        assertEquals(4, repository.studyRecords.single().total)
    }

    @Test
    fun unlimitedRandomPracticePrioritizesUnseenAndNeverSelectsSlashedQuestions() {
        seedBank("random-priority", (1..3).map { single("q$it") })
        assertTrue(repository.startPracticeSession(1, setOf(QuestionType.SINGLE), randomize = false))
        assertEquals("q1", repository.currentPracticeQuestion()?.id)
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)
        assertTrue(repository.endPracticeSession())

        repository.setPracticeSlashEnabled(context, true)
        val bank = repository.banks.single()
        val slashedQuestion = bank.questions[1]
        assertTrue(repository.startPracticeSession(
            questionCount = 1,
            allowedTypes = setOf(QuestionType.SINGLE),
            sourceItems = listOf(PracticeQuestionSource(bank.id, bank.name, bank.groupName, slashedQuestion)),
            randomize = false
        ))
        assertTrue(repository.slashCurrentPracticeQuestion(context))
        assertTrue(repository.endPracticeSession())

        repository.setPracticePreferUnseenEnabled(context, true)
        assertTrue(repository.startUnlimitedRandomPractice())
        assertEquals("the sole unseen question must lead the first round", "q3", repository.currentPracticeQuestion()?.id)
        repository.nextQuestion()
        assertEquals("the already-practiced question follows unseen content", "q1", repository.currentPracticeQuestion()?.id)
        repository.nextQuestion()
        assertTrue(
            "a slashed question is excluded from subsequent rounds",
            repository.currentPracticeQuestion()?.id in setOf("q1", "q3")
        )
    }

    @Test
    fun unlimitedRandomPracticeCountsRepeatedQuestionBySessionPositionAndSavesOnlyCommittedAnswers() {
        seedBank("random-repeat", listOf(single("same-question")))
        assertTrue(repository.startUnlimitedRandomPractice())
        val firstSessionKey = repository.currentPracticeSessionKey()
        repository.toggleAnswer("A", multiple = false)
        assertTrue(repository.submitPracticeQuestion()?.correct == true)

        repository.nextQuestion()
        assertEquals("same-question", repository.currentPracticeQuestion()?.id)
        assertTrue(repository.currentPracticeSessionKey() != firstSessionKey)
        repository.toggleAnswer("B", multiple = false)
        assertEquals(1, repository.practiceAnsweredCount())
        assertTrue(repository.endPracticeSession())

        assertEquals("unsubmitted repeated question must not enter the record", 1, repository.studyRecords.single().total)
        assertEquals(listOf("same-question"), repository.studyRecords.single().questionResults.map { it.question.id })
        repository.resetForTesting()
        repository.init(context)
        assertEquals(1, repository.studyRecords.single().total)
        assertEquals(listOf(listOf("A")), repository.studyRecords.single().questionResults.map { it.userAnswer })
    }

    private fun seedBank(id: String, questions: List<Question>) {
        repository.banks.add(QuizBank(id, "题库 $id", questions))
        assertTrue(repository.setPracticeBankScope(context, id))
        repository.activeBankId = id
    }

    private fun startBatch(count: Int, groupSize: Int) {
        assertTrue(repository.startPracticeSession(
            count,
            setOf(QuestionType.SINGLE),
            randomize = false,
            practiceMode = QuizRepository.PRACTICE_MODE_BATCH,
            batchGroupSize = groupSize
        ))
    }

    private fun single(id: String) = Question(
        id = id,
        type = QuestionType.SINGLE,
        question = "题目 $id",
        options = listOf(Option("A", "甲"), Option("B", "乙")),
        answer = listOf("A")
    )

    private class IsolatedStorageContext(base: Context) : ContextWrapper(base) {
        private val namespace = "study_boundary_" + UUID.randomUUID().toString()
        private val preferences = base.getSharedPreferences(namespace, Context.MODE_PRIVATE)
        private val root = Files.createTempDirectory("shiti-").toFile()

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
