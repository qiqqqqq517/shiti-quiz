package com.shiti.quiz.importer.parser

import java.io.Writer

internal object PdfImportPolicy {
    const val MAX_BYTES = 25 * 1024 * 1024
    const val MAX_PAGES = 500
    const val MAX_CHARACTERS = 2_000_000

    fun validateInput(bytes: ByteArray) {
        require(bytes.size in 5..MAX_BYTES) { "本地 PDF 导入限 25 MB，请拆分文档后重试。" }
        require(bytes.take(5).toByteArray().contentEquals("%PDF-".toByteArray(Charsets.US_ASCII))) { "文件不是有效的 PDF。" }
    }

    fun validateDocument(pageCount: Int, extractionAllowed: Boolean) {
        require(pageCount in 1..MAX_PAGES) { "本地 PDF 导入限 500 页，请拆分文档后重试。" }
        require(extractionAllowed) { "此 PDF 禁止提取文字，请提供允许提取的文档。" }
    }
}

/** Stop extraction as soon as the decoded text exceeds the import budget. */
internal class PdfTextWriter : Writer() {
    private val content = StringBuilder()

    override fun write(buffer: CharArray, offset: Int, length: Int) {
        require(length <= PdfImportPolicy.MAX_CHARACTERS - content.length) { "PDF 文字超过 200 万字，请拆分文档后重试。" }
        content.append(buffer, offset, length)
    }

    override fun flush() = Unit
    override fun close() = Unit
    override fun toString(): String = content.toString()
}
