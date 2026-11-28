package com.shiti.quiz.importer.parser

import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper

internal actual object PdfTextExtractor {
    actual fun extract(bytes: ByteArray): String {
        PdfImportPolicy.validateInput(bytes)
        return Loader.loadPDF(bytes).use { document ->
            PdfImportPolicy.validateDocument(document.numberOfPages, document.currentAccessPermission.canExtractContent())
            val writer = PdfTextWriter()
            PDFTextStripper().apply { sortByPosition = true }.writeText(document, writer)
            writer.toString()
        }
    }
}
