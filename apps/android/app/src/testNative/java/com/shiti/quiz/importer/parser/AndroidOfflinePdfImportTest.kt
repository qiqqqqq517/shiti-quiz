package com.shiti.quiz.importer.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AndroidOfflinePdfImportTest {
    @Test fun bundledAndroidPdfEngineExtractsAndParsesARealTextLayerOffline() {
        AndroidPdfTextSupport.initialize(RuntimeEnvironment.getApplication())
        val result = TextImportDecoder.decodeDetailed(textPdf(), "quiz.pdf")
        assertTrue(result.toString(), result is TextImportDecoder.DecodeResult.Success)
        val text = (result as TextImportDecoder.DecodeResult.Success).text
        assertTrue(text, text.contains("What is 1 + 1?"))
        val question = QuizImportParser.parseStandardText(text.replace("Answer:", "答案：")).questions.single()
        assertEquals(listOf("A"), question.answer)
        assertEquals(listOf("2", "3"), question.options.map { it.text })
    }

    @Test fun pdfWithoutATextLayerOffersRecognitionInsteadOfAnEmptyImport() {
        AndroidPdfTextSupport.initialize(RuntimeEnvironment.getApplication())
        val result = TextImportDecoder.decodeDetailed(textPdf(emptyList()), "scan.pdf")
        assertTrue(result.toString(), result is TextImportDecoder.DecodeResult.Failure)
        val failure = result as TextImportDecoder.DecodeResult.Failure
        assertTrue(failure.userMessage, failure.userMessage.contains("文字层"))
        assertTrue(failure.userMessage, failure.userMessage.contains("在线解析"))
    }

    @Test fun malformedPdfReturnsAReadableImportFailure() {
        AndroidPdfTextSupport.initialize(RuntimeEnvironment.getApplication())
        val result = TextImportDecoder.decodeDetailed("%PDF-1.4\nbroken".toByteArray(Charsets.US_ASCII), "broken.pdf")
        assertTrue(result.toString(), result is TextImportDecoder.DecodeResult.Failure)
        val failure = result as TextImportDecoder.DecodeResult.Failure
        assertTrue(failure.userMessage, failure.userMessage.contains("无法读取"))
    }

    /** Self-contained ASCII PDF fixture; xref offsets and stream length are byte-exact. */
    private fun textPdf(lines: List<String> = listOf("1. What is 1 + 1?", "A. 2", "B. 3", "Answer: A")): ByteArray {
        val stream = "BT\n/F1 12 Tf\n18 TL\n50 700 Td\n" +
            lines.joinToString("\n") { "($it) Tj T*" } + "\nET\n"
        val objects = listOf(
            "<< /Type /Catalog /Pages 2 0 R >>",
            "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
            "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
            "<< /Length ${stream.length} >>\nstream\n${stream}endstream"
        )
        val pdf = StringBuilder("%PDF-1.4\n")
        val offsets = objects.mapIndexed { index, body ->
            pdf.length.also { pdf.append("${index + 1} 0 obj\n$body\nendobj\n") }
        }
        val xref = pdf.length
        pdf.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { pdf.append(it.toString().padStart(10, '0')).append(" 00000 n \n") }
        pdf.append("trailer\n<< /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return pdf.toString().toByteArray(Charsets.US_ASCII)
    }
}
