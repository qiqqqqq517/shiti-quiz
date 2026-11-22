package com.shiti.quiz.ui.text

/** 手机与电脑共用同一显示规则；原题内容始终保留原文。 */
object LatexDisplayFormatter {
    fun format(text: String): String = com.shiti.quiz.core.text.LatexDisplayFormatter.format(text)
}
