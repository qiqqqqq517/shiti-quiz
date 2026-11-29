package com.shiti.quiz.compose.study

import androidx.compose.ui.input.key.Key
import com.shiti.quiz.data.StudyQuestionRef
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StudyKeyboardTest {
    private fun ref(question: Question) = StudyQuestionRef("keyboard-bank", "键盘题库", question = question)

    private fun question(
        id: String,
        type: QuestionType = QuestionType.SINGLE,
        answer: List<String> = listOf("A"),
        options: List<Option> = listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙"))
    ) = Question(id = id, type = type, question = id, options = options, answer = answer)

    @Test
    fun mapsNavigationSubmissionDismissalAndOptionKeys() {
        assertEquals(StudyShortcut.Previous, studyShortcut(Key.DirectionLeft))
        assertEquals(StudyShortcut.Next, studyShortcut(Key.DirectionRight))
        assertEquals(StudyShortcut.Submit, studyShortcut(Key.Enter))
        assertEquals(StudyShortcut.Submit, studyShortcut(Key.NumPadEnter))
        assertEquals(StudyShortcut.Dismiss, studyShortcut(Key.Escape))

        val numbered = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six)
        numbered.forEachIndexed { index, key ->
            assertEquals(StudyShortcut.OptionIndex(index), studyShortcut(key))
        }
        val numPad = listOf(Key.NumPad1, Key.NumPad2, Key.NumPad3, Key.NumPad4, Key.NumPad5, Key.NumPad6)
        numPad.forEachIndexed { index, key ->
            assertEquals(StudyShortcut.OptionIndex(index), studyShortcut(key))
        }
        val letterKeys = listOf(Key.A, Key.B, Key.C, Key.D, Key.E, Key.F)
        letterKeys.forEachIndexed { index, key ->
            val letter = ('A' + index).toString()
            assertEquals(StudyShortcut.OptionKey(letter), studyShortcut(key))
        }
        assertNull(studyShortcut(Key.Spacebar))
    }

    @Test
    fun numericShortcutUsesShuffledDisplayOrderWhileLetterUsesRetainedKey() {
        val source = question("shuffled", options = listOf(
            Option("A", "甲"), Option("B", "乙"), Option("C", "丙"), Option("D", "丁")
        ))
        val seed = (0..10_000).first { studyDisplayOptions(source, shuffle = true, seed = it).first().key != "A" }
        val displayed = studyDisplayOptions(source, shuffle = true, seed = seed)
        val session = StudySession.create(listOf(ref(source)), StudyMode.INSTANT)

        assertEquals(displayed.first().key, session.shortcutAnswer(StudyShortcut.OptionIndex(0), shuffle = true, seed = seed)?.single())
        assertEquals(listOf("A"), session.shortcutAnswer(StudyShortcut.OptionKey("A"), shuffle = true, seed = seed))
        assertNull(session.shortcutAnswer(StudyShortcut.OptionIndex(displayed.size), shuffle = true, seed = seed))
        assertEquals(source.options, studyDisplayOptions(source, shuffle = false, seed = seed))
    }

    @Test
    fun multipleChoiceShortcutsTogglePersistedAnswerKeys() {
        val source = question("multiple", type = QuestionType.MULTIPLE, answer = listOf("A", "C"))
        val session = StudySession.create(listOf(ref(source)), StudyMode.INSTANT)

        assertEquals(listOf("A"), session.shortcutAnswer(StudyShortcut.OptionKey("a"), shuffle = false, seed = 0))
        assertEquals(emptyList(), session.withAnswer(0, listOf("A"))
            .shortcutAnswer(StudyShortcut.OptionKey("A"), shuffle = false, seed = 0))
        assertEquals(listOf("A", "B"), session.withAnswer(0, listOf("A"))
            .shortcutAnswer(StudyShortcut.OptionKey("B"), shuffle = false, seed = 0))
    }

    @Test
    fun judgeWithoutExplicitOptionsUsesTheTwoDisplayOptions() {
        val judge = question("judge", type = QuestionType.JUDGE, options = emptyList(), answer = listOf("A"))
        assertEquals(listOf(Option("A", "正确"), Option("B", "错误")), studyDisplayOptions(judge, shuffle = true, seed = 7))

        val session = StudySession.create(listOf(ref(judge)), StudyMode.INSTANT)
        assertEquals(listOf("B"), session.shortcutAnswer(StudyShortcut.OptionIndex(1), shuffle = false, seed = 7))
    }

    @Test
    fun nextRequiresResultWhenConfiguredAndBatchNavigationStopsAtGroupEdges() {
        val refs = (1..3).map { ref(question("q$it")) }
        val instant = StudySession.create(refs, StudyMode.INSTANT)

        assertFalse(instant.canGoPrevious())
        assertTrue(instant.canGoNext(requireResult = false))
        assertFalse(instant.canGoNext(requireResult = true))
        val submitted = instant.withAnswer(0, listOf("A")).submitAt(0)
        assertTrue(submitted.canGoNext(requireResult = true))
        assertTrue(submitted.jump(1).canGoPrevious())

        val batch = StudySession.create(refs, StudyMode.BATCH, batchSize = 2)
        assertFalse(batch.canGoPrevious())
        assertTrue(batch.canGoNext(requireResult = true))
        assertFalse(batch.jump(1).canGoNext(requireResult = false))
        val nextBatch = batch.withAnswer(0, listOf("A")).withAnswer(1, listOf("A")).submitBatch().nextBatch()
        assertEquals(2, nextBatch.index)
        assertFalse(nextBatch.canGoPrevious())
        assertFalse(nextBatch.canGoNext(requireResult = false))
    }

    @Test
    fun optionShortcutsIgnoreTextTypesReciteSessionsAndCommittedPracticeAnswers() {
        val blank = question("blank", type = QuestionType.BLANK, answer = listOf("正确答案"))
        val textSession = StudySession.create(listOf(ref(blank)), StudyMode.INSTANT)
        assertNull(textSession.shortcutAnswer(StudyShortcut.OptionIndex(0), shuffle = false, seed = 0))

        val recite = StudySession.create(listOf(ref(question("recite"))), StudyMode.RECITE)
        assertNull(recite.shortcutAnswer(StudyShortcut.OptionKey("A"), shuffle = false, seed = 0))

        val submitted = StudySession.create(listOf(ref(question("submitted"))), StudyMode.INSTANT)
            .withAnswer(0, listOf("A")).submitAt(0)
        assertNull(submitted.shortcutAnswer(StudyShortcut.OptionKey("A"), shuffle = false, seed = 0))
    }
}
