package com.shiti.quiz.importer.model

/** Strict decoder for the JSON string-array form used by composite question answers. */
internal object StrictJsonStringArray {
    fun decodeOrNull(raw: String): List<String>? {
        var index = 0
        fun skipJsonWhitespace() {
            while (index < raw.length && raw[index].code in setOf(0x20, 0x09, 0x0A, 0x0D)) index++
        }

        if (raw.getOrNull(index++) != '[') return null
        skipJsonWhitespace()
        if (raw.getOrNull(index) == ']') {
            index++
            skipJsonWhitespace()
            return if (index == raw.length) emptyList<String>() else null
        }

        val items = mutableListOf<String>()
        while (index < raw.length) {
            if (raw[index++] != '"') return null
            val item = StringBuilder()
            var closed = false
            while (index < raw.length) {
                val ch = raw[index++]
                when {
                    ch == '"' -> {
                        closed = true
                        break
                    }
                    ch == '\\' -> {
                        if (index >= raw.length) return null
                        when (raw[index++]) {
                            '"' -> item.append('"')
                            '\\' -> item.append('\\')
                            '/' -> item.append('/')
                            'b' -> item.append(8.toChar())
                            'f' -> item.append(12.toChar())
                            'n' -> item.append(10.toChar())
                            'r' -> item.append(13.toChar())
                            't' -> item.append(9.toChar())
                            'u' -> {
                                if (index + 4 > raw.length) return null
                                val hex = raw.substring(index, index + 4)
                                if (!hex.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return null
                                val codeUnit = hex.toIntOrNull(16) ?: return null
                                item.append(codeUnit.toChar())
                                index += 4
                            }
                            else -> return null
                        }
                    }
                    ch.code < 0x20 -> return null
                    else -> item.append(ch)
                }
            }
            if (!closed) return null
            items += item.toString()
            skipJsonWhitespace()
            when (raw.getOrNull(index++)) {
                ',' -> {
                    skipJsonWhitespace()
                    if (raw.getOrNull(index) != '"') return null
                }
                ']' -> {
                    skipJsonWhitespace()
                    return items.takeIf { index == raw.length }
                }
                else -> return null
            }
        }
        return null
    }

    /** Read legacy arrays that contain raw controls inside strings, while still validating the full JSON structure. */
    fun decodeLegacyRawControlCharactersOrNull(raw: String): List<String>? {
        if (!raw.startsWith("[")) return null
        var inString = false
        var escaped = false
        var changed = false
        val normalized = buildString(raw.length) {
            for (ch in raw) {
                if (!inString) {
                    append(ch)
                    if (ch == '"') inString = true
                } else if (escaped) {
                    append(ch)
                    escaped = false
                } else {
                    when {
                        ch == '\\' -> {
                            append(ch)
                            escaped = true
                        }
                        ch == '"' -> {
                            append(ch)
                            inString = false
                        }
                        ch.code < 0x20 && ch.code != 0x09 && ch.code != 0x0A && ch.code != 0x0D -> {
                            append('\\').append('u')
                            append(ch.code.toString(16).padStart(4, '0'))
                            changed = true
                        }
                        else -> append(ch)
                    }
                }
            }
        }
        if (!changed) return null
        return decodeOrNull(normalized)
    }
}
