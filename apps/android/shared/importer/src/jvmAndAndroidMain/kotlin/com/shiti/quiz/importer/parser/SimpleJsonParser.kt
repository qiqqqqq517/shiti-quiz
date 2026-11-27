package com.shiti.quiz.importer.parser

/**
 * 纯 Kotlin 轻量级 JSON 解析器，供不依赖 org.json 的 :shared:core 模块（如表格导入单元格 JSON 解析）使用。
 */
internal object SimpleJsonParser {
    fun parseValue(raw: String): Any? {
        val parser = Parser(raw.trim())
        if (!parser.hasMore()) return null
        val value = parser.readValue()
        parser.skipWhitespace()
        if (parser.hasMore()) return null
        return value
    }

    @Suppress("UNCHECKED_CAST")
    fun parseObjectList(raw: String): List<Map<String, Any?>>? {
        val list = parseValue(raw) as? List<*> ?: return null
        if (list.any { it !is Map<*, *> }) return null
        return list.map { it as Map<String, Any?> }
    }

    private class Parser(private val input: String) {
        private var pos = 0

        fun hasMore(): Boolean {
            skipWhitespace()
            return pos < input.length
        }

        fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        fun readValue(): Any? {
            skipWhitespace()
            if (pos >= input.length) error("Unexpected EOF")
            return when (val ch = input[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                '-', in '0'..'9' -> readNumber()
                else -> error("Unexpected char: $ch")
            }
        }

        private fun readObject(): Map<String, Any?> {
            pos++ // '{'
            skipWhitespace()
            val map = linkedMapOf<String, Any?>()
            if (pos < input.length && input[pos] == '}') {
                pos++
                return map
            }
            while (pos < input.length) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                if (pos >= input.length || input[pos] != ':') error("Expected ':'")
                pos++
                map[key] = readValue()
                skipWhitespace()
                if (pos < input.length && input[pos] == ',') {
                    pos++
                    continue
                }
                if (pos < input.length && input[pos] == '}') {
                    pos++
                    return map
                }
                error("Malformed object")
            }
            error("Unterminated object")
        }

        private fun readArray(): List<Any?> {
            pos++ // '['
            skipWhitespace()
            val list = mutableListOf<Any?>()
            if (pos < input.length && input[pos] == ']') {
                pos++
                return list
            }
            while (pos < input.length) {
                list += readValue()
                skipWhitespace()
                if (pos < input.length && input[pos] == ',') {
                    pos++
                    continue
                }
                if (pos < input.length && input[pos] == ']') {
                    pos++
                    return list
                }
                error("Malformed array")
            }
            error("Unterminated array")
        }

        private fun readString(): String {
            if (pos >= input.length || input[pos] != '"') error("Expected '\"'")
            pos++
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) error("Bad escape")
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = input.substring(pos, minOf(pos + 4, input.length))
                                if (hex.length == 4) {
                                    sb.append(hex.toInt(16).toChar())
                                    pos += 4
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun readBoolean(): Boolean {
            return if (input.startsWith("true", pos)) {
                pos += 4
                true
            } else if (input.startsWith("false", pos)) {
                pos += 5
                false
            } else error("Invalid boolean")
        }

        private fun readNull(): Any? {
            if (input.startsWith("null", pos)) {
                pos += 4
                return null
            }
            error("Invalid null")
        }

        private fun readNumber(): Number {
            val start = pos
            if (input[pos] == '-') pos++
            while (pos < input.length && (input[pos].isDigit() || input[pos] in ".eE+-")) pos++
            val text = input.substring(start, pos)
            return text.toIntOrNull() ?: text.toLongOrNull() ?: text.toDouble()
        }
    }
}
