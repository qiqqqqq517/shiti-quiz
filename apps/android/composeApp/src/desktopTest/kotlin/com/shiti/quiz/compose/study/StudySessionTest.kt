package com.shiti.quiz.compose.study

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.shiti.quiz.data.DatabaseFactory
import com.shiti.quiz.data.QuizDatabase
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.data.StudyStore
import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import com.shiti.quiz.importer.model.SubQuestion
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudySessionTest {
    private fun ref(id: String, bank: String = "one", question: Question? = null) = StudyQuestionRef(
        bankId = bank, bankName = bank, groupName = "分组",
        question = question ?: Question(id = id, type = QuestionType.SINGLE, question = id,
            options = listOf(Option("A", "甲"), Option("B", "乙")), answer = listOf("A"))
    )

    @Test
    fun selectionKeepsSameQuestionIdInDifferentBanksAndExcludesSlashed() {
        val sources = listOf(ref("same"), ref("same", "two"), ref("third"))
        val selected = selectStudyQuestions(sources, StudySelectionConfig(count = 10),
            slashedKeys = setOf("one#same"))
        assertEquals(listOf("two#same", "one#third"), selected.refs.map(::studyQuestionKey))
    }

    @Test
    fun randomPracticePrefersUnseenAndSequentialStartsFromSavedPosition() {
        val sources = (1..6).map { ref(it.toString()) }
        val unseen = selectStudyQuestions(sources, StudySelectionConfig(count = 2, randomize = true, preferUnseen = true),
            practicedKeys = setOf("one#1", "one#2", "one#3", "one#4"), random = Random(9))
        assertEquals(setOf("5", "6"), unseen.refs.map { it.question.id }.toSet())
        val sequential = selectStudyQuestions(sources, StudySelectionConfig(count = 3, startIndex = 4))
        assertEquals(listOf("5", "6"), sequential.refs.map { it.question.id })
        assertEquals(0, sequential.nextProgressIndex)
    }

    @Test
    fun examSelectionRejectsSubjectiveMissingAndIncompleteReferences() {
        val valid = ref("valid")
        val missing = ref("missing", question = valid.question.copy(id = "missing", answer = emptyList()))
        val short = ref("short", question = Question(id = "short", type = QuestionType.SHORT, question = "简答", answer = listOf("参考")))
        val blank = ref("blank", question = Question(id = "blank", type = QuestionType.BLANK, question = "___ 和 ___",
            blankAnswers = listOf(listOf("甲"), emptyList())))
        val badCloze = ref("bad-cloze", question = Question(id = "bad-cloze", type = QuestionType.CLOZE, question = "完形",
            clozeItems = listOf(ClozeItem(1, listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙")), "Z"))))
        val selected = selectStudyQuestions(listOf(valid, missing, short, blank, badCloze), StudySelectionConfig(exam = true))
        assertEquals(listOf("valid"), selected.refs.map { it.question.id })
    }

    @Test
    fun examSelectionAcceptsCompleteClozeWithTwoOrThreeOptions() {
        val sources = (2..3).map { count ->
            val question = Question(id = "cloze-$count", type = QuestionType.CLOZE, question = "Choose the correct word: ___",
                clozeItems = listOf(ClozeItem(1, listOf(Option("A", "is"), Option("B", "are"), Option("C", "were")).take(count), "A")))
            ref(question.id, question = question)
        }
        val selected = selectStudyQuestions(sources, StudySelectionConfig(exam = true))
        assertEquals(listOf("cloze-2", "cloze-3"), selected.refs.map { it.question.id })
    }

    @Test
    fun examAnswersRemainEditableAndHiddenUntilSuccessfulSettlement() {
        var session = StudySession.create(listOf(ref("first")), StudyMode.EXAM, startedAt = 1_000, nowNanos = 10)
        session = session.withAnswer(0, listOf("B"), nowNanos = 11)
        session = session.withAnswer(0, listOf("A"), nowNanos = 12)
        assertEquals(listOf("A"), session.answerAt(0))
        assertNull(session.feedbackAt(0))
        session = session.prepareFinish(atMillis = 2_000, atNanos = 1_000_000_010)
        assertTrue(session.locked)
        assertNull(session.feedbackAt(0))
        val pendingId = assertNotNull(session.pendingRecord).id
        session = session.settle { false }
        assertFalse(session.finished)
        assertEquals(pendingId, session.pendingRecord?.id)
        var saves = 0
        session = session.settle { saves++; true }
        session = session.settle { saves++; true }
        assertTrue(session.finished)
        assertEquals(1, saves)
        assertTrue(assertNotNull(session.feedbackAt(0)).correct)
    }

    @Test
    fun monotonicDeadlineRejectsLateEditsAndMarksAutomaticSubmission() {
        var session = StudySession.create(listOf(ref("first")), StudyMode.EXAM,
            durationMinutes = 1, startedAt = 9_000_000, nowNanos = 50)
        session = session.withAnswer(0, listOf("A"), nowNanos = 59_000_000_050)
        assertEquals(1, session.remainingSeconds(59_000_000_050))
        assertEquals(listOf("A"), session.withAnswer(0, listOf("B"), nowNanos = 60_000_000_050).answerAt(0))
        session = session.prepareFinish(atMillis = 1, atNanos = 60_000_000_050)
        assertTrue(assertNotNull(session.pendingRecord).autoSubmitted)
        assertEquals(60, session.pendingRecord?.durationSeconds)
    }

    @Test
    fun batchAnswersAreHiddenUntilGroupSubmissionAndCountOnce() {
        var session = StudySession.create(listOf(ref("first"), ref("second"), ref("third")), StudyMode.BATCH, batchSize = 2)
        session = session.withAnswer(0, listOf("A")).withAnswer(1, listOf("B"))
        assertNull(session.feedbackAt(0))
        var submissions = 0
        val submit: (StudyQuestionRef, List<String>) -> com.shiti.quiz.data.StudyAnswerResult = { source, answer ->
            submissions++
            evaluateStudyAnswer(source, answer)
        }
        session = session.submitBatch(submit).submitBatch(submit)
        assertEquals(2, submissions)
        assertNotNull(session.feedbackAt(0))
        assertEquals(listOf("A"), session.withAnswer(0, listOf("B")).answerAt(0))
        session = session.nextBatch()
        assertEquals(2, session.index)
        assertEquals(listOf(2), session.currentBatchIndexes)
    }

    @Test
    fun clozeExamAwardsPartialCreditAndReciteDoesNotGrade() {
        val cloze = ref("cloze", question = Question(id = "cloze", type = QuestionType.CLOZE, question = "完形",
            clozeItems = listOf(ClozeItem(1, listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙"), Option("D", "丁")), "A"), ClozeItem(2, listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙"), Option("D", "丁")), "B"))))
        val session = StudySession.create(listOf(cloze), StudyMode.EXAM, typeScores = mapOf(QuestionType.CLOZE to 4.0))
            .withAnswer(0, listOf("A", ""))
            .prepareFinish()
        assertEquals(2.0, session.pendingRecord?.earnedScore)
        assertEquals(4.0, session.pendingRecord?.totalScore)
        var submissions = 0
        val recite = StudySession.create(listOf(ref("first")), StudyMode.RECITE)
            .prepareFinish(submit = { source, answer -> submissions++; evaluateStudyAnswer(source, answer) })
        assertEquals(0, submissions)
        assertTrue(assertNotNull(recite.pendingRecord).questionResults.none { it.autoScored })
    }

    @Test
    fun perTypeExamCountsAndScoresAreKept() {
        val single = ref("single")
        val multi = ref("multi", question = single.question.copy(id = "multi", type = QuestionType.MULTIPLE))
        val selected = selectStudyQuestions(listOf(single, multi), StudySelectionConfig(exam = true,
            typeCounts = mapOf(QuestionType.SINGLE to 1, QuestionType.MULTIPLE to 0)))
        assertEquals(listOf("single"), selected.refs.map { it.question.id })
        val record = StudySession.create(listOf(single, multi), StudyMode.EXAM,
            typeScores = mapOf(QuestionType.SINGLE to 2.0, QuestionType.MULTIPLE to 6.0))
            .withAnswer(0, listOf("A")).withAnswer(1, listOf("B")).prepareFinish().pendingRecord
        assertEquals(8.0, record?.totalScore)
        assertEquals(2.0, record?.earnedScore)
    }

    @Test
    fun practiceRecordKeepsTheReviewOriginWhenExchangedWithThePhone() {
        listOf("错题练习", "今日复习", "收藏练习").forEach { origin ->
            val session = StudySession.create(listOf(ref("question")), StudyMode.INSTANT, source = origin)
                .withAnswer(0, listOf("A")).prepareFinish()
            assertEquals(origin, session.pendingRecord?.source)
        }
        assertEquals("考试", StudySession.create(listOf(ref("question")), StudyMode.EXAM,
            source = "收藏练习").prepareFinish().pendingRecord?.source)
        assertEquals("背题", StudySession.create(listOf(ref("question")), StudyMode.RECITE,
            source = "收藏练习").prepareFinish().pendingRecord?.source)
    }

    @Test
    fun instantAndBatchProgressAdvanceImmediatelyWithoutRegressingOnReview() {
        val refs = (1..4).map { ref("q$it") }
        var instant = StudySession.create(refs, StudyMode.INSTANT)
        assertEquals(2, resolveSequentialProgressIndex(instant, startIndex = 2, fullNextIndex = 6))

        instant = instant.withAnswer(0, listOf("A")).submitAt(0)
        assertEquals(3, resolveSequentialProgressIndex(instant, startIndex = 2, fullNextIndex = 6))

        instant = instant.jump(1).withAnswer(1, listOf("A")).submitAt(1).jump(0)
        assertEquals(
            4,
            resolveSequentialProgressIndex(instant, startIndex = 2, fullNextIndex = 6),
            "回看已作答的第一题时顺序进度不能倒退"
        )

        instant = instant.jump(3).withAnswer(3, listOf("A")).submitAt(3)
        assertEquals(
            5,
            resolveSequentialProgressIndex(instant, startIndex = 2, fullNextIndex = 0),
            "前方仍有未提交题目时不能直接跳到整轮末尾"
        )

        instant = instant.jump(2).withAnswer(2, listOf("A")).submitAt(2)
        assertEquals(0, resolveSequentialProgressIndex(instant, startIndex = 2, fullNextIndex = 0))

        var batch = StudySession.create(refs, StudyMode.BATCH, batchSize = 2)
        assertEquals(0, resolveSequentialProgressIndex(batch, startIndex = 0, fullNextIndex = 4))
        batch = batch.withAnswer(0, listOf("A")).withAnswer(1, listOf("A")).submitBatch()
        assertEquals(2, resolveSequentialProgressIndex(batch, startIndex = 0, fullNextIndex = 4))
        batch = batch.nextBatch().withAnswer(2, listOf("A")).withAnswer(3, listOf("A")).submitBatch()
        assertEquals(4, resolveSequentialProgressIndex(batch, startIndex = 0, fullNextIndex = 4))
    }

    @Test
    fun reciteAndPartialHalfwayExitPersistOnlySubmittedResultsAndExactCursor() {
        val refs = (1..5).map { ref("q$it") }
        val recite = StudySession.create(refs, StudyMode.RECITE).jump(2)
        assertEquals(12, resolveSequentialProgressIndex(recite, startIndex = 10, fullNextIndex = 15, completing = false))
        assertEquals(12, resolveSequentialProgressIndex(recite, startIndex = 10, fullNextIndex = 15, completing = true))
        assertEquals(15, resolveSequentialProgressIndex(recite.jump(4), startIndex = 10, fullNextIndex = 15, completing = true))
        assertNull(recite.buildPartialPracticeRecord())

        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        QuizDatabase.Schema.create(driver)
        try {
            val store = StudyStore(DatabaseFactory.create(driver))
            val session = StudySession.create(refs, StudyMode.INSTANT)
                .withAnswer(0, listOf("A")).submitAt(0)
                .jump(1).withAnswer(1, listOf("B")).submitAt(1)
            val savedProgress = resolveSequentialProgressIndex(session, startIndex = 0, fullNextIndex = 0)
            assertEquals(2, savedProgress)
            store.saveProgress("BANK:one", savedProgress)
            val partial = assertNotNull(session.buildPartialPracticeRecord())
            assertTrue(store.saveRecord(partial))

            assertEquals(2, store.progress("BANK:one"))
            assertEquals(1, store.records().size)
            assertEquals(2, store.records().single().total)
            assertEquals(1, store.records().single().correct)
            assertEquals(listOf("q1", "q2"), store.records().single().questionResults.map { it.question.id })
            assertFalse(store.records().single().questionResults[1].correct)

            saveStudySetup(store, StudySetup(scope = "BANK:one", random = false, start = "first", startNumber = "3"), exam = false)
            val reloadedSetup = loadStudySetup(store, "BANK:one", exam = false)
            assertEquals("last", reloadedSetup.start)
            assertFalse(reloadedSetup.random)
        } finally {
            driver.close()
        }
    }

    @Test
    fun partialCreditAwardedInExamForIndefiniteWordBankMatchingReadingAndExactOrdering() {
        val indefinite = ref(
            "ind",
            question = Question(
                id = "ind",
                type = QuestionType.INDEFINITE,
                question = "不定项",
                options = listOf(Option("A", "1"), Option("B", "2"), Option("C", "3")),
                answer = listOf("A", "C")
            )
        )
        val wordBank = ref(
            "wb",
            question = Question(
                id = "wb",
                type = QuestionType.WORD_BANK,
                question = "(1)___ (2)___",
                options = listOf(Option("A", "x"), Option("B", "y"), Option("C", "z")),
                answer = listOf("B", "C")
            )
        )
        val ordering = ref(
            "ord",
            question = Question(
                id = "ord",
                type = QuestionType.ORDERING,
                question = "排序",
                options = listOf(Option("A", "1"), Option("B", "2"), Option("C", "3")),
                answer = listOf("C", "A", "B")
            )
        )
        val reading = ref(
            "read",
            question = Question(
                id = "read",
                type = QuestionType.READING,
                question = "材料",
                subQuestions = listOf(
                    SubQuestion(id = "r1", number = "1", type = QuestionType.SINGLE, question = "s1", options = listOf(Option("A", "1"), Option("B", "2")), answer = listOf("A")),
                    SubQuestion(id = "r2", number = "2", type = QuestionType.SINGLE, question = "s2", options = listOf(Option("A", "1"), Option("B", "2")), answer = listOf("B"))
                ),
                answer = listOf("A", "B")
            )
        )
        val record = StudySession.create(
            listOf(indefinite, wordBank, ordering, reading),
            StudyMode.EXAM,
            typeScores = mapOf(
                QuestionType.INDEFINITE to 4.0,
                QuestionType.WORD_BANK to 6.0,
                QuestionType.ORDERING to 2.0,
                QuestionType.READING to 4.0
            )
        )
            .withAnswer(0, listOf("A"))
            .withAnswer(1, listOf("B", "A"))
            .withAnswer(2, listOf("A", "B", "C"))
            .withAnswer(3, listOf("A", "A"))
            .prepareFinish()
            .pendingRecord!!

        assertEquals(16.0, record.totalScore!!, 1e-6)
        // 4.0*0.5 + 6.0*0.5 + 2.0*0.0 + 4.0*0.5 = 2 + 3 + 0 + 2 = 7.0
        assertEquals(7.0, record.earnedScore!!, 1e-6)
    }

    @Test
    fun importEditingSplitsCompactSequencesForWordBankAndMatching() {
        val wb = Question(
            number = "26-30",
            type = QuestionType.WORD_BANK,
            question = "(26)____ (27)____ (28)____ (29)____ (30)____",
            options = ('A'..'O').map { Option(it.toString(), "w$it") }
        )
        val updatedWb = com.shiti.quiz.compose.importer.ImportQuestionEditing.updateAnswers(wb, "beoga")
        assertEquals(listOf("B", "E", "O", "G", "A"), updatedWb.answer)

        val matching = Question(
            number = "36-38",
            type = QuestionType.MATCHING,
            question = "匹配",
            options = ('A'..'M').map { Option(it.toString(), "Paragraph $it") },
            subQuestions = (36..38).map { SubQuestion(number = it.toString(), type = QuestionType.SINGLE, question = "S$it") }
        )
        val updatedMatching = com.shiti.quiz.compose.importer.ImportQuestionEditing.updateAnswers(matching, "M I K")
        assertEquals(listOf("M", "I", "K"), updatedMatching.answer)
        assertEquals(listOf("M", "I", "K"), updatedMatching.subQuestions.map { it.answer.single() })
    }
}
