package com.shiti.quiz.state

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle

/** Report each real Android check through the protocol consumed by Gradle and UTP. */
class QuizRepositoryCloudRestoreSafetyInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            val count = QuizRepositoryCloudRestoreSafetyTest(targetContext).runAll(
                onCaseStarted = { name, current, total ->
                    sendStatus(1, caseStatus(name, current, total))
                },
                onCaseFinished = { name, current, total, failure ->
                    val status = caseStatus(name, current, total)
                    failure?.let { status.putString("stack", it.stackTraceToString()) }
                    val code = when (failure) {
                        null -> 0
                        is AssertionError -> -2
                        else -> -1
                    }
                    sendStatus(code, status)
                }
            )
            result.putString("stream", "$count cloud restore safety tests passed\n")
            finish(Activity.RESULT_OK, result)
        } catch (failure: Throwable) {
            result.putString("shortMsg", "Cloud restore safety tests failed")
            result.putString("stream", failure.stackTraceToString())
            finish(Activity.RESULT_CANCELED, result)
        }
    }

    private fun caseStatus(name: String, current: Int, total: Int) = Bundle().apply {
        putString("class", QuizRepositoryCloudRestoreSafetyTest::class.java.name)
        putString("test", name)
        putInt("current", current)
        putInt("numtests", total)
    }
}
