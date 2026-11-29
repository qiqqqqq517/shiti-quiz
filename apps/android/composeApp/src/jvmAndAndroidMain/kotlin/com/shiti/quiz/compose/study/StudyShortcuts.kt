package com.shiti.quiz.compose.study

import androidx.compose.ui.input.key.Key
import com.shiti.quiz.importer.model.Option
import com.shiti.quiz.importer.model.Question
import com.shiti.quiz.importer.model.QuestionType
import kotlin.random.Random

internal sealed interface StudyShortcut {
    data object Previous : StudyShortcut
    data object Next : StudyShortcut
    data object Submit : StudyShortcut
    data object Dismiss : StudyShortcut
    data class OptionIndex(val index: Int) : StudyShortcut
    data class OptionKey(val key: String) : StudyShortcut
}

internal fun studyShortcut(key: Key): StudyShortcut? = when (key) {
    Key.DirectionLeft -> StudyShortcut.Previous
    Key.DirectionRight -> StudyShortcut.Next
    Key.Enter, Key.NumPadEnter -> StudyShortcut.Submit
    Key.Escape -> StudyShortcut.Dismiss
    Key.One, Key.NumPad1 -> StudyShortcut.OptionIndex(0)
    Key.Two, Key.NumPad2 -> StudyShortcut.OptionIndex(1)
    Key.Three, Key.NumPad3 -> StudyShortcut.OptionIndex(2)
    Key.Four, Key.NumPad4 -> StudyShortcut.OptionIndex(3)
    Key.Five, Key.NumPad5 -> StudyShortcut.OptionIndex(4)
    Key.Six, Key.NumPad6 -> StudyShortcut.OptionIndex(5)
    Key.A -> StudyShortcut.OptionKey("A")
    Key.B -> StudyShortcut.OptionKey("B")
    Key.C -> StudyShortcut.OptionKey("C")
    Key.D -> StudyShortcut.OptionKey("D")
    Key.E -> StudyShortcut.OptionKey("E")
    Key.F -> StudyShortcut.OptionKey("F")
    else -> null
}

/** Numbers follow the displayed order; letters follow the retained option label even when shuffled. */
internal fun studyDisplayOptions(question: Question, shuffle: Boolean, seed: Int): List<Option> {
    val options = if (question.type == QuestionType.JUDGE && question.options.isEmpty())
        listOf(Option("A", "正确"), Option("B", "错误")) else question.options
    return if (shuffle && question.type != QuestionType.JUDGE) options.shuffled(Random(seed)) else options
}

internal fun StudySession.canGoPrevious(): Boolean =
    index > if (mode == StudyMode.BATCH && !finished) currentBatchIndexes.first() else 0

internal fun StudySession.canGoNext(requireResult: Boolean): Boolean {
    val last = if (mode == StudyMode.BATCH && !finished) currentBatchIndexes.last() else refs.lastIndex
    return (index < last || random && mode != StudyMode.BATCH && !locked) &&
        (mode != StudyMode.INSTANT || index in results || !requireResult)
}

internal fun StudySession.shortcutAnswer(shortcut: StudyShortcut, shuffle: Boolean, seed: Int): List<String>? {
    val question = current.question
    if (locked || mode == StudyMode.RECITE || mode != StudyMode.EXAM && index in results ||
        question.type !in setOf(QuestionType.SINGLE, QuestionType.MULTIPLE, QuestionType.INDEFINITE, QuestionType.JUDGE)) return null
    val options = studyDisplayOptions(question, shuffle, seed)
    val option = when (shortcut) {
        is StudyShortcut.OptionIndex -> options.getOrNull(shortcut.index)
        is StudyShortcut.OptionKey -> options.firstOrNull { it.key.equals(shortcut.key, ignoreCase = true) }
        else -> null
    } ?: return null
    val answer = answerAt(index)
    return if (question.type == QuestionType.MULTIPLE || question.type == QuestionType.INDEFINITE) {
        if (option.key in answer) answer - option.key else answer + option.key
    } else listOf(option.key)
}
