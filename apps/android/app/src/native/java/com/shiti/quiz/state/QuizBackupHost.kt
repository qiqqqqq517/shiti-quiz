package com.shiti.quiz.state

import android.content.Context

/** Explicit content and session boundary required by a backup transaction. */
internal interface QuizBackupHost {
    var appContext: Context?
    val banks: MutableList<QuizBank>
    val wrongBook: MutableList<WrongQuestionEntry>
    val slashedQuestions: MutableList<SlashedQuestionEntry>
    val favoriteQuestions: MutableList<FavoriteQuestionEntry>
    val studyRecords: MutableList<StudyRecord>
    var activeBankId: String?
    val practiceSequentialProgress: MutableMap<String, Int>
    val practiceReciteSequentialProgress: MutableMap<String, Int>
    fun captureTransientSessionState(): () -> Unit
    fun resetPracticeState()
    fun clearExamState()
    fun resetExam(): Boolean
    fun saveSequentialProgressForPracticeExit(): Boolean
    fun finishPracticeSessionIfNeeded(): Boolean
    fun resetRememberedWrongBookState()
    fun backupSettings(): Map<String, String>
    fun applyBackupSettings(values: Map<String, String>)
    fun persist()
}
