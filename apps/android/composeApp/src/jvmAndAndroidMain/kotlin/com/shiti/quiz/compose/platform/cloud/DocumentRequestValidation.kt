package com.shiti.quiz.compose.platform.cloud

import com.shiti.quiz.cloud.mineru.MinerUMode

internal object DocumentRequestValidation {
    fun pageRange(mode: MinerUMode, raw: String): String {
        val range = raw.filterNot(Char::isWhitespace)
        if (range.isBlank()) return ""
        val pattern = if (mode == MinerUMode.FREE) Regex("\\d+(?:-\\d+)?") else Regex("\\d+(?:-\\d+)?(?:,\\d+(?:-\\d+)?)*")
        require(range.matches(pattern)) {
            if (mode == MinerUMode.FREE) "免费模式仅支持单页或连续范围，例如 5 或 1-20。" else "页码范围格式无效，例如 1-20 或 2,4-6。"
        }
        range.split(',').forEach { segment ->
            val parts = segment.split('-')
            val start = parts[0].toIntOrNull()
            val end = parts.getOrNull(1)?.toIntOrNull() ?: if (parts.size == 1) start else null
            require(start != null && end != null && start > 0 && end >= start) { "页码必须为正整数，结束页不能小于起始页。" }
            if (mode == MinerUMode.FREE) require(end.toLong() - start + 1 <= 20) { "免费模式一次最多识别 20 页。" }
        }
        return range
    }
}
