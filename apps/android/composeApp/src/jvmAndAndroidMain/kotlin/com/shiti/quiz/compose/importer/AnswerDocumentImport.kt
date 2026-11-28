package com.shiti.quiz.compose.importer

import com.shiti.quiz.importer.parser.TextImportDecoder

/** Failed or image-only answer documents must not replace an existing answer draft. */
internal fun decodeAnswerDocument(bytes: ByteArray, fileName: String): String {
    val decoded = when (val result = TextImportDecoder.decodeDetailed(bytes, fileName)) {
        is TextImportDecoder.DecodeResult.Success -> result.text
        is TextImportDecoder.DecodeResult.Failure -> throw IllegalArgumentException("答案文件读取失败：${result.userMessage}")
    }
    require(decoded.isNotBlank()) { "答案文件读取失败：未提取到可用文字，请检查文件格式；扫描 PDF 请先进行文档识别。" }
    return decoded
}
