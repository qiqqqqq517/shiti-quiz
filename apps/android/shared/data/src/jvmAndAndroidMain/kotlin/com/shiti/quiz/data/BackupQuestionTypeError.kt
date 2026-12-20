package com.shiti.quiz.data

import org.json.JSONObject

/** Human-readable backup diagnostics shared by the desktop and Android validators. */
public object BackupQuestionTypeError {
    public fun unsupportedSubQuestion(
        question: JSONObject,
        subQuestion: JSONObject,
        index: Int,
        rawType: String
    ): String {
        val questionNumber = question.optString("number").trim()
        val questionStem = readable(question.optString("question"))
        val questionLabel = buildString {
            append("题目")
            if (questionNumber.isNotBlank()) append("（第 $questionNumber 题）")
            if (questionStem.isNotBlank()) append("“$questionStem”")
        }

        val subNumber = subQuestion.optString("number").trim().ifBlank { (index + 1).toString() }
        val subStem = readable(subQuestion.optString("question"))
        val subLabel = buildString {
            append("子题（第 $subNumber 小题）")
            if (subStem.isNotBlank()) append("“$subStem”")
        }
        return "${questionLabel}中${subLabel}的题型“${rawType.take(80)}”无法识别。"
    }

    private fun readable(value: String): String =
        value.replace(Regex("\\s+"), " ").trim().take(36)
}
