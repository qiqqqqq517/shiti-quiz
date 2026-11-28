package com.shiti.quiz.state

import android.content.Context

internal interface QuizCatalogHost {
    var appContext: Context?
    val banks: MutableList<QuizBank>
    val wrongBook: MutableList<WrongQuestionEntry>
    val slashedQuestions: MutableList<SlashedQuestionEntry>
    val favoriteQuestions: MutableList<FavoriteQuestionEntry>
    val studyRecords: MutableList<StudyRecord>
    var activeBankId: String?
    var practiceScopeType: String
    var practiceScopeValue: String
    val practiceSequentialProgress: MutableMap<String, Int>
    val practiceReciteSequentialProgress: MutableMap<String, Int>
    fun persist()
    fun persistCatalogNow(): Boolean
}
