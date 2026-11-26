package com.shiti.quiz.state

import android.content.Context

internal interface QuizSettingsHost {
    var appContext: Context?
    val banks: List<QuizBank>
    fun reportPersistenceFailure(message: String)
}
