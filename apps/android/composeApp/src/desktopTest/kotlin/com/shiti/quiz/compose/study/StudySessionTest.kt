package com.shiti.quiz.compose.study

import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.ClozeItem
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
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
            clozeItems = listOf(ClozeItem(1, listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙")), "A"))))
        val selected = selectStudyQuestions(listOf(valid, missing, short, blank, badCloze), StudySelectionConfig(exam = true))
        assertEquals(listOf("valid"), selected.refs.map { it.question.id })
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
}
