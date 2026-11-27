package com.shiti.quiz.importer.parser

import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts

class OfflinePdfImportTest {
    @Test
    fun extractsAndParsesTextPdfWithoutAnOnlineService() {
        val bytes = pdf(listOf("1. What is 1 + 1?", "A. 2", "B. 3", "Answer: A"))
        val decoded = assertIs<TextImportDecoder.DecodeResult.Success>(TextImportDecoder.decodeDetailed(bytes, "quiz.pdf"))
        assertTrue(decoded.text.contains("What is 1 + 1?"))
        val question = QuizImportParser.parseStandardText(decoded.text.replace("Answer:", "答案：")).questions.single()
        assertEquals(listOf("A"), question.answer)
        assertEquals(listOf("2", "3"), question.options.map { it.text })
        assertIs<TextImportDecoder.DecodeResult.Success>(TextImportDecoder.decodeDetailed(bytes, "unknown.bin"))
    }

    @Test
    fun imageOnlyPdfOffersOcrInsteadOfAnEmptySuccessfulImport() {
        val result = assertIs<TextImportDecoder.DecodeResult.Failure>(TextImportDecoder.decodeDetailed(pdf(emptyList()), "scan.pdf"))
        assertTrue(result.userMessage.contains("文字层"))
        assertTrue(result.userMessage.contains("在线解析"))
    }

    @Test
    fun invalidAndPasswordProtectedDocumentsReturnUsefulFailures() {
        assertIs<TextImportDecoder.DecodeResult.Failure>(TextImportDecoder.decodeDetailed("not a pdf".toByteArray(), "broken.pdf"))
        val encrypted = pdf(listOf("Private content"), password = true)
        val result = assertIs<TextImportDecoder.DecodeResult.Failure>(TextImportDecoder.decodeDetailed(encrypted, "locked.pdf"))
        assertTrue(result.userMessage.contains("密码"))
    }

    @Test
    fun extractionPermissionsAndDecodedOutputAreBounded() {
        assertFailsWith<IllegalArgumentException> { PdfImportPolicy.validateDocument(501, true) }
        assertFailsWith<IllegalArgumentException> { PdfImportPolicy.validateDocument(1, false) }
        val writer = PdfTextWriter()
        writer.write(CharArray(PdfImportPolicy.MAX_CHARACTERS))
        assertFailsWith<IllegalArgumentException> { writer.write(charArrayOf('x')) }
    }

    private fun pdf(lines: List<String>, password: Boolean = false): ByteArray = PDDocument().use { document ->
        val page = PDPage()
        document.addPage(page)
        PDPageContentStream(document, page).use { content ->
            content.beginText()
            content.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
            content.setLeading(18f)
            content.newLineAtOffset(50f, 700f)
            lines.forEach { content.showText(it); content.newLine() }
            content.endText()
        }
        if (password) document.protect(StandardProtectionPolicy("owner-test", "reader-test", AccessPermission()))
        ByteArrayOutputStream().also(document::save).toByteArray()
    }
}
