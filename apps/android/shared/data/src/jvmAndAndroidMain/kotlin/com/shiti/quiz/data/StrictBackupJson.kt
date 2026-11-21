package com.shiti.quiz.data

import org.json.JSONTokener

/** org.json 在 Android 上允许注释及重复键；破坏性恢复前显式拒绝这些输入。 */
internal class StrictBackupJson private constructor(private val text: String) {
    private var cursor = 0
    private fun whitespace() { while (cursor < text.length && text[cursor] in " \t\r\n") cursor++ }
    private fun take(ch: Char): Boolean { whitespace(); if (cursor >= text.length || text[cursor] != ch) return false; cursor++; return true }
    private fun value(depth: Int) {
        require(depth <= 64) { "JSON 嵌套超过限制。" }; whitespace(); require(cursor < text.length) { "JSON 已截断。" }
        when (text[cursor]) {
            '{' -> {
                cursor++; val keys = mutableSetOf<String>()
                if (!take('}')) do {
                    whitespace(); require(keys.add(string())) { "JSON 含有重复字段。" }; require(take(':')) { "JSON 对象格式无效。" }
                    value(depth + 1); if (take('}')) return; require(take(',')) { "JSON 对象分隔符无效。" }
                } while (true)
            }
            '[' -> { cursor++; if (!take(']')) do { value(depth + 1); if (take(']')) return; require(take(',')) { "JSON 数组分隔符无效。" } } while (true) }
            '"' -> string()
            else -> {
                val start = cursor; while (cursor < text.length && text[cursor] !in " \t\r\n,]}:") cursor++
                val token = text.substring(start, cursor)
                require(token in listOf("true", "false", "null") || token.matches(Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")) && token.toDoubleOrNull()?.isFinite() == true) { "JSON 值无效。" }
            }
        }
    }
    private fun string(): String {
        val start = cursor; require(cursor < text.length && text[cursor++] == '"') { "JSON 字符串格式无效。" }
        while (cursor < text.length) {
            val ch = text[cursor++]; require(ch >= ' ') { "JSON 包含未转义字符。" }
            if (ch == '"') return JSONTokener(text.substring(start, cursor)).nextValue() as String
            if (ch == '\\') {
                require(cursor < text.length) { "JSON 转义已截断。" }; val escape = text[cursor++]
                require(escape in "\"\\/bfnrtu") { "JSON 转义无效。" }
                if (escape == 'u') { require(cursor + 4 <= text.length && text.substring(cursor, cursor + 4).all { it in "0123456789abcdefABCDEF" }) { "Unicode 转义无效。" }; cursor += 4 }
            }
        }
        error("JSON 字符串已截断。")
    }
    companion object {
        fun validate(text: String) { StrictBackupJson(text).run { value(0); whitespace(); require(cursor == text.length) { "JSON 尾部包含额外数据。" } } }
    }
}
