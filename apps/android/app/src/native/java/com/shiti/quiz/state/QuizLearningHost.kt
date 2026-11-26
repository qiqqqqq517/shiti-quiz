package com.shiti.quiz.state

import android.content.Context

internal interface QuizLearningHost {
    var appContext: Context?
    val banks: List<QuizBank>
    val wrongBook: MutableList<WrongQuestionEntry>
    val slashedQuestions: MutableList<SlashedQuestionEntry>
    val favoriteQuestions: MutableList<FavoriteQuestionEntry>
    val studyRecords: MutableList<StudyRecord>
    val practiceSequentialProgress: MutableMap<String, Int>
    val practiceReciteSequentialProgress: MutableMap<String, Int>
    fun persist()
}
